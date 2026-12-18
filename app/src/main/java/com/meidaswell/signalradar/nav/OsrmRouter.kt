package com.meidaswell.signalradar.nav

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

data class RoutePoint(val lat: Double, val lon: Double)

data class RouteStep(
    val instruction: String,
    val maneuver: String,
    val modifier: String?,
    val distanceMeters: Double,
    val location: RoutePoint
)

data class RouteResult(
    val points: List<RoutePoint>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val steps: List<RouteStep>
)

data class PlaceResult(val name: String, val lat: Double, val lon: Double)

object OsrmRouter {
    private const val UA = "SignalRadar/1.4.0 (Android; github.com/z9nf7sc985-cmd/signal-radar)"

    suspend fun route(fromLat: Double, fromLon: Double, toLat: Double, toLon: Double): RouteResult? =
        withContext(Dispatchers.IO) {
            val url = String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=full&geometries=geojson&steps=true",
                fromLon, fromLat, toLon, toLat
            )
            val body = httpGet(url) ?: return@withContext null
            try { parseRoute(body) } catch (_: Exception) { null }
        }

    fun parseRoute(body: String): RouteResult? {
        val root = JSONObject(body)
        if (root.optString("code") != "Ok") return null
        val routes = root.optJSONArray("routes") ?: return null
        if (routes.length() == 0) return null
        val route = routes.getJSONObject(0)
        val coords = route.getJSONObject("geometry").getJSONArray("coordinates")
        val points = ArrayList<RoutePoint>(coords.length())
        for (i in 0 until coords.length()) {
            val c = coords.getJSONArray(i)
            points.add(RoutePoint(c.getDouble(1), c.getDouble(0)))
        }
        val steps = ArrayList<RouteStep>()
        val legs = route.optJSONArray("legs")
        if (legs != null) {
            for (l in 0 until legs.length()) {
                val legSteps = legs.getJSONObject(l).optJSONArray("steps") ?: continue
                for (s in 0 until legSteps.length()) {
                    val st = legSteps.getJSONObject(s)
                    val m = st.optJSONObject("maneuver") ?: continue
                    val loc = m.optJSONArray("location")
                    val type = m.optString("type", "")
                    val modifier = if (m.has("modifier")) m.optString("modifier") else null
                    val name = st.optString("name", "")
                    val exit = if (m.has("exit")) m.optInt("exit") else null
                    steps.add(
                        RouteStep(
                            instruction = formatInstruction(type, modifier, name, exit),
                            maneuver = type,
                            modifier = modifier,
                            distanceMeters = st.optDouble("distance", 0.0),
                            location = RoutePoint(loc?.optDouble(1) ?: 0.0, loc?.optDouble(0) ?: 0.0)
                        )
                    )
                }
            }
        }
        return RouteResult(points, route.optDouble("distance", 0.0), route.optDouble("duration", 0.0), steps)
    }

    fun formatInstruction(type: String, modifier: String?, name: String, exit: Int?): String {
        val onto = if (name.isNotBlank()) " onto $name" else ""
        val on = if (name.isNotBlank()) " on $name" else ""
        val mod = modifier?.lowercase(Locale.US)
        return when (type) {
            "depart" -> "Head " + (mod ?: "out") + on
            "arrive" -> "Arrive at destination"
            "turn" -> when (mod) {
                "left" -> "Turn left$onto"
                "right" -> "Turn right$onto"
                "slight left" -> "Slight left$onto"
                "slight right" -> "Slight right$onto"
                "sharp left" -> "Sharp left$onto"
                "sharp right" -> "Sharp right$onto"
                "uturn" -> "Make a U-turn$onto"
                "straight" -> "Continue straight$onto"
                else -> "Continue$onto"
            }
            "new name", "continue" -> "Continue$onto"
            "merge" -> "Merge" + (mod?.let { " $it" } ?: "") + onto
            "on ramp" -> "Take the ramp" + (mod?.let { " on the $it" } ?: "") + onto
            "off ramp" -> "Take the exit" + (mod?.let { " on the $it" } ?: "") + onto
            "fork" -> "Keep " + (mod ?: "straight") + " at the fork$onto"
            "end of road" -> "At the end of the road turn " + (mod ?: "") + onto
            "roundabout", "rotary", "roundabout turn" ->
                "Enter the roundabout" + (exit?.let { ", take exit $it" } ?: "") + onto
            "exit roundabout", "exit rotary" -> "Exit the roundabout$onto"
            else -> (type.replaceFirstChar { it.uppercase() } + onto).trim()
        }
    }

    /** Arrow glyph for a maneuver. */
    fun maneuverArrow(type: String, modifier: String?): String = when {
        type == "arrive" -> "⚑"
        type == "roundabout" || type == "rotary" -> "↻"
        modifier == "left" || modifier == "sharp left" -> "←"
        modifier == "slight left" -> "↖"
        modifier == "right" || modifier == "sharp right" -> "→"
        modifier == "slight right" -> "↗"
        modifier == "uturn" -> "↩"
        else -> "↑"
    }

    suspend fun search(query: String, nearLat: Double?, nearLon: Double?): List<PlaceResult> =
        withContext(Dispatchers.IO) {
            val lat = nearLat ?: 40.5865
            val lon = nearLon ?: -122.3917
            val d = 0.6
            val url = "https://nominatim.openstreetmap.org/search?format=json&limit=5&countrycodes=us&q=" +
                URLEncoder.encode(query, "UTF-8") +
                String.format(Locale.US, "&viewbox=%.4f,%.4f,%.4f,%.4f&bounded=0", lon - d, lat + d, lon + d, lat - d)
            val body = httpGet(url) ?: return@withContext emptyList()
            try {
                val arr = org.json.JSONArray(body)
                (0 until arr.length()).map {
                    val o = arr.getJSONObject(it)
                    PlaceResult(o.optString("display_name"), o.getDouble("lat"), o.getDouble("lon"))
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun httpGet(url: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode != 200) null else conn.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun formatMiles(meters: Double): String {
        val miles = meters / 1609.344
        return when {
            meters < 160 -> "${(meters * 3.28084).roundToInt()} ft"
            miles < 10 -> String.format(Locale.US, "%.1f mi", miles)
            else -> "${miles.roundToInt()} mi"
        }
    }

    fun formatMinutes(seconds: Double): String {
        val m = (seconds / 60.0).roundToInt()
        return if (m < 60) "$m min" else "${m / 60} h ${m % 60} min"
    }

    fun compass(bearing: Float): String {
        val dirs = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        return dirs[(((bearing + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)]
    }
}

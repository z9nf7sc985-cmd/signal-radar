package com.meidaswell.signalradar.classify

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * v1.7.0: Moving vs Stationary auto-classifier.
 *
 * Each sighting stores where the PHONE was when it heard the signal. A fixed transmitter
 * (router in a building, parked car) is only heard inside its radio range, so the phone
 * positions where it was heard stay within roughly twice that range. A device that travels
 * with the user (a vehicle ahead/behind, a phone in a nearby car on the highway) keeps being
 * heard while the phone covers kilometres, so its sighting positions spread out widely.
 *
 * Pure Kotlin (haversine), so it is unit-testable on the JVM.
 */
object MotionClassifier {
    const val MOVING = "MOVING"
    const val STATIONARY = "STATIONARY"
    const val UNKNOWN = "UNKNOWN"

    data class Obs(val t: Long, val lat: Double?, val lon: Double?, val rssi: Int)

    data class Result(
        val motion: String,
        val spreadM: Double,
        val locatedCount: Int,
        val spanMs: Long,
        val reason: String
    )

    fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(min(1.0, sqrt(a)))
    }

    /** Largest distance between any two located sightings (sampled for long histories). */
    fun spreadM(points: List<Pair<Double, Double>>): Double {
        if (points.size < 2) return 0.0
        val pts = if (points.size <= 60) points else {
            val step = points.size / 60.0
            (0 until 60).map { points[(it * step).toInt()] } + points.last()
        }
        var best = 0.0
        for (i in pts.indices) for (j in i + 1 until pts.size) {
            val d = haversineM(pts[i].first, pts[i].second, pts[j].first, pts[j].second)
            if (d > best) best = d
        }
        return best
    }

    fun classify(obs: List<Obs>, type: String): Result {
        val located = obs.filter { it.lat != null && it.lon != null }.sortedBy { it.t }
        val spread = spreadM(located.map { it.lat!! to it.lon!! })
        val span = if (located.size >= 2) located.last().t - located.first().t else 0L
        val wifi = type.equals("WIFI", ignoreCase = true)
        // Wi-Fi reaches farther than BLE, so a fixed AP is heard over a wider stretch of road.
        val movingSpread = if (wifi) 1200.0 else 600.0
        val stationarySpread = if (wifi) 500.0 else 250.0

        if (located.size < 3) {
            return Result(UNKNOWN, spread, located.size, span, "Not enough GPS-located sightings yet")
        }
        if (spread >= movingSpread && span >= 60_000L && located.size >= 4) {
            // Must still be heard near the end of the stretch, not only at one end.
            return Result(
                MOVING, spread, located.size, span,
                "Heard across " + spread.toInt() + " m of travel over " + (span / 60_000L) + " min"
            )
        }
        if (spread <= stationarySpread && span >= 45_000L) {
            return Result(
                STATIONARY, spread, located.size, span,
                "Only heard within " + spread.toInt() + " m (fixed / parked)"
            )
        }
        return Result(UNKNOWN, spread, located.size, span, "Sighting spread " + spread.toInt() + " m is inconclusive")
    }

    fun label(motion: String?): String? = when (motion) {
        MOVING -> "Moving"
        STATIONARY -> "Stationary"
        else -> null
    }

    @Suppress("unused")
    private fun clamp(v: Double, lo: Double, hi: Double) = max(lo, min(hi, v))
}

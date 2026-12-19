package com.meidaswell.signalradar.classify

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** A GPS point where the phone saw the signal (phone location at sighting time). */
data class FollowPoint(val t: Long, val lat: Double, val lon: Double)

data class FollowResult(
    val score: Int,
    val reasons: List<String>,
    val summary: String
)

/**
 * v1.5.0 Follow / Tail score (0–100) from the GPS history of where the phone saw a signal.
 * Pure Kotlin so it can be unit-tested on the box. The score is an app-computed estimate, not proof.
 */
object FollowScore {
    const val ELEVATED = 60
    private const val DAY_MS = 24 * 60 * 60_000L
    private const val TRIP_GAP_MS = 2 * 60 * 60_000L

    fun meters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val a = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * 6371000.0 * atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }

    fun bearing(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val p1 = Math.toRadians(aLat); val p2 = Math.toRadians(bLat); val dl = Math.toRadians(bLon - aLon)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun angleDiff(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }

    private fun dayKey(t: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(t))

    /** Merge sightings of several MAC addresses that share one tracker payload fingerprint. */
    fun merge(lists: List<List<FollowPoint>>): List<FollowPoint> = lists.flatten().sortedBy { it.t }

    fun compute(pointsIn: List<FollowPoint>, personal: Boolean = false): FollowResult {
        val pts = pointsIn.sortedBy { it.t }
        if (personal) return FollowResult(0, listOf("Tagged Personal"), "Follow 0 — tagged Personal")
        if (pts.size < 2) return FollowResult(0, listOf("Not enough GPS sightings"), "Follow 0 — not enough GPS sightings")

        // Path length and extent
        var pathLen = 0.0
        for (i in 1 until pts.size) pathLen += meters(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
        var extent = 0.0
        for (i in pts.indices) for (j in i + 1 until pts.size) {
            val d = meters(pts[i].lat, pts[i].lon, pts[j].lat, pts[j].lon)
            if (d > extent) extent = d
        }

        // Distinct places >= 400 m apart (greedy clustering)
        val centers = mutableListOf<FollowPoint>()
        for (p in pts) if (centers.none { meters(it.lat, it.lon, p.lat, p.lon) < 400.0 }) centers.add(p)
        val distinct = centers.size

        // Legs: consecutive points >= 60 m apart define direction of travel
        data class Leg(val i: Int, val bearing: Double)
        val legs = mutableListOf<Leg>()
        var anchor = 0
        for (i in 1 until pts.size) {
            if (meters(pts[anchor].lat, pts[anchor].lon, pts[i].lat, pts[i].lon) >= 60.0) {
                legs.add(Leg(i, bearing(pts[anchor].lat, pts[anchor].lon, pts[i].lat, pts[i].lon)))
                anchor = i
            }
        }
        var turns = 0
        var uturns = 0
        for (k in 1 until legs.size) {
            val diff = angleDiff(legs[k - 1].bearing, legs[k].bearing)
            if (diff >= 60.0) turns++
            if (diff >= 150.0) uturns++
        }

        // Loop: returned within 150 m of an earlier point after travelling >= 800 m
        var loop = false
        var travelled = DoubleArray(pts.size)
        for (i in 1 until pts.size) travelled[i] = travelled[i - 1] + meters(pts[i - 1].lat, pts[i - 1].lon, pts[i].lat, pts[i].lon)
        outer@ for (i in pts.indices) for (j in i + 1 until pts.size) {
            if (travelled[j] - travelled[i] >= 800.0 && meters(pts[i].lat, pts[i].lon, pts[j].lat, pts[j].lon) <= 150.0) { loop = true; break@outer }
        }

        // Stops: >= 2 min within 40 m, with the signal seen before the stop and again after leaving
        var stops = 0
        var i = 0
        while (i < pts.size) {
            var j = i
            while (j + 1 < pts.size && meters(pts[i].lat, pts[i].lon, pts[j + 1].lat, pts[j + 1].lon) <= 40.0) j++
            if (j > i && pts[j].t - pts[i].t >= 120_000L && i > 0 && j < pts.size - 1 &&
                meters(pts[j].lat, pts[j].lon, pts[j + 1].lat, pts[j + 1].lon) > 100.0
            ) stops++
            i = if (j > i) j + 1 else i + 1
        }

        val days = pts.map { dayKey(it.t) }.toSet().size
        var trips = 1
        for (k in 1 until pts.size) if (pts[k].t - pts[k - 1].t >= TRIP_GAP_MS) trips++

        val reasons = mutableListOf<String>()
        var score = 0
        if (distinct >= 2) { score += 15 * (distinct - 1).coerceAtMost(3); reasons.add("seen at $distinct places ≥400 m apart") }
        if (turns > 0) { score += 12 * turns.coerceAtMost(3); reasons.add("seen after $turns turn" + (if (turns == 1) "" else "s")) }
        if (uturns > 0 || loop) { score += 15; reasons.add(if (uturns > 0) "seen after a U-turn" else "seen after a loop") }
        if (stops > 0) { score += 10 * stops.coerceAtMost(2); reasons.add("seen before and after $stops stop" + (if (stops == 1) "" else "s")) }
        if (days >= 2) { score += 10 * (days - 1).coerceAtMost(2); reasons.add("seen across $days days") }
        else if (trips >= 2) { score += 10; reasons.add("seen on $trips separate trips") }

        // Suppression
        var stationary = false
        var smallArea = false
        if (extent < 150.0 && pathLen >= 500.0) {
            score = minOf(score, 10); reasons.add("fixed spot while you moved around (stationary)"); stationary = true
        } else if (extent < 300.0) {
            score = minOf(score, 20); reasons.add("only seen within one small area"); smallArea = true
        }
        if (turns == 0 && uturns == 0 && !loop && days < 2 && trips < 2) {
            score = minOf(score, 30); reasons.add("only along one shared stretch of road")
        }
        score = score.coerceIn(0, 100)

        val km = String.format(Locale.US, "%.1f km", extent / 1000.0)
        val summary = if (stationary || smallArea) {
            // v1.6.1: a signal capped low as stationary must not read "seen after N turns"
            "Follow $score — " + (if (stationary) "stationary (fixed spot)" else "only seen in one small area") + ", " + km
        } else {
            val parts = mutableListOf<String>()
            if (turns > 0) parts.add("seen after $turns turn" + (if (turns == 1) "" else "s"))
            parts.add(km)
            if (days >= 2) parts.add("$days days")
            "Follow $score — " + parts.joinToString(", ")
        }
        return FollowResult(score, reasons, summary)
    }
}

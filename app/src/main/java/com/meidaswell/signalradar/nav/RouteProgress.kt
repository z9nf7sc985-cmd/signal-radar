package com.meidaswell.signalradar.nav

import kotlin.math.cos
import kotlin.math.sqrt

data class RouteRemaining(val remainingMeters: Double, val remainingSeconds: Double, val offRouteMeters: Double)

/**
 * v1.6.1: remaining distance / ETA from the route polyline ahead of the current position.
 * Projects the position onto the closest polyline segment, then sums the rest of that segment
 * plus every following segment. Pure Kotlin, unit-testable.
 */
object RouteProgress {
    private const val R = 6371000.0

    fun remaining(points: List<RoutePoint>, lat: Double, lon: Double, totalDistanceM: Double, totalDurationS: Double): RouteRemaining? =
        remaining(points, lat, lon, totalDistanceM, totalDurationS, null, null).first

    /**
     * v1.6.2: forward-progress variant. [previousAlongM] is the along-route distance chosen last time and
     * [previousRouteKey] identifies the route it belonged to. On a loop or out-and-back route the same
     * spot is passed twice, and the plain closest-segment match can latch onto the other pass; here a
     * candidate near the previous progress is preferred when it is almost as close (<= 30 m worse).
     * Returns the result plus the chosen along-route distance (to pass back next time).
     */
    fun remaining(
        points: List<RoutePoint>, lat: Double, lon: Double, totalDistanceM: Double, totalDurationS: Double,
        previousAlongM: Double?, previousRouteKey: Int?
    ): Pair<RouteRemaining?, Double?> {
        if (points.isEmpty()) return null to null
        if (points.size == 1) {
            val d = dist(lat, lon, points[0].lat, points[0].lon)
            return RouteRemaining(d, eta(d, d, totalDistanceM, totalDurationS), d) to 0.0
        }
        val cosLat = cos(Math.toRadians(lat))
        fun x(lon2: Double) = Math.toRadians(lon2 - lon) * cosLat * R
        fun y(lat2: Double) = Math.toRadians(lat2 - lat) * R

        val segLen = DoubleArray(points.size - 1) { i ->
            dist(points[i].lat, points[i].lon, points[i + 1].lat, points[i + 1].lon)
        }
        class Cand(val d: Double, val seg: Int, val t: Double, val along: Double)
        val cands = ArrayList<Cand>(segLen.size)
        var bestD = Double.MAX_VALUE
        var bestSeg = 0
        var bestT = 0.0
        var cum = 0.0
        for (i in segLen.indices) {
            val ax = x(points[i].lon); val ay = y(points[i].lat)
            val bx = x(points[i + 1].lon); val by = y(points[i + 1].lat)
            val dx = bx - ax; val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 <= 1e-9) 0.0 else ((-ax) * dx + (-ay) * dy) / len2
            val tc = t.coerceIn(0.0, 1.0)
            val px = ax + tc * dx; val py = ay + tc * dy
            val d = sqrt(px * px + py * py)
            if (d < bestD) { bestD = d; bestSeg = i; bestT = tc }
            cands.add(Cand(d, i, tc, cum + segLen[i] * tc))
            cum += segLen[i]
        }
        val sameRoute = previousRouteKey != null && previousRouteKey == routeKey(points)
        if (sameRoute && previousAlongM != null) {
            // candidates close to the previous progress, within a small window behind it
            // Prefer continuing forward: on an out-and-back the way back retraces the way out, so the
            // outbound pass is exactly as close to the previous progress as the return pass.
            val near = cands.filter { it.d <= bestD + 30.0 }
            val forward = near.filter { it.along >= previousAlongM - 25.0 }
            val pick = if (forward.isNotEmpty()) {
                // equal progress distance (within 4 m): take the later pass, i.e. keep going forward
                forward.minWithOrNull(
                    compareBy<Cand> { kotlin.math.round(kotlin.math.abs(it.along - previousAlongM) / 4.0) }
                        .thenByDescending { it.along }.thenBy { it.d }
                )
            } else {
                near.minByOrNull { it.d }
            }
            if (pick != null) { bestD = pick.d; bestSeg = pick.seg; bestT = pick.t }
        } else {
            // first fix on this route: if several passes are equally close, take the earliest one
            val earliest = cands.filter { it.d <= bestD + 5.0 }.minByOrNull { it.along }
            if (earliest != null) { bestD = earliest.d; bestSeg = earliest.seg; bestT = earliest.t }
        }
        var along = 0.0
        for (i in 0 until bestSeg) along += segLen[i]
        along += segLen[bestSeg] * bestT
        var remaining = segLen[bestSeg] * (1.0 - bestT)
        for (i in bestSeg + 1 until segLen.size) remaining += segLen[i]
        var polyLen = 0.0
        for (l in segLen) polyLen += l
        return RouteRemaining(remaining, eta(remaining, polyLen, totalDistanceM, totalDurationS), bestD) to along
    }

    fun routeKey(points: List<RoutePoint>): Int {
        var h = points.size
        if (points.isNotEmpty()) {
            h = h * 31 + points.first().lat.hashCode(); h = h * 31 + points.last().lon.hashCode()
            h = h * 31 + points[points.size / 2].lat.hashCode()
        }
        return h
    }

    private fun eta(remaining: Double, polyLen: Double, totalDistanceM: Double, totalDurationS: Double): Double {
        val denom = if (totalDistanceM > 0) totalDistanceM else polyLen
        if (denom <= 0 || totalDurationS <= 0) return 0.0
        return totalDurationS * (remaining / denom).coerceIn(0.0, 1.5)
    }

    private fun dist(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
        return 2 * R * Math.atan2(sqrt(a), sqrt(1 - a))
    }
}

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

    fun remaining(points: List<RoutePoint>, lat: Double, lon: Double, totalDistanceM: Double, totalDurationS: Double): RouteRemaining? {
        if (points.isEmpty()) return null
        if (points.size == 1) {
            val d = dist(lat, lon, points[0].lat, points[0].lon)
            return RouteRemaining(d, eta(d, d, totalDistanceM, totalDurationS), d)
        }
        val cosLat = cos(Math.toRadians(lat))
        fun x(lon2: Double) = Math.toRadians(lon2 - lon) * cosLat * R
        fun y(lat2: Double) = Math.toRadians(lat2 - lat) * R

        val segLen = DoubleArray(points.size - 1) { i ->
            dist(points[i].lat, points[i].lon, points[i + 1].lat, points[i + 1].lon)
        }
        var bestD = Double.MAX_VALUE
        var bestSeg = 0
        var bestT = 0.0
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
        }
        var remaining = segLen[bestSeg] * (1.0 - bestT)
        for (i in bestSeg + 1 until segLen.size) remaining += segLen[i]
        var polyLen = 0.0
        for (l in segLen) polyLen += l
        return RouteRemaining(remaining, eta(remaining, polyLen, totalDistanceM, totalDurationS), bestD)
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

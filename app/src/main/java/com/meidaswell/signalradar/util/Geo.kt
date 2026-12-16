package com.meidaswell.signalradar.util

import android.location.Location
import kotlin.math.pow

object Geo {
    fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val result = FloatArray(1)
        Location.distanceBetween(lat1, lon1, lat2, lon2, result)
        return result[0]
    }

    fun bearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val result = FloatArray(2)
        Location.distanceBetween(lat1, lon1, lat2, lon2, result)
        return normalizeAngle(result[1])
    }

    fun normalizeAngle(deg: Float): Float {
        var d = deg % 360f
        if (d < 0f) d += 360f
        return d
    }

    fun angularDifference(a: Float, b: Float): Float {
        val diff = kotlin.math.abs(normalizeAngle(a - b))
        return if (diff > 180f) 360f - diff else diff
    }

    /**
     * Rough distance estimate using the log-distance path loss model.
     */
    fun rssiToDistance(rssi: Int, type: String): Double {
        val txPower = if (type == "WIFI") -40.0 else -59.0
        val n = 2.7
        val d = 10.0.pow((txPower - rssi) / (10.0 * n))
        return d.coerceIn(1.0, 500.0)
    }

    /**
     * Locally administered bit: second-lowest bit of the first octet.
     */
    fun isRandomizedMac(address: String): Boolean {
        val first = address.split(':', '-').firstOrNull()?.toIntOrNull(16) ?: return false
        return (first and 0x02) != 0
    }
}

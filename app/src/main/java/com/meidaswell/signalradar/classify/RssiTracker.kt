package com.meidaswell.signalradar.classify

import kotlin.math.abs

/**
 * v1.7.0: smoothed RSSI (median-of-3 then EMA) and closing-speed estimate.
 * Closing rate is in dB per second: positive = signal getting stronger = getting closer.
 */
class RssiTracker(
    private val alpha: Double = 0.35,
    private val windowMs: Long = 20_000L
) {
    private data class S(val t: Long, val raw: Int, val smooth: Double)

    private val samples = ArrayDeque<S>()
    private val rawRecent = ArrayDeque<Int>()

    var smoothed: Double = Double.NaN
        private set

    @Synchronized
    fun add(rssi: Int, t: Long) {
        rawRecent.addLast(rssi)
        while (rawRecent.size > 3) rawRecent.removeFirst()
        val median = rawRecent.sorted()[rawRecent.size / 2]
        smoothed = if (smoothed.isNaN()) median.toDouble() else alpha * median + (1 - alpha) * smoothed
        samples.addLast(S(t, rssi, smoothed))
        while (samples.isNotEmpty() && t - samples.first().t > windowMs) samples.removeFirst()
    }

    fun smoothedInt(): Int? = if (smoothed.isNaN()) null else Math.round(smoothed).toInt()

    /** Least-squares slope of the smoothed RSSI over the window, dB/s. Null until enough data. */
    @Synchronized
    fun closingDbPerSec(): Double? {
        if (samples.size < 3) return null
        val t0 = samples.first().t
        if (samples.last().t - t0 < 4_000L) return null
        var sx = 0.0; var sy = 0.0; var sxx = 0.0; var sxy = 0.0
        val n = samples.size
        for (s in samples) {
            val x = (s.t - t0) / 1000.0
            sx += x; sy += s.smooth; sxx += x * x; sxy += x * s.smooth
        }
        val den = n * sxx - sx * sx
        if (abs(den) < 1e-9) return null
        return (n * sxy - sx * sy) / den
    }

    fun trendLabel(): String? {
        val c = closingDbPerSec() ?: return null
        return when {
            c >= 0.4 -> "Closing " + fmt(c) + " dB/s"
            c <= -0.4 -> "Opening " + fmt(-c) + " dB/s"
            else -> "Steady"
        }
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)

    companion object {
        /** Median of a list, or null if empty. */
        fun median(values: List<Int>): Double? {
            if (values.isEmpty()) return null
            val s = values.sorted()
            val m = s.size / 2
            return if (s.size % 2 == 1) s[m].toDouble() else (s[m - 1] + s[m]) / 2.0
        }

        /** Wi-Fi band from centre frequency in MHz. */
        fun wifiBand(freqMhz: Int?): String? = when (freqMhz) {
            null, 0 -> null
            in 2400..2500 -> "2.4 GHz"
            in 4900..5899 -> "5 GHz"
            in 5925..7125 -> "6 GHz"
            else -> null
        }

        fun isWifiDirect(ssid: String?): Boolean =
            ssid?.trim()?.uppercase(java.util.Locale.US)?.startsWith("DIRECT-") == true

        /** Geiger-style beep interval for the sweep tool: stronger signal = faster beeps. */
        fun geigerIntervalMs(rssi: Int): Long {
            val clamped = rssi.coerceIn(-100, -30)
            val frac = (clamped + 100) / 70.0 // 0 weak .. 1 strong
            return (900 - frac * 820).toLong().coerceIn(80L, 900L)
        }

        /** 0..1 meter level for RSSI. */
        fun meterLevel(rssi: Int): Float = ((rssi.coerceIn(-100, -30) + 100) / 70f)
    }
}

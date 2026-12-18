package com.meidaswell.signalradar.alert

import android.media.AudioManager
import android.media.ToneGenerator
import android.util.Log

/** Radar-detector style beeper. Call update() periodically; it beeps at most once per call. */
class ProximityBeeper {
    private var tone: ToneGenerator? = null
    private var lastBeepAt = 0L

    /** distanceM: estimated distance of closest confirmed live police signal that is ahead/approaching, or null if none. */
    fun update(distanceM: Double?, rssi: Int?, now: Long = System.currentTimeMillis()) {
        if (distanceM == null) {
            stop()
            return
        }
        val veryClose = distanceM < 10.0 || (rssi != null && rssi >= -58)
        val (interval, toneType, dur) = when {
            veryClose -> Triple(220L, ToneGenerator.TONE_CDMA_HIGH_L, 110)
            distanceM < 25.0 -> Triple(450L, ToneGenerator.TONE_CDMA_MED_L, 80)
            distanceM < 60.0 -> Triple(900L, ToneGenerator.TONE_CDMA_MED_L, 70)
            else -> Triple(1800L, ToneGenerator.TONE_CDMA_LOW_L, 60)
        }
        if (now - lastBeepAt < interval) return
        try {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 95).also { tone = it }
            t.startTone(toneType, dur)
            lastBeepAt = now
        } catch (e: Exception) {
            Log.w(TAG, "Beep failed", e)
            release()
        }
    }

    fun stop() {
        try { tone?.stopTone() } catch (_: Exception) {}
    }

    fun release() {
        try { tone?.release() } catch (_: Exception) {}
        tone = null
    }

    companion object { private const val TAG = "ProximityBeeper" }
}

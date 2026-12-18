package com.meidaswell.signalradar.util

import com.meidaswell.signalradar.data.SignalEntity

/**
 * v1.4.1 auto-fade / auto-clear math. Display-only: nothing here touches the Room database.
 */
object StaleSignals {
    val TIMEOUT_OPTIONS_MIN = listOf(1, 2, 5, 10)
    const val MIN_OPACITY = 0.25f

    fun timeoutMs(minutes: Int): Long = minutes.coerceIn(1, 60) * 60_000L

    /**
     * Full opacity while the signal is younger than half the timeout, then fades linearly
     * down to 25% at the timeout, and stays at 25% after that (only visible if not cleared).
     */
    fun fadeAlpha(ageMs: Long, timeoutMs: Long): Float {
        if (timeoutMs <= 0L) return 1f
        val half = timeoutMs / 2.0
        if (ageMs <= half) return 1f
        if (ageMs >= timeoutMs) return MIN_OPACITY
        val t = ((ageMs - half) / (timeoutMs - half)).toFloat()
        return (1f - (1f - MIN_OPACITY) * t).coerceIn(MIN_OPACITY, 1f)
    }

    fun isStale(lastSeen: Long, now: Long, timeoutMs: Long): Boolean = now - lastSeen > timeoutMs

    /**
     * A pin Jaden explicitly tagged himself: a label that wasn't written by police auto-tag,
     * a manually chosen category or tag group, a license plate or a vehicle photo.
     */
    fun isManuallyTagged(s: SignalEntity): Boolean {
        if (!s.licensePlate.isNullOrBlank() || !s.photoPath.isNullOrBlank()) return true
        if (s.manualCategory) return true
        // Police auto-tag writes a label and the EMERGENCY group by itself; that is not a manual tag
        // unless Jaden later renamed it.
        val autoTagged = s.notes?.contains("Auto-tagged by Police Detection Mode") == true &&
            (s.label?.startsWith("Police Vehicle") == true || s.label?.startsWith("Police Scanner / Radio") == true)
        if (autoTagged) return false
        return !s.label.isNullOrBlank() || s.tagGroup != null
    }
}

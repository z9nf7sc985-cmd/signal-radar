package com.meidaswell.signalradar.data

/** v1.6.0 auto-prune keep-vs-drop rules. Pure Kotlin, unit-testable. */
object PruneRules {
    val RETENTION_OPTIONS_HOURS = listOf(12, 24, 72, 168)

    fun retentionMs(hours: Int): Long = (if (hours in RETENTION_OPTIONS_HOURS) hours else 24) * 60L * 60L * 1000L

    fun retentionLabel(hours: Int): String = when (hours) {
        12 -> "12h"; 72 -> "3d"; 168 -> "7d"; else -> "24h"
    }

    /** True if the signal must NEVER be deleted. */
    fun mustKeep(s: SignalEntity, referencedAsParent: Boolean): Boolean {
        if (!s.label.isNullOrBlank()) return true
        if (s.manualCategory || s.tagGroup != null) return true
        if (!s.notes.isNullOrBlank()) return true
        if (!s.licensePlate.isNullOrBlank() || !s.photoPath.isNullOrBlank()) return true
        if (s.linkedParentId != null || referencedAsParent) return true
        if (s.alert) return true
        if (s.isEmergency || s.category == "EMERGENCY_FLEET" || s.category == "TRACKER") return true
        if (!s.emergencySubtag.isNullOrBlank()) return true
        if (s.trackerType != null) return true
        if (s.ridingAlong || s.baseline) return true
        if (s.followScore >= 40) return true
        return false
    }

    fun shouldPrune(s: SignalEntity, referencedAsParent: Boolean, now: Long, retentionMs: Long): Boolean =
        !mustKeep(s, referencedAsParent) && now - s.lastSeen > retentionMs
}

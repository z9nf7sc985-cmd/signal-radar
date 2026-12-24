package com.meidaswell.signalradar.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.meidaswell.signalradar.classify.DeviceClassifier

@Entity(tableName = "signals")
data class SignalEntity(
    @PrimaryKey val id: String,
    val type: String,
    val address: String,
    val name: String? = null,
    val manufacturer: String? = null,
    val randomized: Boolean = false,
    val firstSeen: Long,
    val lastSeen: Long,
    val lastRssi: Int,
    val maxRssi: Int,
    val seenCount: Int,
    val estLat: Double? = null,
    val estLon: Double? = null,
    val weightSum: Double = 0.0,
    val label: String? = null,
    val color: Int = 0xFF00E5FF.toInt(),
    val notes: String? = null,
    val alert: Boolean = false,
    val lastAlertAt: Long = 0L,
    // v1.1.0 classification & tagging fields
    val category: String = "UNKNOWN",
    val categoryReason: String? = null,
    val manualCategory: Boolean = false,
    val emergencySubtag: String? = null,
    val tagGroup: String? = null, // "EMERGENCY", "PERSONAL", "OTHER", or null
    // v1.3.0 co-movement correlation
    val linkedParentId: String? = null,
    val linkConfidence: Int = 0,
    // v1.3.0 plate + photo attachment
    val licensePlate: String? = null,
    val photoPath: String? = null,
    // v1.5.0 tracker detection, follow score, riding-along sweep
    val trackerType: String? = null,
    val trackerAway: Boolean? = null,
    val trackerFingerprint: String? = null,
    val followScore: Int = 0,
    val followSummary: String? = null,
    val followReasons: String? = null,
    val ridingAlong: Boolean = false,
    val baseline: Boolean = false,
    // v1.7.0 detection upgrades
    val motionClass: String? = null,
    val motionSpreadM: Double? = null,
    val detectTags: String? = null,
    val advFingerprint: String? = null,
    val advSummary: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "0")
    val advLinkable: Boolean = false,
    val clusterId: String? = null,
    val smoothRssi: Int? = null,
    val closingDbPerSec: Double? = null,
    val wifiFreqMhz: Int? = null
) {
    val isMarked: Boolean
        get() = !label.isNullOrBlank() || alert || tagGroup != null || manualCategory

    val isEmergency: Boolean
        get() = category == "EMERGENCY_FLEET" || tagGroup == "EMERGENCY"

    val isPersonal: Boolean
        get() = tagGroup == "PERSONAL"
}

@Entity(tableName = "sightings", indices = [Index(value = ["signalId"])])
data class SightingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val signalId: String,
    val rssi: Int,
    val timestamp: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracy: Float? = null,
    // v1.6.1: GPS direction of travel (degrees) when the sighting was recorded, if known
    val headingDeg: Float? = null
)

fun manufacturerName(id: Int): String = DeviceClassifier.manufacturerLabel(id)

package com.meidaswell.signalradar.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Locale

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
    val lastAlertAt: Long = 0L
)

@Entity(tableName = "sightings", indices = [Index(value = ["signalId"])])
data class SightingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val signalId: String,
    val rssi: Int,
    val timestamp: Long,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracy: Float? = null
)

/**
 * Small lookup table for common BLE manufacturer company identifiers.
 */
fun manufacturerName(id: Int): String {
    val name = when (id) {
        0x004C -> "Apple"
        0x0006 -> "Microsoft"
        0x0075 -> "Samsung"
        0x00E0 -> "Google"
        0x0087 -> "Garmin"
        0x067C -> "Tile"
        0x009E -> "Bose"
        0x012D -> "Sony"
        0x00C4 -> "LG"
        0x0057 -> "Harman"
        0x022B -> "Tesla"
        0x0068 -> "GM"
        0x00A5 -> "Ford"
        0x0059 -> "Nordic Semiconductor"
        0x000D -> "Texas Instruments"
        else -> null
    }
    return if (name != null) {
        String.format(Locale.US, "0x%04X %s", id, name)
    } else {
        String.format(Locale.US, "0x%04X", id)
    }
}

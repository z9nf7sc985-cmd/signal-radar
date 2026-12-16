package com.meidaswell.signalradar.data

import android.location.Location
import com.meidaswell.signalradar.util.Geo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.pow

class Repository(private val db: AppDatabase) {
    val signalDao: SignalDao get() = db.signalDao()
    val sightingDao: SightingDao get() = db.sightingDao()

    private val mutex = Mutex()
    private val lastSightingAt = mutableMapOf<String, Long>()

    fun allSignals(): Flow<List<SignalEntity>> = db.signalDao().allSignals()
    fun signalsByRssi(): Flow<List<SignalEntity>> = db.signalDao().signalsByRssi()
    fun searchSignals(q: String): Flow<List<SignalEntity>> = db.signalDao().searchSignals(q)
    fun labeledSignals(): Flow<List<SignalEntity>> = db.signalDao().labeledSignals()

    suspend fun recordSighting(
        type: String,
        address: String,
        name: String?,
        manufacturer: String?,
        rssi: Int,
        location: Location?
    ) {
        val id = signalId(type, address)
        val now = System.currentTimeMillis()
        val normalizedAddress = if (type == "BLE") address.uppercase() else address.lowercase()
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val cleanMfr = manufacturer?.trim()?.takeIf { it.isNotEmpty() }
        val validFix = location != null && location.hasAccuracy() && location.accuracy <= 50f

        mutex.withLock {
            val existing = db.signalDao().getById(id)
            if (existing == null) {
                var lat: Double? = null
                var lon: Double? = null
                var weightSum = 0.0
                if (validFix) {
                    val w = weight(rssi)
                    lat = location!!.latitude
                    lon = location!!.longitude
                    weightSum = w
                }
                db.signalDao().upsert(
                    SignalEntity(
                        id = id,
                        type = type,
                        address = normalizedAddress,
                        name = cleanName,
                        manufacturer = cleanMfr,
                        randomized = Geo.isRandomizedMac(normalizedAddress),
                        firstSeen = now,
                        lastSeen = now,
                        lastRssi = rssi,
                        maxRssi = rssi,
                        seenCount = 1,
                        estLat = lat,
                        estLon = lon,
                        weightSum = weightSum
                    )
                )
            } else {
                var lat = existing.estLat
                var lon = existing.estLon
                var weightSum = existing.weightSum
                if (validFix) {
                    val loc = location!!
                    val w = weight(rssi)
                    if (lat != null && lon != null && weightSum > 0.0) {
                        val total = weightSum + w
                        lat = (lat * weightSum + loc.latitude * w) / total
                        lon = (lon * weightSum + loc.longitude * w) / total
                    } else {
                        lat = loc.latitude
                        lon = loc.longitude
                    }
                    weightSum += w
                }
                db.signalDao().upsert(
                    existing.copy(
                        name = existing.name ?: cleanName,
                        manufacturer = existing.manufacturer ?: cleanMfr,
                        randomized = Geo.isRandomizedMac(existing.address),
                        lastSeen = now,
                        lastRssi = rssi,
                        maxRssi = maxOf(existing.maxRssi, rssi),
                        seenCount = existing.seenCount + 1,
                        estLat = lat,
                        estLon = lon,
                        weightSum = weightSum
                    )
                )
            }

            val last = lastSightingAt[id] ?: 0L
            if (now - last >= 10_000L) {
                lastSightingAt[id] = now
                db.sightingDao().insert(
                    SightingEntity(
                        signalId = id,
                        rssi = rssi,
                        timestamp = now,
                        lat = location?.latitude,
                        lon = location?.longitude,
                        accuracy = if (location != null && location.hasAccuracy()) location.accuracy else null
                    )
                )
            }
        }
    }

    suspend fun updateLabel(id: String, label: String?, color: Int, notes: String?, alert: Boolean) {
        db.signalDao().updateLabel(id, label, color, notes, alert)
    }

    suspend fun clearUnlabeled() {
        mutex.withLock {
            db.signalDao().deleteUnlabeled()
            db.sightingDao().deleteOrphans()
        }
    }

    suspend fun cleanupSightings(keepDays: Int) {
        val cutoff = System.currentTimeMillis() - keepDays.coerceAtLeast(1) * 24L * 60L * 60L * 1000L
        db.sightingDao().deleteOlderThan(cutoff)
    }

    private fun weight(rssi: Int): Double {
        val clamped = rssi.coerceIn(-100, -20)
        return 10.0.pow((clamped + 100) / 20.0)
    }

    companion object {
        fun signalId(type: String, address: String): String {
            return if (type == "BLE") {
                "BLE:${address.uppercase()}"
            } else {
                "WIFI:${address.lowercase()}"
            }
        }
    }
}

package com.meidaswell.signalradar.data

import android.location.Location
import com.meidaswell.signalradar.classify.ClassificationInput
import com.meidaswell.signalradar.classify.DeviceCategory
import com.meidaswell.signalradar.classify.DeviceClassifier
import com.meidaswell.signalradar.util.Geo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.pow

class Repository(private val db: AppDatabase) {
    val signalDao: SignalDao get() = db.signalDao()
    val sightingDao: SightingDao get() = db.sightingDao()

    // v1.6.1: one process-wide lock. ScanService, the UI and the app's self-audit/prune each create
    // their own Repository, so a per-instance lock did not serialize their writes.
    private val mutex get() = sharedMutex
    private val lastSightingAt get() = sharedLastSightingAt

    fun allSignals(): Flow<List<SignalEntity>> = db.signalDao().allSignals()
    fun signalsByRssi(): Flow<List<SignalEntity>> = db.signalDao().signalsByRssi()
    fun searchSignals(q: String): Flow<List<SignalEntity>> = db.signalDao().searchSignals(q)
    fun labeledSignals(): Flow<List<SignalEntity>> = db.signalDao().labeledSignals()
    fun emergencySignals(): Flow<List<SignalEntity>> = db.signalDao().emergencySignals()

    suspend fun recordSighting(
        type: String,
        address: String,
        name: String?,
        manufacturer: String?,
        rssi: Int,
        location: Location?,
        manufacturerId: Int? = null,
        manufacturerData: ByteArray? = null,
        serviceUuids: List<String> = emptyList(),
        bluetoothMajorClass: Int? = null,
        bluetoothDeviceClass: Int? = null,
        emergencyOnly: Boolean = false,
        tracker: com.meidaswell.signalradar.classify.TrackerMatch? = null,
        // v1.7.0 detection upgrades
        fingerprint: com.meidaswell.signalradar.classify.BleFingerprint.Fingerprint? = null,
        signatures: List<com.meidaswell.signalradar.classify.PassiveSignatures.Hit>? = null,
        wifiFreqMhz: Int? = null
    ): Boolean {
        val id = signalId(type, address)
        val now = System.currentTimeMillis()
        val normalizedAddress = if (type == "BLE") address.uppercase() else address.lowercase()
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val cleanMfr = manufacturer?.trim()?.takeIf { it.isNotEmpty() }
        val validFix = location != null && location.hasAccuracy() && location.accuracy <= 50f
        val isRandomized = Geo.isRandomizedMac(normalizedAddress)

        return mutex.withLock {
            val existing = db.signalDao().getById(id)
            val effectiveName = cleanName ?: existing?.name
            val classification = DeviceClassifier.classify(
                ClassificationInput(
                    type = type,
                    address = normalizedAddress,
                    name = effectiveName,
                    manufacturerId = manufacturerId,
                    manufacturerData = manufacturerData,
                    serviceUuids = serviceUuids,
                    bluetoothMajorClass = bluetoothMajorClass,
                    bluetoothDeviceClass = bluetoothDeviceClass,
                    randomized = isRandomized
                )
            )

            val isEmergencyMatch = classification.category == DeviceCategory.EMERGENCY_FLEET || (existing?.isEmergency == true)
            if (emergencyOnly && !isEmergencyMatch) {
                return@withLock false
            }

            if (existing == null) {
                var lat: Double? = null
                var lon: Double? = null
                var weightSum = 0.0
                if (validFix && location != null) {
                    val w = weight(rssi)
                    lat = location.latitude
                    lon = location.longitude
                    weightSum = w
                }
                db.signalDao().upsert(
                    SignalEntity(
                        id = id,
                        type = type,
                        address = normalizedAddress,
                        name = cleanName,
                        manufacturer = cleanMfr,
                        randomized = isRandomized,
                        firstSeen = now,
                        lastSeen = now,
                        lastRssi = rssi,
                        maxRssi = rssi,
                        seenCount = 1,
                        estLat = lat,
                        estLon = lon,
                        weightSum = weightSum,
                        color = classification.category.colorArgb,
                        category = classification.category.code,
                        categoryReason = classification.reason,
                        manualCategory = false
                    )
                )
            } else {
                var lat = existing.estLat
                var lon = existing.estLon
                var weightSum = existing.weightSum
                if (validFix && location != null) {
                    val w = weight(rssi)
                    if (lat != null && lon != null && weightSum > 0.0) {
                        val total = weightSum + w
                        lat = (lat * weightSum + location.latitude * w) / total
                        lon = (lon * weightSum + location.longitude * w) / total
                    } else {
                        lat = location.latitude
                        lon = location.longitude
                    }
                    weightSum += w
                }

                // Preserve manual category overrides! Only auto-update when not manually overridden
                // and either existing is UNKNOWN or new classification is more specific/emergency.
                val newCategory: String
                val newReason: String?
                val newColor: Int
                if (existing.manualCategory) {
                    newCategory = existing.category
                    newReason = existing.categoryReason
                    newColor = existing.color
                } else {
                    val existingCat = DeviceCategory.fromCode(existing.category)
                    val shouldReplace = existingCat == DeviceCategory.UNKNOWN ||
                        existingCat == DeviceCategory.EMERGENCY_FLEET ||
                        classification.category == DeviceCategory.EMERGENCY_FLEET ||
                        (classification.category != DeviceCategory.UNKNOWN && classification.confidence >= 60)
                    if (shouldReplace) {
                        newCategory = classification.category.code
                        newReason = classification.reason
                        newColor = if (existing.label.isNullOrBlank()) classification.category.colorArgb else existing.color
                    } else {
                        newCategory = existing.category
                        newReason = existing.categoryReason
                        newColor = existing.color
                    }
                }

                // v1.6.1: update only scan-owned columns. A full-row upsert of the earlier snapshot
                // could overwrite a label, notes, plate, photo, link, follow score or baseline flag
                // saved by the user or another loop in between.
                db.signalDao().updateScanFields(
                        id = id,
                        name = existing.name ?: cleanName,
                        manufacturer = existing.manufacturer ?: cleanMfr,
                        randomized = isRandomized,
                        lastSeen = now,
                        lastRssi = rssi,
                        maxRssi = maxOf(existing.maxRssi, rssi),
                        seenCount = existing.seenCount + 1,
                        estLat = lat,
                        estLon = lon,
                        weightSum = weightSum,
                        color = newColor,
                        category = newCategory,
                        categoryReason = newReason
                    )
            }

            if (tracker != null) {
                db.signalDao().updateTracker(id, tracker.type, tracker.awayFromOwner, tracker.fingerprint)
            }

            if (fingerprint != null || !signatures.isNullOrEmpty() || wifiFreqMhz != null) {
                db.signalDao().updateDetectionIdentity(
                    id = id,
                    tags = signatures?.let { com.meidaswell.signalradar.classify.PassiveSignatures.encode(it) },
                    fp = fingerprint?.hash,
                    summary = fingerprint?.summary?.takeIf { it.isNotBlank() },
                    linkable = fingerprint?.linkable ?: false,
                    freq = wifiFreqMhz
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
                        accuracy = if (location != null && location.hasAccuracy()) location.accuracy else null,
                        headingDeg = if (location != null && com.meidaswell.signalradar.scan.LocationTracker.bearingKnown)
                            com.meidaswell.signalradar.scan.LocationTracker.bearing.value else null
                    )
                )
            }
            true
        }
    }

    suspend fun updateLabel(
        id: String,
        label: String?,
        color: Int,
        notes: String?,
        alert: Boolean,
        category: String,
        categoryReason: String?,
        manualCategory: Boolean,
        emergencySubtag: String?,
        tagGroup: String?
    ) {
        // v1.6.2: serialize with scan read-modify-write so a scan that read the row just before
        // this save cannot write back the old category/color.
        mutex.withLock { db.signalDao().updateLabel(
            id = id,
            label = label,
            color = color,
            notes = notes,
            alert = alert,
            category = category,
            categoryReason = categoryReason,
            manualCategory = manualCategory,
            emergencySubtag = emergencySubtag,
            tagGroup = tagGroup
            )
        }
    }

    /**
     * Re-runs the classifier on every signal that was NOT manually categorized.
     * Labels, notes, alert flags, tag groups and manual categories are preserved.
     * Returns the number of signals whose category changed.
     */
    suspend fun reclassifyAutoSignals(): Int = mutex.withLock {
        var changed = 0
        for (s in db.signalDao().allSignalsOnce()) {
            if (s.manualCategory) continue
            val mfrId = s.manufacturer?.let { m ->
                Regex("0x([0-9A-Fa-f]{4})").find(m)?.groupValues?.get(1)?.toIntOrNull(16)
            }
            val result = DeviceClassifier.classify(
                ClassificationInput(
                    type = s.type,
                    address = s.address,
                    name = s.name,
                    manufacturerId = mfrId,
                    randomized = s.randomized
                )
            )
            if (result.category.code != s.category || result.reason != s.categoryReason) {
                val color = if (s.label.isNullOrBlank() && s.tagGroup == null) result.category.colorArgb else s.color
                db.signalDao().updateAutoCategory(s.id, result.category.code, result.reason, color)
                if (result.category.code != s.category) changed++
            }
        }
        changed
    }

    // v1.6.2: user/service writes to saved fields go through the shared write lock too.
    suspend fun updatePlatePhoto(id: String, plate: String?, photoPath: String?) =
        mutex.withLock { db.signalDao().updatePlatePhoto(id, plate, photoPath) }

    suspend fun replaceBaseline(ids: List<String>) = mutex.withLock {
        db.signalDao().clearBaseline()
        if (ids.isNotEmpty()) db.signalDao().markBaseline(ids)
    }

    suspend fun addBaseline(ids: List<String>) = mutex.withLock {
        if (ids.isNotEmpty()) db.signalDao().markBaseline(ids)
    }

    suspend fun clearBaseline() = mutex.withLock { db.signalDao().clearBaseline() }

    suspend fun clearRidingAlongAll() = mutex.withLock {
        for (s in db.signalDao().allSignalsOnce()) if (s.ridingAlong) db.signalDao().setRidingAlong(s.id, false)
    }

    suspend fun <T> locked(block: suspend () -> T): T = mutex.withLock { block() }

    suspend fun clearUnlabeled() {
        mutex.withLock {
            db.signalDao().deleteUnlabeled()
            db.sightingDao().deleteOrphans()
        }
    }

    suspend fun cleanupSightings(keepDays: Int) = mutex.withLock {
        val cutoff = System.currentTimeMillis() - keepDays.coerceAtLeast(1) * 24L * 60L * 60L * 1000L
        db.sightingDao().deleteOlderThan(cutoff)
    }

    /** v1.6.0: delete old raw spam signals (per PruneRules) and their sightings. Returns rows removed. */
    suspend fun pruneRawSignals(retentionHours: Int, now: Long = System.currentTimeMillis()): Int = mutex.withLock {
        val all = db.signalDao().allSignalsOnce()
        val parents = all.mapNotNull { it.linkedParentId }.toSet()
        val retention = PruneRules.retentionMs(retentionHours)
        val ids = all.filter { PruneRules.shouldPrune(it, it.id in parents, now, retention) }.map { it.id }
        for (chunk in ids.chunked(400)) {
            db.signalDao().deleteSightingsForSignals(chunk)
            db.signalDao().deleteSignalsByIds(chunk)
        }
        db.sightingDao().deleteOrphans()
        ids.size
    }

    private fun weight(rssi: Int): Double {
        val clamped = rssi.coerceIn(-100, -20)
        return 10.0.pow((clamped + 100) / 20.0)
    }

    companion object {
        private val sharedMutex = Mutex()

        /** v1.6.2: run a read-modify-write on signals (e.g. Self-Audit) under the shared write lock. */
        suspend fun <T> withDbLock(block: suspend () -> T): T = sharedMutex.withLock { block() }
        private val sharedLastSightingAt = java.util.Collections.synchronizedMap(mutableMapOf<String, Long>())

        fun signalId(type: String, address: String): String {
            return if (type == "BLE") {
                "BLE:${address.uppercase()}"
            } else {
                "WIFI:${address.lowercase()}"
            }
        }
    }
}

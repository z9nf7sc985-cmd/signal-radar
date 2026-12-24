package com.meidaswell.signalradar.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SignalDao {
    @Query("SELECT * FROM signals ORDER BY lastSeen DESC")
    fun allSignals(): Flow<List<SignalEntity>>

    @Query("SELECT * FROM signals ORDER BY lastRssi DESC")
    fun signalsByRssi(): Flow<List<SignalEntity>>

    @Query(
        "SELECT * FROM signals WHERE label LIKE '%' || :q || '%' " +
            "OR name LIKE '%' || :q || '%' OR address LIKE '%' || :q || '%' " +
            "OR manufacturer LIKE '%' || :q || '%' OR categoryReason LIKE '%' || :q || '%' " +
            "OR emergencySubtag LIKE '%' || :q || '%' " +
            "ORDER BY lastSeen DESC"
    )
    fun searchSignals(q: String): Flow<List<SignalEntity>>

    @Query("SELECT * FROM signals WHERE label IS NOT NULL OR alert = 1 OR tagGroup IS NOT NULL OR manualCategory = 1 ORDER BY lastSeen DESC")
    fun labeledSignals(): Flow<List<SignalEntity>>

    @Query("SELECT * FROM signals WHERE alert = 1")
    fun alertSignals(): Flow<List<SignalEntity>>

    @Query("SELECT * FROM signals WHERE alert = 1")
    suspend fun alertSignalsOnce(): List<SignalEntity>

    @Query("SELECT * FROM signals WHERE category = 'EMERGENCY_FLEET' OR tagGroup = 'EMERGENCY'")
    suspend fun emergencySignalsOnce(): List<SignalEntity>

    @Query("SELECT * FROM signals WHERE category = 'EMERGENCY_FLEET' OR tagGroup = 'EMERGENCY' ORDER BY lastSeen DESC")
    fun emergencySignals(): Flow<List<SignalEntity>>

    @Query("SELECT * FROM signals WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SignalEntity?

    @Upsert
    suspend fun upsert(signal: SignalEntity)

    @Query(
        "UPDATE signals SET label = :label, color = :color, notes = :notes, alert = :alert, " +
            "category = :category, categoryReason = :categoryReason, manualCategory = :manualCategory, " +
            "emergencySubtag = :emergencySubtag, tagGroup = :tagGroup WHERE id = :id"
    )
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
    )

    /** v1.6.1: scan-owned columns only, so concurrent user edits (label, notes, plate, photo...) are kept. */
    @Query(
        "UPDATE signals SET name = :name, manufacturer = :manufacturer, randomized = :randomized, " +
            "lastSeen = :lastSeen, lastRssi = :lastRssi, maxRssi = :maxRssi, seenCount = :seenCount, " +
            "estLat = :estLat, estLon = :estLon, weightSum = :weightSum, color = :color, " +
            "category = :category, categoryReason = :categoryReason WHERE id = :id"
    )
    suspend fun updateScanFields(
        id: String,
        name: String?,
        manufacturer: String?,
        randomized: Boolean,
        lastSeen: Long,
        lastRssi: Int,
        maxRssi: Int,
        seenCount: Int,
        estLat: Double?,
        estLon: Double?,
        weightSum: Double,
        color: Int,
        category: String,
        categoryReason: String?
    )

    @Query("UPDATE signals SET lastAlertAt = :ts WHERE id = :id")
    suspend fun setLastAlertAt(id: String, ts: Long)

    @Query(
        "UPDATE signals SET motionClass = :motion, motionSpreadM = :spread, clusterId = :cluster, " +
            "smoothRssi = :smooth, closingDbPerSec = :closing WHERE id = :id"
    )
    suspend fun updateDetectionAnalysis(
        id: String,
        motion: String?,
        spread: Double?,
        cluster: String?,
        smooth: Int?,
        closing: Double?
    )

    @Query(
        "UPDATE signals SET detectTags = COALESCE(:tags, detectTags), " +
            "advFingerprint = COALESCE(:fp, advFingerprint), advSummary = COALESCE(:summary, advSummary), " +
            "advLinkable = CASE WHEN :fp IS NULL THEN advLinkable ELSE :linkable END, " +
            "wifiFreqMhz = COALESCE(:freq, wifiFreqMhz) WHERE id = :id"
    )
    suspend fun updateDetectionIdentity(
        id: String,
        tags: String?,
        fp: String?,
        summary: String?,
        linkable: Boolean,
        freq: Int?
    )

    @Query("SELECT * FROM sightings WHERE timestamp >= :since ORDER BY timestamp ASC")
    suspend fun sightingsSince(since: Long): List<SightingEntity>

    @Query("SELECT * FROM signals")
    suspend fun allSignalsOnce(): List<SignalEntity>

    @Query("UPDATE signals SET category = :category, categoryReason = :reason, color = :color WHERE id = :id")
    suspend fun updateAutoCategory(id: String, category: String, reason: String?, color: Int)

    @Query(
        "UPDATE signals SET label = :label, tagGroup = 'EMERGENCY', category = 'EMERGENCY_FLEET', " +
            "emergencySubtag = :subtag, alert = 1, notes = :notes WHERE id = :id"
    )
    suspend fun autoTagPolice(id: String, label: String, subtag: String, notes: String)

    @Query("UPDATE signals SET linkedParentId = :parentId, linkConfidence = :confidence WHERE id = :id")
    suspend fun setLink(id: String, parentId: String?, confidence: Int)

    @Query("UPDATE signals SET licensePlate = :plate, photoPath = :photoPath WHERE id = :id")
    suspend fun updatePlatePhoto(id: String, plate: String?, photoPath: String?)

    @Query("UPDATE signals SET estLat = NULL, estLon = NULL, weightSum = 0.0 WHERE id = :id")
    suspend fun clearLocation(id: String)

    @Query("UPDATE signals SET trackerType = :type, trackerAway = :away, trackerFingerprint = COALESCE(:fingerprint, trackerFingerprint) WHERE id = :id")
    suspend fun updateTracker(id: String, type: String?, away: Boolean?, fingerprint: String?)

    @Query("UPDATE signals SET followScore = :score, followSummary = :summary, followReasons = :reasons WHERE id = :id")
    suspend fun updateFollow(id: String, score: Int, summary: String?, reasons: String?)

    @Query("UPDATE signals SET ridingAlong = :riding WHERE id = :id")
    suspend fun setRidingAlong(id: String, riding: Boolean)

    @Query("UPDATE signals SET baseline = 1 WHERE id IN (:ids)")
    suspend fun markBaseline(ids: List<String>)

    @Query("UPDATE signals SET baseline = 0")
    suspend fun clearBaseline()

    @Query("SELECT * FROM sightings WHERE signalId = :signalId ORDER BY timestamp ASC")
    suspend fun sightingsForSignalOnce(signalId: String): List<SightingEntity>

    @Query("SELECT * FROM signals WHERE trackerFingerprint = :fp")
    suspend fun signalsWithFingerprint(fp: String): List<SignalEntity>

    @Query("DELETE FROM signals WHERE id IN (:ids)")
    suspend fun deleteSignalsByIds(ids: List<String>)

    @Query("DELETE FROM sightings WHERE signalId IN (:ids)")
    suspend fun deleteSightingsForSignals(ids: List<String>)

    @Query("SELECT COUNT(*) FROM signals")
    suspend fun count(): Int

    @Query("DELETE FROM signals WHERE label IS NULL AND alert = 0 AND tagGroup IS NULL AND manualCategory = 0")
    suspend fun deleteUnlabeled()
}

@Dao
interface SightingDao {
    @Insert
    suspend fun insert(sighting: SightingEntity)

    @Query("SELECT * FROM sightings WHERE signalId = :signalId ORDER BY timestamp DESC LIMIT 200")
    fun sightingsForSignal(signalId: String): Flow<List<SightingEntity>>

    @Query("SELECT * FROM sightings ORDER BY timestamp ASC")
    suspend fun allSightings(): List<SightingEntity>

    @Query("DELETE FROM sightings WHERE timestamp < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("SELECT COUNT(*) FROM sightings WHERE signalId = :signalId")
    suspend fun countForSignal(signalId: String): Int

    @Query("DELETE FROM sightings WHERE signalId NOT IN (SELECT id FROM signals)")
    suspend fun deleteOrphans()
}

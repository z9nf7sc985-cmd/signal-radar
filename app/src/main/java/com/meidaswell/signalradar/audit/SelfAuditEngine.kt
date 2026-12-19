package com.meidaswell.signalradar.audit

import android.content.Context
import com.meidaswell.signalradar.classify.DeviceCategory
import com.meidaswell.signalradar.classify.DeviceClassifier
import com.meidaswell.signalradar.classify.ClassificationInput
import com.meidaswell.signalradar.classify.PoliceDetectionEngine
import com.meidaswell.signalradar.classify.PoliceMatchTier
import com.meidaswell.signalradar.data.AppDatabase
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.data.SightingEntity
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

data class AuditReport(
    val ranAt: Long,
    val checked: Int,
    val reclassified: Int,
    val demoted: Int,
    val fixed: Int,
    val trigger: String
) {
    val allClean: Boolean get() = reclassified == 0 && demoted == 0 && fixed == 0

    fun summary(): String =
        if (allClean) "All clean · $checked signals checked"
        else "$checked checked · $reclassified reclassified · $demoted demoted · $fixed fixed"
}

/**
 * v1.4.1 Self-Audit / Auto-Review. Runs fully offline on the Room DB.
 * Never overwrites manual tags, user notes, license plates or valid vehicle photos, and never deletes signals.
 */
class SelfAuditEngine(private val context: Context, private val db: AppDatabase) {

    companion object {
        const val AUTO_TAG_NOTE = "Auto-tagged by Police Detection Mode"
        const val STATIONARY_NOTE = "Self-audit: downgraded from auto-tagged Police (fixed location"
        const val STATIONARY_SPAN_MS = 30 * 60_000L
        const val STATIONARY_RADIUS_M = 25f
        private val mutex = Mutex()

        /** v1.6.2: the auto-tag note records when a generic fleet router was elevated by corroboration. */
        fun noteSaysCorroborated(s: SignalEntity): Boolean =
            s.notes?.contains("corroborated by") == true

        fun isAutoTaggedPolice(s: SignalEntity): Boolean =
            s.notes?.contains(AUTO_TAG_NOTE) == true &&
                (s.label?.startsWith("Police Vehicle") == true || s.label?.startsWith("Police Scanner / Radio") == true)

        /** User touched this signal: manual category, plate, photo, or a label/group not written by police auto-tag. */
        fun isUserTouched(s: SignalEntity): Boolean {
            if (s.manualCategory) return true
            if (!s.licensePlate.isNullOrBlank() || !s.photoPath.isNullOrBlank()) return true
            if (isAutoTaggedPolice(s)) return false
            return !s.label.isNullOrBlank() || s.tagGroup != null
        }

        fun isInvalidGps(lat: Double?, lon: Double?): Boolean {
            if (lat == null && lon == null) return false
            if (lat == null || lon == null) return true
            if (lat == 0.0 && lon == 0.0) return true
            return lat.isNaN() || lon.isNaN() || lat < -90 || lat > 90 || lon < -180 || lon > 180
        }

        /** Remove only the auto-tag note lines, keeping anything the user wrote. */
        fun stripAutoTagNotes(notes: String?): String? {
            if (notes == null) return null
            val kept = notes.lines().filterNot { it.contains(AUTO_TAG_NOTE) }
            return kept.joinToString("\n").trim().ifEmpty { null }
        }

        /**
         * Stationary = GPS sightings spanning more than 30 min where every located sighting is within
         * ~25 m of the others (typical of a fixed building / utility router).
         */
        fun isStationary(sightings: List<SightingEntity>): Boolean {
            val pts = sightings.filter { it.lat != null && it.lon != null && !isInvalidGps(it.lat, it.lon) }
            if (pts.size < 3) return false
            val span = pts.maxOf { it.timestamp } - pts.minOf { it.timestamp }
            if (span <= STATIONARY_SPAN_MS) return false
            for (i in pts.indices) for (j in i + 1 until pts.size) {
                val d = metersBetween(pts[i].lat!!, pts[i].lon!!, pts[j].lat!!, pts[j].lon!!)
                if (d > STATIONARY_RADIUS_M) return false
            }
            return true
        }

        /** Haversine distance in meters (no Android framework dependency, so it is unit-testable). */
        fun metersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
            return (2 * 6371000.0 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))).toFloat()
        }

        fun classifyOf(s: SignalEntity) = DeviceClassifier.classify(
            ClassificationInput(
                type = s.type,
                address = s.address,
                name = s.name,
                manufacturerId = s.manufacturer?.let { m ->
                    Regex("0x([0-9A-Fa-f]{4})").find(m)?.groupValues?.get(1)?.toIntOrNull(16)
                },
                randomized = s.randomized
            )
        )
    }

    suspend fun run(trigger: String): AuditReport = mutex.withLock {
        com.meidaswell.signalradar.data.Repository.withDbLock { runLocked(trigger) }
    }

    private suspend fun runLocked(trigger: String): AuditReport {
        val dao = db.signalDao()
        var reclassified = 0
        var demoted = 0
        var fixed = 0
        val sightingsBySignal = db.sightingDao().allSightings().groupBy { it.signalId }
        var all = dao.allSignalsOnce()
        val checked = all.size

        // 1. Rule re-verification (non-manual signals)
        for (s0 in all) {
            var s = dao.getById(s0.id) ?: continue
            if (s.manualCategory) continue
            val r = classifyOf(s)
            if (r.category.code != s.category) {
                val color = if (s.label.isNullOrBlank() && s.tagGroup == null) r.category.colorArgb else s.color
                dao.updateAutoCategory(s.id, r.category.code, r.reason, color)
                reclassified++
                s = dao.getById(s.id) ?: continue
            } else if (r.reason != s.categoryReason) {
                dao.updateAutoCategory(s.id, s.category, r.reason, s.color)
            }

            if (isAutoTaggedPolice(s)) {
                // ignore the auto-written "Police Vehicle" label, which would otherwise look like a police name
                val a = PoliceDetectionEngine.assess(s.copy(label = null))
                val generic = PoliceDetectionEngine.isGenericFleet(s)
                // v1.6.2: also honor a corroboration recorded in the auto-tag note (live repeated co-sightings)
                val corroborated = generic && (fleetLinkedToPolice(s, dao) || noteSaysCorroborated(s))
                val stillPolice = a.isPoliceTarget &&
                    !(generic && a.tier == PoliceMatchTier.FLEET_ROUTER && !corroborated) &&
                    s.category != DeviceCategory.BUILDING_FACILITY.code
                if (!stillPolice) {
                    demoteAutoTag(s, null)
                    demoted++
                }
            }
        }

        // 2. Stationary / fixed false-positive check on auto-tagged police
        all = dao.allSignalsOnce()
        for (s in all) {
            if (!isAutoTaggedPolice(s) || isUserTouched(s)) continue
            if (s.notes?.contains(STATIONARY_NOTE) == true) continue
            if (isStationary(sightingsBySignal[s.id].orEmpty())) {
                demoteAutoTag(s, "$STATIONARY_NOTE, seen at the same spot over 30+ min)")
                demoted++
            }
        }

        // 3. Correlation & data hygiene
        all = dao.allSignalsOnce()
        val byId = all.associateBy { it.id }
        for (s in all) {
            val parentId = s.linkedParentId
            if (parentId != null) {
                val parent = byId[parentId]
                val parentOk = parent != null && parentId != s.id &&
                    PoliceDetectionEngine.isCorroboratingPoliceDevice(parent) &&
                    parent.notes?.contains(STATIONARY_NOTE) != true
                if (!parentOk || s.linkConfidence < 60) {
                    dao.setLink(s.id, null, 0)
                    fixed++
                }
            }
            if (isInvalidGps(s.estLat, s.estLon)) {
                dao.clearLocation(s.id)
                fixed++
            }
            val photo = s.photoPath
            if (!photo.isNullOrBlank() && !File(photo).exists()) {
                dao.updatePlatePhoto(s.id, s.licensePlate, null)
                fixed++
            }
        }

        return AuditReport(System.currentTimeMillis(), checked, reclassified, demoted, fixed, trigger)
    }

    private suspend fun fleetLinkedToPolice(s: SignalEntity, dao: com.meidaswell.signalradar.data.SignalDao): Boolean {
        val pid = s.linkedParentId ?: return false
        if (s.linkConfidence < 60) return false
        val parent = dao.getById(pid) ?: return false
        return PoliceDetectionEngine.isCorroboratingPoliceDevice(parent)
    }

    /** Undo an automatic police tag, keeping user notes, plate and photo. */
    private suspend fun demoteAutoTag(s: SignalEntity, auditNote: String?) {
        var notes = stripAutoTagNotes(s.notes)
        if (auditNote != null) notes = if (notes == null) auditNote else notes + "\n" + auditNote
        val r = classifyOf(s)
        db.signalDao().updateLabel(
            id = s.id,
            label = null,
            color = r.category.colorArgb,
            notes = notes,
            alert = false,
            category = r.category.code,
            categoryReason = r.reason,
            manualCategory = false,
            emergencySubtag = null,
            tagGroup = null
        )
    }
}

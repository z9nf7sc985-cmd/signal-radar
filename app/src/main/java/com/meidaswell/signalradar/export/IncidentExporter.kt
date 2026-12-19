package com.meidaswell.signalradar.export

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.meidaswell.signalradar.BuildConfig
import com.meidaswell.signalradar.classify.FollowScore
import com.meidaswell.signalradar.classify.PoliceDetectionEngine
import com.meidaswell.signalradar.data.Repository
import com.meidaswell.signalradar.data.SightingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.TimeZone

/** v1.5.0 builds the incident log from Room and shares CSV + JSON through FileProvider. */
object IncidentExporter {
    const val FOLLOW_FLAG_THRESHOLD = 60

    suspend fun export(context: Context, repository: Repository): List<Uri> = withContext(Dispatchers.IO) {
        val tz = TimeZone.getDefault()
        val signals = repository.signalDao.allSignalsOnce()
        val entries = mutableListOf<IncidentEntry>()
        for (s in signals) {
            val flags = mutableListOf<String>()
            if (s.followScore >= FOLLOW_FLAG_THRESHOLD && !s.isPersonal) flags.add("High follow score")
            if (s.ridingAlong) flags.add("Riding With You sweep hit")
            if (s.trackerType != null) flags.add("Tracker: " + s.trackerType + if (s.trackerAway == true) " (away from owner)" else "")
            val police = PoliceDetectionEngine.assess(s)
            val autoTagged = s.notes?.contains("Auto-tagged by Police Detection Mode") == true
            if (s.emergencySubtag?.lowercase() in listOf("police", "scanner / radio") || autoTagged ||
                (police.isPoliceTarget && police.confidence >= 80)
            ) flags.add("Police / scanner hit")
            if (flags.isEmpty()) continue

            val sightings = repository.signalDao.sightingsForSignalOnce(s.id)
            var photoHash: String? = null
            var photoName: String? = null
            val pp = s.photoPath
            if (!pp.isNullOrBlank()) {
                val f = File(pp)
                if (f.exists()) {
                    photoHash = IncidentLog.sha256(f.readBytes())
                    photoName = f.name
                } else {
                    photoName = f.name + " (missing)"
                }
            }
            entries.add(
                IncidentEntry(
                    signalId = s.id,
                    displayName = s.label ?: s.name ?: s.address,
                    flags = flags,
                    radioType = s.type,
                    address = s.address,
                    firstSeen = s.firstSeen,
                    lastSeen = s.lastSeen,
                    seenCount = s.seenCount,
                    savedLabel = s.label,
                    savedPlate = s.licensePlate,
                    userNotes = s.notes,
                    photoSha256 = photoHash,
                    photoFileName = photoName,
                    sightings = withHeadings(sightings),
                    trackerType = s.trackerType,
                    trackerAwayFromOwner = s.trackerAway,
                    trackerFingerprint = s.trackerFingerprint,
                    followScore = s.followScore,
                    followSummary = s.followSummary ?: "",
                    followReasons = s.followReasons?.split("; ")?.filter { it.isNotBlank() } ?: emptyList(),
                    ridingAlong = s.ridingAlong,
                    category = s.category
                )
            )
        }
        val dir = File(context.cacheDir, "export").apply { if (!exists()) mkdirs() }
        val csv = File(dir, "signal-radar-incident-log.csv")
        val json = File(dir, "signal-radar-incident-log.json")
        csv.writeText(IncidentLog.toCsv(entries, tz), Charsets.UTF_8)
        json.writeText(IncidentLog.toJson(entries, System.currentTimeMillis(), tz), Charsets.UTF_8)
        val authority = BuildConfig.APPLICATION_ID + ".fileprovider"
        listOf(FileProvider.getUriForFile(context, authority, csv), FileProvider.getUriForFile(context, authority, json))
    }

    /**
     * v1.6.1: direction of travel uses the GPS bearing stored with the sighting when available.
     * Older sightings (before v1.6.1) fall back to the bearing estimated from consecutive GPS
     * sightings >= 15 m apart.
     */
    private fun withHeadings(list: List<SightingEntity>): List<IncidentSighting> {
        val sorted = list.sortedBy { it.timestamp }
        var lastHeading: Float? = null
        var anchor: SightingEntity? = null
        return sorted.map { s ->
            val a = anchor
            if (a != null && s.lat != null && s.lon != null && a.lat != null && a.lon != null &&
                FollowScore.meters(a.lat, a.lon, s.lat, s.lon) >= 15.0
            ) {
                lastHeading = FollowScore.bearing(a.lat, a.lon, s.lat, s.lon).toFloat()
                anchor = s
            } else if (a == null && s.lat != null) {
                anchor = s
            }
            IncidentSighting(s.timestamp, s.lat, s.lon, s.rssi, s.headingDeg ?: lastHeading)
        }
    }

    fun share(context: Context, uris: List<Uri>) {
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = android.content.Intent.createChooser(intent, "Share incident log (CSV + JSON)")
        chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }
}

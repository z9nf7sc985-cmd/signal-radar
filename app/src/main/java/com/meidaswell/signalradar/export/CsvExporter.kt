package com.meidaswell.signalradar.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.meidaswell.signalradar.BuildConfig
import com.meidaswell.signalradar.data.Repository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

object CsvExporter {
    suspend fun export(context: Context, repository: Repository): List<Uri> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "export")
        if (!dir.exists()) dir.mkdirs()

        val signals = repository.signalDao.allSignals().first()
        val sightings = repository.sightingDao.allSightings()

        val signalsFile = File(dir, "signals.csv")
        val signalsCsv = buildString {
            appendLine(
                "id,type,address,name,manufacturer,randomized,firstSeen,lastSeen,lastRssi,maxRssi," +
                    "seenCount,estLat,estLon,label,color,notes,alert,lastAlertAt,category,categoryReason,manualCategory,emergencySubtag,tagGroup,linkedParentId,linkConfidence,licensePlate,photoPath"
            )
            for (s in signals) {
                appendLine(
                    listOf(
                        s.id,
                        s.type,
                        s.address,
                        s.name.orEmpty(),
                        s.manufacturer.orEmpty(),
                        s.randomized.toString(),
                        s.firstSeen.toString(),
                        s.lastSeen.toString(),
                        s.lastRssi.toString(),
                        s.maxRssi.toString(),
                        s.seenCount.toString(),
                        s.estLat?.toString().orEmpty(),
                        s.estLon?.toString().orEmpty(),
                        s.label.orEmpty(),
                        s.color.toString(),
                        s.notes.orEmpty(),
                        s.alert.toString(),
                        s.lastAlertAt.toString(),
                        s.category,
                        s.categoryReason.orEmpty(),
                        s.manualCategory.toString(),
                        s.emergencySubtag.orEmpty(),
                        s.tagGroup.orEmpty(),
                        s.linkedParentId.orEmpty(),
                        s.linkConfidence.toString(),
                        s.licensePlate.orEmpty(),
                        s.photoPath.orEmpty()
                    ).joinToString(",") { escape(it) }
                )
            }
        }
        signalsFile.writeText(signalsCsv, Charsets.UTF_8)

        val sightingsFile = File(dir, "sightings.csv")
        val sightingsCsv = buildString {
            appendLine("id,signalId,rssi,timestamp,lat,lon,accuracy")
            for (s in sightings) {
                appendLine(
                    listOf(
                        s.id.toString(),
                        s.signalId,
                        s.rssi.toString(),
                        s.timestamp.toString(),
                        s.lat?.toString().orEmpty(),
                        s.lon?.toString().orEmpty(),
                        s.accuracy?.toString().orEmpty()
                    ).joinToString(",") { escape(it) }
                )
            }
        }
        sightingsFile.writeText(sightingsCsv, Charsets.UTF_8)

        val authority = "${BuildConfig.APPLICATION_ID}.fileprovider"
        listOf(
            FileProvider.getUriForFile(context, authority, signalsFile),
            FileProvider.getUriForFile(context, authority, sightingsFile)
        )
    }

    fun share(context: Context, uris: List<Uri>) {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "text/csv"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share CSV")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private fun escape(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }
}

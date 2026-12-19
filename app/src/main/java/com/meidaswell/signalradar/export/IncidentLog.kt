package com.meidaswell.signalradar.export

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class IncidentSighting(
    val timestamp: Long,
    val lat: Double?,
    val lon: Double?,
    val rssi: Int,
    /** Direction of travel (GPS heading, degrees) at the sighting, if known. */
    val headingDeg: Float?
)

data class IncidentEntry(
    val signalId: String,
    val displayName: String,
    val flags: List<String>,
    // Observed facts
    val radioType: String,
    val address: String,
    val firstSeen: Long,
    val lastSeen: Long,
    val seenCount: Int,
    val savedLabel: String?,
    val savedPlate: String?,
    val userNotes: String?,
    val photoSha256: String?,
    val photoFileName: String?,
    val sightings: List<IncidentSighting>,
    // App-computed estimates
    val trackerType: String?,
    val trackerAwayFromOwner: Boolean?,
    val trackerFingerprint: String?,
    val followScore: Int,
    val followSummary: String,
    val followReasons: List<String>,
    val ridingAlong: Boolean,
    val category: String
)

/** v1.5.0 PI field-notes incident log (CSV + JSON), pure Kotlin and fully offline. */
object IncidentLog {

    fun isoTime(t: Long, tz: TimeZone = TimeZone.getDefault()): String {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
        f.timeZone = tz
        return f.format(Date(t))
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { String.format("%02x", it.toInt() and 0xFF) }

    private fun csv(v: String?): String {
        val s = v ?: ""
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    private fun d(v: Double?): String = v?.let { String.format(Locale.US, "%.6f", it) } ?: ""

    fun toCsv(entries: List<IncidentEntry>, tz: TimeZone = TimeZone.getDefault()): String = buildString {
        appendLine(
            "signalId,displayName,flags," +
                "observed_radioType,observed_address,observed_firstSeen,observed_lastSeen,observed_seenCount," +
                "observed_savedLabel,observed_savedPlate,observed_userNotes,observed_photoFile,observed_photoSha256," +
                "observed_sightingTime,observed_sightingLat,observed_sightingLon,observed_sightingRssi,observed_directionOfTravelDeg," +
                "computed_trackerType,computed_awayFromOwner,computed_trackerFingerprint,computed_followScore,computed_followSummary,computed_followReasons,computed_ridingAlong,computed_category"
        )
        for (e in entries) {
            val rows: List<IncidentSighting?> = if (e.sightings.isEmpty()) listOf(null) else e.sightings
            for (s in rows) {
                appendLine(
                    listOf(
                        e.signalId, e.displayName, e.flags.joinToString("; "),
                        e.radioType, e.address, isoTime(e.firstSeen, tz), isoTime(e.lastSeen, tz), e.seenCount.toString(),
                        e.savedLabel, e.savedPlate, e.userNotes, e.photoFileName, e.photoSha256,
                        s?.let { isoTime(it.timestamp, tz) }, d(s?.lat), d(s?.lon), s?.rssi?.toString(),
                        s?.headingDeg?.let { String.format(Locale.US, "%.0f", it) },
                        e.trackerType, e.trackerAwayFromOwner?.let { if (it) "away" else "near" }, e.trackerFingerprint,
                        e.followScore.toString(), e.followSummary, e.followReasons.joinToString("; "), e.ridingAlong.toString(), e.category
                    ).joinToString(",") { csv(it) }
                )
            }
        }
    }

    private fun js(v: String?): String {
        if (v == null) return "null"
        val sb = StringBuilder("\"")
        for (c in v) when (c) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
        }
        return sb.append('"').toString()
    }

    private fun arr(v: List<String>) = v.joinToString(",", "[", "]") { js(it) }

    fun toJson(entries: List<IncidentEntry>, exportedAt: Long, tz: TimeZone = TimeZone.getDefault()): String = buildString {
        append("{\n")
        append("  \"app\": \"Signal Radar\",\n")
        append("  \"logType\": \"PI field-notes incident log\",\n")
        append("  \"exportedAt\": " + js(isoTime(exportedAt, tz)) + ",\n")
        append("  \"timezone\": " + js(tz.id) + ",\n")
        append("  \"note\": \"Fields under 'observed' are recorded facts; fields under 'computed' are app estimates and scores.\",\n")
        append("  \"incidents\": [\n")
        entries.forEachIndexed { idx, e ->
            append("    {\n")
            append("      \"signalId\": " + js(e.signalId) + ",\n")
            append("      \"displayName\": " + js(e.displayName) + ",\n")
            append("      \"flags\": " + arr(e.flags) + ",\n")
            append("      \"observed\": {\n")
            append("        \"radioType\": " + js(e.radioType) + ",\n")
            append("        \"address\": " + js(e.address) + ",\n")
            append("        \"firstSeen\": " + js(isoTime(e.firstSeen, tz)) + ",\n")
            append("        \"lastSeen\": " + js(isoTime(e.lastSeen, tz)) + ",\n")
            append("        \"seenCount\": " + e.seenCount + ",\n")
            append("        \"savedLabel\": " + js(e.savedLabel) + ",\n")
            append("        \"savedPlate\": " + js(e.savedPlate) + ",\n")
            append("        \"userNotes\": " + js(e.userNotes) + ",\n")
            append("        \"photoFile\": " + js(e.photoFileName) + ",\n")
            append("        \"photoSha256\": " + js(e.photoSha256) + ",\n")
            append("        \"sightings\": [\n")
            e.sightings.forEachIndexed { i, s ->
                append("          {\"time\": " + js(isoTime(s.timestamp, tz)) +
                    ", \"lat\": " + (s.lat?.let { d(it) } ?: "null") +
                    ", \"lon\": " + (s.lon?.let { d(it) } ?: "null") +
                    ", \"rssi\": " + s.rssi +
                    ", \"directionOfTravelDeg\": " + (s.headingDeg?.let { String.format(Locale.US, "%.0f", it) } ?: "null") + "}")
                append(if (i < e.sightings.size - 1) ",\n" else "\n")
            }
            append("        ]\n")
            append("      },\n")
            append("      \"computed\": {\n")
            append("        \"trackerType\": " + js(e.trackerType) + ",\n")
            append("        \"awayFromOwner\": " + (e.trackerAwayFromOwner?.toString() ?: "null") + ",\n")
            append("        \"trackerFingerprint\": " + js(e.trackerFingerprint) + ",\n")
            append("        \"followScore\": " + e.followScore + ",\n")
            append("        \"followSummary\": " + js(e.followSummary) + ",\n")
            append("        \"followReasons\": " + arr(e.followReasons) + ",\n")
            append("        \"ridingAlong\": " + e.ridingAlong + ",\n")
            append("        \"category\": " + js(e.category) + "\n")
            append("      }\n")
            append(if (idx < entries.size - 1) "    },\n" else "    }\n")
        }
        append("  ]\n}\n")
    }
}

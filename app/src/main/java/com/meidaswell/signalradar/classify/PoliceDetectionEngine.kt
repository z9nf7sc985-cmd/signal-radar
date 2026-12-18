package com.meidaswell.signalradar.classify

import com.meidaswell.signalradar.data.SignalEntity
import java.util.Locale

enum class PoliceMatchTier { MANUAL, STRONG, SCANNER_RADIO, FLEET_ROUTER }

data class PoliceAssessment(
    val isPoliceTarget: Boolean,
    val confidence: Int,
    val tier: PoliceMatchTier?,
    val reason: String,
    val sourceLabel: String?
)

/**
 * Scores how likely a signal is a police vehicle / police radio device.
 * Pure function of stored signal fields, so it works for old rows too.
 */
object PoliceDetectionEngine {

    private val STRONG = listOf(
        "axon", "taser", "ab3", "ab4", "watchguard", "4re", "v300", "apx", "xts", "mototrbo",
        "whelen", "federal signal", "fedsig", "stalker", "kustom", "decatur", "flock", "bodyworn",
        "police", "sheriff", "chp", "trooper", "highway patrol", "patrol", "squad",
        "redding pd", "shasta sheriff", "anderson pd", "shascom",
    )
    private val STRONG_BOUNDARY = setOf("ab3", "ab4", "4re", "v300", "apx", "xts", "chp", "flock", "patrol", "squad")

    private val SCANNER = listOf(
        "bcd536hp", "bcd436hp", "bcd996", "sds100", "sds200", "uniden", "whistler", "trx-1", "trx-2",
        "homepatrol", "home patrol", "scanner", "broadcastify", "kenwood", "icom", "yaesu", "harris",
        "btech", "vr-n7500", "vr-n76", "anytone", "talkpod",
        "v1connection", "valentine one", "valentine1", "escort", "maxcam", "max cam", "radenso",
    )
    private val SCANNER_BOUNDARY = setOf("uniden", "whistler", "scanner", "kenwood", "icom", "yaesu", "harris", "btech", "escort", "maxcam")

    private val FLEET = listOf(
        "cradlepoint", "sierra wireless", "airlink", "toughbook", "getac", "peplink", "pepwave", "firstnet",
        "ibr900", "ibr1700", "mp70", "rv50",
    )

    private val STRONG_OUI_REASONS = listOf("axon", "motorola solutions")
    private val FLEET_OUI_REASONS = listOf("cradlepoint", "sierra wireless", "peplink", "getac", "panasonic")

    private val NON_POLICE_SUBTAGS = setOf("fire", "ems", "utility / tow")

    private fun boundary(text: String, kw: String): Boolean =
        Regex("(^|[^a-z0-9])" + Regex.escape(kw) + "([^a-z0-9]|$)").containsMatchIn(text)

    private fun hit(text: String, kws: List<String>, bounded: Set<String>): String? =
        kws.firstOrNull { if (it in bounded) boundary(text, it) else text.contains(it) }

    fun assess(s: SignalEntity): PoliceAssessment {
        val sub = s.emergencySubtag?.trim()?.lowercase(Locale.US)
        val text = listOfNotNull(s.name, s.categoryReason, s.manufacturer, s.label)
            .joinToString(" ").lowercase(Locale.US)
        val reasonText = (s.categoryReason ?: "").lowercase(Locale.US)

        // Manual tags
        if (sub == "police" || sub == "scanner / radio") {
            return PoliceAssessment(true, 100, PoliceMatchTier.MANUAL, "Manually tagged ${s.emergencySubtag}", s.emergencySubtag)
        }
        if (s.manualCategory && sub != null && sub in NON_POLICE_SUBTAGS) {
            return PoliceAssessment(false, 0, null, "Manually tagged ${s.emergencySubtag}", null)
        }
        if (s.isPersonal) return PoliceAssessment(false, 0, null, "Personal tag", null)

        // Buildings are never police targets
        if (s.category == DeviceCategory.BUILDING_FACILITY.code) {
            return PoliceAssessment(false, 0, null, "Building / Facility", null)
        }

        // Strong law-enforcement signatures
        val strong = hit(text, STRONG, STRONG_BOUNDARY)
        if (strong != null) {
            return PoliceAssessment(true, 95, PoliceMatchTier.STRONG, "Law-enforcement signature: $strong", pretty(strong))
        }
        if (reasonText.startsWith("oui:") && STRONG_OUI_REASONS.any { reasonText.contains(it) }) {
            val src = if (reasonText.contains("axon")) "Axon" else "Motorola Solutions"
            return PoliceAssessment(true, 90, PoliceMatchTier.STRONG, s.categoryReason ?: "OUI", src)
        }

        // Scanner / radio gear
        val scanner = if (reasonText.startsWith("scanner/radio")) reasonText else hit(text, SCANNER, SCANNER_BOUNDARY)
        if (scanner != null) {
            val src = hit(text, SCANNER, SCANNER_BOUNDARY) ?: "radio"
            return PoliceAssessment(true, 85, PoliceMatchTier.SCANNER_RADIO, "Scanner/Radio: $src", pretty(src))
        }

        // Pure Fire / EMS emergency signals are not police targets
        if (s.isEmergency) {
            val combined = listOfNotNull(s.emergencySubtag, s.label, s.name, s.categoryReason).joinToString(" ").lowercase(Locale.US)
            val fireOrEms = listOf("fire", "calfire", "ems", "ambulance", "medic ", "paramedic", "rescue").any { combined.contains(it) } &&
                !combined.contains("medical center")
            if (fireOrEms) return PoliceAssessment(false, 0, null, "Fire / EMS", null)
        }

        // Patrol-style mobile routers / MDTs: confidence grows with repeated sightings and close RSSI
        val fleet = hit(text, FLEET, emptySet())
            ?: if (reasonText.startsWith("oui:") && FLEET_OUI_REASONS.any { reasonText.contains(it) }) reasonText.removePrefix("oui:").trim() else null
        if (fleet != null) {
            var conf = 72 + 8 * (s.seenCount - 1).coerceIn(0, 3)
            if (s.lastRssi >= -65) conf += 10
            conf = conf.coerceAtMost(95)
            return PoliceAssessment(true, conf, PoliceMatchTier.FLEET_ROUTER, "Fleet router / MDT: $fleet (${s.seenCount}x seen)", pretty(fleet))
        }

        return PoliceAssessment(false, 0, null, "No police signature", null)
    }

    /** Confirmed = police target whose confidence meets the threshold and repeated-sighting rule. */
    fun isConfirmed(s: SignalEntity, threshold: Int, minSightings: Int): PoliceAssessment? {
        val a = assess(s)
        if (!a.isPoliceTarget) return null
        if (a.confidence < threshold) return null
        if (a.tier == PoliceMatchTier.FLEET_ROUTER && s.seenCount < minSightings && s.lastRssi < -65) return null
        return a
    }

    private fun pretty(kw: String): String = when (kw) {
        "axon", "ab3", "ab4" -> "Axon"
        "taser" -> "Taser"
        "watchguard", "4re", "v300" -> "WatchGuard"
        "chp", "highway patrol" -> "CHP"
        "apx", "xts", "mototrbo" -> "Motorola " + kw.uppercase(Locale.US)
        else -> kw.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    }
}

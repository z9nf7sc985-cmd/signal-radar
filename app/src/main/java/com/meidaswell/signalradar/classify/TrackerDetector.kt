package com.meidaswell.signalradar.classify

/**
 * v1.5.0 passive Bluetooth tracker identification from advertisement bytes.
 * Pure Kotlin (no Android types) so it can be unit-tested on the box.
 */
data class TrackerMatch(
    val type: String,
    /** true = separated / away from owner, false = near owner, null = unknown / not advertised */
    val awayFromOwner: Boolean?,
    /** Short-term payload fingerprint (hex) that survives MAC rotation, when the payload offers one. */
    val fingerprint: String?,
    val detail: String
) {
    val badge: String
        get() = type + when (awayFromOwner) {
            true -> " · Away from owner"
            false -> " · Near owner"
            null -> ""
        }
}

object TrackerDetector {
    const val APPLE = 0x004C

    private fun hex(b: ByteArray, from: Int, to: Int): String {
        val sb = StringBuilder()
        for (i in from until minOf(to, b.size)) sb.append(String.format("%02x", b[i].toInt() and 0xFF))
        return sb.toString()
    }

    private fun u(b: Byte): Int = b.toInt() and 0xFF

    /**
     * manufacturerData: company ID -> manufacturer payload (bytes AFTER the 2-byte company ID, as Android delivers it).
     * serviceData: 16-bit service UUID -> service data payload.
     * serviceUuids: advertised 16-bit service UUIDs (fallback when no service data is present).
     */
    fun detect(
        manufacturerData: Map<Int, ByteArray>,
        serviceData: Map<Int, ByteArray>,
        serviceUuids: Set<Int> = emptySet()
    ): TrackerMatch? {
        // Apple Find My / AirTag offline finding: type 0x12, length 0x19
        manufacturerData[APPLE]?.let { d ->
            if (d.size >= 2 && u(d[0]) == 0x12 && u(d[1]) == 0x19) {
                val status = if (d.size >= 3) u(d[2]) else 0
                // Status bit 2 ("maintained") set = owner connected within the current key rotation period.
                val away = (status and 0x04) == 0
                val fp = if (d.size > 3) "fm:" + hex(d, 3, 25) else null
                return TrackerMatch("Apple AirTag / Find My", away, fp, "Find My offline-finding frame, status 0x" + String.format("%02x", status))
            }
        }

        serviceData[0xFD5A]?.let { d ->
            return TrackerMatch("Samsung SmartTag", samsungAway(d), "st:" + hex(d, 0, d.size), "SmartTag service data 0xFD5A")
        }
        if (0xFD5A in serviceUuids) return TrackerMatch("Samsung SmartTag", null, null, "SmartTag service 0xFD5A")
        if (0xFD59 in serviceData || 0xFD59 in serviceUuids) {
            return TrackerMatch("Samsung SmartTag (unconfigured)", null, null, "SmartTag service 0xFD59")
        }

        serviceData[0xFEAA]?.let { d ->
            if (d.isNotEmpty()) {
                when (u(d[0])) {
                    0x41 -> return TrackerMatch("Google Find My Device tracker", true, "fmdn:" + hex(d, 1, 21), "FMDN frame 0x41 (unwanted-tracking / away from owner)")
                    0x40 -> return TrackerMatch("Google Find My Device tracker", false, "fmdn:" + hex(d, 1, 21), "FMDN frame 0x40 (near owner)")
                }
            }
            // Other Eddystone frames (UID/URL/TLM) are beacons, not trackers.
        }

        serviceData[0xFCB2]?.let { d ->
            val away = if (d.size >= 2) (u(d[1]) and 0x01) == 0 else null
            val net = if (d.isNotEmpty()) when (u(d[0])) { 0x01 -> "Apple network"; 0x02 -> "Google network"; else -> "network 0x" + String.format("%02x", u(d[0])) } else "unknown network"
            return TrackerMatch("DULT tracker", away, null, "DULT unwanted-tracker advertisement (" + net + ")")
        }
        if (0xFCB2 in serviceUuids) return TrackerMatch("DULT tracker", null, null, "DULT service 0xFCB2")

        for (u16 in listOf(0xFEED, 0xFEEC)) {
            if (u16 in serviceData || u16 in serviceUuids) {
                val d = serviceData[u16]
                return TrackerMatch("Tile", null, d?.let { "tile:" + hex(it, 0, it.size) }, "Tile service 0x" + Integer.toHexString(u16).uppercase())
            }
        }
        if (0xFE33 in serviceData || 0xFE33 in serviceUuids) {
            return TrackerMatch("Chipolo", null, serviceData[0xFE33]?.let { "chipolo:" + hex(it, 0, it.size) }, "Chipolo service 0xFE33")
        }
        if (0xFCE2 in serviceData || 0xFCE2 in serviceUuids) {
            return TrackerMatch("Pebblebee", null, serviceData[0xFCE2]?.let { "pebblebee:" + hex(it, 0, it.size) }, "Pebblebee service 0xFCE2")
        }
        // 0xFE2C Google Fast Pair (earbuds / phones) is deliberately NOT treated as a tracker.
        return null
    }

    /** SmartTag service data: not publicly specified for owner state; left unknown. */
    @Suppress("UNUSED_PARAMETER")
    private fun samsungAway(d: ByteArray): Boolean? = null

    /** Extract the 16-bit UUID from a full Bluetooth UUID string like 0000FD5A-0000-1000-8000-00805F9B34FB. */
    fun shortUuid(uuid: String): Int? {
        val s = uuid.uppercase()
        if (s.length < 8) return s.toIntOrNull(16)
        if (!s.startsWith("0000") || !s.endsWith("-0000-1000-8000-00805F9B34FB")) return null
        return s.substring(4, 8).toIntOrNull(16)
    }
}

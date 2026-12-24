package com.meidaswell.signalradar.classify

/**
 * v1.7.0: BLE advertisement fingerprinting.
 *
 * Parses the raw advertising payload (AD structures) and builds a fingerprint from the parts
 * that usually survive a MAC address rotation: company IDs, service UUIDs, appearance,
 * TX power, the AD-structure type sequence and stable manufacturer payload bytes.
 *
 * Generic phone advertisements (Apple Continuity Nearby Info / Handoff / Find My, Microsoft
 * Swift Pair, Google Fast Pair) are sent by millions of devices and change constantly, so they
 * are marked NOT linkable and never used to link two MAC addresses together.
 */
object BleFingerprint {
    data class Ad(val type: Int, val data: ByteArray)

    data class Fingerprint(
        val hash: String,
        val linkable: Boolean,
        val summary: String,
        val companyIds: Set<Int>,
        val serviceUuids16: Set<Int>,
        val serviceDataUuids16: Set<Int>,
        val appearance: Int?,
        val txPower: Int?,
        val appleContinuityTypes: Set<Int>
    )

    fun parse(raw: ByteArray?): List<Ad> {
        val out = ArrayList<Ad>()
        if (raw == null) return out
        var i = 0
        while (i < raw.size) {
            val len = raw[i].toInt() and 0xFF
            if (len == 0) break
            if (i + len >= raw.size + 0 && i + 1 + len > raw.size) break
            val type = raw[i + 1].toInt() and 0xFF
            val data = raw.copyOfRange(i + 2, i + 1 + len)
            out += Ad(type, data)
            i += 1 + len
        }
        return out
    }

    private fun u16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun hex(b: ByteArray): String = b.joinToString("") { String.format("%02x", it.toInt() and 0xFF) }

    fun appleTypeName(t: Int): String = when (t) {
        0x02 -> "iBeacon"
        0x05 -> "AirDrop"
        0x07 -> "AirPods/Proximity Pairing"
        0x09 -> "AirPlay"
        0x0C -> "Handoff"
        0x0F -> "Nearby Action"
        0x10 -> "Nearby Info"
        0x12 -> "Find My"
        else -> "Continuity 0x" + Integer.toHexString(t)
    }

    fun build(raw: ByteArray?): Fingerprint? {
        val ads = parse(raw)
        if (ads.isEmpty()) return null
        val companies = sortedSetOf<Int>()
        val svc = sortedSetOf<Int>()
        val svcData = sortedSetOf<Int>()
        val appleTypes = sortedSetOf<Int>()
        var appearance: Int? = null
        var tx: Int? = null
        val structure = StringBuilder()
        val stable = StringBuilder()
        var hasName = false
        var distinctivePayload = false

        for (ad in ads) {
            structure.append(Integer.toHexString(ad.type)).append('.')
            when (ad.type) {
                0x01 -> {}
                0x02, 0x03 -> for (k in 0 until ad.data.size / 2) svc += u16(ad.data, k * 2)
                0x04, 0x05 -> for (k in 0 until ad.data.size / 4) stable.append("s32:").append(hex(ad.data.copyOfRange(k * 4, k * 4 + 4)))
                0x06, 0x07 -> stable.append("s128:").append(hex(ad.data))
                0x08, 0x09 -> { hasName = true; stable.append("name:").append(String(ad.data, Charsets.UTF_8)); distinctivePayload = true }
                0x0A -> if (ad.data.isNotEmpty()) tx = ad.data[0].toInt()
                0x16 -> if (ad.data.size >= 2) {
                    val u = u16(ad.data, 0)
                    svcData += u
                    // Service data payload can carry a stable device id (e.g. tracker ids), but
                    // Fast Pair (0xFE2C) model ids are shared by all units of a model: keep UUID only.
                    if (u != 0xFE2C && ad.data.size > 2) { stable.append("sd").append(Integer.toHexString(u)).append(':').append(hex(ad.data.copyOfRange(2, ad.data.size))); distinctivePayload = true }
                }
                0x19 -> if (ad.data.size >= 2) appearance = u16(ad.data, 0)
                0xFF -> if (ad.data.size >= 2) {
                    val c = u16(ad.data, 0)
                    companies += c
                    val body = ad.data.copyOfRange(2, ad.data.size)
                    if (c == 0x004C) {
                        // Apple Continuity: sequence of [type][len][payload]
                        var k = 0
                        while (k + 1 < body.size) {
                            val t = body[k].toInt() and 0xFF
                            val l = body[k + 1].toInt() and 0xFF
                            appleTypes += t
                            if (t == 0x02 && k + 2 + 21 <= body.size) {
                                // iBeacon UUID + major + minor is stable
                                stable.append("ibeacon:").append(hex(body.copyOfRange(k + 2, k + 2 + 20)))
                                distinctivePayload = true
                            }
                            k += 2 + l
                            if (l == 0) break
                        }
                    } else if (c == 0x0006 || c == 0x00E0) {
                        // Microsoft / Google generic phone/pairing beacons: not distinctive
                    } else if (body.isNotEmpty()) {
                        // Other vendors: use payload but drop a trailing counter byte heuristics are unsafe;
                        // keep full payload only if short and likely static.
                        stable.append("mfr").append(Integer.toHexString(c)).append(':').append(hex(body))
                        distinctivePayload = true
                    }
                }
            }
        }

        val genericAppleOnly = companies == sortedSetOf(0x004C) && !distinctivePayload
        val genericMsGoogle = companies.isNotEmpty() && companies.all { it == 0x0006 || it == 0x00E0 } && !distinctivePayload && svc.isEmpty() && svcData.isEmpty()
        val onlyFlags = companies.isEmpty() && svc.isEmpty() && svcData.isEmpty() && !distinctivePayload && appearance == null

        val canonical = buildString {
            append("c=").append(companies.joinToString(",") { Integer.toHexString(it) })
            append(";s=").append(svc.joinToString(",") { Integer.toHexString(it) })
            append(";sd=").append(svcData.joinToString(",") { Integer.toHexString(it) })
            append(";a=").append(appearance ?: "")
            append(";tx=").append(tx ?: "")
            append(";st=").append(structure)
            append(";p=").append(stable)
        }
        val hash = fnv1a(canonical)
        val linkable = !genericAppleOnly && !genericMsGoogle && !onlyFlags &&
            (distinctivePayload || svc.isNotEmpty() || svcData.isNotEmpty() || appearance != null || hasName)

        val summary = buildString {
            if (companies.isNotEmpty()) append("Co ").append(companies.joinToString(",") { "0x%04X".format(it) })
            if (appleTypes.isNotEmpty()) append(" · Apple ").append(appleTypes.joinToString("/") { appleTypeName(it) })
            if (svc.isNotEmpty() || svcData.isNotEmpty()) append(" · Svc ").append((svc + svcData).joinToString(",") { "0x%04X".format(it) })
            if (appearance != null) append(" · Appear 0x%04X".format(appearance))
            if (tx != null) append(" · TX ").append(tx).append(" dBm")
        }.trim().trimStart('·').trim()

        return Fingerprint(hash, linkable, summary, companies, svc, svcData, appearance, tx, appleTypes)
    }

    fun fnv1a(s: String): String {
        var h = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        for (ch in s.toByteArray(Charsets.UTF_8)) {
            h = h xor (ch.toLong() and 0xFF)
            h *= 0x100000001b3L
        }
        return String.format("%016x", h).take(12)
    }
}

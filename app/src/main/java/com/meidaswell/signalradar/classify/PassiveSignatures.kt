package com.meidaswell.signalradar.classify

import java.util.Locale

/**
 * v1.7.0: expanded PASSIVE signatures. These only label what a device advertises; they never
 * transmit, connect or probe. None of them marks a device as police by itself: body-worn and
 * in-car video gear is also used by security, news and private investigators, and fleet
 * trackers / routers (Samsara, Geotab, Cradlepoint...) are used by commercial fleets.
 */
object PassiveSignatures {
    const val DRONE = "DRONE_REMOTE_ID"
    const val BODYCAM = "BODYCAM_VIDEO"
    const val CAMERA = "WIFI_CAMERA"
    const val FLEET_TRACKER = "FLEET_TRACKER"
    const val FLEET_ROUTER = "FLEET_ROUTER"
    const val WIFI_DIRECT = "WIFI_DIRECT"

    data class Hit(val code: String, val label: String)

    /** Bluetooth SIG company identifiers (public assigned numbers). */
    const val COMPANY_AXON = 0x034D

    private fun boundary(text: String, kw: String): Boolean =
        Regex("(^|[^a-z0-9])" + Regex.escape(kw) + "([^a-z0-9]|$)").containsMatchIn(text)

    private fun has(text: String, kw: String, bounded: Boolean = false) =
        if (bounded) boundary(text, kw) else text.contains(kw)

    fun detect(
        type: String,
        name: String?,
        manufacturer: String?,
        companyIds: Set<Int> = emptySet(),
        serviceUuids16: Set<Int> = emptySet(),
        serviceDataUuids16: Set<Int> = emptySet()
    ): List<Hit> {
        val hits = ArrayList<Hit>()
        val n = (name ?: "").lowercase(Locale.US)
        val m = (manufacturer ?: "").lowercase(Locale.US)
        val text = n + " " + m
        val ble = type.equals("BLE", true)

        if (ble && (0xFFFA in serviceUuids16 || 0xFFFA in serviceDataUuids16)) {
            hits += Hit(DRONE, "Drone Remote ID (FAA)")
        }

        val bodycam = when {
            COMPANY_AXON in companyIds || has(text, "axon") || has(text, "bodyworn") || has(text, "body worn") ||
                has(text, "bodycam") || has(text, "body cam") || has(text, "body 3") || has(text, "body 4") -> "Axon body camera"
            has(text, "watchguard") || has(text, "4re", true) -> "WatchGuard / Motorola in-car video"
            has(text, "getac") -> "Getac video / rugged device"
            has(text, "digital ally") || has(text, "digitalally") -> "Digital Ally video"
            has(text, "motorola solutions") && (has(text, "v300", true) || has(text, "video")) -> "Motorola body camera"
            else -> null
        }
        if (bodycam != null) hits += Hit(BODYCAM, bodycam)

        val fleet = when {
            has(text, "samsara") -> "Samsara fleet tracker"
            has(text, "geotab") -> "Geotab fleet tracker"
            has(text, "verizon connect") || has(text, "verizonconnect") -> "Verizon Connect fleet tracker"
            has(text, "bouncie") -> "Bouncie OBD tracker"
            has(text, "zubie") -> "Zubie OBD tracker"
            else -> null
        }
        if (fleet != null) hits += Hit(FLEET_TRACKER, fleet)

        val router = when {
            has(text, "cradlepoint") -> "Cradlepoint fleet router (neutral)"
            has(text, "sierra wireless") || has(text, "airlink") -> "Sierra Wireless fleet router (neutral)"
            has(text, "peplink") || has(text, "pepwave") -> "Peplink fleet router (neutral)"
            else -> null
        }
        if (router != null) hits += Hit(FLEET_ROUTER, router)

        if (!ble) {
            val cam = when {
                has(text, "espressif") || has(n, "esp32", true) || has(n, "esp_", true) || n.startsWith("esp-") ||
                    has(n, "esp-", true) -> "ESP32 Wi-Fi module / camera"
                has(n, "ipcam") || has(n, "ip cam") || has(n, "ipcamera") || has(n, "wyze") || has(n, "reolink") ||
                    has(n, "hikvision") || has(n, "dahua") || has(n, "tapo") || has(n, "yi-") ||
                    has(n, "camera") || has(n, "cam-", true) || has(n, "v380") -> "Wi-Fi camera"
                else -> null
            }
            if (cam != null) hits += Hit(CAMERA, cam)
            if (RssiTracker.isWifiDirect(name)) hits += Hit(WIFI_DIRECT, "Wi-Fi Direct (portable device)")
        } else {
            val cam = when {
                has(n, "gopro") -> "GoPro camera"
                has(n, "insta360") -> "Insta360 camera"
                has(text, "espressif") -> "ESP32 BLE module"
                else -> null
            }
            if (cam != null) hits += Hit(CAMERA, cam)
        }
        return hits
    }

    fun encode(hits: List<Hit>): String? =
        if (hits.isEmpty()) null else hits.joinToString("|") { it.code + ":" + it.label.replace("|", "/") }

    fun decode(encoded: String?): List<Hit> =
        encoded?.split("|")?.mapNotNull {
            val i = it.indexOf(':')
            if (i <= 0) null else Hit(it.substring(0, i), it.substring(i + 1))
        } ?: emptyList()
}

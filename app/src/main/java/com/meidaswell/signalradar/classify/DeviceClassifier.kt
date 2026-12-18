package com.meidaswell.signalradar.classify

enum class DeviceCategory(
    val code: String,
    val label: String,
    val colorArgb: Int,
    val isEmergency: Boolean = false,
) {
    EMERGENCY_FLEET("EMERGENCY_FLEET", "Emergency / Fleet", 0xFFFF1744.toInt(), true),
    APPLE_DEVICE("APPLE_DEVICE", "iPhone / Apple", 0xFF64B5F6.toInt()),
    ANDROID_PHONE("ANDROID_PHONE", "Android / Phone", 0xFF69F0AE.toInt()),
    VEHICLE("VEHICLE", "Vehicle / Car", 0xFFFFAB40.toInt()),
    AUDIO("AUDIO", "Audio / Earbuds", 0xFFE040FB.toInt()),
    WEARABLE("WEARABLE", "Wearable", 0xFF18FFFF.toInt()),
    TRACKER("TRACKER", "Tracker / Tag", 0xFFFFD740.toInt()),
    ROUTER_HOTSPOT("ROUTER_HOTSPOT", "Router / Hotspot", 0xFF40C4FF.toInt()),
    COMPUTER("COMPUTER", "Computer / Laptop", 0xFFB388FF.toInt()),
    SMART_HOME("SMART_HOME", "Smart Home / IoT", 0xFF80CBC4.toInt()),
    UNKNOWN("UNKNOWN", "Unknown", 0xFF90A4AE.toInt());

    companion object {
        fun fromCode(code: String?): DeviceCategory {
            if (code == null) return UNKNOWN
            for (category in values()) {
                if (category.code.equals(code, ignoreCase = true)) return category
            }
            return UNKNOWN
        }
    }
}

data class ClassificationInput(
    val type: String,
    val address: String,
    val name: String? = null,
    val manufacturerId: Int? = null,
    val manufacturerData: ByteArray? = null,
    val serviceUuids: List<String> = emptyList(),
    val bluetoothMajorClass: Int? = null,
    val bluetoothDeviceClass: Int? = null,
    val randomized: Boolean = false,
)

data class ClassificationResult(
    val category: DeviceCategory,
    val reason: String,
    val confidence: Int,
)

object DeviceClassifier {

    private val EMERGENCY_KEYWORDS = listOf(
        "axon", "taser", "ab3", "ab4", "watchguard", "4re", "v300", "apx", "xts",
        "mototrbo", "cradlepoint", "ibr900", "ibr1700", "r1900", "cp-", "sierra",
        "airlink", "mp70", "rv50", "xr80", "xr90", "pepwave", "peplink", "toughbook",
        "cf-", "fz-", "getac", "whelen", "federal signal", "fedsig", "stalker",
        "kustom", "decatur", "flock", "bodyworn", "firstnet", "patrol", "squad",
        "rescue", "medic", "ambulance", "fire", "ems", "sheriff", "police", "chp",
        "trooper", "highway patrol", "calfire", "redding pd", "shasta",
    )

    private val VEHICLE_KEYWORDS = listOf(
        "sync", "uconnect", "carplay", "android auto", "handsfreelink", "mylink",
        "intellilink", "entune", "subaru", "tesla", "bmw", "ford", "chevy",
        "chevrolet", "dodge", "jeep", "ram", "toyota", "honda", "nissan",
        "hyundai", "kia", "mazda", "lexus", "audi", "mercedes", "vw", "dashcam",
        "viofo", "blackvue", "obd", "elm327", "veepeak", "garmin dash", "car_kit",
        "myford",
    )

    private val TRACKER_KEYWORDS = listOf(
        "airtag", "smarttag", "tile", "chipolo", "pebblebee", "findmy",
    )

    private val AUDIO_KEYWORDS = listOf(
        "airpods", "galaxy buds", "buds", "beats", "bose", "wh-1000", "wf-1000",
        "jbl", "jabra", "skullcandy", "sennheiser", "soundcore", "sonos", "speaker",
        "headset", "headphone", "earbuds", "soundbar",
    )

    private val WEARABLE_KEYWORDS = listOf(
        "watch", "fitbit", "garmin", "whoop", "oura", "mi band", "amazfit",
        "polar", "suunto",
    )

    private val APPLE_KEYWORDS = listOf("iphone", "ipad", "ios")

    private val ANDROID_KEYWORDS = listOf(
        "galaxy", "pixel", "oneplus", "moto g", "moto edge", "redmi", "xiaomi",
        "android",
    )

    private val COMPUTER_KEYWORDS = listOf(
        "macbook", "imac", "surface", "thinkpad", "dell", "hp-", "lenovo", "laptop",
        "desktop", "chromebook",
    )

    private val SMART_HOME_KEYWORDS = listOf(
        "ring", "nest", "wyze", "blink", "roku", "fire tv", "firetv", "chromecast",
        "hue", "echo", "alexa", "printer", "epson", "canon", "brother", "hp-print",
        "direct-", "smarttv", "samsung tv", "lg webos", "vizio", "tplink_smart",
        "kasa", "wemo", "roomba",
    )

    private val ROUTER_KEYWORDS = listOf(
        "starlink", "xfinity", "att", "verizon", "t-mobile", "hotspot", "mifi",
        "jetpack", "netgear", "tplink", "tp-link", "linksys", "asus", "orbi",
        "eero", "ubiquiti", "unifi", "guest", "wifi", "5g", "2.4g",
    )

    /** OUI prefix (uppercase XX:XX:XX) -> (vendor label, category). */
    private val OUI_TABLE: Map<String, Pair<String, DeviceCategory>> = buildMap {
        // Emergency / Fleet
        put("00:25:DF", "Axon/Taser" to DeviceCategory.EMERGENCY_FLEET)
        put("00:01:AF", "Motorola Solutions" to DeviceCategory.EMERGENCY_FLEET)
        put("00:0A:28", "Motorola Solutions" to DeviceCategory.EMERGENCY_FLEET)
        put("00:15:A8", "Motorola Solutions" to DeviceCategory.EMERGENCY_FLEET)
        put("00:23:68", "Motorola Solutions" to DeviceCategory.EMERGENCY_FLEET)
        put("5C:0E:8B", "Motorola Solutions" to DeviceCategory.EMERGENCY_FLEET)
        put("00:30:44", "Cradlepoint" to DeviceCategory.EMERGENCY_FLEET)
        put("00:14:3E", "Sierra Wireless" to DeviceCategory.EMERGENCY_FLEET)
        put("00:A0:D5", "Sierra Wireless" to DeviceCategory.EMERGENCY_FLEET)
        put("44:AA:E8", "Sierra Wireless" to DeviceCategory.EMERGENCY_FLEET)
        put("00:1A:DD", "Peplink/Pepwave" to DeviceCategory.EMERGENCY_FLEET)
        put("10:56:CA", "Peplink/Pepwave" to DeviceCategory.EMERGENCY_FLEET)
        put("00:80:45", "Panasonic" to DeviceCategory.EMERGENCY_FLEET)
        put("08:00:23", "Panasonic" to DeviceCategory.EMERGENCY_FLEET)
        put("8C:C1:21", "Panasonic" to DeviceCategory.EMERGENCY_FLEET)
        put("00:1F:E2", "Getac" to DeviceCategory.EMERGENCY_FLEET)

        // Routers
        put("00:15:6D", "Ubiquiti" to DeviceCategory.ROUTER_HOTSPOT)
        put("04:18:D6", "Ubiquiti" to DeviceCategory.ROUTER_HOTSPOT)
        put("24:A4:3C", "Ubiquiti" to DeviceCategory.ROUTER_HOTSPOT)
        put("78:8A:20", "Ubiquiti" to DeviceCategory.ROUTER_HOTSPOT)
        put("F0:9F:C2", "Ubiquiti" to DeviceCategory.ROUTER_HOTSPOT)
        put("50:C7:BF", "TP-Link" to DeviceCategory.ROUTER_HOTSPOT)
        put("C0:25:E9", "TP-Link" to DeviceCategory.ROUTER_HOTSPOT)
        put("D8:07:B6", "TP-Link" to DeviceCategory.ROUTER_HOTSPOT)
        put("00:14:6C", "Netgear" to DeviceCategory.ROUTER_HOTSPOT)
        put("A0:40:A0", "Netgear" to DeviceCategory.ROUTER_HOTSPOT)
        put("C4:04:15", "Netgear" to DeviceCategory.ROUTER_HOTSPOT)
        put("00:1A:A1", "Cisco/Linksys" to DeviceCategory.ROUTER_HOTSPOT)
        put("00:18:39", "Cisco/Linksys" to DeviceCategory.ROUTER_HOTSPOT)
        put("00:1F:C6", "Asus" to DeviceCategory.ROUTER_HOTSPOT)
        put("2C:56:DC", "Asus" to DeviceCategory.ROUTER_HOTSPOT)

        // Vehicles
        put("4C:FC:AA", "Tesla" to DeviceCategory.VEHICLE)
        put("98:ED:5C", "Tesla" to DeviceCategory.VEHICLE)

        // Consumer
        put("00:1C:B3", "Apple" to DeviceCategory.APPLE_DEVICE)
        put("3C:15:C2", "Apple" to DeviceCategory.APPLE_DEVICE)
        put("A4:5E:60", "Apple" to DeviceCategory.APPLE_DEVICE)
        put("F0:18:98", "Apple" to DeviceCategory.APPLE_DEVICE)
        put("00:1A:8A", "Samsung" to DeviceCategory.ANDROID_PHONE)
        put("34:23:BA", "Samsung" to DeviceCategory.ANDROID_PHONE)
        put("88:32:9B", "Samsung" to DeviceCategory.ANDROID_PHONE)
        put("3C:5A:B4", "Google" to DeviceCategory.ANDROID_PHONE)
        put("F4:F5:D8", "Google" to DeviceCategory.ANDROID_PHONE)
        put("94:EB:2C", "Google" to DeviceCategory.ANDROID_PHONE)
        put("00:1B:21", "Intel" to DeviceCategory.COMPUTER)
        put("3C:A9:F4", "Intel" to DeviceCategory.COMPUTER)
        put("80:86:F2", "Intel" to DeviceCategory.COMPUTER)
    }

    fun classify(input: ClassificationInput): ClassificationResult {
        val name = input.name?.trim()?.lowercase().orEmpty()

        // 1. Emergency / Fleet (with word-boundary checks for short tokens & consumer "Fire TV" exclusion)
        if (name.isNotEmpty()) {
            val keyword = matchEmergencyKeyword(name)
            if (keyword != null) {
                return ClassificationResult(
                    DeviceCategory.EMERGENCY_FLEET,
                    "Name keyword: $keyword",
                    95,
                )
            }
        }
        val oui = if (input.randomized || !isGlobalUnicast(input.address)) {
            null
        } else {
            OUI_TABLE[ouiPrefix(input.address)]
        }
        if (oui != null && oui.second == DeviceCategory.EMERGENCY_FLEET) {
            return ClassificationResult(
                DeviceCategory.EMERGENCY_FLEET,
                "OUI: ${oui.first}",
                95,
            )
        }

        // 2. BLE service UUIDs
        val uuids = input.serviceUuids.map { it.trim().uppercase() }
        if (uuids.isNotEmpty()) {
            val trackerUuid = uuids.firstOrNull { uuid ->
                uuid.contains("FEEC") || uuid.contains("FEED") ||
                    uuid.contains("FD5A") || uuid.contains("FD44")
            }
            if (trackerUuid != null) {
                return ClassificationResult(
                    DeviceCategory.TRACKER,
                    "Service UUID: ${shortUuid(trackerUuid)}",
                    90,
                )
            }
            if (uuids.any { it.contains("7DFC9000") }) {
                return ClassificationResult(
                    DeviceCategory.TRACKER,
                    "Service UUID: 7DFC9000 (Apple Find My)",
                    90,
                )
            }
            if (uuids.any { it.contains("FE33") }) {
                return ClassificationResult(
                    DeviceCategory.TRACKER,
                    "Service UUID: FE33 (Chipolo)",
                    90,
                )
            }
            if (uuids.any { it.contains("FCE2") }) {
                return ClassificationResult(
                    DeviceCategory.TRACKER,
                    "Service UUID: FCE2 (Pebblebee)",
                    90,
                )
            }
            if (uuids.any { it.contains("FE2C") }) {
                if (name.contains("bud") || name.contains("headphone")) {
                    return ClassificationResult(
                        DeviceCategory.AUDIO,
                        "Service UUID: FE2C (Google Fast Pair, audio name)",
                        85,
                    )
                }
                return ClassificationResult(
                    DeviceCategory.ANDROID_PHONE,
                    "Service UUID: FE2C (Google Fast Pair)",
                    80,
                )
            }
            if (uuids.any { it.contains("180D") }) {
                return ClassificationResult(
                    DeviceCategory.WEARABLE,
                    "Service UUID: 180D (Heart Rate)",
                    85,
                )
            }
        }

        // 3. BLE manufacturer specific data
        val manufacturerId = input.manufacturerId
        val manufacturerData = input.manufacturerData
        if (manufacturerId != null) {
            when (manufacturerId) {
                0x004C -> {
                    val tlv = manufacturerData?.takeIf { it.isNotEmpty() }?.let { it[0].toInt() and 0xFF }
                    when (tlv) {
                        0x07 -> return ClassificationResult(
                            DeviceCategory.AUDIO,
                            "Apple Continuity: AirPods/Beats",
                            90,
                        )
                        0x12 -> return ClassificationResult(
                            DeviceCategory.TRACKER,
                            "Apple Continuity: Find My / AirTag",
                            90,
                        )
                        0x05, 0x09, 0x0C, 0x0F, 0x10 -> {
                            val byName = matchNameCategory(name)
                            if (byName != null && byName.first in setOf(
                                    DeviceCategory.WEARABLE,
                                    DeviceCategory.COMPUTER,
                                    DeviceCategory.AUDIO,
                                    DeviceCategory.TRACKER,
                                )
                            ) {
                                return ClassificationResult(
                                    byName.first,
                                    "Apple Continuity: ${byName.second}",
                                    85,
                                )
                            }
                            return ClassificationResult(
                                DeviceCategory.APPLE_DEVICE,
                                "Apple Continuity: iPhone/iPad",
                                85,
                            )
                        }
                        else -> return ClassificationResult(
                            DeviceCategory.APPLE_DEVICE,
                            "Apple BLE",
                            80,
                        )
                    }
                }
                0x0075 -> {
                    val category = when {
                        name.contains("bud") -> DeviceCategory.AUDIO
                        name.contains("watch") || name.contains("fit") -> DeviceCategory.WEARABLE
                        name.contains("tag") -> DeviceCategory.TRACKER
                        name.contains("tv") -> DeviceCategory.SMART_HOME
                        else -> DeviceCategory.ANDROID_PHONE
                    }
                    return ClassificationResult(category, "Samsung BLE", 85)
                }
                0x00E0 -> {
                    val category = when {
                        name.contains("bud") -> DeviceCategory.AUDIO
                        name.contains("watch") -> DeviceCategory.WEARABLE
                        name.contains("home") || name.contains("nest") ||
                            name.contains("cast") -> DeviceCategory.SMART_HOME
                        else -> DeviceCategory.ANDROID_PHONE
                    }
                    return ClassificationResult(category, "Google BLE", 85)
                }
                0x0087 -> {
                    val category = if (name.contains("-")) DeviceCategory.VEHICLE else DeviceCategory.WEARABLE
                    return ClassificationResult(category, "Garmin BLE", 85)
                }
                0x0157 -> return ClassificationResult(DeviceCategory.WEARABLE, "Fitbit/Anhui BLE", 85)
                0x004F, 0x009E -> return ClassificationResult(DeviceCategory.AUDIO, "Bose BLE", 85)
                0x012D -> return ClassificationResult(DeviceCategory.AUDIO, "Sony BLE", 85)
                0x0057 -> return ClassificationResult(DeviceCategory.AUDIO, "Harman/JBL BLE", 85)
                0x067C, 0x00ED -> return ClassificationResult(DeviceCategory.TRACKER, "Tile BLE", 85)
                0x022B -> return ClassificationResult(DeviceCategory.VEHICLE, "Tesla BLE", 85)
                0x0068 -> return ClassificationResult(DeviceCategory.VEHICLE, "GM BLE", 85)
                0x00A5 -> return ClassificationResult(DeviceCategory.VEHICLE, "Ford BLE", 85)
                0x0006 -> return ClassificationResult(DeviceCategory.COMPUTER, "Microsoft BLE", 85)
            }
        }

        // 4. Name / SSID keywords
        if (name.isNotEmpty()) {
            val byName = matchNameCategory(name)
            if (byName != null) {
                return ClassificationResult(byName.first, "Name keyword: ${byName.second}", 80)
            }
        }

        // 5. Bluetooth Class of Device
        if (input.bluetoothMajorClass != null || input.bluetoothDeviceClass != null) {
            val codResult = classifyByBluetoothClass(input)
            if (codResult != null) return codResult
        }

        // 6. Non-emergency OUI fallback, then Wi-Fi / unknown
        if (oui != null) {
            return ClassificationResult(oui.second, "OUI: ${oui.first}", 85)
        }
        if (input.type.equals("WIFI", ignoreCase = true)) {
            return ClassificationResult(DeviceCategory.ROUTER_HOTSPOT, "Wi-Fi Access Point", 40)
        }
        return ClassificationResult(DeviceCategory.UNKNOWN, "No matching signal", 0)
    }

    fun manufacturerLabel(id: Int): String = when (id) {
        0x004C -> "Apple"
        0x0075 -> "Samsung"
        0x00E0 -> "Google"
        0x0006 -> "Microsoft"
        0x0059 -> "Nordic Semiconductor"
        0x038F -> "Xiaomi"
        0x0087 -> "Garmin"
        0x0157 -> "Fitbit / Anhui Huami"
        0x004F, 0x009E -> "Bose"
        0x012D -> "Sony"
        0x0057 -> "Harman / JBL"
        0x067C, 0x00ED -> "Tile"
        0x022B -> "Tesla"
        0x0068 -> "General Motors"
        0x00A5 -> "Ford"
        0x00C4 -> "LG"
        0x000D -> "Texas Instruments"
        0x00D2 -> "Dialog Semiconductor"
        0x0822 -> "Vendor 0x0822"
        else -> "Unknown Vendor (0x%04X)".format(id)
    }

    fun lookupOui(address: String): Pair<String, DeviceCategory?>? {
        if (!isGlobalUnicast(address)) return null
        val entry = OUI_TABLE[ouiPrefix(address)] ?: return null
        return entry.first to entry.second
    }

    // ---- Helpers ----

    private fun ouiPrefix(address: String): String {
        val clean = address.uppercase().replace("-", ":").filter { it == ':' || it in '0'..'9' || it in 'A'..'F' }
        if (clean.length < 8) return clean
        return clean.substring(0, 8)
    }

    private fun isGlobalUnicast(address: String): Boolean {
        val clean = address.uppercase().replace("-", ":").replace(":", "")
        if (clean.length < 2) return true
        val firstByte = clean.substring(0, 2).toIntOrNull(16) ?: return true
        // Locally administered bit set means a randomized / private MAC.
        return (firstByte and 0x02) == 0
    }

    private val NON_EMERGENCY_FIRE_EXCLUSIONS = listOf(
        "fire tv", "firetv", "fire stick", "firestick", "kindle fire", "fire tablet", "firefox", "campfire", "bonfire", "spitfire", "wildfire"
    )
    private val WORD_BOUNDARY_EMERGENCY = setOf(
        "ab3", "ab4", "4re", "v300", "apx", "xts", "ems", "chp", "fire"
    )

    private fun matchEmergencyKeyword(name: String): String? {
        val isConsumerFire = NON_EMERGENCY_FIRE_EXCLUSIONS.any { name.contains(it) }
        for (kw in EMERGENCY_KEYWORDS) {
            if (kw == "fire" && isConsumerFire) continue
            val matched = if (kw in WORD_BOUNDARY_EMERGENCY) {
                Regex("(^|[^a-z0-9])" + Regex.escape(kw) + "([^a-z0-9]|$)").containsMatchIn(name)
            } else if (kw.endsWith("-")) {
                Regex("(^|[^a-z0-9])" + Regex.escape(kw)).containsMatchIn(name)
            } else {
                name.contains(kw)
            }
            if (matched) return kw
        }
        return null
    }

    private fun firstKeyword(name: String, keywords: List<String>): String? =
        keywords.firstOrNull { name.contains(it) }

    private fun shortUuid(uuid: String): String {
        val trimmed = uuid.uppercase()
        if (trimmed.length == 4 || trimmed.length == 8) return trimmed
        val base = trimmed.substringBefore('-')
        return when {
            base.startsWith("0000") && trimmed.length == 36 -> trimmed.substring(4, 8)
            base.startsWith("0000") && trimmed.length == 32 -> trimmed.substring(4, 8)
            trimmed.startsWith("7DFC9000") -> "7DFC9000"
            else -> trimmed
        }
    }

    /**
     * Matches a lowercased name against the keyword groups in priority order.
     * Returns the category and matched keyword, or null.
     */
    private fun matchNameCategory(name: String): Pair<DeviceCategory, String>? {
        if (name.isEmpty()) return null

        val vehicle = firstKeyword(name, VEHICLE_KEYWORDS)
        if (vehicle != null) return DeviceCategory.VEHICLE to vehicle

        val tracker = firstKeyword(name, TRACKER_KEYWORDS)
        if (tracker != null) return DeviceCategory.TRACKER to tracker

        val audio = firstKeyword(name, AUDIO_KEYWORDS)
        if (audio != null) return DeviceCategory.AUDIO to audio

        val wearable = firstKeyword(name, WEARABLE_KEYWORDS)
        if (wearable != null) return DeviceCategory.WEARABLE to wearable

        val apple = firstKeyword(name, APPLE_KEYWORDS)
        if (apple != null) return DeviceCategory.APPLE_DEVICE to apple

        val android = firstKeyword(name, ANDROID_KEYWORDS)
        if (android != null) return DeviceCategory.ANDROID_PHONE to android

        // Keep "hp-print" as Smart Home instead of matching the "hp-" computer keyword.
        if (!name.contains("hp-print")) {
            val computer = firstKeyword(name, COMPUTER_KEYWORDS)
            if (computer != null) return DeviceCategory.COMPUTER to computer
        }

        val smartHome = firstKeyword(name, SMART_HOME_KEYWORDS)
        if (smartHome != null) return DeviceCategory.SMART_HOME to smartHome

        val router = firstKeyword(name, ROUTER_KEYWORDS)
        if (router != null) return DeviceCategory.ROUTER_HOTSPOT to router

        return null
    }

    private fun classifyByBluetoothClass(input: ClassificationInput): ClassificationResult? {
        val full = input.bluetoothDeviceClass
        val majorRaw = input.bluetoothMajorClass
        val major = when {
            majorRaw != null -> {
                if (majorRaw > 0x1F) (majorRaw shr 8) and 0x1F else majorRaw and 0x1F
            }
            full != null -> (full shr 8) and 0x1F
            else -> return null
        }
        return when (major) {
            0x04 -> { // Audio / Video
                val isVehicleAudio = full == 0x0408 || full == 0x0420 ||
                    (full != null && (full and 0x7C) in setOf(0x08, 0x20))
                if (isVehicleAudio) {
                    ClassificationResult(DeviceCategory.VEHICLE, "Bluetooth Class: car audio / handsfree", 85)
                } else {
                    ClassificationResult(DeviceCategory.AUDIO, "Bluetooth Class: audio device", 85)
                }
            }
            0x02 -> { // Phone
                val name = input.name?.lowercase().orEmpty()
                val isApple = input.manufacturerId == 0x004C ||
                    name.contains("iphone") || name.contains("ipad") || name.contains("ios")
                if (isApple) {
                    ClassificationResult(DeviceCategory.APPLE_DEVICE, "Bluetooth Class: phone (Apple)", 85)
                } else {
                    ClassificationResult(DeviceCategory.ANDROID_PHONE, "Bluetooth Class: phone", 85)
                }
            }
            0x01 -> ClassificationResult(DeviceCategory.COMPUTER, "Bluetooth Class: computer", 85)
            0x07 -> ClassificationResult(DeviceCategory.WEARABLE, "Bluetooth Class: wearable", 85)
            else -> null
        }
    }
}

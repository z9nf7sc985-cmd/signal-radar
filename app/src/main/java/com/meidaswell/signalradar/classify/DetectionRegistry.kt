package com.meidaswell.signalradar.classify

import java.util.concurrent.ConcurrentHashMap

/**
 * v1.7.0: in-memory store of per-signal advertisement details and smoothed RSSI.
 * Advertisement bytes are not persisted; the derived fingerprint/signature is saved to the DB.
 */
object DetectionRegistry {
    class Entry {
        @Volatile var fingerprint: BleFingerprint.Fingerprint? = null
        @Volatile var signatures: List<PassiveSignatures.Hit> = emptyList()
        @Volatile var wifiFreqMhz: Int? = null
        @Volatile var companyIds: Set<Int> = emptySet()
        val rssi = RssiTracker()
    }

    private val map = ConcurrentHashMap<String, Entry>()

    fun entry(id: String): Entry = map.getOrPut(id) { Entry() }
    fun get(id: String): Entry? = map[id]

    fun recordRssi(id: String, rssi: Int, t: Long) {
        entry(id).rssi.add(rssi, t)
    }

    fun prune(liveIds: Set<String>) {
        if (map.size > 4000) map.keys.removeIf { it !in liveIds }
    }
}

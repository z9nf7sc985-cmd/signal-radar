package com.meidaswell.signalradar.classify

import com.meidaswell.signalradar.data.SignalEntity
import kotlin.math.abs

/** Tracks signals seen together with a confirmed police signal and scores co-movement. In-memory; results persisted on the child row. */
class SignalCorrelator {
    private class Pair(
        var coSeen: Int = 0,
        var rssiCloseCount: Int = 0,
        var lastCoAt: Long = 0L,
        var firstLat: Double? = null,
        var firstLon: Double? = null,
        var maxTravelM: Float = 0f,
        var distinctTimes: MutableSet<Long> = mutableSetOf()
    )

    private val pairs = HashMap<String, Pair>() // "child|parent"

    fun isEligibleCompanion(s: SignalEntity): Boolean {
        if (s.isPersonal || s.tagGroup == "PERSONAL") return false
        if (s.category == DeviceCategory.BUILDING_FACILITY.code) return false
        return true
    }

    /**
     * Record one observation. police: confirmed live police signals (id -> rssi). live: all live signals seen within 10 s (id -> rssi & lastSeen).
     * Returns updated (childId, parentId, confidence) for pairs touched.
     */
    fun observe(
        police: Map<String, Int>,
        live: Map<String, Pair2>,
        entities: Map<String, SignalEntity>,
        userLat: Double?,
        userLon: Double?,
        now: Long,
        minCoSightings: Int = 4
    ): List<Triple<String, String, Int>> {
        val out = mutableListOf<Triple<String, String, Int>>()
        for ((pid, prssi) in police) {
            val pSeen = live[pid]?.lastSeen ?: continue
            for ((cid, c) in live) {
                if (cid == pid || cid in police) continue
                if (abs(c.lastSeen - pSeen) > 10_000L) continue
                val child = entities[cid] ?: continue
                if (!isEligibleCompanion(child)) continue
                val key = "$cid|$pid"
                val p = pairs.getOrPut(key) { Pair() }
                // count at most one co-sighting per 5 s
                if (now - p.lastCoAt < 5_000L) continue
                p.lastCoAt = now
                p.coSeen++
                p.distinctTimes.add(now / 5_000L)
                // strict co-location: RSSI within ~12 dBm counts as a consistent co-sighting
                if (abs(c.rssi - prssi) > 12) continue
                p.rssiCloseCount++
                if (userLat != null && userLon != null) {
                    if (p.firstLat == null) {
                        p.firstLat = userLat; p.firstLon = userLon
                    } else {
                        val d = metersBetween(p.firstLat!!, p.firstLon!!, userLat, userLon)
                        if (d > p.maxTravelM) p.maxTravelM = d
                    }
                }
                out.add(Triple(cid, pid, score(p, minCoSightings)))
            }
        }
        if (pairs.size > 5000) pairs.clear()
        return out
    }

    private fun metersBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2)
        return (2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))).toFloat()
    }

    private fun score(p: Pair, minCoSightings: Int): Int {
        // Strict repeated co-location: fewer than the minimum consistent co-sightings can never link (>= 60).
        if (p.coSeen < minCoSightings || p.distinctTimes.size < minCoSightings) return (10 * p.coSeen).coerceAtMost(45)
        var s = 55 + 5 * (p.coSeen - minCoSightings).coerceIn(0, 5)   // 55..80
        if (p.maxTravelM >= 30f) s += 20                              // stayed together while moving
        return s.coerceIn(0, 100)
    }

    data class Pair2(val rssi: Int, val lastSeen: Long)
}

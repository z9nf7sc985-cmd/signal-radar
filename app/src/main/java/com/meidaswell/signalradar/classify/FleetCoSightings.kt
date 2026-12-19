package com.meidaswell.signalradar.classify

/**
 * v1.6.1 Cradlepoint / generic fleet corroboration precision.
 * Live proximity alone elevates a solo fleet router to Police only after at least 2 close
 * co-sightings with the same police device, spaced >= 8 s apart, each within 12 dBm.
 * Observations closer than 8 s apart count as the same moment. A pair expires after 90 s
 * without a close co-sighting, so separate coincidental pass-bys don't add up.
 * Pure Kotlin, unit-testable.
 */
class FleetCoSightings(
    private val minSpacingMs: Long = 8_000L,
    private val expireMs: Long = 90_000L,
    private val required: Int = 2,
    private val rssiWindowDb: Int = 12
) {
    private class Pair(var count: Int, var lastCountedAt: Long)

    private val pairs = HashMap<String, Pair>()

    /**
     * Record the police devices currently close to [fleetId]. Returns the police id that has
     * reached [required] spaced co-sightings with it, or null.
     */
    fun observe(fleetId: String, fleetRssi: Int, police: List<kotlin.Pair<String, Int>>, now: Long): String? {
        prune(now)
        var confirmed: String? = null
        for ((policeId, rssi) in police) {
            if (policeId == fleetId) continue
            if (kotlin.math.abs(rssi - fleetRssi) > rssiWindowDb) continue
            val key = fleetId + "|" + policeId
            val p = pairs[key]
            if (p == null) {
                pairs[key] = Pair(1, now)
            } else if (now - p.lastCountedAt >= minSpacingMs) {
                p.count++
                p.lastCountedAt = now
            }
            val c = pairs[key]!!
            if (c.count >= required && confirmed == null) confirmed = policeId
        }
        return confirmed
    }

    fun count(fleetId: String, policeId: String): Int = pairs[fleetId + "|" + policeId]?.count ?: 0

    fun clear() = pairs.clear()

    private fun prune(now: Long) {
        if (pairs.size > 2000 || pairs.isNotEmpty()) {
            pairs.entries.removeIf { now - it.value.lastCountedAt > expireMs }
        }
    }
}

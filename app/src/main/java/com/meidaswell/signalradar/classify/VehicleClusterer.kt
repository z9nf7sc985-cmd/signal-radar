package com.meidaswell.signalradar.classify

/**
 * v1.7.0: multi-radio vehicle clustering.
 *
 * Groups signals that were heard together, at the same places, across several separated
 * encounters: typically one vehicle's head unit (Bluetooth), hotspot (Wi-Fi) and dashcam
 * (Wi-Fi Direct) travelling together. A cluster must contain both BLE and Wi-Fi signals.
 */
object VehicleClusterer {
    data class Track(
        val id: String,
        val type: String,
        val obs: List<MotionClassifier.Obs>,
        val motion: String?
    )

    data class Cluster(val clusterId: String, val members: List<String>)

    private const val TIME_TOLERANCE_MS = 25_000L
    private const val DIST_TOLERANCE_M = 150.0

    /** Fraction of A's located sightings that have a B sighting close in time and place. */
    /** Returns (matched fraction, matched count, time span covered by matches in ms). */
    fun overlap(a: Track, b: Track): Triple<Double, Int, Long> {
        val la = a.obs.filter { it.lat != null && it.lon != null }
        val lb = b.obs.filter { it.lat != null && it.lon != null }
        if (la.isEmpty() || lb.isEmpty()) return Triple(0.0, 0, 0L)
        var matched = 0
        val matchedTimes = ArrayList<Long>()
        for (x in la) {
            val hit = lb.any { y ->
                kotlin.math.abs(x.t - y.t) <= TIME_TOLERANCE_MS &&
                    MotionClassifier.haversineM(x.lat!!, x.lon!!, y.lat!!, y.lon!!) <= DIST_TOLERANCE_M
            }
            if (hit) { matched++; matchedTimes += x.t }
        }
        val span = if (matchedTimes.size >= 2) matchedTimes.max() - matchedTimes.min() else 0L
        return Triple(matched.toDouble() / la.size, matched, span)
    }

    fun cluster(tracks: List<Track>): List<Cluster> {
        // Only devices that appear to be moving (or already riding along) can form a vehicle cluster;
        // stationary devices co-located at one place would otherwise group with everything nearby.
        val cands = tracks.filter { it.motion == MotionClassifier.MOVING && it.obs.count { o -> o.lat != null } >= 3 }
        if (cands.size < 2) return emptyList()
        val parent = HashMap<String, String>()
        fun find(x: String): String {
            var r = x
            while (parent[r] != null && parent[r] != r) r = parent[r]!!
            return r
        }
        for (c in cands) parent[c.id] = c.id
        for (i in cands.indices) for (j in i + 1 until cands.size) {
            val a = cands[i]; val b = cands[j]
            val (oa, ma, sa) = overlap(a, b)
            val (ob, mb, sb) = overlap(b, a)
            // Co-moving over a sustained stretch (>= 3 min, >= 4 matched sightings each way), not a single pass-by.
            if (oa >= 0.6 && ob >= 0.6 && ma >= 4 && mb >= 4 && sa >= 180_000L && sb >= 180_000L) {
                parent[find(a.id)] = find(b.id)
            }
        }
        val groups = cands.groupBy { find(it.id) }
        val out = ArrayList<Cluster>()
        var n = 1
        for ((_, members) in groups.entries.sortedBy { it.key }) {
            if (members.size < 2) continue
            val types = members.map { it.type.uppercase() }.toSet()
            if (!("BLE" in types && "WIFI" in types)) continue
            out += Cluster("VC" + n, members.map { it.id }.sorted())
            n++
        }
        return out
    }
}

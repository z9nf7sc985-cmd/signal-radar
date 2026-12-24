package com.meidaswell.signalradar.classify

import com.meidaswell.signalradar.data.Repository

/**
 * v1.7.0: periodic analysis pass (every ~30 s while scanning).
 * Computes moving/stationary class, smoothed RSSI + closing rate, and BLE+Wi-Fi vehicle clusters,
 * then stores them on the signal rows so the Signals list can badge and filter them.
 */
object DetectionAnalyzer {
    private const val LOOKBACK_MS = 6L * 60L * 60L * 1000L

    suspend fun run(repository: Repository, now: Long = System.currentTimeMillis()) {
        val dao = repository.signalDao
        val signals = dao.allSignalsOnce()
        if (signals.isEmpty()) return
        val sightings = dao.sightingsSince(now - LOOKBACK_MS).groupBy { it.signalId }

        val motionById = HashMap<String, String?>()
        val tracks = ArrayList<VehicleClusterer.Track>()
        data class Row(val id: String, val motion: String?, val spread: Double?, val smooth: Int?, val closing: Double?)
        val rows = ArrayList<Row>()
        for (s in signals) {
            val obs = sightings[s.id].orEmpty().map { MotionClassifier.Obs(it.timestamp, it.lat, it.lon, it.rssi) }
            val recent = now - s.lastSeen <= LOOKBACK_MS
            val res = if (recent && obs.isNotEmpty()) MotionClassifier.classify(obs, s.type) else null
            val motion = res?.motion ?: s.motionClass
            motionById[s.id] = motion
            val entry = DetectionRegistry.get(s.id)
            val smooth = entry?.rssi?.smoothedInt() ?: s.smoothRssi
            val closing = entry?.rssi?.closingDbPerSec() ?: if (now - s.lastSeen > 120_000L) null else s.closingDbPerSec
            rows += Row(s.id, motion, res?.spreadM ?: s.motionSpreadM, smooth, closing)
            if (recent) {
                tracks += VehicleClusterer.Track(
                    s.id, s.type, obs,
                    if (s.ridingAlong) MotionClassifier.MOVING else motion
                )
            }
        }
        val clusters = VehicleClusterer.cluster(tracks)
        val clusterOf = HashMap<String, String>()
        for (c in clusters) for (m in c.members) clusterOf[m] = c.clusterId

        Repository.withDbLock {
            val before = dao.allSignalsOnce().associateBy { it.id }
            for (r in rows) {
                val b = before[r.id] ?: continue
                val cluster = clusterOf[r.id]
                if (b.motionClass == r.motion && b.motionSpreadM == r.spread && b.clusterId == cluster &&
                    b.smoothRssi == r.smooth && b.closingDbPerSec == r.closing
                ) continue
                dao.updateDetectionAnalysis(r.id, r.motion, r.spread, cluster, r.smooth, r.closing)
            }
            // Clear clusters for signals that dropped out (e.g. pruned tracks)
            for (b in before.values) {
                if (b.clusterId != null && b.id !in clusterOf && rows.none { it.id == b.id }) {
                    dao.updateDetectionAnalysis(b.id, b.motionClass, b.motionSpreadM, null, b.smoothRssi, b.closingDbPerSec)
                }
            }
        }
        DetectionRegistry.prune(signals.filter { now - it.lastSeen < 10 * 60_000L }.map { it.id }.toSet())
    }

    /** Signals that share a linkable advertisement fingerprint with [s] but have a different MAC. */
    fun rotationLinks(s: com.meidaswell.signalradar.data.SignalEntity, all: List<com.meidaswell.signalradar.data.SignalEntity>): List<com.meidaswell.signalradar.data.SignalEntity> {
        val fp = s.advFingerprint ?: return emptyList()
        if (!s.advLinkable || s.type != "BLE") return emptyList()
        return all.filter { it.id != s.id && it.type == "BLE" && it.advLinkable && it.advFingerprint == fp }
    }
}

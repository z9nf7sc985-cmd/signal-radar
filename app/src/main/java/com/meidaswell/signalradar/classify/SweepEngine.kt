package com.meidaswell.signalradar.classify

import kotlin.math.abs

/**
 * v1.5.0 "Riding With You" sweep. Pure Kotlin, unit-testable.
 * A non-baseline signal is flagged when it stays present across >= 0.5 km of travel AND >= 2 stops or turns.
 */
class SweepEngine(
    private val minTravelM: Double = 500.0,
    private val minEvents: Int = 2,
    private val presenceGapMs: Long = 90_000L
) {
    data class Track(
        val key: String,
        var firstSeen: Long,
        var lastSeen: Long,
        var travelM: Double = 0.0,
        var turns: Int = 0,
        var stops: Int = 0,
        var lastLat: Double? = null,
        var lastLon: Double? = null,
        var lastHeading: Double? = null,
        var stopped: Boolean = false,
        var stopAnchorLat: Double? = null,
        var stopAnchorLon: Double? = null,
        var stopStart: Long = 0L,
        var countedStop: Boolean = false,
        var flagged: Boolean = false,
        val segments: Int = 1
    )

    private val baseline = HashSet<String>()
    private val tracks = LinkedHashMap<String, Track>()
    var active = false
        private set
    var startedAt = 0L
        private set

    fun setBaseline(keys: Collection<String>) { baseline.clear(); baseline.addAll(keys) }
    fun addToBaseline(keys: Collection<String>) { baseline.addAll(keys) }
    fun baselineSize(): Int = baseline.size
    fun isBaseline(key: String) = key in baseline

    fun start(now: Long) { tracks.clear(); active = true; startedAt = now }
    fun stop() { active = false }

    /**
     * Record that [key] (signal id or tracker fingerprint) was seen at time [now] at phone position lat/lon.
     * [speedMps] and [headingDeg] come from GPS. [personal] signals are never flagged.
     */
    fun observe(key: String, now: Long, lat: Double?, lon: Double?, speedMps: Float, headingDeg: Float?, personal: Boolean) {
        if (!active || personal || key in baseline) return
        val t = tracks.getOrPut(key) { Track(key, now, now) }
        if (now - t.lastSeen > presenceGapMs) {
            // Disappeared and came back: restart the continuous-presence window
            t.travelM = 0.0; t.turns = 0; t.stops = 0; t.lastHeading = null; t.firstSeen = now
        }
        t.lastSeen = now
        if (lat == null || lon == null) return
        val pLat = t.lastLat; val pLon = t.lastLon
        if (pLat != null && pLon != null) {
            val d = FollowScore.meters(pLat, pLon, lat, lon)
            if (d >= 15.0) {
                t.travelM += d
                val h = headingDeg?.toDouble() ?: FollowScore.bearing(pLat, pLon, lat, lon)
                val prev = t.lastHeading
                if (prev != null && speedMps >= 2f && FollowScore.angleDiff(prev, h) >= 60.0) t.turns++
                if (speedMps >= 2f) t.lastHeading = h
                t.lastLat = lat; t.lastLon = lon
            }
        } else {
            t.lastLat = lat; t.lastLon = lon
        }
        // Stop detection: speed < 0.7 m/s for >= 20 s
        if (speedMps < 0.7f) {
            if (!t.stopped) { t.stopped = true; t.stopStart = now; t.countedStop = false }
            if (!t.countedStop && now - t.stopStart >= 20_000L) { t.stops++; t.countedStop = true }
        } else {
            t.stopped = false
        }
        if (t.travelM >= minTravelM && t.turns + t.stops >= minEvents) t.flagged = true
    }

    fun flagged(): List<Track> = tracks.values.filter { it.flagged && it.key !in baseline }
    fun tracked(): List<Track> = tracks.values.toList()
    fun isFlagged(key: String) = tracks[key]?.flagged == true && key !in baseline
}

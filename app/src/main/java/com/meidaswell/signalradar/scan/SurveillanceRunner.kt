package com.meidaswell.signalradar.scan

import android.content.Context
import com.meidaswell.signalradar.classify.FollowPoint
import com.meidaswell.signalradar.classify.FollowScore
import com.meidaswell.signalradar.data.AppDatabase
import com.meidaswell.signalradar.data.SignalEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** v1.5.0 background logic: follow scores, baseline & sweep, tail test. */
class SurveillanceRunner(private val context: Context) {
    private val db get() = AppDatabase.getInstance(context)
    private var lastFollowAt = 0L

    // Tail test state
    private var tailKeys: Map<String, String> = emptyMap()
    private var tailLastHeading: Double? = null
    private var tailTurns = 0
    private var tailTravel = 0.0
    private var tailLastLat: Double? = null
    private var tailLastLon: Double? = null
    private var tailStartedAt = 0L
    private var tailWasActive = false

    fun start(scope: CoroutineScope): kotlinx.coroutines.Job {
        return scope.launch {
            while (isActive) {
                try { tick() } catch (e: Exception) { android.util.Log.w("Surveillance", "tick failed", e) }
                delay(5_000L)
            }
        }
    }

    private fun keyOf(s: SignalEntity): String = s.trackerFingerprint?.let { "fp:$it" } ?: s.id

    private suspend fun tick() {
        val now = System.currentTimeMillis()
        val dao = db.signalDao()
        val all = dao.allSignalsOnce()
        val live = LiveState.signals.value
        val loc = LocationTracker.location.value
        val speed = LocationTracker.speed.value
        val heading = LocationTracker.bearing.value

        // Baseline count
        val baselineIds = all.filter { it.baseline || it.isPersonal }.map { keyOf(it) }.toSet()

        // Sweep
        val engine = SurveillanceState.sweepEngine
        if (engine.active) {
            engine.setBaseline(baselineIds)
            val byKey = all.groupBy { keyOf(it) }
            for ((id, ls) in live) {
                if (now - ls.lastSeen > 15_000L) continue
                val s = all.firstOrNull { it.id == id } ?: continue
                engine.observe(keyOf(s), now, loc?.latitude, loc?.longitude, speed, heading, s.isPersonal)
            }
            val hits = engine.flagged().map { tr ->
                val members = byKey[tr.key].orEmpty()
                val rep = members.maxByOrNull { it.lastSeen }
                val tracker = members.firstOrNull { it.trackerType != null }
                val label = if (tracker?.trackerType != null) {
                    tracker.trackerType + when (tracker.trackerAway) { true -> " · Away from owner"; false -> " · Near owner"; else -> "" }
                } else "Unknown device riding along"
                SweepHit(
                    key = tr.key,
                    signalIds = members.map { it.id },
                    name = rep?.label ?: rep?.name ?: rep?.address ?: tr.key,
                    label = label,
                    travelM = tr.travelM,
                    turns = tr.turns,
                    stops = tr.stops
                )
            }
            for (h in hits) for (id in h.signalIds) {
                if (all.firstOrNull { it.id == id }?.ridingAlong != true) com.meidaswell.signalradar.data.Repository.withDbLock { dao.setRidingAlong(id, true) }
            }
            SurveillanceState.setSweep(
                SurveillanceState.sweep.value.copy(
                    active = true, startedAt = engine.startedAt, baselineCount = baselineIds.size,
                    trackedCount = engine.tracked().size, hits = hits
                )
            )
        } else if (SurveillanceState.sweep.value.active) {
            SurveillanceState.setSweep(SurveillanceState.sweep.value.copy(active = false))
        } else if (SurveillanceState.sweep.value.baselineCount != baselineIds.size) {
            SurveillanceState.setSweep(SurveillanceState.sweep.value.copy(baselineCount = baselineIds.size))
        }

        // Tail test
        runTailTest(now, all, live, loc?.latitude, loc?.longitude)

        // Follow scores every 30 s
        if (now - lastFollowAt >= 30_000L) {
            lastFollowAt = now
            updateFollowScores(all, now)
        }
    }

    private suspend fun updateFollowScores(all: List<SignalEntity>, now: Long) {
        val dao = db.signalDao()
        val recent = all.filter { now - it.lastSeen <= 7 * 24 * 60 * 60_000L }
        val fpPoints = HashMap<String, MutableList<FollowPoint>>()
        val ptsById = HashMap<String, List<FollowPoint>>()
        for (s in recent) {
            val pts = dao.sightingsForSignalOnce(s.id).filter { it.lat != null && it.lon != null }
                .map { FollowPoint(it.timestamp, it.lat!!, it.lon!!) }
            ptsById[s.id] = pts
            val fp = s.trackerFingerprint
            if (fp != null) fpPoints.getOrPut(fp) { mutableListOf() }.addAll(pts)
        }
        val fpPersonal = recent.filter { it.trackerFingerprint != null && it.isPersonal }.map { it.trackerFingerprint }.toSet()
        for (s in recent) {
            val fp = s.trackerFingerprint
            val pts = if (fp != null) fpPoints[fp].orEmpty() else ptsById[s.id].orEmpty()
            if (pts.size < 2 && s.followScore == 0) continue
            val r = FollowScore.compute(pts, s.isPersonal || (fp != null && fp in fpPersonal))
            val reasons = r.reasons.joinToString("; ")
            if (r.score != s.followScore || r.summary != s.followSummary || reasons != s.followReasons) {
                com.meidaswell.signalradar.data.Repository.withDbLock { dao.updateFollow(s.id, r.score, r.summary, reasons) }
            }
        }
    }

    private fun runTailTest(
        now: Long, all: List<SignalEntity>, live: Map<String, LiveSignal>, lat: Double?, lon: Double?
    ) {
        val st = SurveillanceState.tail.value
        if (!st.active) { tailWasActive = false; return }
        val liveKeys = live.filterValues { now - it.lastSeen <= 20_000L }.keys
            .mapNotNull { id -> all.firstOrNull { it.id == id } }
            .filter { !it.isPersonal && !it.baseline }
            .associate { keyOf(it) to (it.label ?: it.name ?: it.address) }
        if (!tailWasActive) {
            tailWasActive = true
            tailKeys = liveKeys
            tailTurns = 0; tailTravel = 0.0; tailLastHeading = null
            tailLastLat = lat; tailLastLon = lon; tailStartedAt = now
        }
        if (lat != null && lon != null && tailLastLat != null && tailLastLon != null) {
            val d = FollowScore.meters(tailLastLat!!, tailLastLon!!, lat, lon)
            if (d >= 20.0) {
                tailTravel += d
                val h = FollowScore.bearing(tailLastLat!!, tailLastLon!!, lat, lon)
                val prev = tailLastHeading
                if (prev != null && FollowScore.angleDiff(prev, h) >= 60.0) tailTurns++
                tailLastHeading = h
                tailLastLat = lat; tailLastLon = lon
            }
        } else if (lat != null) { tailLastLat = lat; tailLastLon = lon }

        val done = tailTurns >= 2 && tailTravel >= 300.0
        val instruction = when {
            done -> "Test complete. Signals still with you after $tailTurns turns:"
            tailTurns == 0 -> "Drive normally, then make a normal turn (or a loop / U-turn)."
            else -> "Good. Make one more turn or a loop, then keep driving a few blocks."
        }
        val candidates = tailKeys.map { (k, name) ->
            val still = k in liveKeys
            val s = all.firstOrNull { keyOf(it) == k }
            val detail = s?.trackerType?.let { it + if (s.trackerAway == true) " · Away from owner" else "" }
                ?: ("Follow " + (s?.followScore ?: 0))
            TailCandidate(k, name, detail, still)
        }.sortedByDescending { it.stillWithYou }
        SurveillanceState.setTail(
            st.copy(turnsDetected = tailTurns, travelM = tailTravel, instruction = instruction, finished = done, candidates = candidates)
        )
    }
}

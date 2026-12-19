package com.meidaswell.signalradar.ui

import android.app.Application
import android.location.Location
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meidaswell.signalradar.data.AppDatabase
import com.meidaswell.signalradar.data.Repository
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.export.CsvExporter
import com.meidaswell.signalradar.scan.EmergencyCluster
import com.meidaswell.signalradar.scan.LiveSignal
import com.meidaswell.signalradar.scan.LiveState
import com.meidaswell.signalradar.scan.LocationTracker
import com.meidaswell.signalradar.settings.Settings
import com.meidaswell.signalradar.util.Geo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val repository = Repository(AppDatabase.getInstance(application))
    val settings = Settings.getInstance(application)

    val allSignalsRecent: StateFlow<List<SignalEntity>> =
        repository.allSignals().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val signalsStrongest: StateFlow<List<SignalEntity>> =
        repository.signalsByRssi().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val labeledSignals: StateFlow<List<SignalEntity>> =
        repository.labeledSignals().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val emergencySignals: StateFlow<List<SignalEntity>> =
        repository.emergencySignals().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val liveSignals: StateFlow<Map<String, LiveSignal>> = LiveState.signals
    val isScanning: StateFlow<Boolean> = LiveState.isScanning
    val emergencyCluster: StateFlow<EmergencyCluster?> = LiveState.emergencyCluster
    val location = LocationTracker.location
    val speed = LocationTracker.speed
    val bearing = LocationTracker.bearing

    fun searchSignals(query: String, strongest: Boolean): Flow<List<SignalEntity>> {
        return when {
            query.isBlank() ->
                if (strongest) repository.signalsByRssi() else repository.allSignals()
            else -> repository.searchSignals(query)
        }
    }

    fun updateLabel(
        id: String,
        label: String?,
        color: Int,
        notes: String?,
        alert: Boolean,
        category: String,
        categoryReason: String?,
        manualCategory: Boolean,
        emergencySubtag: String?,
        tagGroup: String?
    ) {
        viewModelScope.launch {
            repository.updateLabel(
                id = id,
                label = label,
                color = color,
                notes = notes,
                alert = alert,
                category = category,
                categoryReason = categoryReason,
                manualCategory = manualCategory,
                emergencySubtag = emergencySubtag,
                tagGroup = tagGroup
            )
        }
    }

    fun updatePlatePhoto(id: String, plate: String?, photoPath: String?) {
        viewModelScope.launch { repository.signalDao.updatePlatePhoto(id, plate, photoPath) }
    }

    suspend fun sightingCount(id: String): Int = repository.sightingDao.countForSignal(id)

    fun clearUnlabeled() {
        viewModelScope.launch {
            repository.clearUnlabeled()
        }
    }

    fun exportCsv() {
        viewModelScope.launch {
            try {
                val uris = CsvExporter.export(getApplication(), repository)
                CsvExporter.share(getApplication(), uris)
            } catch (e: Exception) {
                Toast.makeText(getApplication(), "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---- v1.5.0 Baseline & Sweep, tail test, incident log ----
    fun saveBaseline() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val live = com.meidaswell.signalradar.scan.LiveState.signals.value
            val ids = repository.signalDao.allSignalsOnce()
                .filter { now - it.lastSeen <= 3 * 60_000L || (live[it.id]?.let { l -> now - l.lastSeen <= 3 * 60_000L } == true) }
                .map { it.id }
            repository.signalDao.clearBaseline()
            if (ids.isNotEmpty()) repository.signalDao.markBaseline(ids)
            val st = com.meidaswell.signalradar.scan.SurveillanceState
            st.setSweep(st.sweep.value.copy(baselineSavedAt = now, baselineCount = ids.size))
            Toast.makeText(getApplication(), "Baseline saved: " + ids.size + " nearby devices", Toast.LENGTH_SHORT).show()
        }
    }

    /** v1.6.1: add the devices around you now to the saved baseline without wiping it. */
    fun addToBaseline() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val live = com.meidaswell.signalradar.scan.LiveState.signals.value
            val all = repository.signalDao.allSignalsOnce()
            val ids = all
                .filter { now - it.lastSeen <= 3 * 60_000L || (live[it.id]?.let { l -> now - l.lastSeen <= 3 * 60_000L } == true) }
                .map { it.id }
            if (ids.isNotEmpty()) repository.signalDao.markBaseline(ids)
            val added = ids.count { id -> all.firstOrNull { it.id == id }?.baseline != true }
            val total = repository.signalDao.allSignalsOnce().count { it.baseline }
            val st = com.meidaswell.signalradar.scan.SurveillanceState
            st.setSweep(st.sweep.value.copy(baselineSavedAt = now, baselineCount = total))
            Toast.makeText(getApplication(), "Added " + added + " devices · baseline now " + total, Toast.LENGTH_SHORT).show()
        }
    }

    fun clearBaseline() {
        viewModelScope.launch {
            repository.signalDao.clearBaseline()
            val st = com.meidaswell.signalradar.scan.SurveillanceState
            st.setSweep(st.sweep.value.copy(baselineSavedAt = 0L, baselineCount = 0))
            Toast.makeText(getApplication(), "Baseline cleared", Toast.LENGTH_SHORT).show()
        }
    }

    fun startSweep() {
        val st = com.meidaswell.signalradar.scan.SurveillanceState
        st.sweepEngine.start(System.currentTimeMillis())
        st.setSweep(st.sweep.value.copy(active = true, startedAt = st.sweepEngine.startedAt, hits = emptyList()))
    }

    fun stopSweep() {
        val st = com.meidaswell.signalradar.scan.SurveillanceState
        st.sweepEngine.stop()
        st.setSweep(st.sweep.value.copy(active = false))
    }

    fun clearRidingAlong() {
        viewModelScope.launch {
            for (s in repository.signalDao.allSignalsOnce()) if (s.ridingAlong) repository.signalDao.setRidingAlong(s.id, false)
        }
    }

    fun startTailTest() {
        com.meidaswell.signalradar.scan.SurveillanceState.setTail(
            com.meidaswell.signalradar.scan.TailTestStatus(active = true, startedAt = System.currentTimeMillis(),
                instruction = "Drive normally, then make a normal turn (or a loop / U-turn).")
        )
    }

    fun stopTailTest() {
        com.meidaswell.signalradar.scan.SurveillanceState.setTail(com.meidaswell.signalradar.scan.TailTestStatus())
    }

    fun exportIncidentLog() {
        viewModelScope.launch {
            try {
                val uris = com.meidaswell.signalradar.export.IncidentExporter.export(getApplication(), repository)
                com.meidaswell.signalradar.export.IncidentExporter.share(getApplication(), uris)
            } catch (e: Exception) {
                Toast.makeText(getApplication(), "Incident export failed: " + e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun pruneNow() {
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val removed = repository.pruneRawSignals(settings.pruneRetentionHours.value, now)
                settings.savePruneStatus(now, removed, "manual")
                Toast.makeText(getApplication(), "Pruned " + removed + " raw signals", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(getApplication(), "Prune failed: " + e.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        /**
         * Estimated distance in meters:
         * - Live signal: path-loss distance from live RSSI
         * - Non-live with GPS fix and user GPS: true GPS distance
         * - Otherwise: last-known RSSI path-loss estimate
         */
        fun estimateDistanceM(
            signal: SignalEntity,
            live: LiveSignal?,
            userLoc: Location?
        ): Double {
            if (live != null) {
                return Geo.rssiToDistance(live.rssi, signal.type)
            }
            if (userLoc != null && signal.estLat != null && signal.estLon != null) {
                return Geo.distance(userLoc.latitude, userLoc.longitude, signal.estLat, signal.estLon).toDouble()
            }
            return Geo.rssiToDistance(signal.lastRssi, signal.type)
        }
    }
}

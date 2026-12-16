package com.meidaswell.signalradar.ui

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.meidaswell.signalradar.data.AppDatabase
import com.meidaswell.signalradar.data.Repository
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.export.CsvExporter
import com.meidaswell.signalradar.scan.LiveState
import com.meidaswell.signalradar.scan.LiveSignal
import com.meidaswell.signalradar.scan.LocationTracker
import com.meidaswell.signalradar.settings.Settings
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

    val liveSignals: StateFlow<Map<String, LiveSignal>> = LiveState.signals
    val isScanning: StateFlow<Boolean> = LiveState.isScanning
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
        alert: Boolean
    ) {
        viewModelScope.launch {
            repository.updateLabel(id, label, color, notes, alert)
        }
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
}

package com.meidaswell.signalradar.scan

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LiveSignal(
    val id: String,
    val rssi: Int,
    val lastSeen: Long
)

data class EmergencyCluster(
    val count: Int,
    val nearestDistanceM: Double?,
    val ahead: Boolean,
    val labels: List<String>,
    val centerLat: Double?,
    val centerLon: Double?,
    val signalIds: Set<String>
)

data class PoliceDetection(
    val signalId: String,
    val label: String,
    val reason: String,
    val confidence: Int,
    val distanceM: Double,
    val rssi: Int,
    /** Direction-of-travel tag: CLOSING / CROSS-STREET / PASSING, or null when filtering is inactive. */
    val motionTag: String? = null
)

object LiveState {
    private val _policeDetections = MutableStateFlow<List<PoliceDetection>>(emptyList())
    /** Confirmed live police targets, closest first. */
    val policeDetections: StateFlow<List<PoliceDetection>> = _policeDetections.asStateFlow()

    fun setPoliceDetections(list: List<PoliceDetection>) { _policeDetections.value = list }
    private const val LIVE_WINDOW_MS = 60_000L

    private val _signals = MutableStateFlow<Map<String, LiveSignal>>(emptyMap())
    val signals: StateFlow<Map<String, LiveSignal>> = _signals.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _emergencyCluster = MutableStateFlow<EmergencyCluster?>(null)
    val emergencyCluster: StateFlow<EmergencyCluster?> = _emergencyCluster.asStateFlow()

    fun setScanning(scanning: Boolean) {
        _isScanning.value = scanning
        if (!scanning) {
            _signals.value = emptyMap()
            _emergencyCluster.value = null
            _policeDetections.value = emptyList()
        }
    }

    fun markSeen(id: String, rssi: Int, now: Long = System.currentTimeMillis()) {
        val current = _signals.value.toMutableMap()
        current[id] = LiveSignal(id = id, rssi = rssi, lastSeen = now)
        _signals.value = current
    }

    fun prune(now: Long = System.currentTimeMillis()) {
        val cutoff = now - LIVE_WINDOW_MS
        val filtered = _signals.value.filterValues { it.lastSeen >= cutoff }
        if (filtered.size != _signals.value.size) {
            _signals.value = filtered
        }
    }

    fun clear() {
        _signals.value = emptyMap()
        _emergencyCluster.value = null
        _policeDetections.value = emptyList()
    }

    fun setEmergencyCluster(cluster: EmergencyCluster?) {
        _emergencyCluster.value = cluster
    }
}

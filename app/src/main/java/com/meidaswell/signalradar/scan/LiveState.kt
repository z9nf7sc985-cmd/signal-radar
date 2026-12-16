package com.meidaswell.signalradar.scan

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class LiveSignal(
    val id: String,
    val rssi: Int,
    val lastSeen: Long
)

object LiveState {
    private val _signals = MutableStateFlow<Map<String, LiveSignal>>(emptyMap())
    val signals: StateFlow<Map<String, LiveSignal>> = _signals.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    fun setScanning(scanning: Boolean) {
        _isScanning.value = scanning
    }

    fun markSeen(id: String, rssi: Int, now: Long = System.currentTimeMillis()) {
        _signals.update { map ->
            map + (id to LiveSignal(id, rssi, now))
        }
    }

    fun prune(now: Long = System.currentTimeMillis()) {
        _signals.update { map ->
            val filtered = map.filterValues { now - it.lastSeen <= 60_000L }
            if (filtered.size == map.size) map else filtered
        }
    }

    fun clear() {
        _signals.value = emptyMap()
    }
}

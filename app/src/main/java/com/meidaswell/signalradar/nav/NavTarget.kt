package com.meidaswell.signalradar.nav

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NavTarget(
    val lat: Double,
    val lon: Double,
    val label: String,
    val signalId: String? = null,
    val requestId: Long = System.currentTimeMillis()
)

/** Pending "Get Directions" request from Signals list / Radar / LabelDialog, consumed by the Map screen. */
object NavRequests {
    private val _pending = MutableStateFlow<NavTarget?>(null)
    val pending: StateFlow<NavTarget?> = _pending.asStateFlow()

    private val _openMapRequests = MutableStateFlow(0)
    val openMapRequests: StateFlow<Int> = _openMapRequests.asStateFlow()

    fun request(target: NavTarget) {
        _pending.value = target
        _openMapRequests.value = _openMapRequests.value + 1
    }

    fun consume(): NavTarget? {
        val t = _pending.value
        _pending.value = null
        return t
    }
}

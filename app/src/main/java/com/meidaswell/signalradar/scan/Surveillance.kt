package com.meidaswell.signalradar.scan

import com.meidaswell.signalradar.classify.SweepEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SweepHit(
    val key: String,
    val signalIds: List<String>,
    val name: String,
    /** "Unknown device riding along" or the verified tracker type + away status. */
    val label: String,
    val travelM: Double,
    val turns: Int,
    val stops: Int
)

data class SweepStatus(
    val active: Boolean = false,
    val startedAt: Long = 0L,
    val baselineCount: Int = 0,
    val baselineSavedAt: Long = 0L,
    val trackedCount: Int = 0,
    val hits: List<SweepHit> = emptyList()
)

data class TailCandidate(val key: String, val name: String, val detail: String, val stillWithYou: Boolean)

data class TailTestStatus(
    val active: Boolean = false,
    val startedAt: Long = 0L,
    val turnsDetected: Int = 0,
    val travelM: Double = 0.0,
    val instruction: String = "",
    val finished: Boolean = false,
    val candidates: List<TailCandidate> = emptyList()
)

/** v1.5.0 shared state for Baseline & Sweep and the "Check for a tail" test. */
object SurveillanceState {
    val sweepEngine = SweepEngine()

    private val _sweep = MutableStateFlow(SweepStatus())
    val sweep: StateFlow<SweepStatus> = _sweep.asStateFlow()
    fun setSweep(s: SweepStatus) { _sweep.value = s }

    private val _tail = MutableStateFlow(TailTestStatus())
    val tail: StateFlow<TailTestStatus> = _tail.asStateFlow()
    fun setTail(s: TailTestStatus) { _tail.value = s }

    private val _openPanel = MutableStateFlow(false)
    val openPanel: StateFlow<Boolean> = _openPanel.asStateFlow()
    fun requestPanel() { _openPanel.value = true }
    fun panelShown() { _openPanel.value = false }
}

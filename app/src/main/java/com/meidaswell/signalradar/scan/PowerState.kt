package com.meidaswell.signalradar.scan

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** v1.6.0 combined scan-power decision: duty cycle + car power + thermal guard. Pure Kotlin. */
class PowerState {
    enum class Mode(val label: String, val pulse: Boolean) {
        DRIVING_FULL("Driving · Full", false),
        CHARGING_FULL("Charging · Full", false),
        PARKED_PULSE("Parked · Pulse", true),
        THERMAL("Thermal Throttle", true)
    }

    private val duty = DutyCycle()
    private var thermal = false

    fun thermalActive(): Boolean = thermal

    fun update(
        now: Long,
        speedMps: Float,
        movedM: Float,
        dutyEnabled: Boolean,
        charging: Boolean,
        boostWhenPlugged: Boolean,
        tempC: Float?,
        thermalGuardEnabled: Boolean
    ): Mode {
        val dutyState = duty.update(now, speedMps, movedM, dutyEnabled)
        if (thermalGuardEnabled && tempC != null) {
            if (!thermal && tempC >= 42f) thermal = true
            else if (thermal && tempC < 39f) thermal = false
        } else {
            thermal = false
        }
        if (thermal) return Mode.THERMAL
        if (charging && boostWhenPlugged) return Mode.CHARGING_FULL
        return if (dutyState == DutyCycle.State.PULSE) Mode.PARKED_PULSE else Mode.DRIVING_FULL
    }
}

/** Current scan power mode and temperature, shared with the UI. */
object PowerStatus {
    private val _mode = MutableStateFlow(PowerState.Mode.DRIVING_FULL)
    val mode: StateFlow<PowerState.Mode> = _mode.asStateFlow()
    private val _tempC = MutableStateFlow<Float?>(null)
    val tempC: StateFlow<Float?> = _tempC.asStateFlow()
    private val _charging = MutableStateFlow(false)
    val charging: StateFlow<Boolean> = _charging.asStateFlow()
    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    fun set(mode: PowerState.Mode, tempC: Float?, charging: Boolean) {
        _mode.value = mode; _tempC.value = tempC; _charging.value = charging
    }
    fun setPaused(p: Boolean) { _paused.value = p }
    private val _trackerCount = MutableStateFlow(0)
    val trackerCount: StateFlow<Int> = _trackerCount.asStateFlow()
    fun setTrackerCount(n: Int) { _trackerCount.value = n }
}

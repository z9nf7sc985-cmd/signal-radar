package com.meidaswell.signalradar.scan

/**
 * v1.6.0 duty-cycle state machine. Pure Kotlin, unit-testable.
 * Driving/Full while moving (>= 1.3 m/s) or moved within the last 2 minutes;
 * Parked/Pulse after 2 minutes without movement; wakes to Full immediately on movement.
 */
class DutyCycle(
    private val moveSpeedMps: Float = 1.3f,
    private val parkedAfterMs: Long = 120_000L
) {
    enum class State(val label: String) { FULL("Driving · Full"), PULSE("Parked · Pulse") }

    var state: State = State.FULL
        private set
    private var lastMovedAt: Long = -1L

    /** Feed GPS speed (m/s) and optionally distance moved since the previous fix. Returns the state after the update. */
    fun update(now: Long, speedMps: Float, movedM: Float = 0f, enabled: Boolean = true): State {
        if (lastMovedAt < 0L) lastMovedAt = now
        // GPS jitter while parked is usually well under 25 m between fixes
        if (speedMps >= moveSpeedMps || movedM >= 25f) lastMovedAt = now
        if (!enabled) {
            state = State.FULL
            return state
        }
        state = if (now - lastMovedAt >= parkedAfterMs) State.PULSE else State.FULL
        return state
    }

    val isPulse: Boolean get() = state == State.PULSE
}

package com.meidaswell.signalradar.scan

import android.location.Location
import com.meidaswell.signalradar.util.Geo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object LocationTracker {
    private val _location = MutableStateFlow<Location?>(null)
    val location: StateFlow<Location?> = _location.asStateFlow()

    /** Speed in meters per second. */
    private val _speed = MutableStateFlow(0f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    /** Heading in degrees, 0 = north, clockwise. */
    private val _bearing = MutableStateFlow(0f)
    val bearing: StateFlow<Float> = _bearing.asStateFlow()

    /** v1.6.1: true once a heading came from GPS or from movement between fixes (not the 0 = unknown default). */
    @Volatile
    var bearingKnown: Boolean = false
        private set

    private var previousFix: Location? = null
    private var bearingAnchor: Location? = null

    fun onLocation(loc: Location) {
        val prev = previousFix
        var speed = if (loc.hasSpeed()) loc.speed else 0f
        if (!loc.hasSpeed() && prev != null) {
            val dt = (loc.time - prev.time) / 1000.0
            if (dt > 0.5) {
                speed = (prev.distanceTo(loc) / dt).toFloat()
            }
        }
        if (speed < 0f) speed = 0f
        _speed.value = speed

        val anchor = bearingAnchor
        if (loc.hasBearing() && speed > 2f) {
            _bearing.value = Geo.normalizeAngle(loc.bearing)
            bearingKnown = true
            bearingAnchor = loc
        } else if (anchor == null) {
            bearingAnchor = loc
        } else {
            val moved = anchor.distanceTo(loc)
            if (moved >= 15f) {
                _bearing.value = Geo.bearing(anchor.latitude, anchor.longitude, loc.latitude, loc.longitude)
                bearingKnown = true
                bearingAnchor = loc
            }
        }

        _location.value = loc
        previousFix = loc
    }

    fun reset() {
        _location.value = null
        _speed.value = 0f
        _bearing.value = 0f
        previousFix = null
        bearingAnchor = null
        bearingKnown = false
    }
}

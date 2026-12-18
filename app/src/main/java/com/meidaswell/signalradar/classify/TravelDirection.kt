package com.meidaswell.signalradar.classify

import kotlin.math.abs

enum class TravelRelation(val tag: String?) {
    /** Ahead on path or RSSI rising: full confidence (+5% approach boost). */
    CLOSING("CLOSING"),
    /** Roughly beside / cross-street with flat or falling RSSI: -12%, beeps suppressed. */
    CROSS_STREET("CROSS-STREET"),
    /** Behind and not getting stronger: -18%, beeps suppressed. */
    PASSING("PASSING"),
    /** Filtering off, stationary, or no usable bearing: no change. */
    NONE(null)
}

data class TravelAdjustment(
    val relation: TravelRelation,
    val confidence: Int,
    val suppressBeep: Boolean
)

/**
 * Direction-of-Travel Filtering for Police Detection Mode.
 * relativeBearingDeg: angle between the user's driving heading and the bearing to the signal,
 * 0 = straight ahead, 180 = directly behind (absolute value is used).
 * rssiTrendDb: smoothed RSSI change over ~15 s; positive = getting stronger.
 */
object TravelDirection {
    const val MIN_SPEED_MPS = 1.3f // ~3 mph
    const val RISING_DB = 4f

    fun classify(enabled: Boolean, speedMps: Float, relativeBearingDeg: Float?, rssiTrendDb: Float): TravelRelation {
        if (!enabled || speedMps < MIN_SPEED_MPS) return TravelRelation.NONE
        if (rssiTrendDb >= RISING_DB) return TravelRelation.CLOSING
        val rel = relativeBearingDeg ?: return TravelRelation.NONE
        val a = abs(rel).let { if (it > 180f) 360f - it else it }
        return when {
            a <= 45f -> TravelRelation.CLOSING
            a in 55f..125f -> TravelRelation.CROSS_STREET
            a > 125f -> TravelRelation.PASSING
            else -> TravelRelation.NONE // 45–55° transition band
        }
    }

    fun adjust(baseConfidence: Int, relation: TravelRelation): TravelAdjustment = when (relation) {
        TravelRelation.CLOSING -> TravelAdjustment(relation, (baseConfidence + 5).coerceAtMost(100), false)
        TravelRelation.CROSS_STREET -> TravelAdjustment(relation, (baseConfidence - 12).coerceAtLeast(0), true)
        TravelRelation.PASSING -> TravelAdjustment(relation, (baseConfidence - 18).coerceAtLeast(0), true)
        TravelRelation.NONE -> TravelAdjustment(relation, baseConfidence, false)
    }
}

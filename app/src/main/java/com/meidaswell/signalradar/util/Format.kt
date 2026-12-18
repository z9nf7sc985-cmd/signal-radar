package com.meidaswell.signalradar.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

fun formatTimeAgo(timestamp: Long, now: Long = System.currentTimeMillis()): String {
    val seconds = ((now - timestamp) / 1000L).coerceAtLeast(0L)
    return when {
        seconds < 60 -> "${seconds}s ago"
        seconds < 3600 -> "${seconds / 60}m ago"
        seconds < 86400 -> "${seconds / 3600}h ago"
        else -> "${seconds / 86400}d ago"
    }
}

fun formatDateTime(timestamp: Long): String {
    return SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestamp))
}

fun formatDistance(meters: Double): String {
    val feet = meters * 3.28084
    return when {
        meters < 100.0 -> "~${feet.roundToInt()} ft (${meters.roundToInt()} m)"
        meters < 400.0 -> "~${(feet / 10.0).roundToInt() * 10} ft (${meters.roundToInt()} m)"
        else -> String.format(Locale.US, "~%.2f mi (%d m)", meters / 1609.344, meters.roundToInt())
    }
}

fun formatDistanceShort(meters: Double): String {
    val feet = meters * 3.28084
    return when {
        meters < 100.0 -> "~${feet.roundToInt()} ft"
        meters < 400.0 -> "~${meters.roundToInt()} m"
        else -> String.format(Locale.US, "%.1f mi", meters / 1609.344)
    }
}

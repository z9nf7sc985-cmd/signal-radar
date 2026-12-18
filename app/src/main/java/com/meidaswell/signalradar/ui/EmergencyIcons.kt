package com.meidaswell.signalradar.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DevicesOther
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneIphone
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.TrackChanges
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Watch
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import com.meidaswell.signalradar.classify.DeviceCategory
import com.meidaswell.signalradar.data.SignalEntity

enum class EmergencySubtype(val label: String, val colorArgb: Int) {
    POLICE("Police", 0xFF2979FF.toInt()),
    FIRE("Fire", 0xFFFF5722.toInt()),
    EMS("EMS", 0xFFFF1744.toInt()),
    SCANNER_RADIO("Scanner / Radio", 0xFFD500F9.toInt()),
    GENERAL("Emergency", 0xFFFFAB00.toInt())
}

fun resolveEmergencySubtype(signal: SignalEntity): EmergencySubtype {
    val combined = listOfNotNull(
        signal.emergencySubtag,
        signal.label,
        signal.name,
        signal.categoryReason
    ).joinToString(" ").lowercase()

    return when {
        combined.contains("scanner/radio") || combined.contains("scanner / radio") ||
            listOf(
                "scanner", "uniden", "whistler", "bcd536", "bcd436", "sds100", "sds200", "homepatrol",
                "broadcastify", "kenwood", "icom", "yaesu", "harris", "btech", "anytone", "talkpod",
                "valentine", "v1connection", "radenso", "escort", "maxcam", "mototrbo",
            ).any { combined.contains(it) } -> EmergencySubtype.SCANNER_RADIO

        combined.contains("police") || combined.contains("sheriff") ||
            combined.contains("chp") || combined.contains("trooper") ||
            combined.contains("patrol") || combined.contains("squad") ||
            combined.contains("redding pd") || combined.contains("axon") ||
            combined.contains("taser") || combined.contains("watchguard") -> EmergencySubtype.POLICE

        combined.contains("fire") || combined.contains("calfire") ||
            combined.contains("engine") || combined.contains("ladder") -> EmergencySubtype.FIRE

        combined.contains("ems") || combined.contains("ambulance") ||
            combined.contains("medic") || combined.contains("rescue") ||
            combined.contains("paramedic") -> EmergencySubtype.EMS

        else -> EmergencySubtype.GENERAL
    }
}

fun categoryIcon(category: DeviceCategory, signal: SignalEntity? = null): ImageVector {
    if (category == DeviceCategory.EMERGENCY_FLEET && signal != null) {
        return when (resolveEmergencySubtype(signal)) {
            EmergencySubtype.POLICE -> Icons.Default.LocalPolice
            EmergencySubtype.FIRE -> Icons.Default.LocalFireDepartment
            EmergencySubtype.EMS -> Icons.Default.LocalHospital
            EmergencySubtype.SCANNER_RADIO -> Icons.Default.SettingsInputAntenna
            EmergencySubtype.GENERAL -> Icons.Default.Warning
        }
    }
    return when (category) {
        DeviceCategory.EMERGENCY_FLEET -> Icons.Default.Warning
        DeviceCategory.APPLE_DEVICE -> Icons.Default.PhoneIphone
        DeviceCategory.ANDROID_PHONE -> Icons.Default.PhoneAndroid
        DeviceCategory.VEHICLE -> Icons.Default.DirectionsCar
        DeviceCategory.AUDIO -> Icons.Default.Headphones
        DeviceCategory.WEARABLE -> Icons.Default.Watch
        DeviceCategory.TRACKER -> Icons.Default.TrackChanges
        DeviceCategory.ROUTER_HOTSPOT -> Icons.Default.Router
        DeviceCategory.COMPUTER -> Icons.Default.Computer
        DeviceCategory.SMART_HOME -> Icons.Default.Home
        DeviceCategory.BUILDING_FACILITY -> Icons.Default.Apartment
        DeviceCategory.UNKNOWN -> Icons.Default.DevicesOther
    }
}

/**
 * Draws one of the 4 distinct emergency icons directly on the Compose Radar Canvas.
 */
fun DrawScope.drawEmergencyRadarIcon(
    center: Offset,
    radius: Float,
    subtype: EmergencySubtype
) {
    val cx = center.x
    val cy = center.y
    when (subtype) {
        EmergencySubtype.POLICE -> {
            // Blue/Red Shield Badge
            val shield = Path().apply {
                moveTo(cx, cy - radius * 1.15f)
                lineTo(cx + radius * 0.95f, cy - radius * 0.65f)
                lineTo(cx + radius * 0.85f, cy + radius * 0.25f)
                lineTo(cx, cy + radius * 1.15f)
                lineTo(cx - radius * 0.85f, cy + radius * 0.25f)
                lineTo(cx - radius * 0.95f, cy - radius * 0.65f)
                close()
            }
            drawPath(shield, color = Color(0xFF1E88E5))
            // Red right-half accent strip
            val rightHalf = Path().apply {
                moveTo(cx, cy - radius * 1.15f)
                lineTo(cx + radius * 0.95f, cy - radius * 0.65f)
                lineTo(cx + radius * 0.85f, cy + radius * 0.25f)
                lineTo(cx, cy + radius * 1.15f)
                close()
            }
            drawPath(rightHalf, color = Color(0xFFFF1744))
            drawPath(shield, color = Color.White, style = Stroke(width = radius * 0.22f))
            // Inner star/dot
            drawCircle(color = Color.White, radius = radius * 0.26f, center = Offset(cx, cy - radius * 0.05f))
        }

        EmergencySubtype.FIRE -> {
            // Red/Orange Flame
            val outer = Path().apply {
                moveTo(cx, cy - radius * 1.25f)
                cubicTo(
                    cx + radius * 0.85f, cy - radius * 0.4f,
                    cx + radius * 1.1f, cy + radius * 0.65f,
                    cx, cy + radius * 1.1f
                )
                cubicTo(
                    cx - radius * 1.1f, cy + radius * 0.65f,
                    cx - radius * 0.85f, cy - radius * 0.4f,
                    cx, cy - radius * 1.25f
                )
                close()
            }
            drawPath(outer, color = Color(0xFFFF3D00))
            drawPath(outer, color = Color.White, style = Stroke(width = radius * 0.18f))
            val inner = Path().apply {
                moveTo(cx, cy - radius * 0.45f)
                cubicTo(
                    cx + radius * 0.45f, cy + radius * 0.05f,
                    cx + radius * 0.5f, cy + radius * 0.65f,
                    cx, cy + radius * 0.85f
                )
                cubicTo(
                    cx - radius * 0.5f, cy + radius * 0.65f,
                    cx - radius * 0.45f, cy + radius * 0.05f,
                    cx, cy - radius * 0.45f
                )
                close()
            }
            drawPath(inner, color = Color(0xFFFFD600))
        }

        EmergencySubtype.EMS -> {
            // Red Circle with crisp White Medical Cross
            drawCircle(color = Color(0xFFD50000), radius = radius * 1.05f, center = center)
            drawCircle(color = Color.White, radius = radius * 1.05f, center = center, style = Stroke(width = radius * 0.2f))
            val barLong = radius * 1.25f
            val barThick = radius * 0.42f
            drawRect(
                color = Color.White,
                topLeft = Offset(cx - barThick / 2f, cy - barLong / 2f),
                size = Size(barThick, barLong)
            )
            drawRect(
                color = Color.White,
                topLeft = Offset(cx - barLong / 2f, cy - barThick / 2f),
                size = Size(barLong, barThick)
            )
        }

        EmergencySubtype.SCANNER_RADIO -> {
            // Purple handheld radio with antenna + radio waves
            val bodyW = radius * 1.1f
            val bodyH = radius * 1.5f
            drawRoundRect(
                color = Color(0xFFD500F9),
                topLeft = Offset(cx - bodyW / 2f, cy - bodyH * 0.25f),
                size = Size(bodyW, bodyH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius * 0.2f)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(cx - bodyW / 2f, cy - bodyH * 0.25f),
                size = Size(bodyW, bodyH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius * 0.2f),
                style = Stroke(width = radius * 0.16f)
            )
            // antenna
            drawLine(Color.White, Offset(cx + bodyW * 0.25f, cy - bodyH * 0.25f), Offset(cx + bodyW * 0.35f, cy - radius * 1.25f), radius * 0.18f)
            // screen
            drawRect(Color(0xFF00E5FF), Offset(cx - bodyW * 0.3f, cy - bodyH * 0.08f), Size(bodyW * 0.6f, bodyH * 0.28f))
            // speaker grille
            drawLine(Color.White, Offset(cx - bodyW * 0.28f, cy + bodyH * 0.42f), Offset(cx + bodyW * 0.28f, cy + bodyH * 0.42f), radius * 0.12f)
            drawLine(Color.White, Offset(cx - bodyW * 0.28f, cy + bodyH * 0.6f), Offset(cx + bodyW * 0.28f, cy + bodyH * 0.6f), radius * 0.12f)
            // radio waves
            drawArc(
                color = Color(0xFFFF1744),
                startAngle = -60f, sweepAngle = 120f, useCenter = false,
                topLeft = Offset(cx + bodyW * 0.1f, cy - radius * 1.45f),
                size = Size(radius * 0.9f, radius * 0.9f),
                style = Stroke(width = radius * 0.16f)
            )
        }

        EmergencySubtype.GENERAL -> {
            // Amber/Red Warning Beacon Triangle
            val tri = Path().apply {
                moveTo(cx, cy - radius * 1.15f)
                lineTo(cx + radius * 1.1f, cy + radius * 0.9f)
                lineTo(cx - radius * 1.1f, cy + radius * 0.9f)
                close()
            }
            drawPath(tri, color = Color(0xFFFFAB00))
            drawPath(tri, color = Color(0xFFFF1744), style = Stroke(width = radius * 0.24f))
            // Exclamation mark
            drawLine(
                color = Color.Black,
                start = Offset(cx, cy - radius * 0.45f),
                end = Offset(cx, cy + radius * 0.22f),
                strokeWidth = radius * 0.28f
            )
            drawCircle(color = Color.Black, radius = radius * 0.16f, center = Offset(cx, cy + radius * 0.56f))
        }
    }
}

/**
 * Generates a high-visibility custom BitmapDrawable marker for osmdroid MapView.
 */
fun createEmergencyMapMarker(context: Context, subtype: EmergencySubtype): Drawable {
    val size = 64
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = size / 2f
    val cy = size / 2f
    val r = size * 0.38f

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        color = android.graphics.Color.WHITE
    }

    when (subtype) {
        EmergencySubtype.POLICE -> {
            val shield = AndroidPath().apply {
                moveTo(cx, cy - r * 1.1f)
                lineTo(cx + r * 0.95f, cy - r * 0.6f)
                lineTo(cx + r * 0.85f, cy + r * 0.25f)
                lineTo(cx, cy + r * 1.1f)
                lineTo(cx - r * 0.85f, cy + r * 0.25f)
                lineTo(cx - r * 0.95f, cy - r * 0.6f)
                close()
            }
            fillPaint.color = 0xFF1E88E5.toInt()
            canvas.drawPath(shield, fillPaint)
            val right = AndroidPath().apply {
                moveTo(cx, cy - r * 1.1f)
                lineTo(cx + r * 0.95f, cy - r * 0.6f)
                lineTo(cx + r * 0.85f, cy + r * 0.25f)
                lineTo(cx, cy + r * 1.1f)
                close()
            }
            fillPaint.color = 0xFFFF1744.toInt()
            canvas.drawPath(right, fillPaint)
            canvas.drawPath(shield, strokePaint)
            fillPaint.color = android.graphics.Color.WHITE
            canvas.drawCircle(cx, cy - 2f, r * 0.24f, fillPaint)
        }

        EmergencySubtype.FIRE -> {
            val outer = AndroidPath().apply {
                moveTo(cx, cy - r * 1.15f)
                cubicTo(cx + r * 0.85f, cy - r * 0.35f, cx + r * 1.05f, cy + r * 0.65f, cx, cy + r * 1.05f)
                cubicTo(cx - r * 1.05f, cy + r * 0.65f, cx - r * 0.85f, cy - r * 0.35f, cx, cy - r * 1.15f)
                close()
            }
            fillPaint.color = 0xFFFF3D00.toInt()
            canvas.drawPath(outer, fillPaint)
            canvas.drawPath(outer, strokePaint)
            val inner = AndroidPath().apply {
                moveTo(cx, cy - r * 0.4f)
                cubicTo(cx + r * 0.45f, cy + r * 0.05f, cx + r * 0.45f, cy + r * 0.6f, cx, cy + r * 0.8f)
                cubicTo(cx - r * 0.45f, cy + r * 0.6f, cx - r * 0.45f, cy + r * 0.05f, cx, cy - r * 0.4f)
                close()
            }
            fillPaint.color = 0xFFFFD600.toInt()
            canvas.drawPath(inner, fillPaint)
        }

        EmergencySubtype.EMS -> {
            fillPaint.color = 0xFFD50000.toInt()
            canvas.drawCircle(cx, cy, r, fillPaint)
            canvas.drawCircle(cx, cy, r, strokePaint)
            fillPaint.color = android.graphics.Color.WHITE
            val barL = r * 1.2f
            val barT = r * 0.4f
            canvas.drawRect(cx - barT / 2f, cy - barL / 2f, cx + barT / 2f, cy + barL / 2f, fillPaint)
            canvas.drawRect(cx - barL / 2f, cy - barT / 2f, cx + barL / 2f, cy + barT / 2f, fillPaint)
        }

        EmergencySubtype.SCANNER_RADIO -> {
            fillPaint.color = 0xFFD500F9.toInt()
            canvas.drawRoundRect(cx - r * 0.55f, cy - r * 0.35f, cx + r * 0.55f, cy + r * 1.1f, 6f, 6f, fillPaint)
            strokePaint.color = android.graphics.Color.WHITE
            strokePaint.strokeWidth = 3.5f
            canvas.drawRoundRect(cx - r * 0.55f, cy - r * 0.35f, cx + r * 0.55f, cy + r * 1.1f, 6f, 6f, strokePaint)
            strokePaint.strokeWidth = 4f
            canvas.drawLine(cx + r * 0.25f, cy - r * 0.35f, cx + r * 0.4f, cy - r * 1.15f, strokePaint)
            fillPaint.color = 0xFF00E5FF.toInt()
            canvas.drawRect(cx - r * 0.35f, cy - r * 0.15f, cx + r * 0.35f, cy + r * 0.2f, fillPaint)
            fillPaint.color = android.graphics.Color.WHITE
            canvas.drawRect(cx - r * 0.32f, cy + r * 0.45f, cx + r * 0.32f, cy + r * 0.52f, fillPaint)
            canvas.drawRect(cx - r * 0.32f, cy + r * 0.68f, cx + r * 0.32f, cy + r * 0.75f, fillPaint)
            strokePaint.color = 0xFFFF1744.toInt()
            canvas.drawArc(cx + r * 0.05f, cy - r * 1.3f, cx + r * 1.05f, cy - r * 0.3f, -60f, 120f, false, strokePaint)
        }

        EmergencySubtype.GENERAL -> {
            val tri = AndroidPath().apply {
                moveTo(cx, cy - r * 1.1f)
                lineTo(cx + r * 1.05f, cy + r * 0.85f)
                lineTo(cx - r * 1.05f, cy + r * 0.85f)
                close()
            }
            fillPaint.color = 0xFFFFAB00.toInt()
            canvas.drawPath(tri, fillPaint)
            strokePaint.color = 0xFFFF1744.toInt()
            strokePaint.strokeWidth = 5f
            canvas.drawPath(tri, strokePaint)
            fillPaint.color = android.graphics.Color.BLACK
            canvas.drawRect(cx - 3f, cy - r * 0.45f, cx + 3f, cy + r * 0.25f, fillPaint)
            canvas.drawCircle(cx, cy + r * 0.55f, 3.5f, fillPaint)
        }
    }

    return BitmapDrawable(context.resources, bitmap)
}

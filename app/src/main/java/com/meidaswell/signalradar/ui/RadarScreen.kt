package com.meidaswell.signalradar.ui

import android.graphics.Paint
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.scan.LiveSignal
import com.meidaswell.signalradar.util.Geo
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun RadarScreen(viewModel: MainViewModel) {
    val labeled by viewModel.labeledSignals.collectAsStateWithLifecycle()
    val allSignals by viewModel.allSignalsRecent.collectAsStateWithLifecycle()
    val live by viewModel.liveSignals.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val speed by viewModel.speed.collectAsStateWithLifecycle()
    val heading by viewModel.bearing.collectAsStateWithLifecycle()

    var rangeM by remember { mutableStateOf(500f) }

    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val transition = rememberInfiniteTransition(label = "radar")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep"
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val signalMap = remember(allSignals) { allSignals.associateBy { it.id } }
    val liveWithoutLocation = remember(live, signalMap) {
        live.values.filter { entry ->
            val signal = signalMap[entry.id]
            signal == null || signal.estLat == null || signal.estLon == null
        }.sortedByDescending { it.rssi }
    }

    val moving = speed > 2f
    val headingDeg = if (moving) heading else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(100f to "100 m", 500f to "500 m", 2000f to "2 km").forEach { (range, label) ->
                FilterChip(
                    selected = rangeM == range,
                    onClick = { rangeM = range },
                    label = { Text(label) }
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radiusPx = (min(size.width, size.height) / 2f - 32.dp.toPx()).coerceAtLeast(20f)

                val ringFractions = listOf(0.25f, 0.5f, 1f)
                val ringPaint = Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.argb(150, 220, 235, 245)
                    textSize = 11.sp.toPx()
                }

                for (fraction in ringFractions) {
                    val r = radiusPx * fraction
                    drawCircle(
                        color = Color(0xFF1A2A33),
                        radius = r,
                        center = center,
                        style = Stroke(width = 2f)
                    )
                    val label = "${(rangeM * fraction).roundToInt()} m"
                    drawContext.canvas.nativeCanvas.drawText(
                        label,
                        center.x + 6.dp.toPx(),
                        center.y - r - 4.dp.toPx(),
                        ringPaint
                    )
                }

                // Sweep line with fading trail
                for (i in 0..24) {
                    val a = sweepAngle - i * 2.5f
                    val rad = Math.toRadians((a - 90f).toDouble())
                    val end = Offset(
                        center.x + cos(rad).toFloat() * radiusPx,
                        center.y + sin(rad).toFloat() * radiusPx
                    )
                    val alpha = (1f - i / 25f) * 0.5f
                    drawLine(
                        color = Color(0xFF00E5FF).copy(alpha = alpha),
                        start = center,
                        end = end,
                        strokeWidth = if (i == 0) 3.dp.toPx() else 2.dp.toPx()
                    )
                }

                // North marker (rotates with heading when heading-up)
                val northRel = if (moving) -heading else 0f
                val northRad = Math.toRadians((northRel - 90f).toDouble())
                val northPos = Offset(
                    center.x + cos(northRad).toFloat() * (radiusPx + 16.dp.toPx()),
                    center.y + sin(northRad).toFloat() * (radiusPx + 16.dp.toPx())
                )
                val northPaint = Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.WHITE
                    textSize = 14.sp.toPx()
                    textAlign = Paint.Align.CENTER
                    isFakeBoldText = true
                }
                drawContext.canvas.nativeCanvas.drawText(
                    "N",
                    northPos.x,
                    northPos.y + 5.dp.toPx(),
                    northPaint
                )

                // User triangle at center pointing up
                val userPath = Path().apply {
                    moveTo(center.x, center.y - 14.dp.toPx())
                    lineTo(center.x - 9.dp.toPx(), center.y + 10.dp.toPx())
                    lineTo(center.x + 9.dp.toPx(), center.y + 10.dp.toPx())
                    close()
                }
                drawPath(userPath, Color(0xFF00E5FF))

                if (location == null) {
                    val waitPaint = Paint().apply {
                        isAntiAlias = true
                        color = android.graphics.Color.argb(200, 230, 241, 245)
                        textSize = 14.sp.toPx()
                        textAlign = Paint.Align.CENTER
                    }
                    drawContext.canvas.nativeCanvas.drawText(
                        "Waiting for GPS location…",
                        center.x,
                        center.y + 48.dp.toPx(),
                        waitPaint
                    )
                } else {
                    val userLat = location!!.latitude
                    val userLon = location!!.longitude
                    val labelPaint = Paint().apply {
                        isAntiAlias = true
                        textSize = 12.sp.toPx()
                    }

                    for (signal in labeled) {
                        val lat = signal.estLat ?: continue
                        val lon = signal.estLon ?: continue
                        val distance = Geo.distance(userLat, userLon, lat, lon)
                        val bearingTo = Geo.bearing(userLat, userLon, lat, lon)
                        val rel = if (moving) Geo.normalizeAngle(bearingTo - heading) else bearingTo
                        val fraction = (distance / rangeM).coerceAtMost(1f)
                        val rad = Math.toRadians((rel - 90f).toDouble())
                        val dx = cos(rad).toFloat()
                        val dy = sin(rad).toFloat()
                        val pos = Offset(
                            center.x + dx * radiusPx * fraction,
                            center.y + dy * radiusPx * fraction
                        )
                        val color = Color(signal.color)
                        val isLive = live.containsKey(signal.id)

                        if (isLive) {
                            val core = 7.dp.toPx() + pulse * 4.dp.toPx()
                            drawCircle(
                                color = color.copy(alpha = 0.25f),
                                radius = core + 10.dp.toPx(),
                                center = pos
                            )
                            drawCircle(color = color, radius = core, center = pos)
                        } else {
                            drawCircle(
                                color = color.copy(alpha = 0.25f),
                                radius = 13.dp.toPx(),
                                center = pos
                            )
                            drawCircle(color = color, radius = 6.dp.toPx(), center = pos)
                        }

                        if (distance > rangeM) {
                            val arrow = Path().apply {
                                val tipX = pos.x + dx * 12.dp.toPx()
                                val tipY = pos.y + dy * 12.dp.toPx()
                                val baseX = pos.x - dx * 3.dp.toPx()
                                val baseY = pos.y - dy * 3.dp.toPx()
                                val perpX = -dy * 6.dp.toPx()
                                val perpY = dx * 6.dp.toPx()
                                moveTo(tipX, tipY)
                                lineTo(baseX + perpX, baseY + perpY)
                                lineTo(baseX - perpX, baseY - perpY)
                                close()
                            }
                            drawPath(arrow, color)
                        }

                        labelPaint.color = color.toArgb()
                        val text = signal.label ?: signal.name ?: signal.address
                        drawContext.canvas.nativeCanvas.drawText(
                            text,
                            pos.x + 10.dp.toPx(),
                            pos.y - 10.dp.toPx(),
                            labelPaint
                        )
                    }
                }
            }
        }

        Text(
            text = "Speed ${(speed * 2.23694f).roundToInt()} mph   •   " +
                "Heading ${heading.roundToInt()}°   •   " +
                (if (moving) "heading-up" else "north-up"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (liveWithoutLocation.isNotEmpty()) {
            Text(
                text = "Live nearby (no location estimate yet)",
                style = MaterialTheme.typography.labelLarge
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                items(liveWithoutLocation, key = { it.id }) { entry ->
                    LiveStripCard(entry, signalMap[entry.id])
                }
            }
        }
    }
}

@Composable
private fun LiveStripCard(entry: LiveSignal, signal: SignalEntity?) {
    val type = if (entry.id.startsWith("WIFI")) "WIFI" else "BLE"
    val distance = Geo.rssiToDistance(entry.rssi, type).roundToInt()
    val name = signal?.label ?: signal?.name ?: signal?.address ?: entry.id
    Card(
        modifier = Modifier.width(190.dp),
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
            Text(
                text = "${entry.rssi} dBm  •  ~${distance} m",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = type,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

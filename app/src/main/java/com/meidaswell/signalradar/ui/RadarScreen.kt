@file:OptIn(ExperimentalMaterial3Api::class)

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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.classify.DeviceCategory
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.util.Geo
import com.meidaswell.signalradar.util.formatDistanceShort
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private data class RadarPlotPoint(
    val signal: SignalEntity,
    val position: Offset,
    val isLive: Boolean,
    val hasTrueBearing: Boolean,
    val distanceM: Double,
    val rssi: Int?
)

@Composable
fun RadarScreen(viewModel: MainViewModel) {
    val allSignals by viewModel.allSignalsRecent.collectAsStateWithLifecycle()
    val live by viewModel.liveSignals.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val speed by viewModel.speed.collectAsStateWithLifecycle()
    val heading by viewModel.bearing.collectAsStateWithLifecycle()

    val settings = viewModel.settings
    val emergencyOnly by settings.emergencyOnlyMode.collectAsStateWithLifecycle()
    val showAll by settings.radarShowAll.collectAsStateWithLifecycle()
    val showEmergency by settings.radarShowEmergency.collectAsStateWithLifecycle()
    val showPersonal by settings.radarShowPersonal.collectAsStateWithLifecycle()
    val showOther by settings.radarShowOther.collectAsStateWithLifecycle()
    val transport by settings.radarTransport.collectAsStateWithLifecycle()
    val policeMode by settings.policeMode.collectAsStateWithLifecycle()
    val policeBeep by settings.policeBeepAudio.collectAsStateWithLifecycle()
    val policeDetections by com.meidaswell.signalradar.scan.LiveState.policeDetections.collectAsStateWithLifecycle()

    var rangeM by remember { mutableStateOf(100) }
    val autoClearStale by settings.autoClearStale.collectAsStateWithLifecycle()
    val staleTimeoutMin by settings.staleTimeoutMin.collectAsStateWithLifecycle()
    val staleTimeoutMs = com.meidaswell.signalradar.util.StaleSignals.timeoutMs(staleTimeoutMin)
    // Periodic clock so stale signals fade and clear even when no new scan arrives
    var staleNow by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            staleNow = System.currentTimeMillis()
        }
    }
    var selectedSignal by remember { mutableStateOf<SignalEntity?>(null) }

    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val transition = rememberInfiniteTransition(label = "radar")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing)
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

    val moving = speed > 2f
    val mph = speed * 2.23694f

    // Filter signals for the Radar canvas
    val radarSignals = remember(
        allSignals, live, emergencyOnly, showAll, showEmergency, showPersonal, showOther, transport,
        autoClearStale, staleTimeoutMs, staleNow
    ) {
        allSignals.filter { sig ->
            val isLive = live.containsKey(sig.id)
            if (transport != "ALL" && sig.type != transport) return@filter false

            if (emergencyOnly) {
                return@filter sig.isEmergency && (isLive || (sig.estLat != null && sig.estLon != null))
            }

            if (showAll) {
                // Show all live signals + any marked/emergency signals with GPS
                val groupOk = when {
                    sig.isEmergency -> showEmergency
                    sig.isPersonal -> showPersonal
                    else -> showOther
                }
                groupOk && (isLive || ((sig.isMarked || sig.isEmergency) && sig.estLat != null && sig.estLon != null))
            } else {
                // Marked / Emergency only
                if (!sig.isMarked && !sig.isEmergency) return@filter false
                val groupOk = when {
                    sig.isEmergency -> showEmergency
                    sig.isPersonal -> showPersonal
                    else -> showOther
                }
                groupOk && (isLive || (sig.estLat != null && sig.estLon != null))
            }
        }.filter { sig ->
            // Auto-clear: drop signals not seen within the stale timeout (display only)
            if (!autoClearStale) true
            else {
                val seen = maxOf(sig.lastSeen, live[sig.id]?.lastSeen ?: 0L)
                !com.meidaswell.signalradar.util.StaleSignals.isStale(seen, staleNow, staleTimeoutMs)
            }
        }.sortedByDescending { sig ->
            // Prioritize emergency & marked signals on top if we cap count
            (if (sig.isEmergency) 10000 else 0) +
                (if (sig.isMarked) 1000 else 0) +
                (live[sig.id]?.rssi ?: sig.lastRssi)
        }.take(60)
    }

    val liveNearbyStrip = remember(radarSignals, live, location) {
        radarSignals
            .filter { live.containsKey(it.id) }
            .sortedBy { MainViewModel.estimateDistanceM(it, live[it.id], location) }
            .take(15)
    }

    // Track plotted pixel positions for tap-to-tag hit testing
    val plottedHitTargets = remember { mutableListOf<RadarPlotPoint>() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ScanPowerChip()
        if (policeMode) {
            PoliceHudCard(
                detections = policeDetections,
                beepOn = policeBeep,
                onToggleBeep = { settings.setPoliceBeepAudio(!policeBeep) },
                pulse = pulse
            )
        }

        // Row 1: Range chips + Emergency-Only toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(50 to "50m", 100 to "100m", 500 to "500m", 2000 to "2km").forEach { (value, label) ->
                FilterChip(
                    selected = rangeM == value,
                    onClick = { rangeM = value },
                    label = { Text(label) }
                )
            }
            FilterChip(
                selected = emergencyOnly,
                onClick = { settings.setEmergencyOnlyMode(!emergencyOnly) },
                label = { Text("Emergency Only") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFFFF1744).copy(alpha = 0.4f),
                    selectedLabelColor = Color.White
                )
            )
            FilterChip(
                selected = policeMode,
                onClick = { settings.setPoliceMode(!policeMode) },
                label = { Text(if (policeMode) "Police Mode ON" else "Police Mode") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF2962FF).copy(alpha = 0.55f),
                    selectedLabelColor = Color.White
                )
            )
        }

        // Row 2: Show All / Marked Only + group sub-filters + transport
        if (!emergencyOnly) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showAll,
                    onClick = { settings.setRadarShowAll(true) },
                    label = { Text("Show All") }
                )
                FilterChip(
                    selected = !showAll,
                    onClick = { settings.setRadarShowAll(false) },
                    label = { Text("Marked Only") }
                )
                FilterChip(
                    selected = showEmergency,
                    onClick = { settings.setRadarShowEmergency(!showEmergency) },
                    label = { Text("Emergency") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFFF1744).copy(alpha = 0.3f)
                    )
                )
                FilterChip(
                    selected = showPersonal,
                    onClick = { settings.setRadarShowPersonal(!showPersonal) },
                    label = { Text("Personal") }
                )
                FilterChip(
                    selected = showOther,
                    onClick = { settings.setRadarShowOther(!showOther) },
                    label = { Text("Other") }
                )
                FilterChip(
                    selected = transport != "ALL",
                    onClick = {
                        val next = when (transport) {
                            "ALL" -> "BLE"
                            "BLE" -> "WIFI"
                            else -> "ALL"
                        }
                        settings.setRadarTransport(next)
                    },
                    label = { Text(if (transport == "ALL") "BT+WiFi" else transport) }
                )
            }
        }

        // Radar Canvas (tappable dots!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures { tapOffset ->
                            val hit = plottedHitTargets.minByOrNull { pt ->
                                hypot(pt.position.x - tapOffset.x, pt.position.y - tapOffset.y)
                            }
                            if (hit != null && hypot(hit.position.x - tapOffset.x, hit.position.y - tapOffset.y) <= 64f) {
                                selectedSignal = hit.signal
                            }
                        }
                    }
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val radiusPx = (min(size.width, size.height) / 2f - 28.dp.toPx()).coerceAtLeast(60f)

                drawCircle(color = Color(0xFF0A1017), radius = radiusPx, center = center)

                // Range rings
                val ringFractions = listOf(0.25f, 0.5f, 0.75f, 1f)
                val ringPaint = Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.argb(185, 142, 160, 181)
                    textSize = 10.sp.toPx()
                    textAlign = Paint.Align.LEFT
                }
                ringFractions.forEach { frac ->
                    val r = radiusPx * frac
                    drawCircle(
                        color = Color(0xFF1D3347),
                        radius = r,
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                    val meters = (rangeM * frac).roundToInt()
                    val ringLabel = if (meters >= 1000) "${meters / 1000}km" else "${meters}m"
                    drawContext.canvas.nativeCanvas.drawText(
                        ringLabel,
                        center.x + 4.dp.toPx(),
                        center.y - r + 11.dp.toPx(),
                        ringPaint
                    )
                }

                // Crosshairs
                drawLine(Color(0xFF152736), Offset(center.x - radiusPx, center.y), Offset(center.x + radiusPx, center.y), 1.dp.toPx())
                drawLine(Color(0xFF152736), Offset(center.x, center.y - radiusPx), Offset(center.x, center.y + radiusPx), 1.dp.toPx())

                // Sweep line with fading trail
                for (i in 0..10) {
                    val deg = sweepAngle - i * 3f
                    val rad = Math.toRadians((deg - 90f).toDouble())
                    val end = Offset(
                        center.x + (cos(rad) * radiusPx).toFloat(),
                        center.y + (sin(rad) * radiusPx).toFloat()
                    )
                    val alpha = (0.42f * (1f - i / 11f)).coerceAtLeast(0.03f)
                    drawLine(
                        color = (if (policeMode) {
                            if (policeDetections.isNotEmpty()) Color(0xFFFF1744) else Color(0xFF2979FF)
                        } else Color(0xFF00E5FF)).copy(alpha = (alpha * if (policeMode) 1.6f else 1f).coerceAtMost(0.85f)),
                        start = center,
                        end = end,
                        strokeWidth = (2.5f - i * 0.18f).coerceAtLeast(1f).dp.toPx()
                    )
                }

                // North marker
                val northRel = if (moving) -heading else 0f
                val northRad = Math.toRadians((northRel - 90f).toDouble())
                val northPos = Offset(
                    center.x + (cos(northRad) * (radiusPx + 14.dp.toPx())).toFloat(),
                    center.y + (sin(northRad) * (radiusPx + 14.dp.toPx())).toFloat()
                )
                val northPaint = Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.rgb(0, 229, 255)
                    textSize = 12.sp.toPx()
                    isFakeBoldText = true
                    textAlign = Paint.Align.CENTER
                }
                drawContext.canvas.nativeCanvas.drawText("N", northPos.x, northPos.y + 4.dp.toPx(), northPaint)

                // Plot signals (both GPS-bearing and RSSI-ring live signals!)
                val labelPaint = Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.WHITE
                    textSize = 10.sp.toPx()
                    textAlign = Paint.Align.CENTER
                }
                val rssiPaint = Paint().apply {
                    isAntiAlias = true
                    color = android.graphics.Color.rgb(57, 255, 20)
                    textSize = 9.sp.toPx()
                    textAlign = Paint.Align.CENTER
                }

                plottedHitTargets.clear()
                val userLat = location?.latitude
                val userLon = location?.longitude

                for (signal in radarSignals) {
                    val liveHit = live[signal.id]
                    val isLive = liveHit != null

                    val gpsDist = if (userLat != null && userLon != null && signal.estLat != null && signal.estLon != null) {
                        Geo.distance(userLat, userLon, signal.estLat, signal.estLon)
                    } else {
                        null
                    }

                    val hasTrueBearing = gpsDist != null && gpsDist >= 5f
                    val distM: Double
                    val angleDeg: Float

                    if (hasTrueBearing) {
                        distM = gpsDist!!.toDouble()
                        val bearingTo = Geo.bearing(userLat!!, userLon!!, signal.estLat!!, signal.estLon!!)
                        angleDeg = if (moving) Geo.normalizeAngle(bearingTo - heading) else bearingTo
                    } else {
                        // Live or nearby signal with same/no GPS: use RSSI distance on a deterministic hash angle
                        val rssiVal = liveHit?.rssi ?: signal.lastRssi
                        distM = Geo.rssiToDistance(rssiVal, signal.type)
                        val hashAngle = (abs(signal.id.hashCode()) % 360).toFloat()
                        angleDeg = if (moving) Geo.normalizeAngle(hashAngle - heading) else hashAngle
                    }

                    val beyond = distM > rangeM.toDouble()
                    // Keep minimum radius 14% from center so dots never stack on top of the user arrow
                    val fraction = (distM / rangeM.toDouble()).toFloat().coerceIn(0.14f, 1f)
                    val rad = Math.toRadians((angleDeg - 90f).toDouble())
                    val px = center.x + (cos(rad) * radiusPx * fraction).toFloat()
                    val py = center.y + (sin(rad) * radiusPx * fraction).toFloat()
                    val pos = Offset(px, py)

                    plottedHitTargets.add(
                        RadarPlotPoint(
                            signal = signal,
                            position = pos,
                            isLive = isLive,
                            hasTrueBearing = hasTrueBearing,
                            distanceM = distM,
                            rssi = liveHit?.rssi
                        )
                    )

                    // Auto-fade: full opacity while fresh, down to ~25% at the stale timeout
                    val seenAt = maxOf(signal.lastSeen, liveHit?.lastSeen ?: 0L)
                    val fadeAlpha = com.meidaswell.signalradar.util.StaleSignals.fadeAlpha(staleNow - seenAt, staleTimeoutMs)
                    val nativeCanvas = drawContext.canvas.nativeCanvas
                    val layerSaved = if (fadeAlpha < 0.999f) {
                        nativeCanvas.saveLayer(
                            0f, 0f, size.width, size.height,
                            Paint().apply { alpha = (fadeAlpha * 255f).toInt().coerceIn(0, 255) }
                        )
                    } else -1

                    val catColor = Color(DeviceCategory.fromCode(signal.category).colorArgb)
                    val dotColor = if (signal.isMarked) Color(signal.color) else catColor

                    // Pulse ring for live signals
                    if (isLive) {
                        val pulseRadius = (10f + pulse * 11f).dp.toPx()
                        val pulseColor = if (signal.isEmergency) Color(0xFFFF1744) else dotColor
                        drawCircle(
                            color = pulseColor.copy(alpha = (0.45f * (1f - pulse)).coerceAtLeast(0.08f)),
                            radius = pulseRadius,
                            center = pos
                        )
                    }

                    if (signal.isEmergency) {
                        // Distinct custom-drawn icon for Police / Fire / EMS / General Emergency
                        drawEmergencyRadarIcon(
                            center = pos,
                            radius = 10.dp.toPx(),
                            subtype = resolveEmergencySubtype(signal)
                        )
                    } else if (hasTrueBearing) {
                        // Solid dot with crisp white rim for GPS-bearing signals
                        drawCircle(color = dotColor, radius = if (signal.isMarked) 6.5.dp.toPx() else 4.8.dp.toPx(), center = pos)
                        drawCircle(color = Color.White, radius = if (signal.isMarked) 6.5.dp.toPx() else 4.8.dp.toPx(), center = pos, style = Stroke(width = 1.2.dp.toPx()))
                    } else {
                        // RSSI-ring live dot: translucent fill + dashed/soft ring to distinguish from GPS-bearing
                        drawCircle(color = dotColor.copy(alpha = 0.85f), radius = if (signal.isMarked) 5.5.dp.toPx() else 4.2.dp.toPx(), center = pos)
                        drawCircle(
                            color = dotColor.copy(alpha = 0.6f),
                            radius = (if (signal.isMarked) 8.5f else 6.8f).dp.toPx(),
                            center = pos,
                            style = Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))
                            )
                        )
                    }

                    // Edge arrow if beyond selected range
                    if (beyond) {
                        val tip = Offset(
                            px + (cos(rad) * 10.dp.toPx()).toFloat(),
                            py + (sin(rad) * 10.dp.toPx()).toFloat()
                        )
                        drawLine(dotColor, pos, tip, 2.dp.toPx())
                    }

                    // Draw label for emergency, marked, or close strong live signals
                    val showText = signal.isEmergency || signal.isMarked || (isLive && (liveHit?.rssi ?: -99) >= -68)
                    if (showText) {
                        val text = (signal.label ?: signal.emergencySubtag ?: signal.name ?: signal.address.takeLast(5)).take(16) +
                            (if (signal.trackerType != null) (if (signal.trackerAway == true) " [TRACKER AWAY]" else " [TRACKER]") else "") +
                            (if (signal.followScore >= 60 && !signal.isPersonal) " [Follow " + signal.followScore + "]" else "") +
                            (if (signal.ridingAlong && signal.trackerType == null) " [RIDING ALONG]" else "")
                        drawContext.canvas.nativeCanvas.drawText(
                            text,
                            px,
                            py - (if (signal.isEmergency) 14 else 9).dp.toPx(),
                            labelPaint
                        )
                        if (isLive && liveHit != null && (signal.isEmergency || signal.isMarked)) {
                            drawContext.canvas.nativeCanvas.drawText(
                                "${liveHit.rssi}dBm · ${formatDistanceShort(distM)}",
                                px,
                                py + (if (signal.isEmergency) 21 else 16).dp.toPx(),
                                rssiPaint
                            )
                        }
                    }
                    if (layerSaved >= 0) nativeCanvas.restoreToCount(layerSaved)
                }

                if (policeMode) {
                    val posById = plottedHitTargets.associateBy { it.signal.id }
                    val policeIds = policeDetections.map { it.signalId }.toSet()
                    for (pt in plottedHitTargets) {
                        val parentId = pt.signal.linkedParentId
                        if (parentId != null && pt.signal.linkConfidence >= 60 && parentId in policeIds) {
                            val parent = posById[parentId] ?: continue
                            drawLine(
                                color = Color(0xFF448AFF).copy(alpha = 0.75f),
                                start = parent.position,
                                end = pt.position,
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                            )
                        }
                    }
                    for (pid in policeIds) {
                        val pt = posById[pid] ?: continue
                        drawCircle(
                            color = Color(0xFFFF1744).copy(alpha = 0.35f + 0.5f * pulse),
                            radius = (16f + pulse * 8f).dp.toPx(),
                            center = pt.position,
                            style = Stroke(width = 2.dp.toPx())
                        )
                        drawCircle(
                            color = Color(0xFF2979FF).copy(alpha = 0.85f - 0.5f * pulse),
                            radius = (22f + pulse * 8f).dp.toPx(),
                            center = pt.position,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                // User triangle at center
                val userPath = Path().apply {
                    moveTo(center.x, center.y - 11.dp.toPx())
                    lineTo(center.x - 7.5.dp.toPx(), center.y + 8.dp.toPx())
                    lineTo(center.x + 7.5.dp.toPx(), center.y + 8.dp.toPx())
                    close()
                }
                drawPath(userPath, color = Color(0xFF00E5FF))
                drawPath(userPath, color = Color.White, style = Stroke(width = 1.5.dp.toPx()))
            }
        }

        // Status strip
        Text(
            text = String.format(
                "%.0f mph  •  Heading %d° (%s)  •  %d on radar (tap dot to tag)",
                mph,
                heading.roundToInt(),
                if (moving) "heading-up" else "north-up",
                radarSignals.size
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        // Closest live signals strip (tappable to tag)
        if (liveNearbyStrip.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(liveNearbyStrip, key = { it.id }) { sig ->
                    val liveHit = live[sig.id]
                    val distM = MainViewModel.estimateDistanceM(sig, liveHit, location)
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .width(156.dp)
                            .clickable { selectedSignal = sig }
                    ) {
                        Column(
                            modifier = Modifier
                                .background(if (sig.isEmergency) Color(0xFF2E0E16) else Color.Transparent)
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = (sig.label ?: sig.name ?: sig.address).take(18),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                            Text(
                                text = "${DeviceCategory.fromCode(sig.category).label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(DeviceCategory.fromCode(sig.category).colorArgb),
                                maxLines = 1
                            )
                            Text(
                                text = "${liveHit?.rssi ?: sig.lastRssi} dBm · ${formatDistanceShort(distM)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF39FF14)
                            )
                        }
                    }
                }
            }
        }
    }

    selectedSignal?.let { sig ->
        SignalLabelDialog(
            signal = sig,
            viewModel = viewModel,
            onDismiss = { selectedSignal = null },
            onSave = { label, color, notes, alert, category, reason, manualCat, subtag, group ->
                viewModel.updateLabel(
                    id = sig.id,
                    label = label,
                    color = color,
                    notes = notes,
                    alert = alert,
                    category = category,
                    categoryReason = reason,
                    manualCategory = manualCat,
                    emergencySubtag = subtag,
                    tagGroup = group
                )
                selectedSignal = null
            }
        )
    }
}


@Composable
private fun PoliceHudCard(
    detections: List<com.meidaswell.signalradar.scan.PoliceDetection>,
    beepOn: Boolean,
    onToggleBeep: () -> Unit,
    pulse: Float
) {
    val closest = detections.firstOrNull()
    val bg = if (closest == null) Color(0xFF0D2A5C) else {
        if (pulse > 0.5f) Color(0xFFB71C1C) else Color(0xFF0D47A1)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bg, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (closest == null) {
                Text(
                    "POLICE MODE · CLEAR",
                    color = Color(0xFF82B1FF),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                Text("No confirmed police signals live", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            } else {
                val ft = (closest.distanceM * 3.28084).roundToInt()
                Text(
                    "POLICE DETECTED · ~${closest.distanceM.roundToInt()} m (~${ft} ft) · ${closest.confidence}%" +
                        (closest.motionTag?.let { " · $it" } ?: ""),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    closest.label + " · " + closest.reason + (if (detections.size > 1) " · +${detections.size - 1} more" else ""),
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1
                )
            }
        }
        FilterChip(
            selected = !beepOn,
            onClick = onToggleBeep,
            label = { Text(if (beepOn) "Beep on Approach: ON" else "Beep on Approach: OFF") }
        )
    }
}

package com.meidaswell.signalradar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.scan.SurveillanceState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small badges for tracker type / away-from-owner, follow score and riding-along hits. */
@Composable
fun SignalBadges(signal: SignalEntity, showReasons: Boolean = false) {
    val tracker = signal.trackerType
    if (tracker != null) {
        val away = signal.trackerAway
        Text(
            text = "🏷 " + tracker + when (away) {
                true -> " · AWAY FROM OWNER"
                false -> " · Near owner"
                null -> ""
            } + (signal.trackerFingerprint?.let { " · fp " + it.substringAfter(':').take(8) } ?: ""),
            color = if (away == true) Color(0xFFFFAB40) else Color(0xFFFFD740),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
    if (signal.followScore >= 40 && !signal.isPersonal) {
        Text(
            text = signal.followSummary ?: ("Follow " + signal.followScore),
            color = if (signal.followScore >= 60) Color(0xFFFF5252) else Color(0xFFFFD180),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (signal.followScore >= 60) FontWeight.Bold else FontWeight.Normal
        )
        if (showReasons && !signal.followReasons.isNullOrBlank()) {
            Text(
                text = "Why: " + signal.followReasons,
                color = Color(0xFFB0BEC5),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
    if (signal.ridingAlong) {
        Text(
            text = if (tracker != null) "Riding along: " + tracker else "Unknown device riding along",
            color = Color(0xFFFF8A65),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
    // v1.7.0 detection badges
    DetectionBadges(signal)
}

@Composable
fun BaselineSweepDialog(viewModel: MainViewModel, onDismiss: () -> Unit) {
    val sweep by SurveillanceState.sweep.collectAsStateWithLifecycle()
    val tail by SurveillanceState.tail.collectAsStateWithLifecycle()
    val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Baseline, Sweep & Tail Check") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Baseline & Sweep", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                Text(
                    "Replace Baseline while parked or at home to mark the devices around you (and anything tagged Personal) as known. " +
                        "Then Start Sweep while driving: any other Bluetooth or Wi-Fi signal that stays with you for at least 0.5 km and 2 stops or turns is flagged.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = { viewModel.saveBaseline() }) { Text("Replace Baseline") }
                    OutlinedButton(onClick = { viewModel.addToBaseline() }) { Text("Add to Baseline") }
                    TextButton(onClick = { viewModel.clearBaseline() }) { Text("Clear Baseline") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!sweep.active) Button(onClick = { viewModel.startSweep() }) { Text("Start Sweep") }
                    else Button(onClick = { viewModel.stopSweep() }) { Text("Stop Sweep") }
                }
                // v1.6.2: show saved-baseline devices separately from Personal-tagged ones
                // (sweep.baselineCount counts both, which made the number jump around confusingly)
                val allForBaseline by viewModel.allSignalsRecent.collectAsStateWithLifecycle()
                val savedBaseline = allForBaseline.count { it.baseline }
                val personalKnown = allForBaseline.count { it.isPersonal && !it.baseline }
                Text(
                    "Baseline: " + savedBaseline + " saved" +
                        (if (personalKnown > 0) " + " + personalKnown + " Personal" else "") +
                        (if (sweep.baselineSavedAt > 0) " · saved " + fmt.format(Date(sweep.baselineSavedAt)) else "") +
                        (if (sweep.active) " · SWEEP RUNNING · " + sweep.trackedCount + " new signals tracked" else " · sweep off"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sweep.active) Color(0xFF69F0AE) else Color(0xFFB0BEC5)
                )
                if (sweep.hits.isEmpty()) {
                    Text(if (sweep.active) "No riding-along signals flagged yet." else "", style = MaterialTheme.typography.bodySmall)
                } else {
                    for (h in sweep.hits) {
                        Column(modifier = Modifier.fillMaxWidth().background(Color(0x33FF8A65), RoundedCornerShape(6.dp)).padding(6.dp)) {
                            Text(h.label, fontWeight = FontWeight.Bold, color = Color(0xFFFF8A65))
                            Text(
                                h.name + " · " + String.format(Locale.US, "%.2f km", h.travelM / 1000.0) +
                                    " · " + h.turns + " turns · " + h.stops + " stops",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                TextButton(onClick = { viewModel.clearRidingAlong() }) { Text("Clear riding-along flags") }

                Text("Check for a tail", fontWeight = FontWeight.Bold, color = Color(0xFF00E5FF))
                if (!tail.active) {
                    Text(
                        "Notes the signals around you now, then watches which ones stay with you after two turns or a loop.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(onClick = { viewModel.startTailTest() }) { Text("Check for a tail") }
                } else {
                    Text(tail.instruction, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Turns detected: " + tail.turnsDetected + " · " + String.format(Locale.US, "%.2f km", tail.travelM / 1000.0),
                        style = MaterialTheme.typography.bodySmall
                    )
                    val list = if (tail.finished) tail.candidates.filter { it.stillWithYou } else tail.candidates
                    for (c in list.take(20)) {
                        Text(
                            (if (c.stillWithYou) "● " else "○ ") + c.name + " · " + c.detail + (if (c.stillWithYou) "" else " · dropped off"),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (c.stillWithYou && tail.finished) Color(0xFFFF5252) else Color(0xFFB0BEC5)
                        )
                    }
                    if (tail.finished && list.isEmpty()) Text("Nothing stayed with you through the test.", color = Color(0xFF69F0AE))
                    OutlinedButton(onClick = { viewModel.stopTailTest() }) { Text("End tail check") }
                }

                Text("Follow scores and sweep hits are app estimates from GPS sighting history, not proof that a device is following you.",
                    style = MaterialTheme.typography.bodySmall, color = Color(0xFF90A4AE))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DetectionBadges(signal: SignalEntity) {
    val chips = ArrayList<Pair<String, Color>>()
    when (signal.motionClass) {
        com.meidaswell.signalradar.classify.MotionClassifier.MOVING ->
            chips += ("Moving" + (signal.motionSpreadM?.let { " · " + it.toInt() + " m spread" } ?: "")) to Color(0xFF69F0AE)
        com.meidaswell.signalradar.classify.MotionClassifier.STATIONARY ->
            chips += "Stationary" to Color(0xFFB0BEC5)
    }
    for (h in com.meidaswell.signalradar.classify.PassiveSignatures.decode(signal.detectTags)) {
        val c = when (h.code) {
            com.meidaswell.signalradar.classify.PassiveSignatures.DRONE -> Color(0xFFFFF176)
            com.meidaswell.signalradar.classify.PassiveSignatures.BODYCAM -> Color(0xFFFFAB91)
            com.meidaswell.signalradar.classify.PassiveSignatures.CAMERA -> Color(0xFFCE93D8)
            else -> Color(0xFF80DEEA)
        }
        chips += h.label to c
    }
    signal.clusterId?.let { chips += ("Vehicle cluster " + it.removePrefix("VC") + " (BLE+Wi-Fi)") to Color(0xFFFFCC80) }
    val band = com.meidaswell.signalradar.classify.RssiTracker.wifiBand(signal.wifiFreqMhz)
    if (band != null) chips += (band + " Wi-Fi") to Color(0xFF90CAF9)
    val closing = signal.closingDbPerSec
    if (signal.smoothRssi != null && System.currentTimeMillis() - signal.lastSeen < 120_000L) {
        val trend = when {
            closing == null -> ""
            closing >= 0.4 -> " · closing " + String.format(Locale.US, "%.1f", closing) + " dB/s"
            closing <= -0.4 -> " · opening " + String.format(Locale.US, "%.1f", -closing) + " dB/s"
            else -> " · steady"
        }
        chips += ("Smoothed " + signal.smoothRssi + " dBm" + trend) to Color(0xFFE0E0E0)
    }
    if (signal.advLinkable && signal.advFingerprint != null) {
        chips += ("Adv fp " + signal.advFingerprint) to Color(0xFFB39DDB)
    }
    if (chips.isEmpty() && signal.advSummary.isNullOrBlank()) return
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        chips.forEach { (t, c) ->
            Text(
                text = t,
                color = c,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .background(c.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
    if (!signal.advSummary.isNullOrBlank()) {
        Text(
            text = "Advert: " + signal.advSummary + if (signal.advLinkable) "" else " · generic (not used to link MACs)",
            color = Color(0xFF90A4AE),
            style = MaterialTheme.typography.labelSmall
        )
    }
}

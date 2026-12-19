package com.meidaswell.signalradar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.scan.PowerState
import com.meidaswell.signalradar.scan.PowerStatus
import java.util.Locale

/** v1.6.0 HUD chip: Driving · Full / Charging · Full / Parked · Pulse / Thermal Throttle (+ temperature when throttled). */
@Composable
fun ScanPowerChip(modifier: Modifier = Modifier) {
    val mode by PowerStatus.mode.collectAsStateWithLifecycle()
    val temp by PowerStatus.tempC.collectAsStateWithLifecycle()
    val paused by PowerStatus.paused.collectAsStateWithLifecycle()
    val color = when {
        paused -> Color(0xFF90A4AE)
        mode == PowerState.Mode.THERMAL -> Color(0xFFFF5252)
        mode == PowerState.Mode.PARKED_PULSE -> Color(0xFFFFD180)
        mode == PowerState.Mode.CHARGING_FULL -> Color(0xFF69F0AE)
        else -> Color(0xFF00E5FF)
    }
    val label = (if (paused) "Paused" else mode.label) +
        (if (mode == PowerState.Mode.THERMAL && temp != null) String.format(Locale.US, " · %.1f°C", temp) else "")
    Text(
        text = "Scan: " + label,
        color = color,
        fontWeight = FontWeight.SemiBold,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier
            .background(Color(0xCC0E141B), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

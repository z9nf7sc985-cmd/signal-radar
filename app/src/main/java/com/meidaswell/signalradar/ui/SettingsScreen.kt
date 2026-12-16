package com.meidaswell.signalradar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onOpenPermissions: () -> Unit
) {
    val settings = viewModel.settings
    val scanInterval by settings.scanIntervalSec.collectAsStateWithLifecycle()
    val alertRadius by settings.alertRadiusM.collectAsStateWithLifecycle()
    val alertCooldown by settings.alertCooldownMin.collectAsStateWithLifecycle()
    val batterySaver by settings.batterySaver.collectAsStateWithLifecycle()
    val keepDays by settings.keepDays.collectAsStateWithLifecycle()

    var confirmClear by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Scanning", style = MaterialTheme.typography.titleLarge)

        SettingSlider(
            title = "Scan interval",
            valueText = "$scanInterval s",
            value = scanInterval.toFloat(),
            range = 30f..300f,
            onChange = { settings.setScanIntervalSec(it.roundToInt()) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Battery saver", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Use balanced BLE scan mode instead of low latency",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = batterySaver,
                onCheckedChange = { settings.setBatterySaver(it) }
            )
        }

        Text("Alerts", style = MaterialTheme.typography.titleLarge)

        SettingSlider(
            title = "Alert radius",
            valueText = "$alertRadius m",
            value = alertRadius.toFloat(),
            range = 100f..2000f,
            onChange = { settings.setAlertRadiusM(it.roundToInt()) }
        )

        SettingSlider(
            title = "Alert cooldown",
            valueText = "$alertCooldown min",
            value = alertCooldown.toFloat(),
            range = 1f..60f,
            onChange = { settings.setAlertCooldownMin(it.roundToInt()) }
        )

        Text("Data", style = MaterialTheme.typography.titleLarge)

        SettingSlider(
            title = "Sighting retention",
            valueText = "$keepDays days",
            value = keepDays.toFloat(),
            range = 1f..90f,
            onChange = { settings.setKeepDays(it.roundToInt()) }
        )

        Button(
            onClick = { viewModel.exportCsv() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Export CSV")
        }

        OutlinedButton(
            onClick = { confirmClear = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Clear unlabeled signals")
        }

        Text("Permissions", style = MaterialTheme.typography.titleLarge)
        OutlinedButton(
            onClick = onOpenPermissions,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Permissions & setup")
        }

        Text("About & Limitations", style = MaterialTheme.typography.titleLarge)
        Text(
            "• Wi-Fi scanning is throttled by Android (roughly 4 scans per 2 minutes in the foreground).\n\n" +
                "• Many phones and watches randomize BLE MAC addresses, so a labeled device may appear " +
                "under a new address over time.\n\n" +
                "• Location estimates are rough: they are an RSSI-weighted average of where the signal " +
                "was heard, not a precise position.\n\n" +
                "• Intended for finding your own or known vehicles and devices. Do not use it to stalk anyone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear unlabeled signals?") },
            text = {
                Text("This removes all signals without a label and their logged sightings. Labeled signals are kept.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearUnlabeled()
                        confirmClear = false
                    }
                ) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingSlider(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

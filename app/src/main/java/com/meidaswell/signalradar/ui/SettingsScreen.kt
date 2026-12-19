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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

    val emergencyOnlyMode by settings.emergencyOnlyMode.collectAsStateWithLifecycle()
    val emergencyAutoAlert by settings.emergencyAutoAlert.collectAsStateWithLifecycle()
    val emergencyRssiThreshold by settings.emergencyRssiThreshold.collectAsStateWithLifecycle()
    val emergencyCooldownMin by settings.emergencyCooldownMin.collectAsStateWithLifecycle()
    val emergencySoundEnabled by settings.emergencySoundEnabled.collectAsStateWithLifecycle()
    val clusterThreshold by settings.emergencyClusterThreshold.collectAsStateWithLifecycle()
    val clusterRadiusM by settings.emergencyClusterRadiusM.collectAsStateWithLifecycle()

    var confirmClear by remember { mutableStateOf(false) }

    val policeMode by settings.policeMode.collectAsStateWithLifecycle()
    val policeBeep by settings.policeBeepAudio.collectAsStateWithLifecycle()
    val policeThreshold by settings.policeConfidenceThreshold.collectAsStateWithLifecycle()
    val policeMinSightings by settings.policeMinSightings.collectAsStateWithLifecycle()
    val policeAutoTag by settings.policeAutoTag.collectAsStateWithLifecycle()
    val policeTravelFilter by settings.policeTravelFilter.collectAsStateWithLifecycle()
    val corrMin by settings.correlationMinCoSightings.collectAsStateWithLifecycle()
    val autoClearStale by settings.autoClearStale.collectAsStateWithLifecycle()
    val staleTimeoutMin by settings.staleTimeoutMin.collectAsStateWithLifecycle()
    val keepManualPins by settings.keepManualPinsOnMap.collectAsStateWithLifecycle()
    val selfAuditEnabled by settings.selfAuditEnabled.collectAsStateWithLifecycle()
    val auditReport by settings.auditReport.collectAsStateWithLifecycle()
    val auditScope = rememberCoroutineScope()
    val dutyCycle by settings.dutyCycleEnabled.collectAsStateWithLifecycle()
    val boostPlugged by settings.boostWhenPlugged.collectAsStateWithLifecycle()
    val thermalGuard by settings.thermalGuard.collectAsStateWithLifecycle()
    val spokenAlerts by settings.spokenAlerts.collectAsStateWithLifecycle()
    val autoStartBoot by settings.autoStartOnBoot.collectAsStateWithLifecycle()
    val autoPrune by settings.autoPruneEnabled.collectAsStateWithLifecycle()
    val pruneRetention by settings.pruneRetentionHours.collectAsStateWithLifecycle()
    val pruneStatus by settings.pruneStatus.collectAsStateWithLifecycle()
    val batteryContext = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwnerForBattery = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var batteryExempt by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwnerForBattery) {
        val check = {
            batteryExempt = try {
                (batteryContext.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager)
                    .isIgnoringBatteryOptimizations(batteryContext.packageName)
            } catch (_: Exception) { false }
        }
        check()
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) check() }
        lifecycleOwnerForBattery.lifecycle.addObserver(obs)
        onDispose { lifecycleOwnerForBattery.lifecycle.removeObserver(obs) }
    }
    var auditRunning by remember { mutableStateOf(false) }
    val auditContext = androidx.compose.ui.platform.LocalContext.current.applicationContext

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Stale Signals (Radar & Map)",
            style = MaterialTheme.typography.titleLarge,
            color = Color(0xFF00E5FF)
        )
        SettingToggleRow(
            title = "Auto-clear stale signals",
            subtitle = "Signals fade as they get older and disappear from the Radar and Map once they haven't been seen for the stale timeout. Saved signals, tags, plates and photos are never deleted.",
            checked = autoClearStale,
            onCheckedChange = { settings.setAutoClearStale(it) }
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Stale signal timeout", style = MaterialTheme.typography.bodyLarge)
            Text(
                "How long a signal stays pinned after it was last seen. It starts fading halfway through.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 5, 10).forEach { m ->
                    FilterChip(
                        selected = staleTimeoutMin == m,
                        onClick = { settings.setStaleTimeoutMin(m) },
                        label = { Text("$m min") }
                    )
                }
            }
        }
        SettingToggleRow(
            title = "Keep manually tagged pins on Map",
            subtitle = "Pins you labeled, categorized, grouped, or gave a plate or photo stay on the Map even when stale. Auto-tagged police signals still clear.",
            checked = keepManualPins,
            onCheckedChange = { settings.setKeepManualPinsOnMap(it) }
        )
        HorizontalDivider()

        Text(
            "Self-Audit / Auto-Review",
            style = MaterialTheme.typography.titleLarge,
            color = Color(0xFF69F0AE)
        )
        SettingToggleRow(
            title = "Auto-review & self-audit",
            subtitle = "On launch and every 10 minutes, re-checks saved signals offline: fixes classification mistakes and solo Cradlepoints auto-tagged as Police, downgrades auto-tagged Police stuck at one fixed spot, and clears broken links, bad GPS and missing photos. Never changes your manual tags, notes, plates or photos.",
            checked = selfAuditEnabled,
            onCheckedChange = { settings.setSelfAuditEnabled(it) }
        )
        Button(
            enabled = !auditRunning,
            onClick = {
                auditRunning = true
                auditScope.launch {
                    try {
                        val report = withContext(Dispatchers.IO) {
                            com.meidaswell.signalradar.audit.SelfAuditEngine(
                                auditContext, com.meidaswell.signalradar.data.AppDatabase.getInstance(auditContext)
                            ).run("manual")
                        }
                        settings.saveAuditReport(report)
                    } catch (_: Exception) {
                    }
                    auditRunning = false
                }
            }
        ) { Text(if (auditRunning) "Running self-audit…" else "Run Self-Audit Now") }
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Last Audit Report", style = MaterialTheme.typography.bodyLarge)
            val r = auditReport
            if (r == null) {
                Text("Not run yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    java.text.SimpleDateFormat("MMM d, h:mm a", java.util.Locale.US).format(java.util.Date(r.ranAt)) +
                        " (" + r.trigger + ")",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    r.summary(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (r.allClean) Color(0xFF69F0AE) else Color(0xFFFFD54F)
                )
                if (!r.allClean) {
                    Text(
                        "Reclassified = category corrected · Demoted = auto-tagged Police returned to neutral · Fixed = broken links, bad GPS or missing photo paths cleared",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        HorizontalDivider()

        Text(
            "Police Detection Mode",
            style = MaterialTheme.typography.titleLarge,
            color = Color(0xFF448AFF)
        )
        SettingToggleRow(
            title = "Police Detection Mode",
            subtitle = "Radar-detector style driving mode: flags confirmed police vehicle / scanner signals, shows a HUD on the Radar, and beeps faster as they get closer. Separate from Emergency-Only Mode.",
            checked = policeMode,
            onCheckedChange = { settings.setPoliceMode(it) }
        )
        SettingToggleRow(
            title = "Beep on Approach",
            subtitle = "Beeps speed up as the closest confirmed police signal gets closer",
            checked = policeBeep,
            onCheckedChange = { settings.setPoliceBeepAudio(it) }
        )
        SettingToggleRow(
            title = "Auto-tag confirmed police vehicles",
            subtitle = "Marks confirmed police signals as Police Vehicle and turns on alerts. Never changes signals you labeled or categorized yourself.",
            checked = policeAutoTag,
            onCheckedChange = { settings.setPoliceAutoTag(it) }
        )
        SettingToggleRow(
            title = "Direction-of-Travel Filtering",
            subtitle = "While driving (~3 mph or faster), police signals ahead on your path or getting stronger count as CLOSING (+5%). Cross-street signals to the side get -12% and PASSING signals behind get -18%, and their approach beeps are silenced so cross traffic doesn't false-alarm.",
            checked = policeTravelFilter,
            onCheckedChange = { settings.setPoliceTravelFilter(it) }
        )
        SettingSlider(
            title = "Confidence threshold",
            valueText = "$policeThreshold%",
            value = policeThreshold.toFloat(),
            range = 60f..95f,
            onChange = { settings.setPoliceConfidenceThreshold(it.roundToInt()) }
        )
        SettingSlider(
            title = "Require repeated sightings (fleet routers)",
            valueText = "$policeMinSightings",
            value = policeMinSightings.toFloat(),
            range = 1f..5f,
            onChange = { settings.setPoliceMinSightings(it.roundToInt()) }
        )
        SettingSlider(
            title = "Correlation min co-sightings",
            valueText = "$corrMin",
            value = corrMin.toFloat(),
            range = 4f..10f,
            onChange = { settings.setCorrelationMinCoSightings(it.roundToInt()) }
        )
        Text(
            "Signal linking needs at least this many consistent co-sightings (within ~12 dBm) with a confirmed police signal before a companion is linked. One overlap never links. Personal tags and Building / Facility networks are never linked.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()

        Text(
            "Emergency / Fleet Priority Alerts",
            style = MaterialTheme.typography.titleLarge,
            color = Color(0xFFFF5252)
        )

        SettingToggleRow(
            title = "Emergency-Only Mode",
            subtitle = "Radar, Map & scanner focus exclusively on Emergency / Fleet signals (skips logging non-emergency devices to DB)",
            checked = emergencyOnlyMode,
            onCheckedChange = { settings.setEmergencyOnlyMode(it) }
        )

        SettingToggleRow(
            title = "Auto-alert on Emergency / Fleet signals",
            subtitle = "Trigger priority alert when any emergency/fleet signal is detected nearby (even if unmarked)",
            checked = emergencyAutoAlert,
            onCheckedChange = { settings.setEmergencyAutoAlert(it) }
        )

        SettingToggleRow(
            title = "Priority alert sound",
            subtitle = "Play notification sound alongside urgent double-pulse vibration",
            checked = emergencySoundEnabled,
            onCheckedChange = { settings.setEmergencySoundEnabled(it) }
        )

        SettingSlider(
            title = "Emergency RSSI sensitivity",
            valueText = "$emergencyRssiThreshold dBm",
            value = emergencyRssiThreshold.toFloat(),
            range = -90f..-55f,
            onChange = { settings.setEmergencyRssiThreshold(it.roundToInt()) }
        )

        SettingSlider(
            title = "Emergency alert cooldown",
            valueText = "$emergencyCooldownMin min",
            value = emergencyCooldownMin.toFloat(),
            range = 1f..30f,
            onChange = { settings.setEmergencyCooldownMin(it.roundToInt()) }
        )

        SettingSlider(
            title = "Major incident cluster threshold",
            valueText = "$clusterThreshold signals",
            value = clusterThreshold.toFloat(),
            range = 2f..6f,
            onChange = { settings.setEmergencyClusterThreshold(it.roundToInt()) }
        )

        SettingSlider(
            title = "Cluster radius",
            valueText = "$clusterRadiusM m",
            value = clusterRadiusM.toFloat(),
            range = 50f..500f,
            onChange = { settings.setEmergencyClusterRadiusM(it.roundToInt()) }
        )

        HorizontalDivider()

        Text("Scanning", style = MaterialTheme.typography.titleLarge)

        SettingSlider(
            title = "Wi-Fi scan interval",
            valueText = "$scanInterval s",
            value = scanInterval.toFloat(),
            range = 30f..300f,
            onChange = { settings.setScanIntervalSec(it.roundToInt()) }
        )

        SettingToggleRow(
            title = "Battery saver",
            subtitle = "Use balanced BLE scan mode instead of low latency",
            checked = batterySaver,
            onCheckedChange = { settings.setBatterySaver(it) }
        )

        HorizontalDivider()

        Text("Marked Signal Alerts", style = MaterialTheme.typography.titleLarge)

        SettingSlider(
            title = "Approach alert radius",
            valueText = "$alertRadius m",
            value = alertRadius.toFloat(),
            range = 100f..2000f,
            onChange = { settings.setAlertRadiusM(it.roundToInt()) }
        )

        SettingSlider(
            title = "Marked alert cooldown",
            valueText = "$alertCooldown min",
            value = alertCooldown.toFloat(),
            range = 1f..60f,
            onChange = { settings.setAlertCooldownMin(it.roundToInt()) }
        )

        HorizontalDivider()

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

        HorizontalDivider()
        Text(
            "Baseline, Sweep & Tail Check",
            style = MaterialTheme.typography.titleLarge,
            color = Color(0xFF00E5FF)
        )
        Text(
            "Save a baseline of known devices, run a \"Riding With You\" sweep while driving, or run a guided \"Check for a tail\" turn/loop test. The Sweep button in the top bar opens the same panel.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = { com.meidaswell.signalradar.scan.SurveillanceState.requestPanel() },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Open Baseline & Sweep") }

        OutlinedButton(
            onClick = { viewModel.exportIncidentLog() },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Export Incident Log (CSV + JSON)") }

        HorizontalDivider()
        Text("Always-On Efficiency & Hands-Free", style = MaterialTheme.typography.titleLarge, color = Color(0xFF69F0AE))
        SettingToggleRow(
            title = "Duty-cycle scanning",
            subtitle = "Full scan power while driving. After about 2 minutes parked, switches to a slow low-power pulse (BLE 10 s every ~55 s, slower Wi-Fi and GPS) to save battery and heat. Wakes to full power as soon as you move.",
            checked = dutyCycle,
            onCheckedChange = { settings.setDutyCycleEnabled(it) }
        )
        SettingToggleRow(
            title = "Boost scan when plugged in",
            subtitle = "While plugged into car USB/AC power, stay in full scan mode even when parked (unless thermally throttled).",
            checked = boostPlugged,
            onCheckedChange = { settings.setBoostWhenPlugged(it) }
        )
        SettingToggleRow(
            title = "Thermal throttle guard",
            subtitle = "If battery temperature reaches 42°C (107.6°F), drops to slow pulse scanning even while driving or charging, and returns to normal below 39°C (102.2°F).",
            checked = thermalGuard,
            onCheckedChange = { settings.setThermalGuard(it) }
        )
        SettingToggleRow(
            title = "Spoken voice alerts",
            subtitle = "Speaks short alerts (\"Police closing ahead\", \"Tracker riding along\", \"Unknown device riding along\", \"High follow score\") over Bluetooth/car audio, ducking music. At most once per signal every ~50 s.",
            checked = spokenAlerts,
            onCheckedChange = { settings.setSpokenAlerts(it) }
        )
        SettingToggleRow(
            title = "Auto-start on boot",
            subtitle = "Start scanning automatically after the phone restarts. The watchdog also restarts scanning about every 15 minutes if Samsung battery management killed it while you hadn't stopped it.",
            checked = autoStartBoot,
            onCheckedChange = { settings.setAutoStartOnBoot(it) }
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Battery Protection", style = MaterialTheme.typography.bodyLarge)
            Text(
                if (batteryExempt) "Exempt from battery optimization: yes" else "Exempt from battery optimization: no. Samsung may put Signal Radar to sleep in the background.",
                style = MaterialTheme.typography.bodySmall,
                color = if (batteryExempt) Color(0xFF69F0AE) else Color(0xFFFFD180)
            )
            if (!batteryExempt) {
                OutlinedButton(onClick = {
                    val pkg = batteryContext.packageName
                    try {
                        batteryContext.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + pkg))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                        try {
                            batteryContext.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {}
                    }
                }) { Text("Allow unrestricted battery") }
            }
        }

        HorizontalDivider()
        Text("Auto-Prune Raw Signals", style = MaterialTheme.typography.titleLarge, color = Color(0xFF69F0AE))
        SettingToggleRow(
            title = "Auto-prune raw signals",
            subtitle = "On startup and about hourly, removes old raw background signals past the retention window. Never deletes labeled, tagged, noted, plate/photo, correlated, Police/Fire/EMS/Emergency, Scanner, Tracker, Riding-Along, Baseline or Follow Score 40+ signals.",
            checked = autoPrune,
            onCheckedChange = { settings.setAutoPruneEnabled(it) }
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text("Retention", style = MaterialTheme.typography.bodyLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(12, 24, 72, 168).forEach { h ->
                    FilterChip(
                        selected = pruneRetention == h,
                        onClick = { settings.setPruneRetentionHours(h) },
                        label = { Text(com.meidaswell.signalradar.data.PruneRules.retentionLabel(h)) }
                    )
                }
            }
        }
        OutlinedButton(onClick = { viewModel.pruneNow() }, modifier = Modifier.fillMaxWidth()) { Text("Prune Now") }
        Text(
            pruneStatus?.let {
                "Last prune: " + java.text.SimpleDateFormat("MMM d, h:mm a", java.util.Locale.US).format(java.util.Date(it.lastAt)) +
                    " (" + it.trigger + ") · " + it.removed + " raw signals removed"
            } ?: "Last prune: never",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedButton(
            onClick = { confirmClear = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Clear unlabeled signals")
        }

        OutlinedButton(
            onClick = onOpenPermissions,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Permissions & battery setup")
        }

        HorizontalDivider()

        Text("About & Limitations", style = MaterialTheme.typography.titleLarge)
        Text(
            text = """
                Signal Radar v1.1.0

                • Android limits Wi-Fi scans to ~4 scans per 2 minutes for apps (disable 'Wi-Fi scan throttling' in Developer Options for faster scans).
                • Passive BT/Wi-Fi heuristics cannot detect every emergency vehicle and may occasionally flag commercial fleet gear (e.g., Cradlepoint routers or Panasonic Toughbooks).
                • Many phones, watches, and earbuds randomize their BLE MAC address periodically, so labels on those may not stick.
                • Distance and location estimates are rough (RSSI path-loss and weighted GPS averages).
                • Intended for situational awareness and finding your own/known devices — do not use it to stalk or track individuals.
            """.trimIndent(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear unlabeled signals?") },
            text = { Text("This deletes all unmarked signals and their sightings. Labeled, alerted, and manually tagged signals are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearUnlabeled()
                    confirmClear = false
                }) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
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
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

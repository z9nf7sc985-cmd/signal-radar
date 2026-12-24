package com.meidaswell.signalradar.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.scanner.CameraPreviewController
import com.meidaswell.signalradar.scanner.PlateVinParser
import com.meidaswell.signalradar.scanner.RadioPlayerState
import com.meidaswell.signalradar.scanner.RadioStations
import com.meidaswell.signalradar.scanner.RadioStreamService
import com.meidaswell.signalradar.scanner.RfPresets
import com.meidaswell.signalradar.scanner.RtlDemod
import com.meidaswell.signalradar.scanner.RtlSdrState
import com.meidaswell.signalradar.scanner.RtlTcpClient
import com.meidaswell.signalradar.classify.RssiTracker
import com.meidaswell.signalradar.util.PhotoStore
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

private val scannerTools = listOf("Hidden-Device Sweep", "Radio Scanner", "RTL-SDR", "Plate / VIN")

@Composable
fun ScannerScreen(viewModel: MainViewModel) {
    var tool by remember { mutableStateOf(0) }
    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tool, edgePadding = 8.dp) {
            scannerTools.forEachIndexed { i, t ->
                Tab(selected = tool == i, onClick = { tool = i }, text = { Text(t) })
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when (tool) {
                0 -> HiddenDeviceSweep(viewModel)
                1 -> RadioScannerTab()
                2 -> RtlSdrTab()
                else -> PlateVinTab(viewModel)
            }
        }
    }
}

// ------------------------------------------------------------------ A. Hidden-device sweep

@Composable
private fun HiddenDeviceSweep(viewModel: MainViewModel) {
    val context = LocalContext.current
    val signals by viewModel.allSignalsRecent.collectAsStateWithLifecycle()
    val live by viewModel.liveSignals.collectAsStateWithLifecycle()
    var lockedId by remember { mutableStateOf<String?>(null) }
    var beeping by remember { mutableStateOf(true) }
    var peak by remember { mutableStateOf<Int?>(null) }

    val candidates = remember(signals, live) {
        signals.filter { live.containsKey(it.id) }.sortedByDescending { live[it.id]?.rssi ?: -127 }.take(40)
    }
    val lockedRssi = lockedId?.let { live[it]?.rssi }
    LaunchedEffect(lockedRssi) {
        val r = lockedRssi
        if (r != null && (peak == null || r > peak!!)) peak = r
    }

    val tone = remember { try { ToneGenerator(AudioManager.STREAM_MUSIC, 80) } catch (_: Exception) { null } }
    DisposableEffect(Unit) { onDispose { try { tone?.release() } catch (_: Exception) {} } }
    LaunchedEffect(lockedId, beeping) {
        while (lockedId != null && beeping) {
            val r = live[lockedId]?.rssi
            if (r != null) {
                try { tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 35) } catch (_: Exception) {}
                delay(RssiTracker.geigerIntervalMs(r))
            } else delay(500)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Hidden-Device Sweep (offline)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Lock onto a Bluetooth or Wi-Fi signal and walk slowly: faster beeps and a fuller bar mean you are closer. Uses only this phone's radios and sensors.",
            style = MaterialTheme.typography.bodySmall, color = Color(0xFFB0BEC5)
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val locked = signals.firstOrNull { it.id == lockedId }
                if (locked == null) {
                    Text("No signal locked. Pick one below.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Locked: " + (locked.label ?: locked.name ?: locked.address) + " (" + locked.type + ")", fontWeight = FontWeight.SemiBold)
                    val r = lockedRssi
                    Text(
                        if (r != null) "RSSI " + r + " dBm · peak " + (peak ?: r) + " dBm" else "Signal not heard right now",
                        fontFamily = FontFamily.Monospace
                    )
                    LinearProgressIndicator(
                        progress = { if (r != null) RssiTracker.meterLevel(r) else 0f },
                        modifier = Modifier.fillMaxWidth().height(14.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Geiger beeps")
                        Switch(checked = beeping, onCheckedChange = { beeping = it })
                        TextButton(onClick = { peak = lockedRssi }) { Text("Reset peak") }
                        TextButton(onClick = { lockedId = null; peak = null }) { Text("Unlock") }
                    }
                }
            }
        }
        Text("Live signals (strongest first)", style = MaterialTheme.typography.labelLarge)
        if (candidates.isEmpty()) Text("No live signals. Start scanning on the Radar tab.", style = MaterialTheme.typography.bodySmall)
        candidates.forEach { s: SignalEntity ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text((s.label ?: s.name ?: s.address), maxLines = 1)
                    Text(s.type + " · " + (live[s.id]?.rssi ?: s.lastRssi) + " dBm", style = MaterialTheme.typography.labelSmall, color = Color(0xFF90A4AE))
                }
                OutlinedButton(onClick = { lockedId = s.id; peak = live[s.id]?.rssi }) {
                    Text(if (lockedId == s.id) "Locked" else "Lock")
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        MagnetometerSweep()
        Spacer(Modifier.height(6.dp))
        LensFinder()
    }
}

@Composable
private fun MagnetometerSweep() {
    val context = LocalContext.current
    val sm = remember { context.getSystemService(Context.SENSOR_SERVICE) as SensorManager }
    val sensor = remember { sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) }
    var magnitude by remember { mutableStateOf<Float?>(null) }
    var baseline by remember { mutableStateOf<Float?>(null) }
    var maxDelta by remember { mutableStateOf(0f) }
    DisposableEffect(sensor) {
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                magnitude = m
                val b = baseline
                if (b != null && abs(m - b) > maxDelta) maxDelta = abs(m - b)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(l) }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Magnetometer sweep", fontWeight = FontWeight.SemiBold)
            if (sensor == null) {
                Text("This phone has no magnetic sensor.", style = MaterialTheme.typography.bodySmall)
            } else {
                val m = magnitude
                val b = baseline
                val delta = if (m != null && b != null) m - b else null
                Text(
                    "Field " + (m?.let { String.format(Locale.US, "%.1f µT", it) } ?: "…") +
                        (b?.let { " · baseline " + String.format(Locale.US, "%.1f µT", it) } ?: "") +
                        (delta?.let { " · change " + String.format(Locale.US, "%+.1f µT", it) } ?: ""),
                    fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall
                )
                if (delta != null) {
                    LinearProgressIndicator(
                        progress = { (abs(delta) / 60f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(10.dp)
                    )
                    if (abs(delta) >= 15f) {
                        Text("Magnetic spike: metal or a magnet nearby (magnetic tracker cases use magnets)", color = Color(0xFFFFAB40), fontWeight = FontWeight.Bold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { baseline = magnitude; maxDelta = 0f }) { Text("Zero baseline") }
                    TextButton(onClick = { baseline = null; maxDelta = 0f }) { Text("Clear") }
                }
                Text(
                    "Hold the phone away from the car body, tap Zero baseline, then move slowly along the frame/undercarriage. Largest change: " +
                        String.format(Locale.US, "%.1f µT", maxDelta),
                    style = MaterialTheme.typography.bodySmall, color = Color(0xFFB0BEC5)
                )
            }
        }
    }
}

@Composable
private fun LensFinder() {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var active by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(true) }
    var contrast by remember { mutableStateOf(true) }
    var spots by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val controller = remember { CameraPreviewController(context) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Camera lens / IR finder", fontWeight = FontWeight.SemiBold)
            Text(
                "Turn on the torch and look for small bright reflections from hidden lenses. The contrast filter darkens everything except the brightest spots. Note: the S9+ camera has an infrared-cut filter, so infrared LEDs may not show; lens reflections are the reliable cue.",
                style = MaterialTheme.typography.bodySmall, color = Color(0xFFB0BEC5)
            )
            if (!granted) {
                Button(onClick = { perm.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { active = !active }) { Text(if (active) "Stop camera" else "Start camera") }
                }
                if (active) {
                    DisposableEffect(Unit) {
                        controller.analyzeFrames = true
                        controller.onBrightSpots = { n, _ -> spots = n }
                        controller.onError = { error = it }
                        controller.torchEnabled = torch
                        controller.attach()
                        onDispose { controller.close() }
                    }
                    LaunchedEffect(torch) { controller.setTorch(torch) }
                    AndroidView(
                        factory = {
                            (controller.view.parent as? ViewGroup)?.removeView(controller.view)
                            controller.view.apply {
                                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                            }
                        },
                        update = { tv ->
                            tv.setLayerType(
                                android.view.View.LAYER_TYPE_HARDWARE,
                                android.graphics.Paint().apply {
                                    colorFilter = if (contrast) ColorMatrixColorFilter(
                                        ColorMatrix(
                                            floatArrayOf(
                                                3f, 0f, 0f, 0f, -420f,
                                                3f, 0f, 0f, 0f, -420f,
                                                3f, 0f, 0f, 0f, -420f,
                                                0f, 0f, 0f, 1f, 0f
                                            )
                                        )
                                    ) else null
                                }
                            )
                        },
                        modifier = Modifier.fillMaxWidth().height(260.dp).background(Color.Black)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Torch"); Switch(checked = torch, onCheckedChange = { torch = it })
                        Text("Contrast"); Switch(checked = contrast, onCheckedChange = { contrast = it })
                    }
                    Text(
                        "Bright spots: " + spots + if (spots in 1..40) " · check bright dots for a lens glint" else "",
                        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall
                    )
                    error?.let { Text(it, color = Color(0xFFFF5252)) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ B. Radio scanner

@Composable
private fun RadioScannerTab() {
    val context = LocalContext.current
    val status by RadioPlayerState.status.collectAsStateWithLifecycle()
    val message by RadioPlayerState.message.collectAsStateWithLifecycle()
    val playingUrl by RadioPlayerState.url.collectAsStateWithLifecycle()
    val ducked by RadioPlayerState.ducked.collectAsStateWithLifecycle()
    val prefs = remember { context.getSharedPreferences("scanner_radio", Context.MODE_PRIVATE) }
    var custom by remember { mutableStateOf(prefs.getString("custom_url", "") ?: "") }
    var online by remember { mutableStateOf(RadioPlayerState.isOnline(context)) }
    var webFeed by remember { mutableStateOf<com.meidaswell.signalradar.scanner.RadioStation?>(null) }
    LaunchedEffect(Unit) {
        while (true) { online = RadioPlayerState.isOnline(context); delay(3000) }
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Redding / Shasta Police & Fire Radio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            if (online) "Internet: connected" else "Internet: offline. Streams need Wi-Fi or your hotspot; offline Signal Radar features keep working.",
            color = if (online) Color(0xFF69F0AE) else Color(0xFFFFAB40), style = MaterialTheme.typography.bodySmall
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Player: " + status + (if (ducked) " (lowered for spoken alert)" else ""), fontWeight = FontWeight.SemiBold)
                playingUrl?.let { Text(it, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace) }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { RadioStreamService.stop(context) }) { Text("Stop") }
                }
            }
        }
        Text("Custom stream URL (direct MP3/AAC stream)", style = MaterialTheme.typography.labelLarge)
        OutlinedTextField(
            value = custom,
            onValueChange = { custom = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("https://…/stream.mp3") }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                prefs.edit().putString("custom_url", custom.trim()).apply()
                RadioStreamService.play(context, custom.trim())
            }) { Text("Play custom stream") }
        }
        Text(
            "Built-in feeds are the public Broadcastify listings for Shasta County. Broadcastify requires a login (or Premium) for direct audio links, so these play through Broadcastify's official web player inside this tab (Listen) or in your browser; paste a direct stream URL above to play it inside Signal Radar in the background.",
            style = MaterialTheme.typography.bodySmall, color = Color(0xFFB0BEC5)
        )
        webFeed?.let { st ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Web player: " + st.name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { webFeed = null }) { Text("Close") }
            }
            if (!online) {
                Text("Offline: the web player needs internet.", color = Color(0xFFFFAB40))
            } else {
                AndroidView(
                    factory = { ctx ->
                        android.webkit.WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            webViewClient = android.webkit.WebViewClient()
                            loadUrl(st.pageUrl)
                        }
                    },
                    update = { wv -> if (wv.url != st.pageUrl) wv.loadUrl(st.pageUrl) },
                    onRelease = { wv -> wv.loadUrl("about:blank"); wv.destroy() },
                    modifier = Modifier.fillMaxWidth().height(420.dp)
                )
            }
        }
        RadioStations.stations.forEach { st ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(10.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(st.name, fontWeight = FontWeight.SemiBold)
                        Text(st.note, style = MaterialTheme.typography.labelSmall, color = Color(0xFF90A4AE))
                    }
                    TextButton(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(st.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (_: Exception) {}
                    }) { Text("Browser") }
                    Button(onClick = { webFeed = st }) { Text("Listen") }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ C. RTL-SDR

@Composable
private fun RtlSdrTab() {
    val context = LocalContext.current
    val status by RtlSdrState.status.collectAsStateWithLifecycle()
    val sig by RtlSdrState.signalDb.collectAsStateWithLifecycle()
    val dongle by RtlSdrState.dongle.collectAsStateWithLifecycle()
    val running by RtlSdrState.running.collectAsStateWithLifecycle()
    val client = remember { RtlTcpClient() }
    var host by remember { mutableStateOf("127.0.0.1") }
    var port by remember { mutableStateOf("1234") }
    var freq by remember { mutableStateOf("162.550") }
    var mode by remember { mutableStateOf(RtlDemod.NFM) }
    DisposableEffect(Unit) {
        RtlSdrState.dongle.value = RtlTcpClient.detectDongle(context)
        onDispose { client.stop() }
    }
    fun freqHz(): Long = ((freq.toDoubleOrNull() ?: 162.55) * 1_000_000).toLong()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("USB RTL-SDR Radio (offline RF)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Requires: an RTL2832U USB dongle, a USB-C OTG adapter, and an rtl_tcp driver app on this phone that opens the dongle and serves it on port 1234. The S9+ cannot tune radio frequencies by itself. NFM/WFM only; digital P25 trunked systems (Redding P25) cannot be decoded.",
            style = MaterialTheme.typography.bodySmall, color = Color(0xFFB0BEC5)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { RtlSdrState.dongle.value = RtlTcpClient.detectDongle(context) }) { Text("Check USB") }
            Text(dongle, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("rtl_tcp host") }, singleLine = true, modifier = Modifier.weight(2f))
            OutlinedTextField(value = port, onValueChange = { port = it.filter { c -> c.isDigit() } }, label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedTextField(value = freq, onValueChange = { freq = it }, label = { Text("Frequency (MHz)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = mode == RtlDemod.NFM, onClick = { mode = RtlDemod.NFM }, label = { Text("NFM") })
            FilterChip(selected = mode == RtlDemod.WFM, onClick = { mode = RtlDemod.WFM }, label = { Text("WFM") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { client.start(host.trim(), port.toIntOrNull() ?: 1234, freqHz(), mode) }) { Text(if (running) "Restart" else "Start") }
            OutlinedButton(onClick = { client.stop() }) { Text("Stop") }
            OutlinedButton(onClick = { client.tune(freqHz()) }, enabled = running) { Text("Tune") }
        }
        Text(status, style = MaterialTheme.typography.bodySmall)
        Text("Signal " + String.format(Locale.US, "%.1f dBFS", sig), fontFamily = FontFamily.Monospace)
        LinearProgressIndicator(progress = { ((sig + 60f) / 60f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(10.dp))
        Text("Redding / Shasta presets", style = MaterialTheme.typography.labelLarge)
        RfPresets.presets.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name)
                    Text(p.note, style = MaterialTheme.typography.labelSmall, color = Color(0xFF90A4AE))
                }
                TextButton(onClick = {
                    freq = String.format(Locale.US, "%.4f", p.freqHz / 1e6)
                    mode = p.mode
                    if (running) client.start(host.trim(), port.toIntOrNull() ?: 1234, p.freqHz, p.mode)
                }) { Text("Use") }
            }
        }
    }
}

// ------------------------------------------------------------------ D. Plate / VIN

@Composable
private fun PlateVinTab(viewModel: MainViewModel) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var capture by remember { mutableStateOf<Pair<File, Uri>?>(null) }
    var ocrText by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val signals by viewModel.allSignalsRecent.collectAsStateWithLifecycle()
    var attachTo by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }

    fun recognize(uri: Uri) {
        busy = true; error = null; ocrText = null
        try {
            val recognizer = com.google.mlkit.vision.text.TextRecognition.getClient(
                com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
            )
            val image = com.google.mlkit.vision.common.InputImage.fromFilePath(context, uri)
            recognizer.process(image)
                .addOnSuccessListener { ocrText = it.text; busy = false }
                .addOnFailureListener { error = "OCR failed: " + (it.message ?: ""); busy = false }
        } catch (e: Exception) {
            error = "Could not read image: " + (e.message ?: ""); busy = false
        }
    }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val c = capture
        if (ok && c != null) recognize(c.second)
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) recognize(uri)
    }

    val parsed = remember(ocrText) { ocrText?.let { PlateVinParser.parse(it) } }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("License Plate / VIN Scanner (offline)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Take a photo of a plate, VIN plate or windshield VIN. Text is read on the phone with bundled OCR; nothing is uploaded. VINs are checked with the official check digit.",
            style = MaterialTheme.typography.bodySmall, color = Color(0xFFB0BEC5)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                if (!granted) { perm.launch(Manifest.permission.CAMERA) } else {
                    val c = PhotoStore.cameraTempUri(context, "platevin_scan")
                    capture = c
                    takePicture.launch(c.second)
                }
            }) { Text("Take photo") }
            OutlinedButton(onClick = { pick.launch("image/*") }) { Text("Choose photo") }
        }
        if (busy) Text("Reading…")
        error?.let { Text(it, color = Color(0xFFFF5252)) }
        parsed?.let { p ->
            Text("VINs", style = MaterialTheme.typography.labelLarge)
            if (p.vins.isEmpty()) Text("No 17-character VIN found.", style = MaterialTheme.typography.bodySmall)
            p.vins.forEach { (vin, valid) ->
                Text(
                    vin + if (valid) "  ✓ check digit OK" else "  ✗ check digit mismatch (misread?)",
                    fontFamily = FontFamily.Monospace,
                    color = if (valid) Color(0xFF69F0AE) else Color(0xFFFFAB40)
                )
            }
            Text("Plate candidates", style = MaterialTheme.typography.labelLarge)
            if (p.plates.isEmpty()) Text("No plate-like text found.", style = MaterialTheme.typography.bodySmall)
            p.plates.forEach { plate ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(plate, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { attachTo = plate }) { Text("Save to signal…") }
                }
            }
            Text("Recognized text", style = MaterialTheme.typography.labelLarge)
            Text(ocrText ?: "", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        saved?.let { Text(it, color = Color(0xFF69F0AE)) }
    }

    val plateToAttach = attachTo
    if (plateToAttach != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { attachTo = null },
            confirmButton = { TextButton(onClick = { attachTo = null }) { Text("Cancel") } },
            title = { Text("Save plate " + plateToAttach + " to…") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    signals.sortedByDescending { it.lastSeen }.take(30).forEach { s ->
                        TextButton(onClick = {
                            viewModel.updatePlatePhoto(s.id, plateToAttach, s.photoPath)
                            saved = "Saved plate " + plateToAttach + " to " + (s.label ?: s.name ?: s.address)
                            attachTo = null
                        }) { Text((s.label ?: s.name ?: s.address) + " (" + s.type + ")") }
                    }
                }
            }
        )
    }
}

@file:OptIn(ExperimentalMaterial3Api::class)

package com.meidaswell.signalradar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.util.formatDateTime
import com.meidaswell.signalradar.util.formatTimeAgo
import kotlinx.coroutines.delay
import java.util.Locale

private val presetColors = listOf(
    0xFF00E5FF.toInt(),
    0xFF39FF14.toInt(),
    0xFFFFEA00.toInt(),
    0xFFFF6EC7.toInt(),
    0xFFFF7A00.toInt(),
    0xFFB026FF.toInt(),
    0xFFFF3131.toInt(),
    0xFFFFFFFF.toInt()
)

private enum class SignalFilter(val label: String) {
    ALL("All"),
    LABELED("Labeled"),
    BLE("BLE"),
    WIFI("Wi-Fi")
}

@Composable
fun SignalsScreen(viewModel: MainViewModel) {
    var query by remember { mutableStateOf("") }
    var sortStrongest by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(SignalFilter.ALL) }
    var selected by remember { mutableStateOf<SignalEntity?>(null) }
    var tick by remember { mutableStateOf(System.currentTimeMillis()) }

    val flow = remember(query, sortStrongest) {
        viewModel.searchSignals(query, sortStrongest)
    }
    val signals by flow.collectAsStateWithLifecycle(initialValue = emptyList())
    val live by viewModel.liveSignals.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            tick = System.currentTimeMillis()
        }
    }

    val filtered = remember(signals, filter, sortStrongest) {
        val base = signals.filter { signal ->
            when (filter) {
                SignalFilter.ALL -> true
                SignalFilter.LABELED -> signal.label != null
                SignalFilter.BLE -> signal.type == "BLE"
                SignalFilter.WIFI -> signal.type == "WIFI"
            }
        }
        if (sortStrongest) base.sortedByDescending { it.lastRssi }
        else base.sortedByDescending { it.lastSeen }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search signals") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = !sortStrongest,
                onClick = { sortStrongest = false },
                label = { Text("Recent") }
            )
            FilterChip(
                selected = sortStrongest,
                onClick = { sortStrongest = true },
                label = { Text("Strongest") }
            )
            Spacer(Modifier.width(8.dp))
            SignalFilter.values().forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { filter = f },
                    label = { Text(f.label) }
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No signals yet.\nTap Start at the top to begin scanning.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { signal ->
                    SignalCard(
                        signal = signal,
                        live = live.containsKey(signal.id),
                        now = tick,
                        onClick = { selected = signal }
                    )
                }
            }
        }
    }

    val current = selected
    if (current != null) {
        LabelDialog(
            signal = current,
            viewModel = viewModel,
            onDismiss = { selected = null }
        )
    }
}

@Composable
private fun SignalCard(
    signal: SignalEntity,
    live: Boolean,
    now: Long,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(Color(signal.color), CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = signal.label ?: signal.name ?: "(unnamed)",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                    if (signal.label != null && signal.name != null) {
                        Text(
                            text = signal.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                if (live) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(Color(0xFF39FF14), CircleShape)
                    )
                }
                if (signal.alert) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = "Alert enabled",
                        tint = Color(0xFFFFEA00)
                    )
                }
                Box(
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = signal.type,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Text(
                text = signal.address,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (signal.manufacturer != null) {
                Text(
                    text = signal.manufacturer,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SignalBars(signal.lastRssi)
                Text(
                    text = "${signal.lastRssi} dBm",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "seen ${formatTimeAgo(signal.lastSeen, now)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${signal.seenCount}x",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (signal.randomized) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(
                        modifier = Modifier
                            .background(Color(0x33FFEA00), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "RANDOM MAC",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFEA00)
                        )
                    }
                    Text(
                        text = "address changes often; label may not stick",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFFFEA00)
                    )
                }
            }
        }
    }
}

@Composable
private fun SignalBars(rssi: Int) {
    val level = when {
        rssi >= -55 -> 4
        rssi >= -67 -> 3
        rssi >= -78 -> 2
        rssi >= -90 -> 1
        else -> 0
    }
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        repeat(4) { index ->
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height((8 + index * 5).dp)
                    .background(
                        color = if (index < level) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            Color(0xFF2A3641)
                        },
                        shape = RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

@Composable
private fun LabelDialog(
    signal: SignalEntity,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    var label by remember(signal.id) { mutableStateOf(signal.label ?: "") }
    var color by remember(signal.id) { mutableStateOf(signal.color) }
    var notes by remember(signal.id) { mutableStateOf(signal.notes ?: "") }
    var alert by remember(signal.id) { mutableStateOf(signal.alert) }
    var sightingsCount by remember(signal.id) { mutableStateOf<Int?>(null) }

    LaunchedEffect(signal.id) {
        sightingsCount = viewModel.sightingCount(signal.id)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(signal.label ?: signal.name ?: "(unnamed)")
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Color", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presetColors.chunked(4).forEach { rowColors ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowColors.forEach { swatch ->
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .background(Color(swatch), CircleShape)
                                        .border(
                                            width = if (color == swatch) 4.dp else 1.dp,
                                            color = if (color == swatch) Color.White else Color(0xFF55606B),
                                            shape = CircleShape
                                        )
                                        .clickable { color = swatch }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Alert me",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = alert, onCheckedChange = { alert = it })
                }

                Text(
                    text = "Type: ${signal.type}\nAddress: ${signal.address}" +
                        (signal.manufacturer?.let { "\nManufacturer: $it" } ?: "") +
                        "\nFirst seen: ${formatDateTime(signal.firstSeen)}" +
                        "\nLast seen: ${formatDateTime(signal.lastSeen)}" +
                        "\nEst. location: " + (
                            if (signal.estLat != null && signal.estLon != null) {
                                String.format(
                                    Locale.US,
                                    "%.5f, %.5f",
                                    signal.estLat,
                                    signal.estLon
                                )
                            } else {
                                "unknown"
                            }
                            ) +
                        "\nSightings logged: ${sightingsCount ?: "…"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.updateLabel(
                        id = signal.id,
                        label = label.trim().ifBlank { null },
                        color = color,
                        notes = notes.trim().ifBlank { null },
                        alert = alert
                    )
                    onDismiss()
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

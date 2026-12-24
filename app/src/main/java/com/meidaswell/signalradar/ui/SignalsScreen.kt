@file:OptIn(ExperimentalMaterial3Api::class)

package com.meidaswell.signalradar.ui

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.classify.DeviceCategory
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.scan.LiveSignal
import com.meidaswell.signalradar.util.formatDistance
import com.meidaswell.signalradar.util.formatTimeAgo
import kotlinx.coroutines.delay

private enum class TransportFilter(val label: String) {
    ALL("All"),
    BLE("Bluetooth"),
    WIFI("Wi-Fi")
}

private enum class TagFilter(val label: String) {
    ALL("All"),
    MARKED("Marked"),
    UNMARKED("Unmarked"),
    EMERGENCY("Emergency"),
    PERSONAL("Personal")
}

private enum class TimeFilter(val label: String, val windowMs: Long?) {
    ALL("All Time", null),
    LIVE("Live Now", 60_000L),
    LAST_5M("5m", 5 * 60_000L),
    LAST_1H("1h", 60 * 60_000L)
}

private enum class SortField(val label: String, val defaultAscending: Boolean) {
    DISTANCE("Distance", true),
    TIMES_SEEN("Times Seen", false),
    LAST_SEEN("Last Seen", false),
    RSSI("RSSI", false),
    CATEGORY("Category", true)
}

@Composable
fun SignalsScreen(
    viewModel: MainViewModel,
    initialEmergencyOnly: Boolean = false
) {
    var query by remember { mutableStateOf("") }
    var transportFilter by remember { mutableStateOf(TransportFilter.ALL) }
    var tagFilter by remember(initialEmergencyOnly) {
        mutableStateOf(if (initialEmergencyOnly) TagFilter.EMERGENCY else TagFilter.ALL)
    }
    var categoryFilter by remember { mutableStateOf<DeviceCategory?>(null) }
    var timeFilter by remember { mutableStateOf(TimeFilter.ALL) }
    var sortField by remember { mutableStateOf(SortField.DISTANCE) }
    var sortAscending by remember { mutableStateOf(SortField.DISTANCE.defaultAscending) }
    var showFilters by remember { mutableStateOf(false) }
    var activeOnly by remember { mutableStateOf(false) }
    // v1.7.0: moving / stationary filter
    var motionFilter by remember { mutableStateOf("ALL") }
    val listStaleTimeoutMs = com.meidaswell.signalradar.util.StaleSignals.timeoutMs(
        viewModel.settings.staleTimeoutMin.collectAsStateWithLifecycle().value
    )

    var selected by remember { mutableStateOf<SignalEntity?>(null) }
    var tick by remember { mutableStateOf(System.currentTimeMillis()) }

    val allSignals by viewModel.allSignalsRecent.collectAsStateWithLifecycle()
    val live by viewModel.liveSignals.collectAsStateWithLifecycle()
    val userLoc by viewModel.location.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            tick = System.currentTimeMillis()
        }
    }

    val activeFilterCount = remember(transportFilter, tagFilter, categoryFilter, timeFilter, query) {
        var c = 0
        if (transportFilter != TransportFilter.ALL) c++
        if (tagFilter != TagFilter.ALL) c++
        if (categoryFilter != null) c++
        if (timeFilter != TimeFilter.ALL) c++
        if (query.isNotBlank()) c++
        c
    }

    val filteredAndSorted = remember(
        allSignals, live, userLoc, query, transportFilter, tagFilter,
        categoryFilter, timeFilter, sortField, sortAscending, tick, motionFilter
    ) {
        val q = query.trim().lowercase()
        val now = tick

        val filtered = allSignals.filter { sig ->
            val liveHit = live[sig.id]
            if (activeOnly && liveHit == null &&
                com.meidaswell.signalradar.util.StaleSignals.isStale(sig.lastSeen, now, listStaleTimeoutMs)
            ) return@filter false
            val matchesQuery = q.isEmpty() ||
                sig.label?.lowercase()?.contains(q) == true ||
                sig.name?.lowercase()?.contains(q) == true ||
                sig.address.lowercase().contains(q) ||
                sig.manufacturer?.lowercase()?.contains(q) == true ||
                sig.categoryReason?.lowercase()?.contains(q) == true ||
                sig.emergencySubtag?.lowercase()?.contains(q) == true ||
                DeviceCategory.fromCode(sig.category).label.lowercase().contains(q)

            val matchesTransport = when (transportFilter) {
                TransportFilter.ALL -> true
                TransportFilter.BLE -> sig.type == "BLE"
                TransportFilter.WIFI -> sig.type == "WIFI"
            }

            val matchesTag = when (tagFilter) {
                TagFilter.ALL -> true
                TagFilter.MARKED -> sig.isMarked
                TagFilter.UNMARKED -> !sig.isMarked
                TagFilter.EMERGENCY -> sig.isEmergency
                TagFilter.PERSONAL -> sig.isPersonal
            }

            val matchesCategory = categoryFilter == null ||
                DeviceCategory.fromCode(sig.category) == categoryFilter

            val matchesTime = when (timeFilter) {
                TimeFilter.ALL -> true
                TimeFilter.LIVE -> liveHit != null
                else -> (now - sig.lastSeen) <= (timeFilter.windowMs ?: Long.MAX_VALUE)
            }

            val matchesMotion = motionFilter == "ALL" || sig.motionClass == motionFilter

            matchesQuery && matchesTransport && matchesTag && matchesCategory && matchesTime && matchesMotion
        }

        val comparator: Comparator<SignalEntity> = when (sortField) {
            SortField.DISTANCE -> compareBy {
                MainViewModel.estimateDistanceM(it, live[it.id], userLoc)
            }
            SortField.TIMES_SEEN -> compareBy { it.seenCount }
            SortField.LAST_SEEN -> compareBy { it.lastSeen }
            SortField.RSSI -> compareBy { live[it.id]?.rssi ?: it.lastRssi }
            SortField.CATEGORY -> compareBy<SignalEntity> {
                DeviceCategory.fromCode(it.category).label.lowercase()
            }.thenBy { (it.label ?: it.name ?: it.address).lowercase() }
        }

        if (sortAscending) filtered.sortedWith(comparator) else filtered.sortedWith(comparator.reversed())
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Search box
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search name, MAC, vendor, category...") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Quick transport + Emergency + Filters toggle + count
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TransportFilter.values().forEach { tf ->
                FilterChip(
                    selected = transportFilter == tf,
                    onClick = { transportFilter = tf },
                    label = { Text(tf.label) }
                )
            }
            FilterChip(
                selected = activeOnly,
                onClick = { activeOnly = !activeOnly },
                label = { Text("Active only") }
            )
            listOf("MOVING" to "Moving", "STATIONARY" to "Stationary").forEach { (code, lbl) ->
                FilterChip(
                    selected = motionFilter == code,
                    onClick = { motionFilter = if (motionFilter == code) "ALL" else code },
                    label = { Text(lbl) }
                )
            }
            FilterChip(
                selected = tagFilter == TagFilter.EMERGENCY,
                onClick = {
                    tagFilter = if (tagFilter == TagFilter.EMERGENCY) TagFilter.ALL else TagFilter.EMERGENCY
                },
                label = { Text("Emergency") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFFFF1744).copy(alpha = 0.35f),
                    selectedLabelColor = Color.White
                )
            )
            FilterChip(
                selected = showFilters || activeFilterCount > 0,
                onClick = { showFilters = !showFilters },
                leadingIcon = { Icon(Icons.Default.FilterList, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (activeFilterCount > 0) "Filters ($activeFilterCount)" else "Filters") }
            )
            if (activeFilterCount > 0) {
                FilterChip(
                    selected = false,
                    onClick = {
                        query = ""
                        transportFilter = TransportFilter.ALL
                        tagFilter = TagFilter.ALL
                        categoryFilter = null
                        timeFilter = TimeFilter.ALL
                    },
                    label = { Text("Reset") }
                )
            }
        }

        // Expandable filter controls (Tag status, Time window, Device Category)
        AnimatedVisibility(visible = showFilters) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TagFilter.values().forEach { tf ->
                        FilterChip(
                            selected = tagFilter == tf,
                            onClick = { tagFilter = tf },
                            label = { Text(tf.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TimeFilter.values().forEach { wf ->
                        FilterChip(
                            selected = timeFilter == wf,
                            onClick = { timeFilter = wf },
                            label = { Text(wf.label) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = categoryFilter == null,
                        onClick = { categoryFilter = null },
                        label = { Text("All Categories") }
                    )
                    DeviceCategory.values().forEach { cat ->
                        FilterChip(
                            selected = categoryFilter == cat,
                            onClick = { categoryFilter = if (categoryFilter == cat) null else cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }
        }

        // Compact Sort bar with Asc / Desc toggle + matching count
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SortField.values().forEach { sf ->
                    FilterChip(
                        selected = sortField == sf,
                        onClick = {
                            if (sortField == sf) {
                                sortAscending = !sortAscending
                            } else {
                                sortField = sf
                                sortAscending = sf.defaultAscending
                            }
                        },
                        label = { Text(sf.label) }
                    )
                }
            }
            IconButton(
                onClick = { sortAscending = !sortAscending },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                    contentDescription = if (sortAscending) "Ascending" else "Descending",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                "${filteredAndSorted.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            // v1.6.1: quick incident-log export from the Signals screen
            TextButton(onClick = { viewModel.exportIncidentLog() }) {
                Text("Export", fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        if (filteredAndSorted.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "No matching signals yet. Tap Start to scan or reset filters.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredAndSorted, key = { it.id }) { signal ->
                    val liveHit = live[signal.id]
                    val distM = MainViewModel.estimateDistanceM(signal, liveHit, userLoc)
                    SignalCard(
                        signal = signal,
                        live = liveHit,
                        distanceM = distM,
                        now = tick,
                        onClick = { selected = signal },
                        allSignals = allSignals
                    )
                }
            }
        }
    }

    selected?.let { sig ->
        SignalLabelDialog(
            signal = sig,
            viewModel = viewModel,
            onDismiss = { selected = null },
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
                selected = null
            }
        )
    }
}

@Composable
private fun SignalCard(
    signal: SignalEntity,
    live: LiveSignal?,
    distanceM: Double,
    now: Long,
    onClick: () -> Unit,
    allSignals: List<SignalEntity> = emptyList()
) {
    val category = DeviceCategory.fromCode(signal.category)
    val isEmergency = signal.isEmergency
    val displayTitle = signal.label ?: signal.name ?: "(unnamed)"
    val rssi = live?.rssi ?: signal.lastRssi

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = if (isEmergency) {
            CardDefaults.cardColors(containerColor = Color(0xFF280D14))
        } else {
            CardDefaults.cardColors()
        }
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = categoryIcon(category, signal),
                    contentDescription = category.label,
                    tint = if (isEmergency) Color(resolveEmergencySubtype(signal).colorArgb) else Color(signal.color),
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (live != null) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(Color(0xFF39FF14), CircleShape)
                    )
                }
                if (signal.alert) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = "Alert enabled",
                        tint = if (isEmergency) Color(0xFFFF1744) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = signal.type,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            RoundedCornerShape(4.dp)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            SignalBadges(signal)

            val plate = signal.licensePlate?.takeIf { it.isNotBlank() }
            val photoThumb = remember(signal.photoPath, signal.lastSeen) {
                com.meidaswell.signalradar.util.PhotoStore.loadThumbnail(signal.photoPath, 128)
            }
            if (plate != null || photoThumb != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (photoThumb != null) {
                        androidx.compose.foundation.Image(
                            bitmap = photoThumb.asImageBitmap(),
                            contentDescription = "Vehicle photo",
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                    }
                    if (plate != null) {
                        Text(
                            text = "PLATE: $plate",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = Color.Black,
                            modifier = Modifier
                                .background(Color.White, RoundedCornerShape(4.dp))
                                .border(1.dp, Color(0xFF2979FF), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            val parentId = signal.linkedParentId
            if (parentId != null && signal.linkConfidence >= 60) {
                val parent = allSignals.firstOrNull { it.id == parentId }
                val pname = parent?.label ?: parent?.name ?: parentId
                Text(
                    text = "Linked to $pname · ${signal.linkConfidence}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF82B1FF),
                    modifier = Modifier
                        .background(Color(0xFF2962FF).copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            val linkedCount = allSignals.count { it.linkedParentId == signal.id && it.linkConfidence >= 60 }
            if (linkedCount > 0) {
                Text(
                    text = "$linkedCount linked signal" + (if (linkedCount == 1) "" else "s"),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF82B1FF)
                )
            }

            // v1.7.0: same advertisement fingerprint seen under other (rotated) MAC addresses
            val rotations = com.meidaswell.signalradar.classify.DetectionAnalyzer.rotationLinks(signal, allSignals)
            if (rotations.isNotEmpty()) {
                Text(
                    text = "Same advert fingerprint on " + rotations.size + " other MAC" +
                        (if (rotations.size == 1) "" else "s") + ": " +
                        rotations.take(3).joinToString(", ") { it.label ?: it.name ?: it.address },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFB39DDB)
                )
            }

            // Category + subtag + distance row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val catTint = if (isEmergency) Color(resolveEmergencySubtype(signal).colorArgb) else Color(category.colorArgb)
                Text(
                    text = signal.emergencySubtag?.takeIf { it.isNotBlank() }?.let { "${category.label} · $it" } ?: category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = catTint,
                    modifier = Modifier
                        .background(catTint.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
                if (signal.isPersonal) {
                    Text(
                        text = "PERSONAL",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF00E5FF),
                        modifier = Modifier
                            .background(Color(0xFF00E5FF).copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = (if (live != null) "Live · " else "") + formatDistance(distanceM),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (live != null) Color(0xFF39FF14) else MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = signal.address,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "$rssi dBm",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                RssiBars(rssi = rssi)
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val meta = buildString {
                    if (!signal.categoryReason.isNullOrBlank()) {
                        append(signal.categoryReason)
                    } else if (!signal.manufacturer.isNullOrBlank()) {
                        append(signal.manufacturer)
                    }
                    if (isNotEmpty()) append(" · ")
                    append("seen ${formatTimeAgo(signal.lastSeen, now)} (${signal.seenCount}×)")
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (signal.randomized) {
                    Text(
                        text = "RANDOM MAC",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFFD600),
                        modifier = Modifier
                            .background(Color(0x33FFD600), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RssiBars(rssi: Int) {
    val bars = when {
        rssi >= -55 -> 4
        rssi >= -68 -> 3
        rssi >= -80 -> 2
        else -> 1
    }
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        for (i in 1..4) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height((4 + i * 3).dp)
                    .background(
                        color = if (i <= bars) Color(0xFF00E5FF) else Color(0xFF2B3848),
                        shape = RoundedCornerShape(1.dp)
                    )
            )
        }
    }
}

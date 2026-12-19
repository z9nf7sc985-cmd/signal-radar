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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.meidaswell.signalradar.classify.DeviceCategory
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.util.formatDateTime
import java.util.Locale

val presetColors = listOf(
    0xFF00E5FF.toInt(),
    0xFF39FF14.toInt(),
    0xFFFFEA00.toInt(),
    0xFFFF6EC7.toInt(),
    0xFFFF7A00.toInt(),
    0xFFB026FF.toInt(),
    0xFFFF1744.toInt(),
    0xFF2979FF.toInt()
)

private data class QuickPreset(
    val title: String,
    val tagGroup: String?,
    val categoryCode: String?,
    val subtag: String?,
    val color: Int,
    val defaultAlert: Boolean,
    val suggestedLabel: String?
)

private val quickPresets = listOf(
    QuickPreset("Police", "EMERGENCY", DeviceCategory.EMERGENCY_FLEET.code, "Police", 0xFF2979FF.toInt(), true, "Police"),
    QuickPreset("Fire", "EMERGENCY", DeviceCategory.EMERGENCY_FLEET.code, "Fire", 0xFFFF5722.toInt(), true, "Fire Unit"),
    QuickPreset("EMS", "EMERGENCY", DeviceCategory.EMERGENCY_FLEET.code, "EMS", 0xFFFF1744.toInt(), true, "EMS / Ambulance"),
    QuickPreset("Scanner / Radio", "EMERGENCY", DeviceCategory.EMERGENCY_FLEET.code, "Scanner / Radio", 0xFFD500F9.toInt(), true, "Scanner / Radio"),
    QuickPreset("Fleet / Tow", "EMERGENCY", DeviceCategory.EMERGENCY_FLEET.code, "Utility / Tow", 0xFFFFAB00.toInt(), true, "Emergency / Fleet"),
    QuickPreset("My Phone", "PERSONAL", DeviceCategory.APPLE_DEVICE.code, "My Phone", 0xFF00E5FF.toInt(), false, "My Phone"),
    QuickPreset("My Car", "PERSONAL", DeviceCategory.VEHICLE.code, "My Car", 0xFF39FF14.toInt(), false, "My Car"),
    QuickPreset("Personal", "PERSONAL", null, "Personal", 0xFF00E5FF.toInt(), false, null),
    QuickPreset("Other", "OTHER", null, null, 0xFFB026FF.toInt(), false, null),
    QuickPreset("Auto", null, null, null, 0xFF00E5FF.toInt(), false, null)
)

@Composable
fun SignalLabelDialog(
    signal: SignalEntity,
    viewModel: MainViewModel,
    onDismiss: () -> Unit,
    onSave: (
        label: String?,
        color: Int,
        notes: String?,
        alert: Boolean,
        category: String,
        categoryReason: String?,
        manualCategory: Boolean,
        emergencySubtag: String?,
        tagGroup: String?
    ) -> Unit
) {
    var labelText by remember(signal.id) { mutableStateOf(signal.label.orEmpty()) }
    var notesText by remember(signal.id) { mutableStateOf(signal.notes.orEmpty()) }
    var selectedColor by remember(signal.id) { mutableStateOf(signal.color) }
    var alertEnabled by remember(signal.id) { mutableStateOf(signal.alert) }
    var categoryCode by remember(signal.id) { mutableStateOf(signal.category) }
    var categoryReason by remember(signal.id) { mutableStateOf(signal.categoryReason) }
    var manualCategory by remember(signal.id) { mutableStateOf(signal.manualCategory) }
    var emergencySubtag by remember(signal.id) { mutableStateOf(signal.emergencySubtag) }
    var tagGroup by remember(signal.id) { mutableStateOf(signal.tagGroup) }
    var sightingsCount by remember(signal.id) { mutableStateOf<Int?>(null) }
    var plateText by remember(signal.id) { mutableStateOf(signal.licensePlate.orEmpty()) }
    var photoPath by remember(signal.id) { mutableStateOf(signal.photoPath) }
    var photoVersion by remember(signal.id) { mutableStateOf(0) }
    var pendingCapture by remember(signal.id) { mutableStateOf<java.io.File?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current

    val takePicture = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.TakePicture()
    ) { ok ->
        val f = pendingCapture
        if (ok && f != null) {
            val saved = com.meidaswell.signalradar.util.PhotoStore.saveFromFile(context, f, signal.id)
            if (saved != null) { photoPath = saved; photoVersion++ }
        }
        try { f?.delete() } catch (_: Exception) {}
    }
    val pickPhoto = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val saved = com.meidaswell.signalradar.util.PhotoStore.saveFrom(context, uri, signal.id)
            if (saved != null) { photoPath = saved; photoVersion++ }
        }
    }
    fun launchCamera() {
        try {
            val (f, uri) = com.meidaswell.signalradar.util.PhotoStore.cameraTempUri(context, signal.id)
            pendingCapture = f
            takePicture.launch(uri)
        } catch (e: Exception) {
            android.widget.Toast.makeText(context, "Camera unavailable: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val cameraPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) launchCamera() else pickPhoto.launch("image/*") }

    LaunchedEffect(signal.id) {
        sightingsCount = viewModel.sightingCount(signal.id)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tag & Label Signal") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (signal.estLat != null && signal.estLon != null) {
                    Button(onClick = {
                        viewModel.updatePlatePhoto(signal.id, plateText.trim().ifEmpty { null }, photoPath)
                        com.meidaswell.signalradar.nav.NavRequests.request(
                            com.meidaswell.signalradar.nav.NavTarget(
                                signal.estLat, signal.estLon,
                                signal.label ?: signal.name ?: signal.address,
                                signal.id
                            )
                        )
                        onDismiss()
                    }) { Text("Get Directions") }
                }

                SignalBadges(signal, showReasons = true)

                Text("Quick Tag Preset", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    quickPresets.forEach { preset ->
                        val isSelected = when {
                            preset.title == "Auto" -> !manualCategory && tagGroup == null
                            preset.subtag != null -> emergencySubtag == preset.subtag && tagGroup == preset.tagGroup
                            else -> tagGroup == preset.tagGroup && emergencySubtag == null
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                if (preset.title == "Auto") {
                                    manualCategory = false
                                    tagGroup = null
                                    emergencySubtag = null
                                } else {
                                    tagGroup = preset.tagGroup
                                    emergencySubtag = preset.subtag
                                    if (preset.categoryCode != null) {
                                        categoryCode = preset.categoryCode
                                        categoryReason = "Manual tag: ${preset.title}"
                                        manualCategory = true
                                    } else {
                                        manualCategory = true
                                    }
                                    selectedColor = preset.color
                                    if (preset.defaultAlert) alertEnabled = true
                                    if (labelText.isBlank() && preset.suggestedLabel != null) {
                                        val suffix = signal.name?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                                        labelText = "${preset.suggestedLabel}$suffix"
                                    }
                                }
                            },
                            label = { Text(preset.title) },
                            colors = if (preset.tagGroup == "EMERGENCY") {
                                FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(preset.color).copy(alpha = 0.35f),
                                    selectedLabelColor = Color.White
                                )
                            } else {
                                FilterChipDefaults.filterChipColors()
                            }
                        )
                    }
                }

                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text("Label name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Color", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presetColors.forEach { colorInt ->
                        val isSelected = selectedColor == colorInt
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(Color(colorInt), CircleShape)
                                .border(
                                    width = if (isSelected) 3.dp else 1.dp,
                                    color = if (isSelected) Color.White else Color.Gray,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = colorInt }
                        )
                    }
                }

                OutlinedTextField(
                    value = notesText,
                    onValueChange = { notesText = it },
                    label = { Text("Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = plateText,
                    onValueChange = { plateText = it.uppercase(Locale.US).take(12) },
                    label = { Text("License Plate (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Vehicle Photo", style = MaterialTheme.typography.labelLarge)
                val thumb = remember(photoPath, photoVersion) {
                    com.meidaswell.signalradar.util.PhotoStore.loadThumbnail(photoPath, 512)
                }
                if (thumb != null) {
                    androidx.compose.foundation.Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = "Vehicle photo",
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TextButton(onClick = {
                        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                            context, android.Manifest.permission.CAMERA
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        if (granted) launchCamera() else cameraPermission.launch(android.Manifest.permission.CAMERA)
                    }) { Text(if (photoPath == null) "Take Photo" else "Retake") }
                    TextButton(onClick = { pickPhoto.launch("image/*") }) { Text("Choose Photo") }
                    if (photoPath != null) {
                        TextButton(onClick = {
                            com.meidaswell.signalradar.util.PhotoStore.delete(photoPath)
                            photoPath = null
                            photoVersion++
                        }) { Text("Remove Photo") }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Alert me", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Notify when nearby or approaching",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = alertEnabled, onCheckedChange = { alertEnabled = it })
                }

                val catObj = DeviceCategory.fromCode(categoryCode)
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(
                        "Category: ${catObj.label}" + (if (manualCategory) " (manual)" else " (auto)"),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(catObj.colorArgb)
                    )
                    if (!categoryReason.isNullOrBlank()) {
                        Text(
                            "Match: $categoryReason",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "ID: ${signal.type} · ${signal.address}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "First seen: ${formatDateTime(signal.firstSeen)} · Last: ${formatDateTime(signal.lastSeen)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Seen count: ${signal.seenCount} · Logged sightings: ${sightingsCount ?: "..."}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (signal.estLat != null && signal.estLon != null) {
                        Text(
                            String.format(Locale.US, "Est. location: %.5f, %.5f", signal.estLat, signal.estLon),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (signal.randomized) {
                        Text(
                            "Note: locally administered / random MAC — address may rotate.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFD600)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                viewModel.updatePlatePhoto(signal.id, plateText.trim().ifEmpty { null }, photoPath)
                onSave(
                    labelText.trim().ifEmpty { null },
                    selectedColor,
                    notesText.trim().ifEmpty { null },
                    alertEnabled,
                    categoryCode,
                    categoryReason,
                    manualCategory,
                    emergencySubtag,
                    tagGroup
                )
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

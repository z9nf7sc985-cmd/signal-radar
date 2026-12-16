package com.meidaswell.signalradar.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private fun isGranted(context: Context, permission: String): Boolean {
    return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

private data class PermStatus(
    val locationOk: Boolean,
    val bleOk: Boolean,
    val wifiOk: Boolean,
    val notifOk: Boolean,
    val bgOk: Boolean,
    val bluetoothOn: Boolean?,
    val locationServicesOn: Boolean
)

@Composable
fun PermissionsScreen(onContinue: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var tick by remember { mutableStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { tick++ }

    val status = remember(tick) {
        val fine = isGranted(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = isGranted(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        val bleOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            isGranted(context, Manifest.permission.BLUETOOTH_SCAN) &&
                isGranted(context, Manifest.permission.BLUETOOTH_CONNECT)
        } else true
        val wifiOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(context, Manifest.permission.NEARBY_WIFI_DEVICES)
        } else true
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        } else true
        val bgOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            isGranted(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else true

        val bluetoothOn: Boolean? = try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = bm?.adapter
            if (adapter == null) null else adapter.isEnabled
        } catch (e: Exception) {
            null
        }

        val locationServicesOn = try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            lm != null && (
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                )
        } catch (e: Exception) {
            false
        }

        PermStatus(
            locationOk = fine && coarse,
            bleOk = bleOk,
            wifiOk = wifiOk,
            notifOk = notifOk,
            bgOk = bgOk,
            bluetoothOn = bluetoothOn,
            locationServicesOn = locationServicesOn
        )
    }

    val openAppSettings = {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        } catch (_: Exception) {
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Permissions", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Signal Radar scans nearby Bluetooth and Wi-Fi signals and tags them with GPS. " +
                "Grant permissions in steps below. You can continue with partial permissions, " +
                "but the related scanner will stay off until granted.",
            style = MaterialTheme.typography.bodyMedium
        )

        PermissionRow(
            title = "1. Location (fine + coarse)",
            description = "Used for GPS tracking and estimating where signals are heard.",
            granted = status.locationOk,
            onRequest = {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PermissionRow(
                title = "2. Bluetooth scan + connect",
                description = "Needed to scan BLE advertisements and read device details.",
                granted = status.bleOk,
                onRequest = {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.BLUETOOTH_SCAN,
                            Manifest.permission.BLUETOOTH_CONNECT
                        )
                    )
                }
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PermissionRow(
                title = "3. Nearby Wi-Fi devices",
                description = "Needed to scan Wi-Fi access points on Android 13+.",
                granted = status.wifiOk,
                onRequest = {
                    permissionLauncher.launch(arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES))
                }
            )
            PermissionRow(
                title = "4. Notifications",
                description = "Needed for live and approach alerts.",
                granted = status.notifOk,
                onRequest = {
                    permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            PermissionRow(
                title = "5. Background location (optional)",
                description = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    "Open app settings, choose Permissions > Location > Allow all the time."
                } else {
                    "Keep GPS logging while the screen is off or app is backgrounded."
                },
                granted = status.bgOk,
                onRequest = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        openAppSettings()
                    } else {
                        permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                    }
                }
            )
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusLine(
                    ok = status.locationServicesOn,
                    text = if (status.locationServicesOn) "Location services are on" else "Location services are off"
                )
                if (!status.locationServicesOn) {
                    OutlinedButton(onClick = {
                        try {
                            context.startActivity(
                                Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (_: Exception) {
                        }
                    }) { Text("Turn on location") }
                }

                StatusLine(
                    ok = status.bluetoothOn == true,
                    text = when (status.bluetoothOn) {
                        true -> "Bluetooth is on"
                        false -> "Bluetooth is off"
                        null -> "Bluetooth state unknown"
                    }
                )
                if (status.bluetoothOn != true) {
                    OutlinedButton(onClick = {
                        try {
                            context.startActivity(
                                Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (e: Exception) {
                            try {
                                context.startActivity(
                                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (_: Exception) {
                            }
                        }
                    }) { Text("Turn on Bluetooth") }
                }
            }
        }

        OutlinedButton(
            onClick = {
                try {
                    context.startActivity(
                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Battery optimization settings")
        }

        Spacer(Modifier.height(4.dp))
        Button(
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Continue")
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    onRequest: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = if (granted) Icons.Default.Check else Icons.Default.Warning,
                    contentDescription = if (granted) "Granted" else "Not granted",
                    tint = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                )
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (granted) {
                Text("Granted", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge)
            } else {
                Button(onClick = onRequest) { Text("Grant") }
            }
        }
    }
}

@Composable
private fun StatusLine(ok: Boolean, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = if (ok) Icons.Default.Check else Icons.Default.Warning,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.secondary else Color(0xFFFFEA00)
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

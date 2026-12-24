@file:OptIn(ExperimentalMaterial3Api::class)

package com.meidaswell.signalradar.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.meidaswell.signalradar.scan.ScanService
import com.meidaswell.signalradar.util.formatDistanceShort

private data class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val navTabs = listOf(
    NavTab("radar", "Radar", Icons.Default.MyLocation),
    NavTab("map", "Map", Icons.Default.Place),
    NavTab("signals", "Signals", Icons.AutoMirrored.Filled.List),
    NavTab("scanner", "Scanner", Icons.Default.Search),
    NavTab("settings", "Settings", Icons.Default.Settings)
)

@Composable
fun SignalRadarRoot(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val live by viewModel.liveSignals.collectAsStateWithLifecycle()
    val cluster by viewModel.emergencyCluster.collectAsStateWithLifecycle()
    val emergencyOnly by viewModel.settings.emergencyOnlyMode.collectAsStateWithLifecycle()

    var showPermissions by remember { mutableStateOf(!hasMinimumPermissions(context)) }
    var filterSignalsEmergency by remember { mutableStateOf(false) }

    if (showPermissions) {
        PermissionsScreen(onContinue = { showPermissions = false })
        return
    }

    val navController = rememberNavController()
    val openMapRequests by com.meidaswell.signalradar.nav.NavRequests.openMapRequests.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(openMapRequests) {
        if (openMapRequests > 0) {
            navController.navigate("map") {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
            }
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "radar"

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(
                                        color = if (isScanning) Color(0xFF39FF14) else Color(0xFF607080),
                                        shape = CircleShape
                                    )
                            )
                            Text(
                                text = if (isScanning) "Scanning (${live.size})" else "Stopped",
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (emergencyOnly) {
                                Text(
                                    text = "EMERG",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier
                                        .background(Color(0xFFD50000), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        TextButton(onClick = { com.meidaswell.signalradar.scan.SurveillanceState.requestPanel() }) {
                            Text("Sweep")
                        }
                        Button(
                            onClick = {
                                if (isScanning) {
                                    // v1.6.1: go through ACTION_STOP so "scan wanted" is cleared and the
                                    // watchdog does not restart scanning the user stopped.
                                    try {
                                        context.startService(Intent(context, ScanService::class.java).setAction(ScanService.ACTION_STOP))
                                    } catch (e: Exception) {
                                        context.stopService(Intent(context, ScanService::class.java))
                                    }
                                    com.meidaswell.signalradar.scan.ScanWatchdog.setScanWanted(context, false)
                                } else {
                                    val intent = Intent(context, ScanService::class.java)
                                        .setAction(ScanService.ACTION_START)
                                        .putExtra(ScanService.EXTRA_USER_START, true)
                                    ContextCompat.startForegroundService(context, intent)
                                }
                            },
                            colors = if (isScanning) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = Color.White
                                )
                            } else {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = Color.Black
                                )
                            },
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Text(if (isScanning) "Stop" else "Start")
                        }
                    }
                )

                // Glanceable Emergency Cluster Banner ("Major Incident Ahead")
                val activeCluster = cluster
                if (activeCluster != null && activeCluster.count >= 2) {
                    val distStr = activeCluster.nearestDistanceM?.let { " · ${formatDistanceShort(it)}" } ?: ""
                    val headline = if (activeCluster.ahead) {
                        "${activeCluster.count} Emergency Signals Ahead$distStr"
                    } else {
                        "Emergency Cluster Nearby (${activeCluster.count})$distStr"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFC62828))
                            .clickable {
                                filterSignalsEmergency = true
                                navController.navigate("signals") {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = Color(0xFFFFEA00),
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = headline,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = activeCluster.labels.take(3).joinToString(", "),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1
                            )
                        }
                        Text(
                            text = "VIEW",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFEA00)
                        )
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                navTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            if (tab.route != "signals") filterSignalsEmergency = false
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = "radar"
            ) {
                composable("radar") { RadarScreen(viewModel) }
                composable("map") { MapScreen(viewModel) }
                composable("signals") {
                    SignalsScreen(
                        viewModel = viewModel,
                        initialEmergencyOnly = filterSignalsEmergency
                    )
                }
                composable("scanner") { ScannerScreen(viewModel) }
                composable("settings") {
                    SettingsScreen(
                        viewModel = viewModel,
                        onOpenPermissions = { showPermissions = true }
                    )
                }
            }
        }
    }

    val sweepPanelRequested by com.meidaswell.signalradar.scan.SurveillanceState.openPanel.collectAsStateWithLifecycle()
    if (sweepPanelRequested) {
        BaselineSweepDialog(viewModel) { com.meidaswell.signalradar.scan.SurveillanceState.panelShown() }
    }
}

private fun hasMinimumPermissions(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val ble = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.BLUETOOTH_SCAN
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
    return fine && ble
}

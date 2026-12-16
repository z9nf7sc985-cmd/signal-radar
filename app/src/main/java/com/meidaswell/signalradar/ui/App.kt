package com.meidaswell.signalradar.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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

private data class NavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val navItems = listOf(
    NavItem("radar", "Radar", Icons.Default.MyLocation),
    NavItem("map", "Map", Icons.Default.Place),
    NavItem("signals", "Signals", Icons.Default.List),
    NavItem("settings", "Settings", Icons.Default.Settings)
)

@Composable
fun SignalRadarRoot() {
    val context = LocalContext.current
    val viewModel: MainViewModel = viewModel()
    val prefs = remember {
        context.getSharedPreferences("signal_radar_ui", Context.MODE_PRIVATE)
    }
    var showPermissions by remember {
        mutableStateOf(!prefs.getBoolean("perms_intro_shown", false))
    }

    if (showPermissions) {
        PermissionsScreen(
            onContinue = {
                prefs.edit().putBoolean("perms_intro_shown", true).apply()
                showPermissions = false
            }
        )
    } else {
        MainScaffold(
            viewModel = viewModel,
            onOpenPermissions = { showPermissions = true }
        )
    }
}

@Composable
private fun MainScaffold(
    viewModel: MainViewModel,
    onOpenPermissions: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "radar"

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(
                            if (isScanning) Color(0xFF39FF14) else Color(0xFF55606B)
                        )
                )
                Text(
                    text = if (isScanning) "Scanning" else "Stopped",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = {
                        if (isScanning) {
                            context.stopService(Intent(context, ScanService::class.java))
                        } else {
                            try {
                                val intent = Intent(context, ScanService::class.java)
                                    .setAction(ScanService.ACTION_START)
                                ContextCompat.startForegroundService(context, intent)
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context,
                                    "Could not start scanning: ${e.message}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                ) {
                    Text(if (isScanning) "Stop" else "Start")
                }
            }
        },
        bottomBar = {
            NavigationBar {
                navItems.forEach { item ->
                    NavigationBarItem(
                        selected = currentRoute == item.route,
                        onClick = {
                            navController.navigate(item.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = "radar",
            modifier = Modifier.padding(padding)
        ) {
            composable("radar") { RadarScreen(viewModel) }
            composable("map") { MapScreen(viewModel) }
            composable("signals") { SignalsScreen(viewModel) }
            composable("settings") {
                SettingsScreen(viewModel = viewModel, onOpenPermissions = onOpenPermissions)
            }
        }
    }
}

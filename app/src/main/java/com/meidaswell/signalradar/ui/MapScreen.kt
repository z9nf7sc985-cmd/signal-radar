@file:OptIn(ExperimentalMaterial3Api::class)

package com.meidaswell.signalradar.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.classify.DeviceCategory
import com.meidaswell.signalradar.util.formatTimeAgo
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

@Composable
fun MapScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current

    val allSignals by viewModel.allSignalsRecent.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val cluster by viewModel.emergencyCluster.collectAsStateWithLifecycle()
    val alertRadiusM by viewModel.settings.alertRadiusM.collectAsStateWithLifecycle()
    val emergencyOnly by viewModel.settings.emergencyOnlyMode.collectAsStateWithLifecycle()
    val clusterRadiusM by viewModel.settings.emergencyClusterRadiusM.collectAsStateWithLifecycle()

    var showAll by remember { mutableStateOf(false) }
    var centeredOnce by remember { mutableStateOf(false) }

    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS)
            controller.setZoom(16.0)
            controller.setCenter(GeoPoint(40.5865, -122.3917))
        }
    }

    val myLocationOverlay = remember {
        MyLocationNewOverlay(GpsMyLocationProvider(context), mapView).apply {
            enableMyLocation()
        }
    }

    val dynamicOverlays = remember { mutableListOf<Overlay>() }

    DisposableEffect(lifecycleOwner, mapView) {
        mapView.overlays.add(myLocationOverlay)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    myLocationOverlay.enableMyLocation()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    myLocationOverlay.disableMyLocation()
                    mapView.onPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            myLocationOverlay.disableMyLocation()
            mapView.onDetach()
        }
    }

    LaunchedEffect(location) {
        val loc = location
        if (loc != null && !centeredOnce) {
            centeredOnce = true
            mapView.controller.setCenter(GeoPoint(loc.latitude, loc.longitude))
            mapView.controller.setZoom(16.0)
        }
    }

    LaunchedEffect(allSignals, showAll, emergencyOnly, alertRadiusM, cluster, clusterRadiusM) {
        mapView.overlays.removeAll(dynamicOverlays)
        dynamicOverlays.clear()

        // Emergency cluster halo polygon if active
        val c = cluster
        if (c != null && c.count >= 2 && c.centerLat != null && c.centerLon != null) {
            val halo = Polygon(mapView).apply {
                points = Polygon.pointsAsCircle(GeoPoint(c.centerLat, c.centerLon), clusterRadiusM.toDouble())
                fillPaint.color = 0x33FF1744
                outlinePaint.color = 0xFFFF1744.toInt()
                outlinePaint.strokeWidth = 4f
                title = "Emergency Cluster (${c.count} signals)"
            }
            dynamicOverlays.add(halo)
        }

        val list = when {
            emergencyOnly -> allSignals.filter { it.isEmergency && it.estLat != null && it.estLon != null }
            showAll -> allSignals.filter { it.estLat != null && it.estLon != null }.take(300)
            else -> allSignals.filter { (it.isMarked || it.isEmergency) && it.estLat != null && it.estLon != null }
        }

        val now = System.currentTimeMillis()
        for (sig in list) {
            val lat = sig.estLat ?: continue
            val lon = sig.estLon ?: continue
            val point = GeoPoint(lat, lon)

            if (sig.alert) {
                val circle = Polygon(mapView).apply {
                    points = Polygon.pointsAsCircle(point, alertRadiusM.toDouble())
                    val baseColor = if (sig.isEmergency) 0xFFFF1744.toInt() else sig.color
                    fillPaint.color = (baseColor and 0x00FFFFFF) or 0x22000000
                    outlinePaint.color = baseColor
                    outlinePaint.strokeWidth = 2.5f
                }
                dynamicOverlays.add(circle)
            }

            val marker = Marker(mapView).apply {
                position = point
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = sig.label ?: sig.emergencySubtag ?: sig.name ?: sig.address
                val catLabel = DeviceCategory.fromCode(sig.category).label
                snippet = "$catLabel · ${sig.type} · ${sig.address} · ${formatTimeAgo(sig.lastSeen, now)}"
                icon = if (sig.isEmergency) {
                    createEmergencyMapMarker(context, resolveEmergencySubtype(sig))
                } else {
                    val col = if (sig.isMarked) sig.color else DeviceCategory.fromCode(sig.category).colorArgb
                    createCircleMarker(context, col, sig.isMarked)
                }
            }
            dynamicOverlays.add(marker)
        }

        mapView.overlays.addAll(dynamicOverlays)
        mapView.invalidate()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = emergencyOnly,
                onClick = { viewModel.settings.setEmergencyOnlyMode(!emergencyOnly) },
                label = { Text("Emergency Only") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFFFF1744).copy(alpha = 0.85f),
                    selectedLabelColor = Color.White
                )
            )
            if (!emergencyOnly) {
                FilterChip(
                    selected = showAll,
                    onClick = { showAll = !showAll },
                    label = { Text(if (showAll) "Showing all" else "Show all") }
                )
            }
        }

        FloatingActionButton(
            onClick = {
                val loc = location
                if (loc != null) {
                    mapView.controller.animateTo(GeoPoint(loc.latitude, loc.longitude))
                    mapView.controller.setZoom(16.0)
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(Icons.Default.MyLocation, contentDescription = "Center on me")
        }
    }
}

private fun createCircleMarker(context: Context, colorInt: Int, labeled: Boolean): Drawable {
    val size = if (labeled) 40 else 26
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorInt
        style = Paint.Style.FILL
    }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = if (labeled) 3f else 2f
    }
    val radius = size / 2f - 3f
    canvas.drawCircle(size / 2f, size / 2f, radius, fill)
    canvas.drawCircle(size / 2f, size / 2f, radius, stroke)
    return BitmapDrawable(context.resources, bitmap)
}

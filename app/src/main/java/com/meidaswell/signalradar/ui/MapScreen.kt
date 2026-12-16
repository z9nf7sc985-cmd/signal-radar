package com.meidaswell.signalradar.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.meidaswell.signalradar.scan.LocationTracker
import com.meidaswell.signalradar.util.formatTimeAgo
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MapScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val labeled by viewModel.labeledSignals.collectAsStateWithLifecycle()
    val allSignals by viewModel.allSignalsRecent.collectAsStateWithLifecycle()
    val location by viewModel.location.collectAsStateWithLifecycle()
    val alertRadius by viewModel.settings.alertRadiusM.collectAsStateWithLifecycle()
    var showAll by remember { mutableStateOf(false) }

    val view = LocalView.current
    DisposableEffect(Unit) {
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
            try {
                enableMyLocation()
            } catch (_: SecurityException) {
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = {
                if (!mapView.overlays.contains(myLocationOverlay)) {
                    mapView.overlays.add(myLocationOverlay)
                }
                mapView
            },
            modifier = Modifier.fillMaxSize(),
            update = { map ->
                map.overlays.removeAll { it !== myLocationOverlay }

                val toShow = if (showAll) allSignals.take(300) else labeled
                for (signal in toShow) {
                    val lat = signal.estLat ?: continue
                    val lon = signal.estLon ?: continue
                    val marker = Marker(map).apply {
                        position = GeoPoint(lat, lon)
                        title = signal.label ?: signal.name ?: signal.address
                        snippet = "${signal.type} ${signal.address} • ${formatTimeAgo(signal.lastSeen)}"
                        icon = circleDrawable(context, signal.color)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    }
                    map.overlays.add(marker)
                }

                for (signal in labeled) {
                    if (!signal.alert) continue
                    val lat = signal.estLat ?: continue
                    val lon = signal.estLon ?: continue
                    val points = circlePoints(lat, lon, alertRadius.toDouble())
                    val polygon = Polygon().apply {
                        setPoints(points)
                        setFillColor((signal.color and 0x00FFFFFF) or 0x22000000)
                        setStrokeColor(signal.color)
                        setStrokeWidth(2f)
                    }
                    map.overlays.add(polygon)
                }

                map.invalidate()
            }
        )

        FilterChip(
            selected = showAll,
            onClick = { showAll = !showAll },
            label = { androidx.compose.material3.Text(if (showAll) "Showing all" else "Show all") },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        )

        FloatingActionButton(
            onClick = {
                val current = LocationTracker.location.value ?: location
                if (current != null) {
                    mapView.controller.animateTo(GeoPoint(current.latitude, current.longitude))
                    mapView.controller.setZoom(16.5)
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

private fun circleDrawable(context: Context, color: Int): Drawable {
    val size = 64
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(size / 2f, size / 2f, 27f, paint)
    paint.color = color
    canvas.drawCircle(size / 2f, size / 2f, 22f, paint)
    return BitmapDrawable(context.resources, bitmap)
}

private fun circlePoints(lat: Double, lon: Double, radiusMeters: Double): List<GeoPoint> {
    val points = ArrayList<GeoPoint>(64)
    val latDelta = radiusMeters / 111_320.0
    val lonDelta = radiusMeters / (111_320.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.01))
    for (i in 0 until 64) {
        val angle = 2.0 * Math.PI * i / 64.0
        points.add(
            GeoPoint(
                lat + latDelta * cos(angle),
                lon + lonDelta * sin(angle)
            )
        )
    }
    return points
}

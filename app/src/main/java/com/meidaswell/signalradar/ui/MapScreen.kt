@file:OptIn(ExperimentalMaterial3Api::class)

package com.meidaswell.signalradar.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.nav.NavRequests
import com.meidaswell.signalradar.nav.NavTarget
import com.meidaswell.signalradar.nav.OsrmRouter
import com.meidaswell.signalradar.nav.PlaceResult
import com.meidaswell.signalradar.nav.RouteResult
import com.meidaswell.signalradar.util.Geo
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Polyline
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
    val autoClearStale by viewModel.settings.autoClearStale.collectAsStateWithLifecycle()
    val staleTimeoutMin by viewModel.settings.staleTimeoutMin.collectAsStateWithLifecycle()
    val keepManualPins by viewModel.settings.keepManualPinsOnMap.collectAsStateWithLifecycle()
    val staleTimeoutMs = com.meidaswell.signalradar.util.StaleSignals.timeoutMs(staleTimeoutMin)
    // null = follow the Auto-clear setting; true = Active view; false = All history
    var mapActiveOverride by remember { mutableStateOf<Boolean?>(null) }
    val mapActiveOnly = mapActiveOverride ?: autoClearStale
    var staleNow by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2000)
            staleNow = System.currentTimeMillis()
        }
    }
    var centeredOnce by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val speed by viewModel.speed.collectAsStateWithLifecycle()
    val heading by viewModel.bearing.collectAsStateWithLifecycle()
    val policeMode by viewModel.settings.policeMode.collectAsStateWithLifecycle()
    val policeDetections by com.meidaswell.signalradar.scan.LiveState.policeDetections.collectAsStateWithLifecycle()

    var selectedSignal by remember { mutableStateOf<SignalEntity?>(null) }
    var editingSignal by remember { mutableStateOf<SignalEntity?>(null) }
    var droppedPin by remember { mutableStateOf<NavTarget?>(null) }

    var navDest by remember { mutableStateOf<NavTarget?>(null) }
    var route by remember { mutableStateOf<RouteResult?>(null) }
    var routeLoading by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }
    var headingUp by remember { mutableStateOf(true) }
    var stepIndex by remember { mutableStateOf(0) }
    var lastRouteAt by remember { mutableStateOf(0L) }
    var offRouteSince by remember { mutableStateOf(0L) }
    // v1.6.2: last along-route progress (not snapshot state: updated while drawing the bottom bar)
    val routeAlong = remember { doubleArrayOf(Double.NaN) }
    val routeAlongKey = remember { intArrayOf(Int.MIN_VALUE) }

    var searchOpen by remember { mutableStateOf(false) }
    var searchText by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<PlaceResult>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    val navOverlays = remember { mutableListOf<Overlay>() }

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

    fun openExternalMaps(lat: Double, lon: Double) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lon")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            } catch (_: Exception) {}
        }
    }

    fun startNavigation(target: NavTarget) {
        selectedSignal = null
        droppedPin = null
        navDest = target
        route = null
        offline = false
        follow = true
        stepIndex = 0
        offRouteSince = 0L
        val loc = location
        if (loc == null) { offline = true; return }
        routeLoading = true
        scope.launch {
            val r = OsrmRouter.route(loc.latitude, loc.longitude, target.lat, target.lon)
            if (navDest?.requestId == target.requestId) {
                route = r
                offline = r == null
                routeLoading = false
                lastRouteAt = System.currentTimeMillis()
            }
        }
    }

    fun endNavigation() {
        navDest = null
        route = null
        offline = false
        mapView.mapOrientation = 0f
        mapView.overlays.removeAll(navOverlays)
        navOverlays.clear()
        mapView.invalidate()
    }

    DisposableEffect(lifecycleOwner, mapView) {
        mapView.overlays.add(myLocationOverlay)
        val events = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                selectedSignal = null
                return false
            }
            override fun longPressHelper(p: GeoPoint?): Boolean {
                if (p != null) {
                    droppedPin = NavTarget(p.latitude, p.longitude, "Dropped pin")
                    selectedSignal = null
                }
                return true
            }
        })
        mapView.overlays.add(0, events)
        mapView.setOnTouchListener { _, ev ->
            if (ev.action == android.view.MotionEvent.ACTION_MOVE && ev.pointerCount == 1) {
                // user panning pauses auto-follow while navigating
                follow = false
            }
            false
        }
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

    LaunchedEffect(allSignals, showAll, emergencyOnly, alertRadiusM, cluster, clusterRadiusM,
        mapActiveOnly, staleTimeoutMs, keepManualPins, staleNow, navDest?.signalId) {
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

        val now = staleNow
        val navSignalId = navDest?.signalId
        for (sig in list) {
            val stale = com.meidaswell.signalradar.util.StaleSignals.isStale(sig.lastSeen, now, staleTimeoutMs)
            if (mapActiveOnly && stale && sig.id != navSignalId &&
                !(keepManualPins && com.meidaswell.signalradar.util.StaleSignals.isManuallyTagged(sig))
            ) continue
            val fadeAlpha = com.meidaswell.signalradar.util.StaleSignals.fadeAlpha(now - sig.lastSeen, staleTimeoutMs)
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
                setOnMarkerClickListener { _, _ ->
                    selectedSignal = sig
                    droppedPin = null
                    true
                }
                alpha = fadeAlpha
            }
            dynamicOverlays.add(marker)
        }

        mapView.overlays.addAll(dynamicOverlays)
        mapView.invalidate()
    }

    val pendingNav by NavRequests.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingNav) {
        if (pendingNav != null) {
            NavRequests.consume()?.let { startNavigation(it) }
        }
    }

    // Navigation overlay: route line or offline direct line + destination pin
    LaunchedEffect(navDest, route, droppedPin) {
        mapView.overlays.removeAll(navOverlays)
        navOverlays.clear()
        val dest = navDest
        if (dest != null) {
            val r = route
            val loc = location
            val line = Polyline(mapView).apply {
                if (r != null && r.points.isNotEmpty()) {
                    setPoints(r.points.map { GeoPoint(it.lat, it.lon) })
                    outlinePaint.color = 0xFF2979FF.toInt()
                    outlinePaint.strokeWidth = 14f
                } else if (loc != null) {
                    setPoints(listOf(GeoPoint(loc.latitude, loc.longitude), GeoPoint(dest.lat, dest.lon)))
                    outlinePaint.color = 0xFF00E5FF.toInt()
                    outlinePaint.strokeWidth = 8f
                    outlinePaint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(24f, 16f), 0f)
                }
            }
            navOverlays.add(line)
            navOverlays.add(Marker(mapView).apply {
                position = GeoPoint(dest.lat, dest.lon)
                title = dest.label
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
        }
        val pin = droppedPin
        if (pin != null) {
            navOverlays.add(Marker(mapView).apply {
                position = GeoPoint(pin.lat, pin.lon)
                title = pin.label
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            })
        }
        mapView.overlays.addAll(navOverlays)
        mapView.invalidate()
    }

    // Step advance, follow camera, off-route reroute, offline line refresh
    LaunchedEffect(location, navDest, route) {
        val dest = navDest ?: return@LaunchedEffect
        val loc = location ?: return@LaunchedEffect
        val r = route
        if (r != null && r.steps.isNotEmpty()) {
            // advance past maneuvers we've reached
            while (stepIndex < r.steps.size - 1) {
                val next = r.steps[stepIndex + 1]
                val d = Geo.distance(loc.latitude, loc.longitude, next.location.lat, next.location.lon)
                if (d < 30f) stepIndex++ else break
            }
            // off-route check
            val minD = r.points.minOfOrNull { Geo.distance(loc.latitude, loc.longitude, it.lat, it.lon) } ?: 0f
            val now = System.currentTimeMillis()
            if (minD > 80f) {
                if (offRouteSince == 0L) offRouteSince = now
                if (now - offRouteSince > 6000L && now - lastRouteAt > 15000L && !routeLoading) {
                    lastRouteAt = now
                    scope.launch {
                        val nr = OsrmRouter.route(loc.latitude, loc.longitude, dest.lat, dest.lon)
                        if (nr != null && navDest?.requestId == dest.requestId) {
                            route = nr
                            stepIndex = 0
                        }
                        offRouteSince = 0L
                    }
                }
            } else offRouteSince = 0L
        } else if (offline || r == null) {
            navOverlays.filterIsInstance<Polyline>().firstOrNull()?.setPoints(
                listOf(GeoPoint(loc.latitude, loc.longitude), GeoPoint(dest.lat, dest.lon))
            )
        }
        if (follow) {
            mapView.controller.setZoom(17.0)
            mapView.controller.animateTo(GeoPoint(loc.latitude, loc.longitude))
            val h = if (loc.hasBearing() && loc.speed > 1f) loc.bearing else heading
            mapView.mapOrientation = if (headingUp && speed > 1f) -h else 0f
        }
        mapView.invalidate()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize()
        )

        if (navDest == null) Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
          // v1.6.1: scrollable so the chips never overlap or clip on a narrow S9+ portrait screen
          Row(
              modifier = Modifier.horizontalScroll(rememberScrollState()),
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
            FilterChip(
                selected = searchOpen,
                onClick = { searchOpen = !searchOpen; if (!searchOpen) searchResults = emptyList() },
                label = { Text("Search") }
            )
            FilterChip(
                selected = mapActiveOnly,
                onClick = { mapActiveOverride = !mapActiveOnly },
                label = { Text(if (mapActiveOnly) "Active" else "All history") }
            )
            if (!mapActiveOnly) {
                FilterChip(
                    selected = false,
                    onClick = { mapActiveOverride = true },
                    label = { Text("Clear stale") }
                )
            }
            ScanPowerChip()
          }
          if (searchOpen) {
            OutlinedTextField(
                value = searchText,
                onValueChange = { searchText = it },
                placeholder = { Text("Search address or place…") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().background(Color(0xDD0E141B), RoundedCornerShape(8.dp))
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    if (searchText.isNotBlank()) {
                        searching = true
                        scope.launch {
                            searchResults = OsrmRouter.search(searchText.trim(), location?.latitude, location?.longitude)
                            searching = false
                        }
                    }
                }) { Text(if (searching) "Searching…" else "Go") }
            }
            searchResults.forEach { place ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        droppedPin = NavTarget(place.lat, place.lon, place.name.substringBefore(","))
                        mapView.controller.animateTo(GeoPoint(place.lat, place.lon))
                        searchOpen = false
                        searchResults = emptyList()
                    },
                    colors = CardDefaults.cardColors(containerColor = Color(0xEE0E141B))
                ) {
                    Text(place.name, modifier = Modifier.padding(10.dp), maxLines = 2, color = Color.White)
                }
            }
            if (!searching && searchText.isNotBlank() && searchResults.isEmpty()) {
                Text("No results yet. Tap Go (needs internet).", color = Color.White, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
            }
          }
        }

        if (navDest == null) FloatingActionButton(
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

        // Police detection indicator stays visible on the map while navigating
        if (policeMode && navDest == null) {
            val p = policeDetections.firstOrNull()
            Text(
                text = if (p == null) "POLICE MODE · CLEAR" else "POLICE DETECTED · " + OsrmRouter.formatMiles(p.distanceM) + " · " + p.confidence + "%" + (p.motionTag?.let { " · " + it } ?: ""),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .background(if (p == null) Color(0xDD0D2A5C) else Color(0xDDB71C1C), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        // Selected signal card
        val sel = selectedSignal
        if (sel != null && navDest == null) {
            val lat = sel.estLat
            val lon = sel.estLon
            Card(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF20E141B))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            categoryIcon(DeviceCategory.fromCode(sel.category), sel),
                            contentDescription = null,
                            tint = if (sel.isEmergency) Color(resolveEmergencySubtype(sel).colorArgb) else Color(sel.color)
                        )
                        Text(sel.label ?: sel.name ?: sel.address, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        TextButton(onClick = { selectedSignal = null }) { Text("Close") }
                    }
                    val loc = location
                    val dist = if (loc != null && lat != null && lon != null) Geo.distance(loc.latitude, loc.longitude, lat, lon).toDouble() else null
                    Text(
                        DeviceCategory.fromCode(sel.category).label + (sel.emergencySubtag?.let { " · $it" } ?: "") +
                            (dist?.let { " · " + OsrmRouter.formatMiles(it) } ?: "") +
                            (sel.licensePlate?.takeIf { it.isNotBlank() }?.let { " · PLATE: $it" } ?: ""),
                        color = Color(0xFFB0BEC5)
                    )
                    SignalBadges(sel, showReasons = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(
                            enabled = lat != null && lon != null,
                            onClick = {
                                if (lat != null && lon != null) startNavigation(NavTarget(lat, lon, sel.label ?: sel.name ?: sel.address, sel.id))
                            }
                        ) { Text("Get Directions") }
                        OutlinedButton(onClick = { editingSignal = sel; selectedSignal = null }) { Text("Tag / Edit") }
                        if (lat != null && lon != null) {
                            TextButton(onClick = { openExternalMaps(lat, lon) }) { Text("Maps ↗") }
                        }
                    }
                }
            }
        }

        // Dropped pin / search result card
        val pin = droppedPin
        if (pin != null && navDest == null && selectedSignal == null) {
            Card(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF20E141B))
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(pin.label, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 2)
                        TextButton(onClick = { droppedPin = null }) { Text("Close") }
                    }
                    val loc = location
                    if (loc != null) {
                        Text(OsrmRouter.formatMiles(Geo.distance(loc.latitude, loc.longitude, pin.lat, pin.lon).toDouble()) + " away", color = Color(0xFFB0BEC5))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { startNavigation(pin) }) { Text("Get Directions") }
                        TextButton(onClick = { openExternalMaps(pin.lat, pin.lon) }) { Text("Maps ↗") }
                    }
                }
            }
        }

        // Active navigation UI
        val dest = navDest
        if (dest != null) {
            val loc = location
            val r = route
            val straight = if (loc != null) Geo.distance(loc.latitude, loc.longitude, dest.lat, dest.lon).toDouble() else null
            // Top banner
            Card(
                modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF20B2A5C))
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (r != null && r.steps.isNotEmpty()) {
                        val idx = (stepIndex + 1).coerceAtMost(r.steps.size - 1)
                        val step = r.steps[idx]
                        val dTo = if (loc != null) Geo.distance(loc.latitude, loc.longitude, step.location.lat, step.location.lon).toDouble() else step.distanceMeters
                        Text(OsrmRouter.maneuverArrow(step.maneuver, step.modifier), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        Column(Modifier.weight(1f)) {
                            Text(step.instruction, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 2)
                            Text("in " + OsrmRouter.formatMiles(dTo), color = Color(0xFFBBDEFB))
                        }
                    } else {
                        Text(if (routeLoading) "…" else "➤", color = Color(0xFF00E5FF), fontSize = 32.sp)
                        Column(Modifier.weight(1f)) {
                            val bearing = if (loc != null) Geo.bearing(loc.latitude, loc.longitude, dest.lat, dest.lon) else 0f
                            Text(
                                if (routeLoading) "Finding route…" else "Offline direct guidance · " +
                                    (straight?.let { OsrmRouter.formatMiles(it) } ?: "waiting for GPS") + " · " + OsrmRouter.compass(bearing),
                                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp
                            )
                            Text("Toward " + dest.label, color = Color(0xFFBBDEFB), maxLines = 1)
                        }
                    }
                    if (offline && !routeLoading) {
                        TextButton(onClick = { startNavigation(dest.copy(requestId = System.currentTimeMillis())) }) { Text("Retry") }
                    }
                }
            }

            if (policeMode) {
                val p = policeDetections.firstOrNull()
                Text(
                    text = if (p == null) "POLICE MODE · CLEAR" else "POLICE DETECTED · " + OsrmRouter.formatMiles(p.distanceM) + (p.motionTag?.let { " · " + it } ?: ""),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(10.dp)
                        .background(if (p == null) Color(0xDD0D2A5C) else Color(0xDDB71C1C), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (!follow) {
                Button(
                    onClick = { follow = true },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 110.dp, end = 12.dp)
                ) { Text("Recenter") }
            }

            // Bottom bar
            Card(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF20E141B))
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // v1.6.1: remaining distance/ETA from the route polyline ahead of the current position
                    // v1.6.2: forward-progress tracking so loops / out-and-back routes stay on the current pass
                    val progress = if (r != null && loc != null && r.points.size >= 2) {
                        val rp = com.meidaswell.signalradar.nav.RouteProgress
                        val key = rp.routeKey(r.points)
                        val (res, along) = rp.remaining(
                            r.points, loc.latitude, loc.longitude, r.distanceMeters, r.durationSeconds,
                            routeAlong[0].takeIf { !it.isNaN() && routeAlongKey[0] == key }, key.takeIf { routeAlongKey[0] == key }
                        )
                        routeAlong[0] = along ?: Double.NaN
                        routeAlongKey[0] = key
                        res
                    } else null
                    val remaining = progress?.remainingMeters ?: straight
                    val etaSec = if (progress != null && r != null && r.durationSeconds > 0) progress.remainingSeconds else null
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(etaSec?.let { OsrmRouter.formatMinutes(it) } ?: "--", color = Color(0xFF39FF14), fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text(remaining?.let { OsrmRouter.formatMiles(it) } ?: "--", color = Color.White, fontSize = 18.sp)
                        Text(dest.label, color = Color(0xFFB0BEC5), maxLines = 1, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = headingUp, onClick = { headingUp = !headingUp }, label = { Text(if (headingUp) "Heading-up" else "North-up") })
                        TextButton(onClick = { openExternalMaps(dest.lat, dest.lon) }) { Text("Maps ↗") }
                        Button(
                            onClick = { endNavigation() },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD50000), contentColor = Color.White)
                        ) { Text("End", fontWeight = FontWeight.Bold) }
                    }
                }
            }

            // Arrived
            if (straight != null && straight < 30.0) {
                Text(
                    "Arrived at " + dest.label,
                    color = Color.White, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center).background(Color(0xDD1B5E20), RoundedCornerShape(10.dp)).padding(14.dp)
                )
            }
        }
    }

    editingSignal?.let { sig ->
        SignalLabelDialog(
            signal = sig,
            viewModel = viewModel,
            onDismiss = { editingSignal = null },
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
                editingSignal = null
            }
        )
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

package com.meidaswell.signalradar.scan

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.meidaswell.signalradar.MainActivity
import com.meidaswell.signalradar.R
import com.meidaswell.signalradar.SignalRadarApp
import com.meidaswell.signalradar.alert.AlertEngine
import com.meidaswell.signalradar.data.AppDatabase
import com.meidaswell.signalradar.data.Repository
import com.meidaswell.signalradar.data.manufacturerName
import com.meidaswell.signalradar.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException

class ScanService : LifecycleService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var repository: Repository
    private lateinit var settings: Settings
    private lateinit var alertEngine: AlertEngine

    private var bluetoothManager: BluetoothManager? = null
    private var bleScanner: BluetoothLeScanner? = null
    private var bleCallback: ScanCallback? = null
    private var bleScanning = false
    private val lastBleWriteAt = HashMap<String, Long>()

    private var wifiManager: WifiManager? = null
    private var wifiReceiver: BroadcastReceiver? = null
    private var wifiReceiverRegistered = false
    private var lastWifiRecordAt = 0L

    private var locationManager: LocationManager? = null
    private var locationListener: LocationListener? = null

    private var scanningStarted = false
    /** v1.6.2: every loop/coroutine started by the service, so Stop can cancel them all. */
    private val scanJobs = mutableListOf<Job>()
    private val bleStartTimes = ArrayDeque<Long>()
    private var bleNextStartAllowedAt = 0L
    private var locationUpdatesActive = false
    private var pausedLocationApplied = false
    private var notificationManager: NotificationManager? = null

    override fun onCreate() {
        super.onCreate()
        repository = Repository(AppDatabase.getInstance(applicationContext))
        settings = Settings.getInstance(applicationContext)
        alertEngine = AlertEngine(applicationContext, repository)
        wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        bluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        notificationManager = getSystemService(NotificationManager::class.java)
        registerWifiReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            prefsScanWanted(false)
            ScanWatchdog.setScanPaused(this, false)
            stopEverything()
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_PAUSE) {
            startAsForeground()
            pauseScanning()
            return START_STICKY
        }
        if (intent?.action == ACTION_RESUME) {
            pausedScanning = false
            PowerStatus.setPaused(false)
            ScanWatchdog.setScanPaused(this, false)
        } else if (intent?.action == ACTION_START) {
            if (intent.getBooleanExtra(EXTRA_USER_START, false)) {
                // v1.6.2: the user tapped Start in the app: resume even if previously paused
                pausedScanning = false
                PowerStatus.setPaused(false)
                ScanWatchdog.setScanPaused(this, false)
            } else if (!pausedScanning && ScanWatchdog.scanPaused(this)) {
                // v1.6.2: automatic start (boot auto-start) while the user had paused: stay paused
                pausedScanning = true
                PowerStatus.setPaused(true)
            }
        } else if (!scanningStarted && ScanWatchdog.scanPaused(this)) {
            // v1.6.1: system restart (START_STICKY, null intent) after the user paused: stay paused
            pausedScanning = true
            PowerStatus.setPaused(true)
        }
        prefsScanWanted(true)

        startAsForeground()
        if (scanningStarted) applyPausedLocation()

        if (!scanningStarted) {
            scanningStarted = true
            // v1.6.2: Stop unregisters the Wi-Fi receiver; re-register if the service is started again
            registerWifiReceiver()
            pausedLocationApplied = false
            LiveState.setScanning(true)
            startLocationUpdates()
            if (pausedScanning) applyPausedLocation()
            startBleLoop()
            startWifiLoop()
            startMaintenanceLoop()
            startPoliceLoop()
            scanJobs.add(SurveillanceRunner(applicationContext).start(serviceScope))
            startPowerLoop()
            registerPowerReceiver()
            ScanWatchdog.schedule(applicationContext)
            scanJobs.add(serviceScope.launch {
                try {
                    repository.cleanupSightings(settings.keepDays.value)
                } catch (e: Exception) {
                    Log.w(TAG, "Initial sighting cleanup failed", e)
                }
            })
        }
        return START_STICKY
    }

    private fun startAsForeground() {
        val notification = buildScanNotification(LiveState.signals.value.size)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bothTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            try {
                ServiceCompat.startForeground(this, NOTIF_ID, notification, bothTypes)
                return
            } catch (e: Exception) {
                Log.w(TAG, "startForeground with location|connectedDevice failed", e)
            }
            try {
                ServiceCompat.startForeground(
                    this,
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                )
                return
            } catch (e: Exception) {
                Log.w(TAG, "startForeground with connectedDevice failed", e)
            }
            try {
                @Suppress("DEPRECATION")
                startForeground(NOTIF_ID, notification)
                return
            } catch (e: Exception) {
                Log.e(TAG, "startForeground fallback failed", e)
            }
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun buildScanNotification(count: Int): Notification {
        val paused = PowerStatus.paused.value
        fun svcPending(action: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, ScanService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val contentIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val mode = if (paused) "Paused" else PowerStatus.mode.value.label
        val temp = PowerStatus.tempC.value
        val police = LiveState.policeDetections.value.size
        val trackers = PowerStatus.trackerCount.value
        val summary = mode + (if (temp != null && PowerStatus.mode.value == PowerState.Mode.THERMAL) String.format(java.util.Locale.US, " %.1f°C", temp) else "") +
            " · " + count + " nearby · Police " + police + " · Tracker/Riding " + trackers
        return NotificationCompat.Builder(this, SignalRadarApp.CHANNEL_SCANNING)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle("Signal Radar · " + mode)
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent)
            .addAction(0, if (paused) "Resume" else "Pause", svcPending(if (paused) ACTION_RESUME else ACTION_PAUSE, 3))
            .addAction(0, "Stop", svcPending(ACTION_STOP, 2))
            .build()
    }

    private fun updateNotification() {
        try {
            notificationManager?.notify(NOTIF_ID, buildScanNotification(LiveState.signals.value.size))
        } catch (e: Exception) {
            Log.w(TAG, "Notification update failed", e)
        }
    }

    // -------------------- BLE --------------------

    /**
     * v1.6.2: one supervisor loop that re-evaluates every second, so Pause/Resume, parked/thermal
     * pulse and the return to full power take effect within ~1 s. (v1.6.1 slept up to 10 minutes
     * inside the full-power branch, so Resume after Pause, or entering parked pulse, could leave BLE
     * unchanged for up to 10 minutes.)
     * Android ignores BLE scans from an app that starts scanning more than 5 times in 30 s, so every
     * start goes through the [bleStartAllowed] budget.
     */
    private fun startBleLoop() {
        scanJobs.add(serviceScope.launch {
            while (isActive) {
                try {
                    bleTick()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    Log.w(TAG, "BLE permission error", e)
                } catch (e: Exception) {
                    Log.w(TAG, "BLE loop error", e)
                }
                delay(1_000)
            }
        })
    }

    private var bleScanStartedAt = 0L
    private var bleIdleUntil = 0L

    private fun bleTick() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!hasBleScanPermission()) return
        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            if (bleScanning) stopBleScan()
            return
        }
        if (pausedScanning) {
            if (bleScanning) stopBleScan()
            return
        }
        if (PowerStatus.mode.value.pulse) {
            // Parked / thermal pulse: low-power 10 s scan, then idle ~45 s
            if (bleScanning && !bleLowPower) stopBleScan()
            if (bleScanning) {
                if (now - bleScanStartedAt >= 10_000L) {
                    stopBleScan()
                    bleIdleUntil = now + 45_000L
                }
            } else if (now >= bleIdleUntil) {
                if (startBleScan(adapter, lowPower = true)) bleScanStartedAt = now
            }
            return
        }
        // Full power
        if (bleScanning && bleLowPower) stopBleScan()
        if (!bleScanning) {
            if (startBleScan(adapter)) bleScanStartedAt = now
        } else if (now - bleScanStartedAt >= BLE_RESTART_MS) {
            // periodic restart guards against silent scan stalls
            stopBleScan()
            if (startBleScan(adapter)) bleScanStartedAt = now
        }
    }

    /** Android throttles apps that call startScan more than 5 times in 30 s; stay at or below 4. */
    private fun bleStartAllowed(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now < bleNextStartAllowedAt) return false
        while (bleStartTimes.isNotEmpty() && now - bleStartTimes.first() > 30_000L) bleStartTimes.removeFirst()
        if (bleStartTimes.size >= 4) return false
        bleStartTimes.addLast(now)
        return true
    }

    private fun startBleScan(adapter: BluetoothAdapter, lowPower: Boolean = false): Boolean {
        if (bleScanning) return true
        if (!bleStartAllowed()) return false
        val scanner = try {
            adapter.bluetoothLeScanner
        } catch (e: SecurityException) {
            Log.w(TAG, "BLE scanner access denied", e)
            null
        } ?: return false

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                if (result != null) handleBleResult(result)
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "BLE scan failed: $errorCode")
                bleScanning = false
                // SCAN_FAILED_SCANNING_TOO_FREQUENTLY = 6: back off so we don't keep failing
                if (errorCode == 6) bleNextStartAllowedAt = android.os.SystemClock.elapsedRealtime() + 30_000L
            }
        }

        bleLowPower = lowPower
        val scanMode = if (lowPower) {
            ScanSettings.SCAN_MODE_LOW_POWER
        } else if (settings.batterySaver.value) {
            ScanSettings.SCAN_MODE_BALANCED
        } else {
            ScanSettings.SCAN_MODE_LOW_LATENCY
        }
        val scanSettings = ScanSettings.Builder()
            .setScanMode(scanMode)
            .setReportDelay(0L)
            .build()

        try {
            // A non-null (match-all) filter list keeps results flowing with the screen off on many devices
            scanner.startScan(listOf(ScanFilter.Builder().build()), scanSettings, callback)
            bleScanner = scanner
            bleCallback = callback
            bleScanning = true
        } catch (e: SecurityException) {
            Log.w(TAG, "BLE start denied", e)
        } catch (e: Exception) {
            Log.w(TAG, "BLE start failed", e)
        }
        return bleScanning
    }

    private fun stopBleScan() {
        val scanner = bleScanner
        val callback = bleCallback
        if (scanner != null && callback != null) {
            try {
                scanner.stopScan(callback)
            } catch (e: SecurityException) {
                Log.w(TAG, "BLE stop denied", e)
            } catch (e: Exception) {
                Log.w(TAG, "BLE stop failed", e)
            }
        }
        bleScanner = null
        bleCallback = null
        bleScanning = false
        bleLowPower = false
    }

    private fun handleBleResult(result: ScanResult) {
        val device = result.device
        val address = try {
            device.address
        } catch (e: SecurityException) {
            return
        }
        if (address.isNullOrBlank()) return

        val name = result.scanRecord?.deviceName ?: try {
            device.name
        } catch (e: SecurityException) {
            null
        }

        val scanRecord = result.scanRecord
        val mfrSparse = scanRecord?.manufacturerSpecificData
        val mfrId: Int? = if (mfrSparse != null && mfrSparse.size() > 0) mfrSparse.keyAt(0) else null
        val mfrBytes: ByteArray? = if (mfrSparse != null && mfrSparse.size() > 0) mfrSparse.valueAt(0) else null
        val manufacturer = mfrId?.let { manufacturerName(it) }

        val serviceUuids: List<String> = scanRecord?.serviceUuids
            ?.mapNotNull { it?.uuid?.toString()?.uppercase() }
            ?: emptyList()

        // v1.5.0: full advertisement inspection for tracker signatures
        val tracker = try {
            val mfrMap = HashMap<Int, ByteArray>()
            if (mfrSparse != null) for (i in 0 until mfrSparse.size()) mfrMap[mfrSparse.keyAt(i)] = mfrSparse.valueAt(i)
            val svcMap = HashMap<Int, ByteArray>()
            scanRecord?.serviceData?.forEach { (uuid, bytes) ->
                val s16 = com.meidaswell.signalradar.classify.TrackerDetector.shortUuid(uuid.uuid.toString())
                if (s16 != null && bytes != null) svcMap[s16] = bytes
            }
            val uuidSet = serviceUuids.mapNotNull { com.meidaswell.signalradar.classify.TrackerDetector.shortUuid(it) }.toSet()
            com.meidaswell.signalradar.classify.TrackerDetector.detect(mfrMap, svcMap, uuidSet)
        } catch (e: Exception) {
            null
        }

        val btClass = try {
            device.bluetoothClass
        } catch (_: SecurityException) {
            null
        }
        val majorClass = btClass?.majorDeviceClass
        val deviceClass = btClass?.deviceClass

        val rssi = result.rssi
        val id = Repository.signalId("BLE", address)
        // v1.7.0: smoothed RSSI uses every advertisement, not only DB writes
        com.meidaswell.signalradar.classify.DetectionRegistry.recordRssi(id, rssi, System.currentTimeMillis())
        val fingerprint = try {
            com.meidaswell.signalradar.classify.BleFingerprint.build(scanRecord?.bytes)
        } catch (e: Exception) {
            null
        }
        val emergencyOnly = settings.emergencyOnlyMode.value
        if (!emergencyOnly) {
            LiveState.markSeen(id, rssi)
        }
        // Throttle DB writes: busy areas can deliver dozens of adverts per second.
        val nowMs = System.currentTimeMillis()
        val lastWrite = lastBleWriteAt[id] ?: 0L
        if (nowMs - lastWrite < BLE_DB_THROTTLE_MS) return
        lastBleWriteAt[id] = nowMs
        if (lastBleWriteAt.size > 5000) lastBleWriteAt.entries.removeIf { nowMs - it.value > 60_000L }
        serviceScope.launch {
            try {
                val recorded = repository.recordSighting(
                    type = "BLE",
                    address = address,
                    name = name,
                    manufacturer = manufacturer,
                    rssi = rssi,
                    location = LocationTracker.location.value,
                    manufacturerId = mfrId,
                    manufacturerData = mfrBytes,
                    serviceUuids = serviceUuids,
                    bluetoothMajorClass = majorClass,
                    bluetoothDeviceClass = deviceClass,
                    emergencyOnly = emergencyOnly,
                    tracker = tracker,
                    fingerprint = fingerprint,
                    signatures = com.meidaswell.signalradar.classify.PassiveSignatures.detect(
                        type = "BLE",
                        name = name,
                        manufacturer = manufacturer,
                        companyIds = fingerprint?.companyIds ?: emptySet(),
                        serviceUuids16 = fingerprint?.serviceUuids16 ?: emptySet(),
                        serviceDataUuids16 = fingerprint?.serviceDataUuids16 ?: emptySet()
                    )
                )
                if (emergencyOnly && recorded) {
                    LiveState.markSeen(id, rssi)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Recording BLE sighting failed", e)
            }
        }
    }

    // -------------------- Wi-Fi --------------------

    private fun registerWifiReceiver() {
        if (wifiReceiverRegistered) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                    recordWifiResults(force = false)
                }
            }
        }
        val filter = IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
        try {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            wifiReceiver = receiver
            wifiReceiverRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Wi-Fi receiver registration failed", e)
        }
    }

    private fun startWifiLoop() {
        scanJobs.add(serviceScope.launch {
            while (isActive) {
                try {
                    val wm = if (pausedScanning) null else wifiManager
                    if (wm != null) {
                        val scanStart = System.currentTimeMillis()
                        val started = try {
                            wm.startScan()
                        } catch (e: SecurityException) {
                            Log.w(TAG, "Wi-Fi startScan denied", e)
                            false
                        } catch (e: Exception) {
                            false
                        }
                        if (!started) {
                            recordWifiResults(force = true)
                        } else {
                            delay(1500)
                            if (lastWifiRecordAt < scanStart) {
                                recordWifiResults(force = true)
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Wi-Fi loop error", e)
                }
                val base = settings.scanIntervalSec.value.coerceAtLeast(30) * 1000L
                // Parked / thermal pulse: slower Wi-Fi cadence
                delay(if (pausedScanning) 10_000L else if (PowerStatus.mode.value.pulse) base * 3 else base)
            }
        })
    }

    private fun recordWifiResults(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastWifiRecordAt < 1000L) return
        lastWifiRecordAt = now

        val wm = wifiManager ?: return
        val results = try {
            wm.scanResults
        } catch (e: SecurityException) {
            Log.w(TAG, "Wi-Fi results denied", e)
            return
        } catch (e: Exception) {
            Log.w(TAG, "Wi-Fi results unavailable", e)
            return
        }
        if (results == null) return
        if (pausedScanning) return

        serviceScope.launch {
            for (scanResult in results) {
                val bssid = scanResult.BSSID
                if (bssid.isNullOrBlank()) continue
                val ssid = scanResult.SSID
                val name = if (ssid.isNullOrBlank() || ssid == "<unknown ssid>") null else ssid
                val rssi = scanResult.level
                val id = Repository.signalId("WIFI", bssid)
                val freq = scanResult.frequency
                com.meidaswell.signalradar.classify.DetectionRegistry.recordRssi(id, rssi, now)
                val emergencyOnly = settings.emergencyOnlyMode.value
                if (!emergencyOnly) {
                    LiveState.markSeen(id, rssi)
                }
                try {
                    val recorded = repository.recordSighting(
                        type = "WIFI",
                        address = bssid,
                        name = name,
                        manufacturer = null,
                        rssi = rssi,
                        location = LocationTracker.location.value,
                        emergencyOnly = emergencyOnly,
                        signatures = com.meidaswell.signalradar.classify.PassiveSignatures.detect(
                            type = "WIFI", name = name, manufacturer = null
                        ),
                        wifiFreqMhz = freq.takeIf { it > 0 }
                    )
                    if (emergencyOnly && recorded) {
                        LiveState.markSeen(id, rssi)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Recording Wi-Fi sighting failed", e)
                }
            }
        }
    }

    // -------------------- Location --------------------

    @android.annotation.SuppressLint("MissingPermission") // guarded by hasLocationPermission()
    private fun applyLocationRate(pulse: Boolean) {
        if (pausedScanning) return // v1.6.2: location stays off while paused
        if (pulse == locationPulse) return
        val listener = locationListener ?: return
        val lm = locationManager ?: return
        locationPulse = pulse
        try { lm.removeUpdates(listener) } catch (_: Exception) {}
        val interval = if (pulse) 15_000L else 2_000L
        if (!hasLocationPermission()) return
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, interval, 0f, listener, Looper.getMainLooper()) } catch (_: SecurityException) {} catch (_: Exception) {}
        try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, interval, 0f, listener, Looper.getMainLooper()) } catch (_: SecurityException) {} catch (_: Exception) {}
    }

    @android.annotation.SuppressLint("MissingPermission") // guarded by hasLocationPermission()
    private fun startLocationUpdates() {
        if (!hasLocationPermission()) {
            Log.w(TAG, "No location permission; skipping location updates")
            return
        }
        val lm = locationManager ?: return
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                LocationTracker.onLocation(location)
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            }

            override fun onProviderEnabled(provider: String) {
            }

            override fun onProviderDisabled(provider: String) {
            }
        }
        locationListener = listener
        locationUpdatesActive = true
        locationPulse = false

        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 0f, listener, Looper.getMainLooper())
        } catch (e: SecurityException) {
            Log.w(TAG, "GPS provider permission denied", e)
        } catch (e: Exception) {
            Log.w(TAG, "GPS provider unavailable", e)
        }

        try {
            lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 2000L, 0f, listener, Looper.getMainLooper())
        } catch (e: SecurityException) {
            Log.w(TAG, "Network provider permission denied", e)
        } catch (e: Exception) {
            Log.w(TAG, "Network provider unavailable", e)
        }

        try {
            if (!hasLocationPermission()) return
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (last != null) LocationTracker.onLocation(last)
        } catch (e: Exception) {
            Log.w(TAG, "Last known location unavailable", e)
        }
    }

    // -------------------- Maintenance --------------------

    private val beeper = com.meidaswell.signalradar.alert.ProximityBeeper()
    private val autoTaggedIds = mutableSetOf<String>()
    private val correlator = com.meidaswell.signalradar.classify.SignalCorrelator()
    private val policeRssiHistory = HashMap<String, ArrayDeque<Pair<Long, Int>>>()

    private val policeDistHistory = HashMap<String, ArrayDeque<Pair<Long, Float>>>()

    /** Smoothed RSSI trend: avg of latest ~3 samples minus avg of earliest ~3 samples in the last 15 s. Positive = getting stronger. */
    private fun rssiTrend(id: String, rssi: Int, now: Long): Float {
        val q = policeRssiHistory.getOrPut(id) { ArrayDeque() }
        q.addLast(now to rssi)
        while (q.isNotEmpty() && now - q.first().first > 15_000L) q.removeFirst()
        if (q.size < 4) return 0f
        val list = q.toList()
        val k = minOf(3, list.size / 2)
        val early = list.take(k).map { it.second }.average()
        val late = list.takeLast(k).map { it.second }.average()
        return (late - early).toFloat()
    }

    /** true if GPS distance to the signal's estimated position is closing over recent samples. */
    private fun gpsClosing(id: String, d: Float, now: Long): Boolean {
        val q = policeDistHistory.getOrPut(id) { ArrayDeque() }
        q.addLast(now to d)
        while (q.isNotEmpty() && now - q.first().first > 15_000L) q.removeFirst()
        if (q.size < 2) return false
        return d < q.first().second - 5f
    }

    /**
     * Beep only when converging:
     *  1) user moving (>= ~3 mph) AND signal ahead (within ±65°) AND GPS distance closing, OR
     *  2) signal actively approaching: smoothed RSSI up by >= 5 dBm over the last ~15 s.
     * Both stationary with flat/weakening RSSI, or moving apart / already passed: silent.
     */
    private fun shouldBeepFor(
        s: com.meidaswell.signalradar.data.SignalEntity,
        trend: Float,
        now: Long
    ): Boolean {
        val approaching = trend >= 5f
        val loc = com.meidaswell.signalradar.scan.LocationTracker.location.value
        val speed = com.meidaswell.signalradar.scan.LocationTracker.speed.value
        val moving = speed >= 1.34f // ~3 mph
        val lat = s.estLat
        val lon = s.estLon
        if (loc != null && moving && lat != null && lon != null) {
            val d = com.meidaswell.signalradar.util.Geo.distance(loc.latitude, loc.longitude, lat, lon)
            val bearingTo = com.meidaswell.signalradar.util.Geo.bearing(loc.latitude, loc.longitude, lat, lon)
            val delta = com.meidaswell.signalradar.util.Geo.angularDifference(bearingTo, com.meidaswell.signalradar.scan.LocationTracker.bearing.value)
            val closing = gpsClosing(s.id, d, now)
            if (delta <= 65f && closing && trend >= -2f) return true
            if (d < 20f && delta <= 90f && trend >= 3f) return true
        }
        return approaching
    }

    private fun startPoliceLoop() {
        scanJobs.add(serviceScope.launch {
            while (isActive) {
                delay(250)
                try {
                    runPoliceDetection()
                } catch (e: Exception) {
                    Log.w(TAG, "Police detection cycle failed", e)
                }
            }
        })
    }

    private suspend fun runPoliceDetection() {
        if (!settings.policeMode.value) {
            beeper.stop()
            if (LiveState.policeDetections.value.isNotEmpty()) LiveState.setPoliceDetections(emptyList())
            return
        }
        val threshold = settings.policeConfidenceThreshold.value
        val minSightings = settings.policeMinSightings.value
        val now = System.currentTimeMillis()
        val liveNow = LiveState.signals.value.filterValues { now - it.lastSeen <= 12_000L }
        val detections = mutableListOf<com.meidaswell.signalradar.scan.PoliceDetection>()
        val beepCandidates = mutableListOf<com.meidaswell.signalradar.scan.PoliceDetection>()
        for ((id, liveSig) in liveNow) {
            val s = repository.signalDao.getById(id) ?: continue
            val engine = com.meidaswell.signalradar.classify.PoliceDetectionEngine
            var base = engine.assess(s)
            if (base.isPoliceTarget && base.tier == com.meidaswell.signalradar.classify.PoliceMatchTier.FLEET_ROUTER &&
                engine.isGenericFleet(s)
            ) {
                val by = fleetCorroboration(s, liveNow.keys)
                if (by != null) base = engine.corroboratedFleet(base, by)
            }
            val a = engine.confirmAssessment(s, base, threshold, minSightings) ?: continue
            detections.add(
                com.meidaswell.signalradar.scan.PoliceDetection(
                    signalId = id,
                    label = s.label ?: s.name ?: s.address,
                    reason = a.reason,
                    confidence = a.confidence,
                    distanceM = com.meidaswell.signalradar.util.Geo.rssiToDistance(liveSig.rssi, s.type),
                    rssi = liveSig.rssi
                )
            )
            val trend = rssiTrend(id, liveSig.rssi, now)
            val travel = travelAdjustment(s, a.confidence, trend)
            detections[detections.size - 1] = detections.last().copy(
                confidence = travel.confidence,
                motionTag = travel.relation.tag
            )
            if (!travel.suppressBeep && shouldBeepFor(s, trend, now)) beepCandidates.add(detections.last())
            if (settings.policeAutoTag.value && id !in autoTaggedIds &&
                s.label.isNullOrBlank() && !s.manualCategory && s.tagGroup == null &&
                s.notes?.contains(com.meidaswell.signalradar.audit.SelfAuditEngine.STATIONARY_NOTE) != true
            ) {
                autoTaggedIds.add(id)
                val subtag = if (a.tier == com.meidaswell.signalradar.classify.PoliceMatchTier.SCANNER_RADIO) "Scanner / Radio" else "Police"
                val prefix = if (subtag == "Police") "Police Vehicle" else "Police Scanner / Radio"
                val src = a.sourceLabel?.let { " ($it)" } ?: ""
                val note = "Auto-tagged by Police Detection Mode: ${a.reason}, ${a.confidence}% confidence"
                val notes = if (s.notes.isNullOrBlank()) note else s.notes + "\n" + note
                repository.locked { repository.signalDao.autoTagPolice(id, prefix + src, subtag, notes) }
            }
        }
        if (detections.isNotEmpty()) {
            try {
                val liveAll = LiveState.signals.value
                    .filterValues { now - it.lastSeen <= 12_000L }
                    .mapValues { com.meidaswell.signalradar.classify.SignalCorrelator.Pair2(it.value.rssi, it.value.lastSeen) }
                val ents = HashMap<String, com.meidaswell.signalradar.data.SignalEntity>()
                for (id in liveAll.keys) repository.signalDao.getById(id)?.let { ents[id] = it }
                val policeRssi = detections.associate { it.signalId to it.rssi }
                val loc = com.meidaswell.signalradar.scan.LocationTracker.location.value
                val updates = correlator.observe(
                    policeRssi, liveAll, ents, loc?.latitude, loc?.longitude, now,
                    settings.correlationMinCoSightings.value
                )
                for ((child, parent, conf) in updates) {
                    val ch = ents[child] ?: continue
                    if (conf >= 60 && conf >= ch.linkConfidence) {
                        repository.locked { repository.signalDao.setLink(child, parent, conf) }
                    } else if (ch.linkedParentId == null && conf > ch.linkConfidence) {
                        repository.locked { repository.signalDao.setLink(child, null, conf) }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Correlation failed", e)
            }
        }
        // v1.6.2: drop trend histories for signals no longer seen (unbounded growth over long drives)
        policeRssiHistory.entries.removeIf { (id, q) -> !liveNow.containsKey(id) && (q.isEmpty() || now - q.last().first > 60_000L) }
        policeDistHistory.entries.removeIf { (id, q) -> !liveNow.containsKey(id) && (q.isEmpty() || now - q.last().first > 60_000L) }
        if (autoTaggedIds.size > 5000) autoTaggedIds.retainAll(liveNow.keys)

        val sorted = detections.sortedBy { it.distanceM }
        LiveState.setPoliceDetections(sorted)
        val closest = beepCandidates.minByOrNull { it.distanceM }
        if (settings.policeBeepAudio.value && closest != null) {
            beeper.update(closest.distanceM, closest.rssi, now)
        } else {
            beeper.stop()
        }
    }

    /** Direction-of-Travel Filtering: relative bearing vs driving heading plus RSSI trend. */
    private fun travelAdjustment(
        s: com.meidaswell.signalradar.data.SignalEntity,
        baseConfidence: Int,
        trend: Float
    ): com.meidaswell.signalradar.classify.TravelAdjustment {
        val td = com.meidaswell.signalradar.classify.TravelDirection
        val loc = com.meidaswell.signalradar.scan.LocationTracker.location.value
        val speed = com.meidaswell.signalradar.scan.LocationTracker.speed.value
        val lat = s.estLat
        val lon = s.estLon
        var rel: Float? = null
        if (loc != null && lat != null && lon != null) {
            val bearingTo = com.meidaswell.signalradar.util.Geo.bearing(loc.latitude, loc.longitude, lat, lon)
            val heading = if (loc.hasBearing() && speed > 1f) loc.bearing
                else com.meidaswell.signalradar.scan.LocationTracker.bearing.value
            var d = bearingTo - heading
            while (d > 180f) d -= 360f
            while (d < -180f) d += 360f
            rel = d
        }
        val relation = td.classify(settings.policeTravelFilter.value, speed, rel, trend)
        return td.adjust(baseConfidence, relation)
    }

    /**
     * v1.4.1: a generic fleet router (e.g. Cradlepoint) is only treated as police when corroborated by
     * a correlated police device (saved link with >= 60% link confidence, which needs the strict
     * repeated co-sighting rule) or a police device live right now at a similar signal strength
     * (within 12 dBm). Explicit law-enforcement names and manual Police tags are already handled
     * by PoliceDetectionEngine.assess before the fleet check.
     */
    private val fleetCoSightings = com.meidaswell.signalradar.classify.FleetCoSightings()

    private suspend fun fleetCorroboration(s: com.meidaswell.signalradar.data.SignalEntity, liveIds: Set<String>): String? {
        val engine = com.meidaswell.signalradar.classify.PoliceDetectionEngine
        val parentId = s.linkedParentId
        if (parentId != null && s.linkConfidence >= 60) {
            val parent = repository.signalDao.getById(parentId)
            if (parent != null && engine.isCorroboratingPoliceDevice(parent)) {
                return "linked " + (parent.label ?: parent.name ?: parent.address)
            }
        }
        // v1.6.1: live proximity alone needs >= 2 close co-sightings >= 8 s apart (within 12 dBm)
        val live = LiveState.signals.value
        val fleetLive = live[s.id]
        val fleetRssi = fleetLive?.rssi ?: s.lastRssi
        val policeNear = ArrayList<Pair<String, Int>>()
        val names = HashMap<String, String>()
        for (otherId in liveIds) {
            if (otherId == s.id) continue
            val otherLive = live[otherId] ?: continue
            val other = repository.signalDao.getById(otherId) ?: continue
            if (engine.isCorroboratingPoliceDevice(other)) {
                policeNear.add(otherId to otherLive.rssi)
                names[otherId] = other.label ?: other.name ?: other.address
            }
        }
        val confirmed = fleetCoSightings.observe(s.id, fleetRssi, policeNear, System.currentTimeMillis())
        if (confirmed != null) {
            // v1.6.2: remember the live corroboration as a saved link (>= 60), so Self-Audit, which only
            // sees saved links, does not later untag a Cradlepoint that was validly corroborated.
            if (s.linkedParentId == null || s.linkConfidence < 60) {
                repository.locked { repository.signalDao.setLink(s.id, confirmed, 60) }
            }
            return "co-located " + (names[confirmed] ?: confirmed) + " (repeated co-sightings)"
        }
        return null
    }

    private fun startMaintenanceLoop() {
        scanJobs.add(serviceScope.launch {
            while (isActive) {
                delay(5000)
                try {
                    LiveState.prune()
                    updateNotification()
                    alertEngine.evaluate()
                } catch (e: Exception) {
                    Log.w(TAG, "Maintenance cycle failed", e)
                }
            }
        })
        // v1.7.0: detection analysis (motion class, smoothed RSSI, vehicle clusters)
        scanJobs.add(serviceScope.launch(Dispatchers.Default) {
            delay(10_000L)
            while (isActive) {
                try {
                    if (!pausedScanning) com.meidaswell.signalradar.classify.DetectionAnalyzer.run(repository)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Detection analysis failed", e)
                }
                delay(30_000L)
            }
        })
        scanJobs.add(serviceScope.launch {
            while (isActive) {
                delay(60L * 60L * 1000L)
                try {
                    repository.cleanupSightings(settings.keepDays.value)
                } catch (e: Exception) {
                    Log.w(TAG, "Sighting cleanup failed", e)
                }
            }
        })
    }

    // -------------------- Lifecycle / helpers --------------------

    private fun stopEverything() {
        beeper.release()
        // v1.6.2: cancel every loop. Previously, if the service was started again before Android
        // destroyed it after Stop, the old loops kept running and new ones were added on top.
        for (j in scanJobs) j.cancel()
        scanJobs.clear()
        scanningStarted = false
        pausedScanning = false
        PowerStatus.setPaused(false)
        unregisterPowerReceiver()
        voiceAlerts?.shutdown()
        voiceAlerts = null
        LiveState.setScanning(false)
        LiveState.clear()
        stopBleScan()

        val listener = locationListener
        if (listener != null) {
            try {
                locationManager?.removeUpdates(listener)
            } catch (e: Exception) {
                Log.w(TAG, "Removing location updates failed", e)
            }
        }
        locationListener = null
        locationUpdatesActive = false
        locationPulse = false

        val receiver = wifiReceiver
        if (receiver != null && wifiReceiverRegistered) {
            try {
                unregisterReceiver(receiver)
            } catch (e: Exception) {
                Log.w(TAG, "Unregistering Wi-Fi receiver failed", e)
            }
        }
        wifiReceiver = null
        wifiReceiverRegistered = false

        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            Log.w(TAG, "stopForeground failed", e)
        }
    }

    override fun onDestroy() {
        beeper.release()
        stopEverything()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun hasBleScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            hasLocationPermission()
        }
    }

    // -------------------- v1.6.0 power / duty cycle / thermal / voice --------------------

    private val powerState = PowerState()
    private var pausedScanning = false
    private var bleLowPower = false
    private var locationPulse = false
    private var powerReceiver: BroadcastReceiver? = null
    private var voiceAlerts: VoiceAlerts? = null
    private var lastFix: Location? = null

    private fun prefsScanWanted(wanted: Boolean) {
        getSharedPreferences("signal_radar_runtime", MODE_PRIVATE).edit().putBoolean("scan_wanted", wanted).apply()
    }

    private fun pauseScanning() {
        pausedScanning = true
        PowerStatus.setPaused(true)
        ScanWatchdog.setScanPaused(this, true)
        stopBleScan()
        applyPausedLocation()
        updateNotification()
    }

    /**
     * v1.6.2: while paused, stop GPS/network location updates (they kept running every 2-15 s before).
     * On resume, start them again at the current duty-cycle rate.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun applyPausedLocation() {
        if (pausedScanning == pausedLocationApplied) return
        pausedLocationApplied = pausedScanning
        val lm = locationManager ?: return
        val listener = locationListener ?: return
        try { lm.removeUpdates(listener) } catch (_: Exception) {}
        locationUpdatesActive = false
        if (pausedScanning) return
        if (!hasLocationPermission()) return
        val interval = if (PowerStatus.mode.value.pulse) 15_000L else 2_000L
        locationPulse = PowerStatus.mode.value.pulse
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, interval, 0f, listener, Looper.getMainLooper()) } catch (_: Exception) {}
        try { lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, interval, 0f, listener, Looper.getMainLooper()) } catch (_: Exception) {}
        locationUpdatesActive = true
    }

    private fun readBattery(): Pair<Boolean, Float?> {
        return try {
            val i = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val plugged = (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            val t = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
            plugged to (if (t == Int.MIN_VALUE) null else t / 10f)
        } catch (e: Exception) {
            false to null
        }
    }

    private fun registerPowerReceiver() {
        if (powerReceiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == ACTION_RESUME) {
                    pausedScanning = false
                    PowerStatus.setPaused(false)
                }
                evaluatePower()
            }
        }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(ACTION_RESUME)
        }
        try {
            ContextCompat.registerReceiver(this, r, f, ContextCompat.RECEIVER_NOT_EXPORTED)
            powerReceiver = r
        } catch (e: Exception) {
            Log.w(TAG, "Power receiver registration failed", e)
        }
    }

    private fun unregisterPowerReceiver() {
        powerReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) {} }
        powerReceiver = null
    }

    private fun evaluatePower() {
        val now = System.currentTimeMillis()
        val loc = LocationTracker.location.value
        var moved = 0f
        val prev = lastFix
        if (loc != null && prev != null) moved = prev.distanceTo(loc)
        if (loc != null) lastFix = loc
        val (charging, temp) = readBattery()
        val mode = powerState.update(
            now = now,
            speedMps = LocationTracker.speed.value,
            movedM = moved,
            dutyEnabled = settings.dutyCycleEnabled.value,
            charging = charging,
            boostWhenPlugged = settings.boostWhenPlugged.value,
            tempC = temp,
            thermalGuardEnabled = settings.thermalGuard.value
        )
        val changed = mode != PowerStatus.mode.value
        PowerStatus.set(mode, temp, charging)
        applyLocationRate(mode.pulse)
        if (changed) {
            // wake BLE immediately when returning to full power
            if (!mode.pulse && bleLowPower) stopBleScan()
            updateNotification()
        }
    }

    private fun startPowerLoop() {
        if (voiceAlerts == null) voiceAlerts = VoiceAlerts(applicationContext)
        scanJobs.add(serviceScope.launch {
            while (isActive) {
                try {
                    applyPausedLocation()
                    evaluatePower()
                    if (!pausedScanning) voiceAlerts?.check(settings.spokenAlerts.value, repository)
                    val liveNow = LiveState.signals.value
                    val tNow = System.currentTimeMillis()
                    PowerStatus.setTrackerCount(
                        repository.signalDao.allSignalsOnce().count {
                            (it.trackerType != null || it.ridingAlong) && (tNow - it.lastSeen <= 120_000L || liveNow.containsKey(it.id))
                        }
                    )
                    updateNotification()
                } catch (e: Exception) {
                    Log.w(TAG, "Power/voice cycle failed", e)
                }
                delay(5_000L)
            }
        })
    }

    companion object {
        private const val BLE_DB_THROTTLE_MS = 3_000L
        private const val TAG = "ScanService"
        const val ACTION_START = "com.meidaswell.signalradar.action.START"
        /** v1.6.2: set by the in-app Start button (not by boot / watchdog). */
        const val EXTRA_USER_START = "com.meidaswell.signalradar.extra.USER_START"
        const val ACTION_STOP = "com.meidaswell.signalradar.action.STOP"
        const val ACTION_PAUSE = "com.meidaswell.signalradar.action.PAUSE"
        const val ACTION_RESUME = "com.meidaswell.signalradar.action.RESUME"
        const val NOTIF_ID = 1001
        private const val BLE_RESTART_MS = 10L * 60L * 1000L
    }
}

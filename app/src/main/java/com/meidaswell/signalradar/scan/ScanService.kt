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
            stopEverything()
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground()

        if (!scanningStarted) {
            scanningStarted = true
            LiveState.setScanning(true)
            startLocationUpdates()
            startBleLoop()
            startWifiLoop()
            startMaintenanceLoop()
            serviceScope.launch {
                try {
                    repository.cleanupSightings(settings.keepDays.value)
                } catch (e: Exception) {
                    Log.w(TAG, "Initial sighting cleanup failed", e)
                }
            }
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
        val stopIntent = Intent(this, ScanService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val contentIntent = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, SignalRadarApp.CHANNEL_SCANNING)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle("Signal Radar")
            .setContentText("Scanning — $count signals nearby")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentIntent)
            .addAction(0, "Stop", stopPending)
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

    private fun startBleLoop() {
        serviceScope.launch {
            while (isActive) {
                try {
                    if (!hasBleScanPermission()) {
                        delay(15_000)
                        continue
                    }
                    val adapter = bluetoothManager?.adapter
                    if (adapter == null || !adapter.isEnabled) {
                        delay(15_000)
                        continue
                    }
                    if (!bleScanning) {
                        startBleScan(adapter)
                    }
                    delay(BLE_RESTART_MS)
                    if (adapter.isEnabled) {
                        stopBleScan()
                        startBleScan(adapter)
                    }
                } catch (e: SecurityException) {
                    Log.w(TAG, "BLE permission error", e)
                    delay(15_000)
                } catch (e: Exception) {
                    Log.w(TAG, "BLE loop error", e)
                    delay(15_000)
                }
            }
        }
    }

    private fun startBleScan(adapter: BluetoothAdapter) {
        if (bleScanning) return
        val scanner = try {
            adapter.bluetoothLeScanner
        } catch (e: SecurityException) {
            Log.w(TAG, "BLE scanner access denied", e)
            null
        } ?: return

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult?) {
                if (result != null) handleBleResult(result)
            }

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "BLE scan failed: $errorCode")
                bleScanning = false
            }
        }

        val scanMode = if (settings.batterySaver.value) {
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
    }

    private fun stopBleScan() {
        val scanner = bleScanner
        val callback = bleCallback
        if (scanner != null && callback != null) {
            try {
                scanner.stopScan(callback)
            } catch (e: Exception) {
                Log.w(TAG, "BLE stop failed", e)
            }
        }
        bleScanner = null
        bleCallback = null
        bleScanning = false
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

        val btClass = try {
            device.bluetoothClass
        } catch (_: SecurityException) {
            null
        }
        val majorClass = btClass?.majorDeviceClass
        val deviceClass = btClass?.deviceClass

        val rssi = result.rssi
        val id = Repository.signalId("BLE", address)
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
                    emergencyOnly = emergencyOnly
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
        serviceScope.launch {
            while (isActive) {
                try {
                    val wm = wifiManager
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
                delay(settings.scanIntervalSec.value.coerceAtLeast(30) * 1000L)
            }
        }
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

        serviceScope.launch {
            for (scanResult in results) {
                val bssid = scanResult.BSSID
                if (bssid.isNullOrBlank()) continue
                val ssid = scanResult.SSID
                val name = if (ssid.isNullOrBlank() || ssid == "<unknown ssid>") null else ssid
                val rssi = scanResult.level
                val id = Repository.signalId("WIFI", bssid)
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
                        emergencyOnly = emergencyOnly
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
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (last != null) LocationTracker.onLocation(last)
        } catch (e: Exception) {
            Log.w(TAG, "Last known location unavailable", e)
        }
    }

    // -------------------- Maintenance --------------------

    private fun startMaintenanceLoop() {
        serviceScope.launch {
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
        }
        serviceScope.launch {
            while (isActive) {
                delay(60L * 60L * 1000L)
                try {
                    repository.cleanupSightings(settings.keepDays.value)
                } catch (e: Exception) {
                    Log.w(TAG, "Sighting cleanup failed", e)
                }
            }
        }
    }

    // -------------------- Lifecycle / helpers --------------------

    private fun stopEverything() {
        scanningStarted = false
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

    companion object {
        private const val BLE_DB_THROTTLE_MS = 3_000L
        private const val TAG = "ScanService"
        const val ACTION_START = "com.meidaswell.signalradar.action.START"
        const val ACTION_STOP = "com.meidaswell.signalradar.action.STOP"
        const val NOTIF_ID = 1001
        private const val BLE_RESTART_MS = 10L * 60L * 1000L
    }
}

package com.meidaswell.signalradar

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import com.meidaswell.signalradar.data.AppDatabase
import com.meidaswell.signalradar.data.Repository
import com.meidaswell.signalradar.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration

class SignalRadarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // v1.6.1: Direct Boot. BootReceiver is directBootAware, so before the first unlock the process
        // can start while credential-encrypted storage (settings prefs, Room DB) is unavailable.
        if (!isUserUnlocked()) {
            // Defer startup work until the user unlocks (the process may stay alive after unlock).
            try {
                val r = object : android.content.BroadcastReceiver() {
                    override fun onReceive(c: Context?, i: android.content.Intent?) {
                        try { unregisterReceiver(this) } catch (_: Exception) {}
                        initAfterUnlock()
                    }
                }
                androidx.core.content.ContextCompat.registerReceiver(
                    this, r, android.content.IntentFilter(android.content.Intent.ACTION_USER_UNLOCKED),
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
                )
            } catch (e: Exception) {
                android.util.Log.w("SignalRadarApp", "Waiting for unlock failed", e)
            }
            return
        }
        initAfterUnlock()
    }

    private fun initAfterUnlock() {
        try {
            Configuration.getInstance().userAgentValue = BuildConfig.APPLICATION_ID
            Configuration.getInstance().load(this, getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
            createNotificationChannels()
            reclassifyIfUpgraded()
            startSelfAudit()
            com.meidaswell.signalradar.scan.ScanWatchdog.schedule(this)
        } catch (e: Exception) {
            android.util.Log.w("SignalRadarApp", "Startup init failed", e)
        }
    }

    private fun isUserUnlocked(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return true
        return try {
            (getSystemService(Context.USER_SERVICE) as? android.os.UserManager)?.isUserUnlocked ?: true
        } catch (e: Exception) {
            true
        }
    }

    /** v1.4.1: self-audit on launch and every 10 minutes while the app process is active, when enabled. */
    private fun startSelfAudit() {
        val settings = Settings.getInstance(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            var first = true
            while (true) {
                if (settings.selfAuditEnabled.value) {
                    try {
                        val report = com.meidaswell.signalradar.audit.SelfAuditEngine(
                            applicationContext, com.meidaswell.signalradar.data.AppDatabase.getInstance(applicationContext)
                        ).run(if (first) "launch" else "periodic")
                        settings.saveAuditReport(report)
                    } catch (e: Exception) {
                        android.util.Log.w("SignalRadarApp", "Self-audit failed", e)
                    }
                }
                // v1.6.0 auto-prune: on startup and about hourly
                try {
                    val now = System.currentTimeMillis()
                    if (settings.autoPruneEnabled.value && (first || now - settings.lastAutoPruneAt >= 60 * 60_000L)) {
                        settings.lastAutoPruneAt = now
                        val removed = Repository(AppDatabase.getInstance(applicationContext))
                            .pruneRawSignals(settings.pruneRetentionHours.value, now)
                        settings.savePruneStatus(now, removed, if (first) "startup" else "hourly")
                    }
                } catch (e: Exception) {
                    android.util.Log.w("SignalRadarApp", "Auto-prune failed", e)
                }
                // keep device-protected copy of boot setting current (for locked boot)
                try {
                    createDeviceProtectedStorageContext()
                        .getSharedPreferences("signal_radar_boot", Context.MODE_PRIVATE)
                        .edit().putBoolean("auto_start_on_boot", settings.autoStartOnBoot.value).apply()
                } catch (_: Exception) {}
                first = false
                kotlinx.coroutines.delay(10 * 60_000L)
            }
        }
    }

    /** Once per app versionCode upgrade, re-run the classifier on auto-classified signals. */
    private fun reclassifyIfUpgraded() {
        val settings = Settings.getInstance(this)
        if (settings.lastClassifierVersion >= BuildConfig.VERSION_CODE) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                Repository(AppDatabase.getInstance(applicationContext)).reclassifyAutoSignals()
                settings.lastClassifierVersion = BuildConfig.VERSION_CODE
            } catch (e: Exception) {
                android.util.Log.w("SignalRadarApp", "Reclassify on upgrade failed", e)
            }
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return

        val scanning = NotificationChannel(
            CHANNEL_SCANNING,
            "Scanning",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent notification shown while Signal Radar is scanning"
            setShowBadge(false)
        }
        nm.createNotificationChannel(scanning)

        val alerts = NotificationChannel(
            CHANNEL_ALERTS,
            "Marked Signal Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Detections of regular signals you asked to be alerted about"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400)
        }
        nm.createNotificationChannel(alerts)

        val emergencyAlerts = NotificationChannel(
            CHANNEL_EMERGENCY_ALERTS,
            "Emergency / Fleet Priority Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "High-priority alerts for nearby emergency/fleet vehicles and incident clusters (with sound)"
            enableVibration(true)
            vibrationPattern = EMERGENCY_VIBRATION_PATTERN
            enableLights(true)
            lightColor = Color.RED
        }
        nm.createNotificationChannel(emergencyAlerts)

        val emergencySilent = NotificationChannel(
            CHANNEL_EMERGENCY_SILENT,
            "Emergency / Fleet Priority Alerts (Vibrate Only)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "High-priority alerts for nearby emergency/fleet vehicles and incident clusters (vibrate only)"
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = EMERGENCY_VIBRATION_PATTERN
            enableLights(true)
            lightColor = Color.RED
        }
        nm.createNotificationChannel(emergencySilent)
    }

    companion object {
        const val CHANNEL_SCANNING = "scanning"
        const val CHANNEL_ALERTS = "alerts"
        const val CHANNEL_EMERGENCY_ALERTS = "emergency_vehicle_alerts"
        const val CHANNEL_EMERGENCY_SILENT = "emergency_vehicle_alerts_vibrate"
        val EMERGENCY_VIBRATION_PATTERN = longArrayOf(0, 220, 100, 220, 260, 220, 100, 220)
    }
}

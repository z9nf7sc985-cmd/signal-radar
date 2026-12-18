package com.meidaswell.signalradar

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import org.osmdroid.config.Configuration

class SignalRadarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Configuration.getInstance().userAgentValue = BuildConfig.APPLICATION_ID
        Configuration.getInstance().load(this, getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        createNotificationChannels()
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

package com.meidaswell.signalradar

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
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
            "Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Detections of signals you asked to be alerted about"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400)
        }
        nm.createNotificationChannel(alerts)
    }

    companion object {
        const val CHANNEL_SCANNING = "scanning"
        const val CHANNEL_ALERTS = "alerts"
    }
}

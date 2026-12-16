package com.meidaswell.signalradar.alert

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.meidaswell.signalradar.MainActivity
import com.meidaswell.signalradar.R
import com.meidaswell.signalradar.SignalRadarApp
import com.meidaswell.signalradar.data.Repository
import com.meidaswell.signalradar.scan.LiveState
import com.meidaswell.signalradar.scan.LocationTracker
import com.meidaswell.signalradar.settings.Settings
import com.meidaswell.signalradar.util.Geo

class AlertEngine(
    private val context: Context,
    private val repository: Repository
) {
    private val lastApproachAlertAt = mutableMapOf<String, Long>()
    private val lastDistances = mutableMapOf<String, Float>()

    suspend fun evaluate() {
        val settings = Settings.getInstance(context)
        val cooldownMs = settings.alertCooldownMin.value * 60_000L
        val alertRadius = settings.alertRadiusM.value.toFloat()
        val now = System.currentTimeMillis()
        val signals = repository.signalDao.alertSignalsOnce()
        val liveMap = LiveState.signals.value
        val location = LocationTracker.location.value
        val speed = LocationTracker.speed.value
        val heading = LocationTracker.bearing.value

        for (signal in signals) {
            val label = signal.label ?: signal.name ?: signal.address
            val live = liveMap[signal.id]

            if (live != null) {
                if (now - signal.lastAlertAt >= cooldownMs) {
                    notifyAlert(
                        signal.id.hashCode() * 2,
                        "Signal Radar",
                        "$label detected nearby (RSSI ${live.rssi} dBm)"
                    )
                    repository.signalDao.setLastAlertAt(signal.id, now)
                    // Do not also fire the approach alert for the same signal this evaluation.
                    continue
                }
            }

            val lat = signal.estLat
            val lon = signal.estLon
            if (lat == null || lon == null || location == null || speed < 3f) {
                lastDistances.remove(signal.id)
                continue
            }

            val distance = Geo.distance(location.latitude, location.longitude, lat, lon)
            val previousDistance = lastDistances[signal.id]
            lastDistances[signal.id] = distance

            val bearingTo = Geo.bearing(location.latitude, location.longitude, lat, lon)
            val delta = Geo.angularDifference(bearingTo, heading)
            val lastAlert = lastApproachAlertAt[signal.id] ?: 0L

            if (
                distance <= alertRadius &&
                delta <= 30f &&
                previousDistance != null &&
                distance < previousDistance &&
                now - lastAlert >= cooldownMs
            ) {
                notifyAlert(
                    signal.id.hashCode() * 2 + 1,
                    "Signal Radar",
                    "Heading toward $label — ${distance.toInt()} m ahead"
                )
                lastApproachAlertAt[signal.id] = now
            }
        }
    }

    private fun notifyAlert(notificationId: Int, title: String, text: String) {
        val canNotify = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        if (canNotify) {
            try {
                val intent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    notificationId,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val notification = NotificationCompat.Builder(context, SignalRadarApp.CHANNEL_ALERTS)
                    .setSmallIcon(R.drawable.ic_radar)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)
                    .build()
                NotificationManagerCompat.from(context).notify(notificationId, notification)
            } catch (e: SecurityException) {
                Log.w(TAG, "Notification permission denied", e)
            }
        }

        vibrate()
    }

    private fun vibrate() {
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                val pattern = longArrayOf(0, 400, 200, 400)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern, -1)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Vibration failed", e)
        }
    }

    companion object {
        private const val TAG = "AlertEngine"
    }
}

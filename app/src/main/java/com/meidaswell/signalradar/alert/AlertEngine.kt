package com.meidaswell.signalradar.alert

import android.Manifest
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
import com.meidaswell.signalradar.data.SignalEntity
import com.meidaswell.signalradar.scan.EmergencyCluster
import com.meidaswell.signalradar.scan.LiveState
import com.meidaswell.signalradar.scan.LocationTracker
import com.meidaswell.signalradar.settings.Settings
import com.meidaswell.signalradar.util.Geo
import com.meidaswell.signalradar.util.formatDistanceShort

class AlertEngine(
    private val context: Context,
    private val repository: Repository
) {
    private val lastApproachAlertAt = mutableMapOf<String, Long>()
    private val lastDistances = mutableMapOf<String, Float>()
    private val lastEmergencyAlertAt = mutableMapOf<String, Long>()
    private var lastClusterAlertAt = 0L

    suspend fun evaluate() {
        val settings = Settings.getInstance(context)
        val cooldownMs = settings.alertCooldownMin.value * 60_000L
        val alertRadius = settings.alertRadiusM.value.toFloat()
        val emergencyAuto = settings.emergencyAutoAlert.value
        val emergencyRssiMin = settings.emergencyRssiThreshold.value
        val emergencyCooldownMs = settings.emergencyCooldownMin.value * 60_000L
        val emergencySound = settings.emergencySoundEnabled.value
        val clusterThreshold = settings.emergencyClusterThreshold.value
        val clusterRadiusM = settings.emergencyClusterRadiusM.value.toFloat()

        val now = System.currentTimeMillis()
        val alertSignals = repository.signalDao.alertSignalsOnce()
        val emergencySignals = repository.signalDao.emergencySignalsOnce()
        val liveMap = LiveState.signals.value
        val location = LocationTracker.location.value
        val speed = LocationTracker.speed.value
        val heading = LocationTracker.bearing.value

        // 1. Evaluate Emergency Cluster ("Major Incident Ahead")
        val activeEmergency = emergencySignals.filter { sig ->
            val isLive = liveMap.containsKey(sig.id)
            val recentGps = sig.estLat != null && sig.estLon != null && (now - sig.lastSeen <= 15 * 60_000L)
            isLive || recentGps
        }
        val cluster = detectEmergencyCluster(
            candidates = activeEmergency,
            liveMap = liveMap,
            userLat = location?.latitude,
            userLon = location?.longitude,
            speedMps = speed,
            headingDeg = heading,
            clusterRadiusM = clusterRadiusM
        )
        LiveState.setEmergencyCluster(cluster)

        if (cluster != null && cluster.count >= clusterThreshold && emergencyAuto) {
            if (now - lastClusterAlertAt >= emergencyCooldownMs) {
                val distText = cluster.nearestDistanceM?.let { " · ${formatDistanceShort(it)}" } ?: ""
                val title = if (cluster.ahead) {
                    "MAJOR INCIDENT AHEAD (${cluster.count} Emergency Signals)"
                } else {
                    "EMERGENCY CLUSTER NEARBY (${cluster.count} Signals)"
                }
                val body = "${cluster.count} emergency/fleet signals concentrated within ${clusterRadiusM.toInt()} m$distText: " +
                    cluster.labels.take(4).joinToString(", ")
                notifyAlert(
                    notificationId = CLUSTER_NOTIF_ID,
                    title = title,
                    text = body,
                    isEmergency = true,
                    soundEnabled = emergencySound
                )
                lastClusterAlertAt = now
            }
        }

        // 2. Evaluate Individual Emergency / Fleet Priority Alerts
        if (emergencyAuto) {
            for (signal in emergencySignals) {
                val live = liveMap[signal.id]
                val display = formatEmergencyName(signal)
                if (live != null && live.rssi >= emergencyRssiMin) {
                    val lastAt = lastEmergencyAlertAt[signal.id] ?: 0L
                    if (now - lastAt >= emergencyCooldownMs) {
                        val approx = formatDistanceShort(Geo.rssiToDistance(live.rssi, signal.type))
                        notifyAlert(
                            notificationId = signal.id.hashCode() * 3,
                            title = "Emergency / Fleet Nearby",
                            text = "$display detected ($approx, RSSI ${live.rssi} dBm)",
                            isEmergency = true,
                            soundEnabled = emergencySound
                        )
                        lastEmergencyAlertAt[signal.id] = now
                        repository.signalDao.setLastAlertAt(signal.id, now)
                        continue
                    }
                }

                // Approach alert for known emergency signal ahead
                val lat = signal.estLat
                val lon = signal.estLon
                if (lat != null && lon != null && location != null && speed >= 3f) {
                    val distance = Geo.distance(location.latitude, location.longitude, lat, lon)
                    val previousDistance = lastDistances[signal.id]
                    lastDistances[signal.id] = distance
                    val bearingTo = Geo.bearing(location.latitude, location.longitude, lat, lon)
                    val delta = Geo.angularDifference(bearingTo, heading)
                    val lastAt = lastEmergencyAlertAt[signal.id] ?: 0L
                    if (
                        distance <= alertRadius &&
                        delta <= 35f &&
                        previousDistance != null &&
                        distance < previousDistance &&
                        now - lastAt >= emergencyCooldownMs
                    ) {
                        notifyAlert(
                            notificationId = signal.id.hashCode() * 3 + 1,
                            title = "Emergency Vehicle Ahead",
                            text = "Heading toward $display — ${formatDistanceShort(distance.toDouble())} ahead",
                            isEmergency = true,
                            soundEnabled = emergencySound
                        )
                        lastEmergencyAlertAt[signal.id] = now
                    }
                }
            }
        }

        // 3. Evaluate Regular Marked Signal Alerts (skip emergency signals if emergencyAuto already handled them)
        val emergencyIds = if (emergencyAuto) emergencySignals.map { it.id }.toSet() else emptySet()
        for (signal in alertSignals) {
            if (signal.id in emergencyIds) continue
            val label = signal.label ?: signal.name ?: signal.address
            val live = liveMap[signal.id]

            if (live != null) {
                if (now - signal.lastAlertAt >= cooldownMs) {
                    notifyAlert(
                        notificationId = signal.id.hashCode() * 2,
                        title = "Signal Radar",
                        text = "$label detected nearby (RSSI ${live.rssi} dBm)",
                        isEmergency = false,
                        soundEnabled = true
                    )
                    repository.signalDao.setLastAlertAt(signal.id, now)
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
                    notificationId = signal.id.hashCode() * 2 + 1,
                    title = "Signal Radar",
                    text = "Heading toward $label — ${distance.toInt()} m ahead",
                    isEmergency = false,
                    soundEnabled = true
                )
                lastApproachAlertAt[signal.id] = now
            }
        }
    }

    private fun detectEmergencyCluster(
        candidates: List<SignalEntity>,
        liveMap: Map<String, com.meidaswell.signalradar.scan.LiveSignal>,
        userLat: Double?,
        userLon: Double?,
        speedMps: Float,
        headingDeg: Float,
        clusterRadiusM: Float
    ): EmergencyCluster? {
        if (candidates.size < 2) return null

        // Build best cluster: either simultaneously live signals, or tight GPS neighborhood within clusterRadiusM
        var bestMembers: List<SignalEntity> = emptyList()

        // Option A: all currently live emergency signals form an immediate nearby cluster
        val liveEmergency = candidates.filter { liveMap.containsKey(it.id) }
        if (liveEmergency.size >= 2) {
            bestMembers = liveEmergency
        }

        // Option B: GPS neighborhood around each GPS-located emergency signal
        val gpsEmergency = candidates.filter { it.estLat != null && it.estLon != null }
        for (anchor in gpsEmergency) {
            val aLat = anchor.estLat!!
            val aLon = anchor.estLon!!
            val neighbors = gpsEmergency.filter { other ->
                Geo.distance(aLat, aLon, other.estLat!!, other.estLon!!) <= clusterRadiusM
            }
            if (neighbors.size > bestMembers.size) {
                bestMembers = neighbors
            }
        }

        if (bestMembers.size < 2) return null

        val gpsMembers = bestMembers.filter { it.estLat != null && it.estLon != null }
        val centerLat = if (gpsMembers.isNotEmpty()) gpsMembers.map { it.estLat!! }.average() else userLat
        val centerLon = if (gpsMembers.isNotEmpty()) gpsMembers.map { it.estLon!! }.average() else userLon

        val nearestDist: Double? = bestMembers.mapNotNull { sig ->
            val live = liveMap[sig.id]
            when {
                live != null -> Geo.rssiToDistance(live.rssi, sig.type)
                userLat != null && userLon != null && sig.estLat != null && sig.estLon != null ->
                    Geo.distance(userLat, userLon, sig.estLat, sig.estLon).toDouble()
                else -> null
            }
        }.minOrNull()

        val ahead = if (userLat != null && userLon != null && centerLat != null && centerLon != null && speedMps >= 3f) {
            val d = Geo.distance(userLat, userLon, centerLat, centerLon)
            if (d < 20f) true else Geo.angularDifference(Geo.bearing(userLat, userLon, centerLat, centerLon), headingDeg) <= 45f
        } else {
            false
        }

        return EmergencyCluster(
            count = bestMembers.size,
            nearestDistanceM = nearestDist,
            ahead = ahead,
            labels = bestMembers.map { formatEmergencyName(it) },
            centerLat = centerLat,
            centerLon = centerLon,
            signalIds = bestMembers.map { it.id }.toSet()
        )
    }

    private fun formatEmergencyName(signal: SignalEntity): String {
        val sub = signal.emergencySubtag?.takeIf { it.isNotBlank() }
        val base = signal.label ?: signal.name ?: signal.manufacturer ?: signal.address
        return if (sub != null && !base.contains(sub, ignoreCase = true)) "$sub ($base)" else base
    }

    private fun notifyAlert(
        notificationId: Int,
        title: String,
        text: String,
        isEmergency: Boolean,
        soundEnabled: Boolean
    ) {
        val canNotify = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val channelId = when {
            isEmergency && soundEnabled -> SignalRadarApp.CHANNEL_EMERGENCY_ALERTS
            isEmergency -> SignalRadarApp.CHANNEL_EMERGENCY_SILENT
            else -> SignalRadarApp.CHANNEL_ALERTS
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
                val builder = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_radar)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setPriority(if (isEmergency) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_HIGH)
                    .setCategory(if (isEmergency) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)

                if (isEmergency) {
                    builder.setColor(0xFFFF1744.toInt())
                    builder.setVibrate(SignalRadarApp.EMERGENCY_VIBRATION_PATTERN)
                } else {
                    builder.setDefaults(NotificationCompat.DEFAULT_ALL)
                }

                NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            } catch (e: SecurityException) {
                Log.w(TAG, "Notification permission denied", e)
            }
        }

        vibrate(isEmergency)
    }

    private fun vibrate(isEmergency: Boolean) {
        try {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                val pattern = if (isEmergency) {
                    SignalRadarApp.EMERGENCY_VIBRATION_PATTERN
                } else {
                    longArrayOf(0, 400, 200, 400)
                }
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
        private const val CLUSTER_NOTIF_ID = 9001
    }
}

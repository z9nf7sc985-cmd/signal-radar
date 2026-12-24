package com.meidaswell.signalradar.scanner

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.meidaswell.signalradar.MainActivity
import com.meidaswell.signalradar.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class RadioStation(val name: String, val feedId: Int, val pageUrl: String, val note: String)

/**
 * v1.7.0: Redding / Shasta County public-safety feeds listed on Broadcastify (pages verified reachable).
 * Broadcastify's direct audio URLs (audio.broadcastify.com/<id>.mp3) require a login / Premium account
 * ("Login required", HTTP 401 when checked with curl), so the built-in entries open the official web
 * player, and the user can paste any direct stream URL they are entitled to use for in-app playback.
 */
object RadioStations {
    private fun st(name: String, id: Int, note: String) =
        RadioStation(name, id, "https://www.broadcastify.com/listen/feed/" + id, note)

    val stations = listOf(
        st("RPD Dispatch & RFD Dispatch/Fireground", 43324, "Redding Police TG 201, Redding Fire dispatch & fireground"),
        st("Redding Public Safety", 37932, "City of Redding public safety"),
        st("Shasta County Sheriff Dispatch", 38439, "Shasta County Sheriff"),
        st("Shasta County Fire and CalFire", 46790, "SHU / CalFire fire dispatch & command"),
        st("CALFIRE SHU/TGU/SKU Dispatch", 35962, "CalFire Shasta-Trinity / Tehama-Glenn / Siskiyou"),
        st("CHP Northern Division - Redding Dispatch Center", 39417, "California Highway Patrol"),
        st("SHASCOM EMS Dispatch", 39964, "Shasta County EMS"),
        st("Anderson Police Dispatch", 38395, "Anderson PD"),
        st("Shasta County Area Law Enforcement", 46867, "CHP, Shasta SO, Anderson PD and others"),
        st("Shasta SHU Dispatch - Command", 40872, "CalFire command"),
        st("Siskiyou and Northern Shasta Counties Fire", 7860, "Fire"),
        st("Shasta National Forest North", 40550, "Forest net")
    )
}

object RadioPlayerState {
    const val IDLE = "IDLE"
    const val CONNECTING = "CONNECTING"
    const val PLAYING = "PLAYING"
    const val ERROR = "ERROR"

    private val _status = MutableStateFlow(IDLE)
    val status: StateFlow<String> = _status
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message
    private val _url = MutableStateFlow<String?>(null)
    val url: StateFlow<String?> = _url
    private val _ducked = MutableStateFlow(false)
    val ducked: StateFlow<Boolean> = _ducked

    internal fun set(status: String, message: String? = null, url: String? = _url.value) {
        _status.value = status
        _message.value = message
        _url.value = url
    }

    internal fun setDucked(d: Boolean) { _ducked.value = d }

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val n = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(n) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

/** Lets spoken alerts duck the scanner stream while they talk. */
object RadioDucking {
    @Volatile internal var service: RadioStreamService? = null
    fun duck() { service?.setDucked(true) }
    fun unduck() { service?.setDucked(false) }
}

class RadioStreamService : Service() {
    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var duckedByAlert = false
    private var duckedByFocus = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        RadioDucking.service = this
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                val url = intent.getStringExtra(EXTRA_URL)?.trim().orEmpty()
                startForegroundCompat()
                play(url)
            }
            ACTION_STOP -> {
                stopPlayback()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, NOTIF_ID, buildNotification("Connecting to scanner stream…"), type)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Scanner radio", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RadioStreamService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_radar)
            .setContentTitle("Signal Radar scanner radio")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(0, "Stop", stop)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(text))
    }

    private fun play(url: String) {
        stopPlayback()
        if (!(url.startsWith("http://") || url.startsWith("https://"))) {
            RadioPlayerState.set(RadioPlayerState.ERROR, "Enter a stream URL starting with http:// or https://", url)
            return
        }
        if (!RadioPlayerState.isOnline(this)) {
            RadioPlayerState.set(
                RadioPlayerState.ERROR,
                "No internet connection. Live radio streams need Wi-Fi or your hotspot. Offline detection and the other scanner tools still work.",
                url
            )
            return
        }
        RadioPlayerState.set(RadioPlayerState.CONNECTING, "Connecting…", url)
        requestFocus()
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(url)
            mp.setOnPreparedListener {
                it.start()
                applyVolume()
                RadioPlayerState.set(RadioPlayerState.PLAYING, "Playing", url)
                updateNotification("Playing scanner stream")
            }
            mp.setOnErrorListener { _, what, extra ->
                RadioPlayerState.set(
                    RadioPlayerState.ERROR,
                    "Stream could not be played (error " + what + "/" + extra + "). Broadcastify direct audio links need a Broadcastify login/Premium; try a direct MP3/AAC stream URL.",
                    url
                )
                true
            }
            mp.setOnCompletionListener {
                RadioPlayerState.set(RadioPlayerState.ERROR, "Stream ended.", url)
            }
            mp.prepareAsync()
            player = mp
        } catch (e: Exception) {
            RadioPlayerState.set(RadioPlayerState.ERROR, "Could not open stream: " + (e.message ?: e.javaClass.simpleName), url)
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                stopPlayback()
                RadioPlayerState.set(RadioPlayerState.IDLE, "Stopped: another app took audio")
                stopSelf()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { duckedByFocus = true; try { player?.pause() } catch (_: Exception) {} }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> { duckedByFocus = true; applyVolume() }
            AudioManager.AUDIOFOCUS_GAIN -> {
                duckedByFocus = false
                try { if (player?.isPlaying == false) player?.start() } catch (_: Exception) {}
                applyVolume()
            }
        }
    }

    private fun requestFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
    }

    private fun abandonFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { am.abandonAudioFocusRequest(it) }
        else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusListener)
        }
        focusRequest = null
    }

    internal fun setDucked(d: Boolean) {
        duckedByAlert = d
        applyVolume()
    }

    private fun applyVolume() {
        val v = when {
            duckedByAlert -> 0.15f
            duckedByFocus -> 0.3f
            else -> 1f
        }
        try { player?.setVolume(v, v) } catch (_: Exception) {}
        RadioPlayerState.setDucked(v < 1f)
    }

    private fun stopPlayback() {
        player?.let {
            try { it.stop() } catch (_: Exception) {}
            try { it.release() } catch (_: Exception) {}
        }
        player = null
        abandonFocus()
    }

    override fun onDestroy() {
        stopPlayback()
        if (RadioPlayerState.status.value != RadioPlayerState.ERROR) RadioPlayerState.set(RadioPlayerState.IDLE, null, null)
        RadioDucking.service = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_PLAY = "com.meidaswell.signalradar.radio.PLAY"
        const val ACTION_STOP = "com.meidaswell.signalradar.radio.STOP"
        const val EXTRA_URL = "url"
        private const val CHANNEL = "scanner_radio"
        private const val NOTIF_ID = 1701

        fun play(context: Context, url: String) {
            val i = Intent(context, RadioStreamService::class.java).setAction(ACTION_PLAY).putExtra(EXTRA_URL, url)
            androidx.core.content.ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            try {
                context.startService(Intent(context, RadioStreamService::class.java).setAction(ACTION_STOP))
            } catch (_: Exception) {}
        }
    }
}

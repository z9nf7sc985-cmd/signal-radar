package com.meidaswell.signalradar.scan

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.meidaswell.signalradar.data.Repository
import java.util.Locale

/** v1.6.0 spoken alerts through TextToSpeech with navigation audio attributes and focus ducking. */
class VoiceAlerts(private val context: Context) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val lastSpoken = HashMap<String, Long>()
    private val cooldownMs = 50_000L
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private var focusRequest: AudioFocusRequest? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setAudioAttributes(attrs)
                ready = true
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { abandonFocus(); com.meidaswell.signalradar.scanner.RadioDucking.unduck() }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { abandonFocus(); com.meidaswell.signalradar.scanner.RadioDucking.unduck() }
        })
    }

    suspend fun check(enabled: Boolean, repository: Repository) {
        if (!enabled || !ready) return
        val now = System.currentTimeMillis()
        val live = LiveState.signals.value
        val phrases = mutableListOf<Pair<String, String>>()

        for (d in LiveState.policeDetections.value) {
            val closing = d.motionTag == null || d.motionTag == "CLOSING"
            if (closing) phrases.add(d.signalId to "Police closing ahead")
        }
        val recent = repository.signalDao.allSignalsOnce().filter { now - it.lastSeen <= 60_000L || live.containsKey(it.id) }
        for (s in recent) {
            if (s.isPersonal) continue
            val key = s.trackerFingerprint?.let { "fp:$it" } ?: s.id
            if (s.ridingAlong) {
                phrases.add(key to (if (s.trackerType != null) "Tracker riding along" else "Unknown device riding along"))
            } else if (s.trackerType != null && s.trackerAway == true && s.followScore >= 40) {
                phrases.add(key to "Tracker away from owner nearby")
            }
            if (s.followScore >= 60) phrases.add(key + ":follow" to "High follow score")
        }
        val spokenThisRound = HashSet<String>()
        for ((key, phrase) in phrases) {
            if (phrase in spokenThisRound) continue
            val last = lastSpoken[key + phrase] ?: 0L
            if (now - last < cooldownMs) continue
            lastSpoken[key + phrase] = now
            spokenThisRound.add(phrase)
            speak(phrase)
        }
        if (lastSpoken.size > 2000) lastSpoken.entries.removeIf { now - it.value > 10 * 60_000L }
    }

    private fun speak(text: String) {
        requestFocus()
        // v1.7.0: lower the scanner radio stream while a spoken alert plays
        com.meidaswell.signalradar.scanner.RadioDucking.duck()
        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "sr-" + System.currentTimeMillis())
    }

    private fun requestFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attrs)
                    .build()
                focusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
        } catch (_: Exception) {}
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Exception) {}
    }

    fun shutdown() {
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        // v1.6.2: release audio focus if stopped mid-utterance (onDone never fires then)
        abandonFocus()
        com.meidaswell.signalradar.scanner.RadioDucking.unduck()
        tts = null
        ready = false
    }
}

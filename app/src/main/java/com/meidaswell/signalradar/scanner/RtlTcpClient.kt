package com.meidaswell.signalradar.scanner

import android.content.Context
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.log10
import kotlin.math.sqrt

data class RfPreset(val name: String, val freqHz: Long, val mode: String, val note: String)

object RfPresets {
    /** Publicly published Redding / Shasta area frequencies. P25 trunked talkgroups cannot be decoded here. */
    val presets = listOf(
        RfPreset("NOAA Weather Radio Redding (WWF64)", 162_550_000L, RtlDemod.NFM, "162.550 MHz"),
        RfPreset("Redding Fire legacy VHF dispatch", 154_010_000L, RtlDemod.NFM, "154.010 MHz (legacy; verify locally)"),
        RfPreset("CALCORD mutual aid", 156_075_000L, RtlDemod.NFM, "156.075 MHz"),
        RfPreset("Redding P25 system (800 MHz control)", 851_062_500L, RtlDemod.NFM, "Digital P25: hear activity only, not decoded"),
        RfPreset("FRS/GMRS channel 1", 462_562_500L, RtlDemod.NFM, "462.5625 MHz"),
        RfPreset("Aircraft emergency (AM, heard as weak FM)", 121_500_000L, RtlDemod.NFM, "121.500 MHz AM"),
        RfPreset("FM broadcast example (KQMS area)", 105_700_000L, RtlDemod.WFM, "105.7 MHz"),
        RfPreset("Car key fob / TPMS (ISM)", 315_000_000L, RtlDemod.NFM, "315 MHz")
    )
}

object RtlDemod {
    const val NFM = "NFM"
    const val WFM = "WFM"
}

object RtlSdrState {
    val status = MutableStateFlow("Idle")
    val signalDb = MutableStateFlow(-100f)
    val dongle = MutableStateFlow("Not checked")
    val running = MutableStateFlow(false)
}

/** Pure DSP: unsigned 8-bit IQ -> FM discriminator -> decimate to audio. Unit-testable. */
class FmDemodulator(val sampleRate: Int, val audioRate: Int, wideband: Boolean) {
    private var prevI = 0f
    private var prevQ = 0f
    private val decim = (sampleRate / audioRate).coerceAtLeast(1)
    private var acc = 0f
    private var accN = 0
    private var dcPrevIn = 0f
    private var dcPrevOut = 0f
    private val gain = if (wideband) 0.6f else 1.6f
    var lastPowerDb: Float = -100f
        private set

    /** Returns 16-bit PCM audio samples. */
    fun process(iq: ByteArray, length: Int = iq.size): ShortArray {
        val out = ShortArray(length / 2 / decim + 1)
        var o = 0
        var psum = 0.0
        var n = 0
        var i = 0
        while (i + 1 < length) {
            val fi = ((iq[i].toInt() and 0xFF) - 127.5f) / 127.5f
            val fq = ((iq[i + 1].toInt() and 0xFF) - 127.5f) / 127.5f
            i += 2
            psum += fi * fi + fq * fq
            n++
            // phase difference
            val re = fi * prevI + fq * prevQ
            val im = fq * prevI - fi * prevQ
            prevI = fi
            prevQ = fq
            val d = atan2(im, re) / PI.toFloat()
            acc += d
            accN++
            if (accN >= decim) {
                var s = acc / accN * gain
                acc = 0f; accN = 0
                // DC blocker
                val y = s - dcPrevIn + 0.995f * dcPrevOut
                dcPrevIn = s
                dcPrevOut = y
                s = y
                if (o < out.size) out[o++] = (s.coerceIn(-1f, 1f) * 32000).toInt().toShort()
            }
        }
        if (n > 0) {
            val p = psum / n
            lastPowerDb = (10.0 * log10(p + 1e-9)).toFloat()
        }
        return out.copyOf(o)
    }

    @Suppress("unused")
    private fun mag(a: Float, b: Float) = sqrt(a * a + b * b)
}

/**
 * v1.7.0: rtl_tcp client. The phone cannot drive an RTL2832U dongle's USB directly without a USB driver
 * app; this connects to an rtl_tcp server (for example the "RTL-SDR TCP driver" app on the same phone,
 * which owns the USB dongle) on 127.0.0.1:1234 and demodulates NFM/WFM.
 */
class RtlTcpClient {
    @Volatile private var socket: Socket? = null
    @Volatile private var stop = false
    private var thread: Thread? = null

    fun start(host: String, port: Int, freqHz: Long, mode: String) {
        stop()
        stop = false
        RtlSdrState.running.value = true
        RtlSdrState.status.value = "Connecting to rtl_tcp at " + host + ":" + port + "…"
        thread = Thread {
            var track: AudioTrack? = null
            try {
                val s = Socket()
                s.connect(InetSocketAddress(host, port), 4000)
                s.tcpNoDelay = true
                socket = s
                val input = DataInputStream(s.getInputStream())
                val header = ByteArray(12)
                input.readFully(header)
                val magic = String(header, 0, 4, Charsets.US_ASCII)
                if (magic != "RTL0") throw IllegalStateException("Not an rtl_tcp server (header " + magic + ")")
                val out = s.getOutputStream()
                val sampleRate = 1_024_000
                sendCmd(out, 0x02, sampleRate)
                sendCmd(out, 0x03, 0) // tuner gain auto
                sendCmd(out, 0x08, 1) // rtl agc
                sendCmd(out, 0x01, freqHz.toInt())
                RtlSdrState.status.value = "Receiving " + String.format(java.util.Locale.US, "%.4f", freqHz / 1e6) + " MHz " + mode
                val audioRate = 32_000
                val demod = FmDemodulator(sampleRate, audioRate, mode == RtlDemod.WFM)
                val minBuf = AudioTrack.getMinBufferSize(audioRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder().setSampleRate(audioRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
                    )
                    .setBufferSizeInBytes(maxOf(minBuf, audioRate / 2))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track.play()
                val buf = ByteArray(16384)
                while (!stop) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    val pcm = demod.process(buf, n)
                    track.write(pcm, 0, pcm.size)
                    RtlSdrState.signalDb.value = demod.lastPowerDb
                }
                if (!stop) RtlSdrState.status.value = "rtl_tcp connection closed"
            } catch (e: Exception) {
                if (!stop) {
                    RtlSdrState.status.value = "Cannot receive: " + (e.message ?: e.javaClass.simpleName) +
                        ". Plug in the RTL-SDR dongle (USB-C OTG) and start an rtl_tcp driver app on this phone, then retry."
                }
            } finally {
                try { track?.stop() } catch (_: Exception) {}
                try { track?.release() } catch (_: Exception) {}
                try { socket?.close() } catch (_: Exception) {}
                socket = null
                RtlSdrState.running.value = false
                if (stop) RtlSdrState.status.value = "Stopped"
            }
        }.also { it.isDaemon = true; it.start() }
    }

    fun tune(freqHz: Long) {
        val s = socket ?: return
        try { sendCmd(s.getOutputStream(), 0x01, freqHz.toInt()) } catch (_: Exception) {}
    }

    fun stop() {
        stop = true
        try { socket?.close() } catch (_: Exception) {}
        try { thread?.join(500) } catch (_: Exception) {}
        thread = null
    }

    private fun sendCmd(out: OutputStream, cmd: Int, param: Int) {
        val b = ByteArray(5)
        b[0] = cmd.toByte()
        b[1] = (param ushr 24).toByte()
        b[2] = (param ushr 16).toByte()
        b[3] = (param ushr 8).toByte()
        b[4] = param.toByte()
        synchronized(out) { out.write(b); out.flush() }
    }

    companion object {
        const val RTL_VID = 0x0BDA
        val RTL_PIDS = setOf(0x2832, 0x2838, 0x2831)

        fun detectDongle(context: Context): String {
            val um = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return "USB host not available"
            val devs = um.deviceList.values
            if (devs.isEmpty()) return "No USB device connected. An RTL2832U dongle needs a USB-C OTG adapter."
            val rtl = devs.firstOrNull { it.vendorId == RTL_VID && it.productId in RTL_PIDS }
            return if (rtl != null) {
                "RTL2832U dongle detected (USB " + "%04x:%04x".format(rtl.vendorId, rtl.productId) + ")"
            } else {
                "USB device(s) connected, but none is an RTL2832U: " +
                    devs.joinToString { "%04x:%04x".format(it.vendorId, it.productId) }
            }
        }
    }
}

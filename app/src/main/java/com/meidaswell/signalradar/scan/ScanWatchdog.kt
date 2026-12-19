package com.meidaswell.signalradar.scan

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat

/** v1.6.0 watchdog: every ~15 min, restart ScanService if scanning was wanted but the service was killed. */
object ScanWatchdog {
    private const val INTERVAL_MS = 15 * 60_000L
    const val ACTION_WATCHDOG = "com.meidaswell.signalradar.action.WATCHDOG"

    private fun prefs(context: Context) = context.getSharedPreferences("signal_radar_runtime", Context.MODE_PRIVATE)

    fun scanWanted(context: Context): Boolean = prefs(context).getBoolean("scan_wanted", false)

    /** v1.6.1: persisted Pause state, so a restart never resumes scanning the user paused. */
    fun scanPaused(context: Context): Boolean = prefs(context).getBoolean("scan_paused", false)

    fun setScanPaused(context: Context, paused: Boolean) {
        prefs(context).edit().putBoolean("scan_paused", paused).apply()
    }

    fun setScanWanted(context: Context, wanted: Boolean) {
        prefs(context).edit().putBoolean("scan_wanted", wanted).apply()
    }

    /**
     * v1.6.1: what the watchdog should do. Restart only when scanning was wanted, the service is
     * not running, and the user did not pause it. If it is running but paused, leave it paused.
     */
    fun shouldRestart(wanted: Boolean, paused: Boolean, running: Boolean): Boolean = wanted && !paused && !running

    fun schedule(context: Context) {
        try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val pi = PendingIntent.getBroadcast(
                context, 77, Intent(context, WatchdogReceiver::class.java).setAction(ACTION_WATCHDOG),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + INTERVAL_MS, INTERVAL_MS, pi)
        } catch (e: Exception) {
            Log.w("ScanWatchdog", "Scheduling failed", e)
        }
    }
}

class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        try {
            if (intent?.action == Intent.ACTION_BOOT_COMPLETED) return
            if (!ScanWatchdog.shouldRestart(
                    ScanWatchdog.scanWanted(context), ScanWatchdog.scanPaused(context), LiveState.isScanning.value
                )
            ) return
            ContextCompat.startForegroundService(context, Intent(context, ScanService::class.java).setAction(ScanService.ACTION_START))
        } catch (e: Exception) {
            Log.w("ScanWatchdog", "Restart failed", e)
        }
    }
}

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

    fun scanWanted(context: Context): Boolean =
        context.getSharedPreferences("signal_radar_runtime", Context.MODE_PRIVATE).getBoolean("scan_wanted", false)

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
            if (!ScanWatchdog.scanWanted(context)) return
            if (LiveState.isScanning.value) return
            ContextCompat.startForegroundService(context, Intent(context, ScanService::class.java).setAction(ScanService.ACTION_START))
        } catch (e: Exception) {
            Log.w("ScanWatchdog", "Restart failed", e)
        }
    }
}

package com.meidaswell.signalradar.scan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat

/** v1.6.0: starts the foreground ScanService after reboot when Auto-start on boot is enabled. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in BOOT_ACTIONS) return
        try {
            if (!autoStartEnabled(context, action)) return
            val start = Intent(context, ScanService::class.java).setAction(ScanService.ACTION_START)
            ContextCompat.startForegroundService(context, start)
        } catch (e: Exception) {
            // Never crash on boot (e.g. background-start restrictions or missing permissions)
            Log.w("BootReceiver", "Auto-start after boot failed", e)
        }
    }

    private fun autoStartEnabled(context: Context, action: String): Boolean {
        return try {
            if (action == Intent.ACTION_LOCKED_BOOT_COMPLETED) {
                // Credential-encrypted prefs are unavailable before first unlock; use device-protected copy
                val dp = context.createDeviceProtectedStorageContext()
                dp.getSharedPreferences("signal_radar_boot", Context.MODE_PRIVATE).getBoolean("auto_start_on_boot", true)
            } else {
                context.getSharedPreferences("signal_radar_settings", Context.MODE_PRIVATE).getBoolean("auto_start_on_boot", true)
            }
        } catch (e: Exception) {
            true
        }
    }

    companion object {
        val BOOT_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON"
        )
    }
}

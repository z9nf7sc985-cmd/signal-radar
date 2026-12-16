package com.meidaswell.signalradar.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Settings private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("signal_radar_settings", Context.MODE_PRIVATE)

    private val _scanIntervalSec = MutableStateFlow(prefs.getInt(KEY_SCAN_INTERVAL, 30).coerceIn(30, 300))
    val scanIntervalSec: StateFlow<Int> = _scanIntervalSec.asStateFlow()

    private val _alertRadiusM = MutableStateFlow(prefs.getInt(KEY_ALERT_RADIUS, 300).coerceIn(100, 2000))
    val alertRadiusM: StateFlow<Int> = _alertRadiusM.asStateFlow()

    private val _alertCooldownMin = MutableStateFlow(prefs.getInt(KEY_ALERT_COOLDOWN, 10).coerceIn(1, 60))
    val alertCooldownMin: StateFlow<Int> = _alertCooldownMin.asStateFlow()

    private val _batterySaver = MutableStateFlow(prefs.getBoolean(KEY_BATTERY_SAVER, false))
    val batterySaver: StateFlow<Boolean> = _batterySaver.asStateFlow()

    private val _keepDays = MutableStateFlow(prefs.getInt(KEY_KEEP_DAYS, 14).coerceIn(1, 90))
    val keepDays: StateFlow<Int> = _keepDays.asStateFlow()

    fun setScanIntervalSec(value: Int) {
        val v = value.coerceIn(30, 300)
        _scanIntervalSec.value = v
        prefs.edit().putInt(KEY_SCAN_INTERVAL, v).apply()
    }

    fun setAlertRadiusM(value: Int) {
        val v = value.coerceIn(100, 2000)
        _alertRadiusM.value = v
        prefs.edit().putInt(KEY_ALERT_RADIUS, v).apply()
    }

    fun setAlertCooldownMin(value: Int) {
        val v = value.coerceIn(1, 60)
        _alertCooldownMin.value = v
        prefs.edit().putInt(KEY_ALERT_COOLDOWN, v).apply()
    }

    fun setBatterySaver(value: Boolean) {
        _batterySaver.value = value
        prefs.edit().putBoolean(KEY_BATTERY_SAVER, value).apply()
    }

    fun setKeepDays(value: Int) {
        val v = value.coerceIn(1, 90)
        _keepDays.value = v
        prefs.edit().putInt(KEY_KEEP_DAYS, v).apply()
    }

    companion object {
        private const val KEY_SCAN_INTERVAL = "scan_interval_sec"
        private const val KEY_ALERT_RADIUS = "alert_radius_m"
        private const val KEY_ALERT_COOLDOWN = "alert_cooldown_min"
        private const val KEY_BATTERY_SAVER = "battery_saver"
        private const val KEY_KEEP_DAYS = "keep_days"

        @Volatile
        private var instance: Settings? = null

        fun getInstance(context: Context): Settings {
            return instance ?: synchronized(this) {
                instance ?: Settings(context.applicationContext).also { instance = it }
            }
        }
    }
}

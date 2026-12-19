package com.meidaswell.signalradar.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Settings private constructor(private val context: Context) {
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

    // Emergency / Fleet Priority Alert Settings
    private val _emergencyAutoAlert = MutableStateFlow(prefs.getBoolean(KEY_EMERGENCY_AUTO_ALERT, true))
    val emergencyAutoAlert: StateFlow<Boolean> = _emergencyAutoAlert.asStateFlow()

    private val _emergencyRssiThreshold = MutableStateFlow(prefs.getInt(KEY_EMERGENCY_RSSI_THRESHOLD, -78).coerceIn(-90, -55))
    val emergencyRssiThreshold: StateFlow<Int> = _emergencyRssiThreshold.asStateFlow()

    private val _emergencyCooldownMin = MutableStateFlow(prefs.getInt(KEY_EMERGENCY_COOLDOWN_MIN, 5).coerceIn(1, 30))
    val emergencyCooldownMin: StateFlow<Int> = _emergencyCooldownMin.asStateFlow()

    private val _emergencySoundEnabled = MutableStateFlow(prefs.getBoolean(KEY_EMERGENCY_SOUND_ENABLED, true))
    val emergencySoundEnabled: StateFlow<Boolean> = _emergencySoundEnabled.asStateFlow()

    private val _emergencyClusterThreshold = MutableStateFlow(prefs.getInt(KEY_EMERGENCY_CLUSTER_THRESHOLD, 3).coerceIn(2, 6))
    val emergencyClusterThreshold: StateFlow<Int> = _emergencyClusterThreshold.asStateFlow()

    private val _emergencyClusterRadiusM = MutableStateFlow(prefs.getInt(KEY_EMERGENCY_CLUSTER_RADIUS_M, 150).coerceIn(50, 500))
    val emergencyClusterRadiusM: StateFlow<Int> = _emergencyClusterRadiusM.asStateFlow()

    // Radar Display Preferences (default Show All = true so dots appear immediately!)
    private val _radarShowAll = MutableStateFlow(prefs.getBoolean(KEY_RADAR_SHOW_ALL, true))
    val radarShowAll: StateFlow<Boolean> = _radarShowAll.asStateFlow()

    private val _radarShowEmergency = MutableStateFlow(prefs.getBoolean(KEY_RADAR_SHOW_EMERGENCY, true))
    val radarShowEmergency: StateFlow<Boolean> = _radarShowEmergency.asStateFlow()

    private val _radarShowPersonal = MutableStateFlow(prefs.getBoolean(KEY_RADAR_SHOW_PERSONAL, true))
    val radarShowPersonal: StateFlow<Boolean> = _radarShowPersonal.asStateFlow()

    private val _radarShowOther = MutableStateFlow(prefs.getBoolean(KEY_RADAR_SHOW_OTHER, true))
    val radarShowOther: StateFlow<Boolean> = _radarShowOther.asStateFlow()

    private val _emergencyOnlyMode = MutableStateFlow(prefs.getBoolean(KEY_EMERGENCY_ONLY_MODE, false))
    val emergencyOnlyMode: StateFlow<Boolean> = _emergencyOnlyMode.asStateFlow()

    private val _radarTransport = MutableStateFlow(prefs.getString(KEY_RADAR_TRANSPORT, "ALL") ?: "ALL")
    val radarTransport: StateFlow<String> = _radarTransport.asStateFlow()

    var lastClassifierVersion: Int
        get() = prefs.getInt("last_classifier_version", 0)
        set(value) { prefs.edit().putInt("last_classifier_version", value).apply() }

    // Police Detection Mode (separate from Emergency-Only Mode)
    private val _policeMode = MutableStateFlow(prefs.getBoolean("police_mode", false))
    val policeMode: StateFlow<Boolean> = _policeMode.asStateFlow()

    private val _policeBeepAudio = MutableStateFlow(prefs.getBoolean("police_beep_audio", true))
    val policeBeepAudio: StateFlow<Boolean> = _policeBeepAudio.asStateFlow()

    private val _policeConfidenceThreshold = MutableStateFlow(prefs.getInt("police_confidence_threshold", 80).coerceIn(60, 95))
    val policeConfidenceThreshold: StateFlow<Int> = _policeConfidenceThreshold.asStateFlow()

    private val _policeMinSightings = MutableStateFlow(prefs.getInt("police_min_sightings", 2).coerceIn(1, 5))
    val policeMinSightings: StateFlow<Int> = _policeMinSightings.asStateFlow()

    private val _policeAutoTag = MutableStateFlow(prefs.getBoolean("police_auto_tag", true))
    val policeAutoTag: StateFlow<Boolean> = _policeAutoTag.asStateFlow()

    private val _policeTravelFilter = MutableStateFlow(prefs.getBoolean("police_travel_filter", true))
    val policeTravelFilter: StateFlow<Boolean> = _policeTravelFilter.asStateFlow()

    // v1.4.1 auto-fade / auto-clear of stale signals (display only)
    private val _autoClearStale = MutableStateFlow(prefs.getBoolean("auto_clear_stale", true))
    val autoClearStale: StateFlow<Boolean> = _autoClearStale.asStateFlow()

    private val _staleTimeoutMin = MutableStateFlow(prefs.getInt("stale_timeout_min", 2).let { if (it in listOf(1, 2, 5, 10)) it else 2 })
    val staleTimeoutMin: StateFlow<Int> = _staleTimeoutMin.asStateFlow()

    private val _keepManualPinsOnMap = MutableStateFlow(prefs.getBoolean("keep_manual_pins_on_map", true))
    val keepManualPinsOnMap: StateFlow<Boolean> = _keepManualPinsOnMap.asStateFlow()

    fun setAutoClearStale(v: Boolean) { _autoClearStale.value = v; prefs.edit().putBoolean("auto_clear_stale", v).apply() }
    fun setStaleTimeoutMin(v: Int) {
        val c = if (v in listOf(1, 2, 5, 10)) v else 2
        _staleTimeoutMin.value = c
        prefs.edit().putInt("stale_timeout_min", c).apply()
    }
    fun setKeepManualPinsOnMap(v: Boolean) { _keepManualPinsOnMap.value = v; prefs.edit().putBoolean("keep_manual_pins_on_map", v).apply() }

    // v1.4.1 Self-Audit / Auto-Review
    private val _selfAuditEnabled = MutableStateFlow(prefs.getBoolean("self_audit_enabled", true))
    val selfAuditEnabled: StateFlow<Boolean> = _selfAuditEnabled.asStateFlow()
    fun setSelfAuditEnabled(v: Boolean) { _selfAuditEnabled.value = v; prefs.edit().putBoolean("self_audit_enabled", v).apply() }

    private val _auditReport = MutableStateFlow(loadAuditReport())
    val auditReport: StateFlow<com.meidaswell.signalradar.audit.AuditReport?> = _auditReport.asStateFlow()

    private fun loadAuditReport(): com.meidaswell.signalradar.audit.AuditReport? {
        val at = prefs.getLong("audit_ran_at", 0L)
        if (at == 0L) return null
        return com.meidaswell.signalradar.audit.AuditReport(
            at, prefs.getInt("audit_checked", 0), prefs.getInt("audit_reclassified", 0),
            prefs.getInt("audit_demoted", 0), prefs.getInt("audit_fixed", 0),
            prefs.getString("audit_trigger", "") ?: ""
        )
    }

    fun saveAuditReport(r: com.meidaswell.signalradar.audit.AuditReport) {
        prefs.edit().putLong("audit_ran_at", r.ranAt).putInt("audit_checked", r.checked)
            .putInt("audit_reclassified", r.reclassified).putInt("audit_demoted", r.demoted)
            .putInt("audit_fixed", r.fixed).putString("audit_trigger", r.trigger).apply()
        _auditReport.value = r
    }

    // v1.6.0 efficiency: duty cycle, boot auto-start, auto-prune
    private val _dutyCycleEnabled = MutableStateFlow(prefs.getBoolean("duty_cycle_enabled", true))
    val dutyCycleEnabled: StateFlow<Boolean> = _dutyCycleEnabled.asStateFlow()
    fun setDutyCycleEnabled(v: Boolean) { _dutyCycleEnabled.value = v; prefs.edit().putBoolean("duty_cycle_enabled", v).apply() }

    private val _autoStartOnBoot = MutableStateFlow(prefs.getBoolean("auto_start_on_boot", true))
    val autoStartOnBoot: StateFlow<Boolean> = _autoStartOnBoot.asStateFlow()
    fun setAutoStartOnBoot(v: Boolean) {
        _autoStartOnBoot.value = v
        prefs.edit().putBoolean("auto_start_on_boot", v).apply()
        try {
            val dp = context.createDeviceProtectedStorageContext()
            dp.getSharedPreferences("signal_radar_boot", android.content.Context.MODE_PRIVATE)
                .edit().putBoolean("auto_start_on_boot", v).apply()
        } catch (_: Exception) {}
    }

    private val _autoPruneEnabled = MutableStateFlow(prefs.getBoolean("auto_prune_enabled", true))
    val autoPruneEnabled: StateFlow<Boolean> = _autoPruneEnabled.asStateFlow()
    fun setAutoPruneEnabled(v: Boolean) { _autoPruneEnabled.value = v; prefs.edit().putBoolean("auto_prune_enabled", v).apply() }

    private val _pruneRetentionHours = MutableStateFlow(prefs.getInt("prune_retention_hours", 24).let { if (it in listOf(12, 24, 72, 168)) it else 24 })
    val pruneRetentionHours: StateFlow<Int> = _pruneRetentionHours.asStateFlow()
    fun setPruneRetentionHours(v: Int) {
        val c = if (v in listOf(12, 24, 72, 168)) v else 24
        _pruneRetentionHours.value = c
        prefs.edit().putInt("prune_retention_hours", c).apply()
    }

    data class PruneStatus(val lastAt: Long, val removed: Int, val trigger: String)
    private val _pruneStatus = MutableStateFlow(
        prefs.getLong("prune_last_at", 0L).let { if (it == 0L) null else PruneStatus(it, prefs.getInt("prune_removed", 0), prefs.getString("prune_trigger", "") ?: "") }
    )
    val pruneStatus: StateFlow<PruneStatus?> = _pruneStatus.asStateFlow()
    fun savePruneStatus(at: Long, removed: Int, trigger: String) {
        prefs.edit().putLong("prune_last_at", at).putInt("prune_removed", removed).putString("prune_trigger", trigger).apply()
        _pruneStatus.value = PruneStatus(at, removed, trigger)
    }
    var lastAutoPruneAt: Long
        get() = prefs.getLong("prune_last_auto_at", 0L)
        set(value) { prefs.edit().putLong("prune_last_auto_at", value).apply() }

    private val _spokenAlerts = MutableStateFlow(prefs.getBoolean("spoken_alerts", true))
    val spokenAlerts: StateFlow<Boolean> = _spokenAlerts.asStateFlow()
    fun setSpokenAlerts(v: Boolean) { _spokenAlerts.value = v; prefs.edit().putBoolean("spoken_alerts", v).apply() }

    private val _boostWhenPlugged = MutableStateFlow(prefs.getBoolean("boost_when_plugged", true))
    val boostWhenPlugged: StateFlow<Boolean> = _boostWhenPlugged.asStateFlow()
    fun setBoostWhenPlugged(v: Boolean) { _boostWhenPlugged.value = v; prefs.edit().putBoolean("boost_when_plugged", v).apply() }

    private val _thermalGuard = MutableStateFlow(prefs.getBoolean("thermal_guard", true))
    val thermalGuard: StateFlow<Boolean> = _thermalGuard.asStateFlow()
    fun setThermalGuard(v: Boolean) { _thermalGuard.value = v; prefs.edit().putBoolean("thermal_guard", v).apply() }

    private val _correlationMinCoSightings = MutableStateFlow(prefs.getInt("correlation_min_co_sightings", 4).coerceIn(4, 10))
    val correlationMinCoSightings: StateFlow<Int> = _correlationMinCoSightings.asStateFlow()

    fun setCorrelationMinCoSightings(v: Int) {
        val c = v.coerceIn(4, 10); _correlationMinCoSightings.value = c
        prefs.edit().putInt("correlation_min_co_sightings", c).apply()
    }

    fun setPoliceMode(v: Boolean) { _policeMode.value = v; prefs.edit().putBoolean("police_mode", v).apply() }
    fun setPoliceBeepAudio(v: Boolean) { _policeBeepAudio.value = v; prefs.edit().putBoolean("police_beep_audio", v).apply() }
    fun setPoliceConfidenceThreshold(v: Int) {
        val c = v.coerceIn(60, 95); _policeConfidenceThreshold.value = c
        prefs.edit().putInt("police_confidence_threshold", c).apply()
    }
    fun setPoliceMinSightings(v: Int) {
        val c = v.coerceIn(1, 5); _policeMinSightings.value = c
        prefs.edit().putInt("police_min_sightings", c).apply()
    }
    fun setPoliceTravelFilter(v: Boolean) { _policeTravelFilter.value = v; prefs.edit().putBoolean("police_travel_filter", v).apply() }
    fun setPoliceAutoTag(v: Boolean) { _policeAutoTag.value = v; prefs.edit().putBoolean("police_auto_tag", v).apply() }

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

    fun setEmergencyAutoAlert(value: Boolean) {
        _emergencyAutoAlert.value = value
        prefs.edit().putBoolean(KEY_EMERGENCY_AUTO_ALERT, value).apply()
    }

    fun setEmergencyRssiThreshold(value: Int) {
        val v = value.coerceIn(-90, -55)
        _emergencyRssiThreshold.value = v
        prefs.edit().putInt(KEY_EMERGENCY_RSSI_THRESHOLD, v).apply()
    }

    fun setEmergencyCooldownMin(value: Int) {
        val v = value.coerceIn(1, 30)
        _emergencyCooldownMin.value = v
        prefs.edit().putInt(KEY_EMERGENCY_COOLDOWN_MIN, v).apply()
    }

    fun setEmergencySoundEnabled(value: Boolean) {
        _emergencySoundEnabled.value = value
        prefs.edit().putBoolean(KEY_EMERGENCY_SOUND_ENABLED, value).apply()
    }

    fun setEmergencyClusterThreshold(value: Int) {
        val v = value.coerceIn(2, 6)
        _emergencyClusterThreshold.value = v
        prefs.edit().putInt(KEY_EMERGENCY_CLUSTER_THRESHOLD, v).apply()
    }

    fun setEmergencyClusterRadiusM(value: Int) {
        val v = value.coerceIn(50, 500)
        _emergencyClusterRadiusM.value = v
        prefs.edit().putInt(KEY_EMERGENCY_CLUSTER_RADIUS_M, v).apply()
    }

    fun setRadarShowAll(value: Boolean) {
        _radarShowAll.value = value
        prefs.edit().putBoolean(KEY_RADAR_SHOW_ALL, value).apply()
    }

    fun setRadarShowEmergency(value: Boolean) {
        _radarShowEmergency.value = value
        prefs.edit().putBoolean(KEY_RADAR_SHOW_EMERGENCY, value).apply()
    }

    fun setRadarShowPersonal(value: Boolean) {
        _radarShowPersonal.value = value
        prefs.edit().putBoolean(KEY_RADAR_SHOW_PERSONAL, value).apply()
    }

    fun setRadarShowOther(value: Boolean) {
        _radarShowOther.value = value
        prefs.edit().putBoolean(KEY_RADAR_SHOW_OTHER, value).apply()
    }

    fun setEmergencyOnlyMode(value: Boolean) {
        _emergencyOnlyMode.value = value
        prefs.edit().putBoolean(KEY_EMERGENCY_ONLY_MODE, value).apply()
    }

    fun setRadarTransport(value: String) {
        val v = if (value in listOf("ALL", "BLE", "WIFI")) value else "ALL"
        _radarTransport.value = v
        prefs.edit().putString(KEY_RADAR_TRANSPORT, v).apply()
    }

    companion object {
        private const val KEY_SCAN_INTERVAL = "scan_interval_sec"
        private const val KEY_ALERT_RADIUS = "alert_radius_m"
        private const val KEY_ALERT_COOLDOWN = "alert_cooldown_min"
        private const val KEY_BATTERY_SAVER = "battery_saver"
        private const val KEY_KEEP_DAYS = "keep_days"

        private const val KEY_EMERGENCY_AUTO_ALERT = "emergency_auto_alert"
        private const val KEY_EMERGENCY_RSSI_THRESHOLD = "emergency_rssi_threshold"
        private const val KEY_EMERGENCY_COOLDOWN_MIN = "emergency_cooldown_min"
        private const val KEY_EMERGENCY_SOUND_ENABLED = "emergency_sound_enabled"
        private const val KEY_EMERGENCY_CLUSTER_THRESHOLD = "emergency_cluster_threshold"
        private const val KEY_EMERGENCY_CLUSTER_RADIUS_M = "emergency_cluster_radius_m"

        private const val KEY_RADAR_SHOW_ALL = "radar_show_all"
        private const val KEY_RADAR_SHOW_EMERGENCY = "radar_show_emergency"
        private const val KEY_RADAR_SHOW_PERSONAL = "radar_show_personal"
        private const val KEY_RADAR_SHOW_OTHER = "radar_show_other"
        private const val KEY_EMERGENCY_ONLY_MODE = "emergency_only_mode"
        private const val KEY_RADAR_TRANSPORT = "radar_transport"

        @Volatile
        private var instance: Settings? = null

        fun getInstance(context: Context): Settings {
            return instance ?: synchronized(this) {
                instance ?: Settings(context.applicationContext).also { instance = it }
            }
        }
    }
}

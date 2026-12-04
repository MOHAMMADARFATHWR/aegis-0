package com.example.data

import android.content.Context
import com.example.ui.state.PowerProfile

/**
 * Synchronous SharedPreferences store for safety-critical shell toggles.
 * Uses commit() for RF-Silent, SOS state, active track recording, and check-in deadline
 * so critical safety state survives immediate process death (§10.4).
 */
interface ShellPreferences {
    fun isRfSilent(): Boolean
    fun setRfSilent(enabled: Boolean)
    fun isNightRedMode(): Boolean
    fun setNightRedMode(enabled: Boolean)
    fun getPowerProfile(): PowerProfile?
    fun setPowerProfile(profile: PowerProfile?)

    fun getCheckInDeadlineMs(): Long? = null
    fun setCheckInDeadlineMs(deadlineMs: Long?) = Unit
    fun getCheckInIntervalMinutes(): Int = 30
    fun setCheckInIntervalMinutes(minutes: Int) = Unit
    fun getRfRetentionHours(): Int = 24
    fun setRfRetentionHours(hours: Int) = Unit
    fun getStrideMeters(): Float = 0.72f
    fun setStrideMeters(meters: Float) = Unit
    fun isActiveTrackRecording(): Boolean = false
    fun setActiveTrackRecording(active: Boolean) = Unit

    // Phase 6 Hardening: SOS process-death restoration, FLAG_SECURE, and Vault Lock / Duress PIN
    fun getPersistedSosNote(): String? = null
    fun setPersistedSosNote(note: String?) = Unit
    fun isFlagSecureEnabled(): Boolean = false
    fun setFlagSecureEnabled(enabled: Boolean) = Unit
    fun getNormalPinHash(): String? = null
    fun setNormalPinHash(hash: String?) = Unit
    fun getDuressPinHash(): String? = null
    fun setDuressPinHash(hash: String?) = Unit
    fun isDuressVaultActive(): Boolean = false
    fun setDuressVaultActive(active: Boolean) = Unit
    fun getPinFailedAttempts(): Int = 0
    fun setPinFailedAttempts(count: Int) = Unit
    fun getPinLockoutUntilMs(): Long = 0L
    fun setPinLockoutUntilMs(timestampMs: Long) = Unit
    fun isImperialUnits(): Boolean = false
    fun setImperialUnits(enabled: Boolean) = Unit
    fun clearAll() = Unit
}

class AndroidShellPreferences(context: Context) : ShellPreferences {
    private val prefs = context.applicationContext
        .getSharedPreferences("aegis_shell_prefs", Context.MODE_PRIVATE)

    override fun isRfSilent(): Boolean = prefs.getBoolean(KEY_RF_SILENT, false)

    override fun setRfSilent(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_RF_SILENT, enabled).commit()
    }

    override fun isNightRedMode(): Boolean = prefs.getBoolean(KEY_NIGHT_RED, false)

    override fun setNightRedMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_NIGHT_RED, enabled).apply()
    }

    override fun getPowerProfile(): PowerProfile? {
        val raw = prefs.getString(KEY_POWER_PROFILE, null) ?: return null
        return runCatching { PowerProfile.valueOf(raw) }.getOrNull()
    }

    override fun setPowerProfile(profile: PowerProfile?) {
        val editor = prefs.edit()
        if (profile == null) {
            editor.remove(KEY_POWER_PROFILE)
        } else {
            editor.putString(KEY_POWER_PROFILE, profile.name)
        }
        editor.apply()
    }

    override fun getCheckInDeadlineMs(): Long? {
        val v = prefs.getLong(KEY_CHECKIN_DEADLINE, -1L)
        return if (v > 0L) v else null
    }

    override fun setCheckInDeadlineMs(deadlineMs: Long?) {
        val editor = prefs.edit()
        if (deadlineMs == null) {
            editor.remove(KEY_CHECKIN_DEADLINE)
        } else {
            editor.putLong(KEY_CHECKIN_DEADLINE, deadlineMs)
        }
        editor.commit()
    }

    override fun getCheckInIntervalMinutes(): Int =
        prefs.getInt(KEY_CHECKIN_INTERVAL_MIN, 30).coerceIn(5, 720)

    override fun setCheckInIntervalMinutes(minutes: Int) {
        prefs.edit().putInt(KEY_CHECKIN_INTERVAL_MIN, minutes.coerceIn(5, 720)).apply()
    }

    override fun getRfRetentionHours(): Int = prefs.getInt(KEY_RF_RETENTION_HOURS, 24)

    override fun setRfRetentionHours(hours: Int) {
        prefs.edit().putInt(KEY_RF_RETENTION_HOURS, hours.coerceIn(1, 168)).apply()
    }

    override fun getStrideMeters(): Float = prefs.getFloat(KEY_STRIDE_METERS, 0.72f).coerceIn(0.4f, 1.3f)

    override fun setStrideMeters(meters: Float) {
        prefs.edit().putFloat(KEY_STRIDE_METERS, meters.coerceIn(0.4f, 1.3f)).apply()
    }

    override fun isActiveTrackRecording(): Boolean = prefs.getBoolean(KEY_TRACK_RECORDING, false)

    override fun setActiveTrackRecording(active: Boolean) {
        prefs.edit().putBoolean(KEY_TRACK_RECORDING, active).commit()
    }

    override fun getPersistedSosNote(): String? = prefs.getString(KEY_SOS_NOTE, null)

    override fun setPersistedSosNote(note: String?) {
        val editor = prefs.edit()
        if (note == null) {
            editor.remove(KEY_SOS_NOTE)
        } else {
            editor.putString(KEY_SOS_NOTE, note.take(140))
        }
        editor.commit()
    }

    override fun isFlagSecureEnabled(): Boolean = prefs.getBoolean(KEY_FLAG_SECURE, false)

    override fun setFlagSecureEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FLAG_SECURE, enabled).commit()
    }

    override fun getNormalPinHash(): String? = prefs.getString(KEY_NORMAL_PIN_HASH, null)

    override fun setNormalPinHash(hash: String?) {
        val editor = prefs.edit()
        if (hash == null) editor.remove(KEY_NORMAL_PIN_HASH) else editor.putString(KEY_NORMAL_PIN_HASH, hash)
        editor.commit()
    }

    override fun getDuressPinHash(): String? = prefs.getString(KEY_DURESS_PIN_HASH, null)

    override fun setDuressPinHash(hash: String?) {
        val editor = prefs.edit()
        if (hash == null) editor.remove(KEY_DURESS_PIN_HASH) else editor.putString(KEY_DURESS_PIN_HASH, hash)
        editor.commit()
    }

    override fun isDuressVaultActive(): Boolean = prefs.getBoolean(KEY_DURESS_ACTIVE, false)

    override fun setDuressVaultActive(active: Boolean) {
        prefs.edit().putBoolean(KEY_DURESS_ACTIVE, active).commit()
    }

    override fun getPinFailedAttempts(): Int = prefs.getInt(KEY_PIN_FAILED_ATTEMPTS, 0)
    override fun setPinFailedAttempts(count: Int) { prefs.edit().putInt(KEY_PIN_FAILED_ATTEMPTS, count.coerceAtLeast(0)).commit() }
    override fun getPinLockoutUntilMs(): Long = prefs.getLong(KEY_PIN_LOCKOUT_UNTIL, 0L)
    override fun setPinLockoutUntilMs(timestampMs: Long) { prefs.edit().putLong(KEY_PIN_LOCKOUT_UNTIL, timestampMs.coerceAtLeast(0L)).commit() }

    override fun isImperialUnits(): Boolean = prefs.getBoolean(KEY_IMPERIAL_UNITS, false)
    override fun setImperialUnits(enabled: Boolean) { prefs.edit().putBoolean(KEY_IMPERIAL_UNITS, enabled).apply() }

    override fun clearAll() {
        prefs.edit().clear().commit()
    }

    private companion object {
        const val KEY_RF_SILENT = "rf_silent_enabled"
        const val KEY_NIGHT_RED = "night_red_mode"
        const val KEY_POWER_PROFILE = "power_profile_override"
        const val KEY_CHECKIN_DEADLINE = "checkin_deadline_ms"
        const val KEY_CHECKIN_INTERVAL_MIN = "checkin_interval_min"
        const val KEY_RF_RETENTION_HOURS = "rf_retention_hours"
        const val KEY_STRIDE_METERS = "stride_meters"
        const val KEY_TRACK_RECORDING = "active_track_recording"
        const val KEY_SOS_NOTE = "persisted_sos_note"
        const val KEY_FLAG_SECURE = "flag_secure_enabled"
        const val KEY_NORMAL_PIN_HASH = "normal_pin_hash"
        const val KEY_DURESS_PIN_HASH = "duress_pin_hash"
        const val KEY_DURESS_ACTIVE = "duress_vault_active"
        const val KEY_PIN_FAILED_ATTEMPTS = "pin_failed_attempts"
        const val KEY_PIN_LOCKOUT_UNTIL = "pin_lockout_until_ms"
        const val KEY_IMPERIAL_UNITS = "imperial_units_enabled"
    }
}

package com.relapse.fingerlock.data

import android.content.Context

/** Persistent settings (SharedPreferences). Holds preferences only, never any credential or biometric data. */
class SettingsRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var lockInterfaceEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOCK, true)
        set(v) = prefs.edit().putBoolean(KEY_LOCK, v).apply()

    var fingerprintEnabled: Boolean
        get() = prefs.getBoolean(KEY_FINGERPRINT, true)
        set(v) = prefs.edit().putBoolean(KEY_FINGERPRINT, v).apply()

    var deviceCredentialEnabled: Boolean
        get() = prefs.getBoolean(KEY_CREDENTIAL, true)
        set(v) = prefs.edit().putBoolean(KEY_CREDENTIAL, v).apply()

    var vibrateOnFailure: Boolean
        get() = prefs.getBoolean(KEY_VIBRATE, true)
        set(v) = prefs.edit().putBoolean(KEY_VIBRATE, v).apply()

    var successAnimationEnabled: Boolean
        get() = prefs.getBoolean(KEY_SUCCESS_ANIM, true)
        set(v) = prefs.edit().putBoolean(KEY_SUCCESS_ANIM, v).apply()

    var amoledTheme: Boolean
        get() = prefs.getBoolean(KEY_AMOLED, true)
        set(v) = prefs.edit().putBoolean(KEY_AMOLED, v).apply()

    var showClockAndDate: Boolean
        get() = prefs.getBoolean(KEY_CLOCK, true)
        set(v) = prefs.edit().putBoolean(KEY_CLOCK, v).apply()

    private companion object {
        const val FILE = "fingerlock_settings"
        const val KEY_LOCK = "lock_interface_enabled"
        const val KEY_FINGERPRINT = "fingerprint_enabled"
        const val KEY_CREDENTIAL = "device_credential_enabled"
        const val KEY_VIBRATE = "vibrate_on_failure"
        const val KEY_SUCCESS_ANIM = "success_animation"
        const val KEY_AMOLED = "amoled_theme"
        const val KEY_CLOCK = "show_clock_date"
    }
}

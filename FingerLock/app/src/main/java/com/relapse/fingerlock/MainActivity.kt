package com.relapse.fingerlock

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.relapse.fingerlock.auth.Availability
import com.relapse.fingerlock.auth.BiometricAuthManager
import com.relapse.fingerlock.data.SettingsRepository
import com.relapse.fingerlock.ui.LockScreenActivity
import com.relapse.fingerlock.ui.SettingsActivity

/**
 * Dashboard. When the custom lock interface is enabled, opening the app (or returning to it from the
 * background) shows the lock interface first.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.lockNowButton).setOnClickListener {
            AppLock.unlocked = false
            openLock()
        }
        findViewById<Button>(R.id.settingsButton).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onStart() {
        super.onStart()
        AppLock.onActivityStarted()
        refreshStatus()
        requireUnlockIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus() // the user may have enrolled a fingerprint / set a PIN in Android Settings meanwhile
    }

    override fun onStop() {
        AppLock.onActivityStopped(isChangingConfigurations)
        super.onStop()
    }

    private fun requireUnlockIfNeeded() {
        if (!settings.lockInterfaceEnabled || AppLock.unlocked || AppLock.lockActive) return
        // Never lock the user out of their own app when no authentication is possible on this phone.
        if (!BiometricAuthManager.anyMethodUsable(this, settings)) return
        openLock()
    }

    private fun openLock() {
        if (AppLock.lockActive) return
        startActivity(Intent(this, LockScreenActivity::class.java))
    }

    private fun refreshStatus() {
        val fingerprint = when (BiometricAuthManager.fingerprintAvailability(this)) {
            Availability.AVAILABLE -> R.string.status_ready
            Availability.NO_HARDWARE -> R.string.status_no_hw
            Availability.NO_ENROLLED -> R.string.status_no_enrolled
            Availability.HARDWARE_UNAVAILABLE -> R.string.status_hw_unavailable
            Availability.UPDATE_REQUIRED -> R.string.status_update_required
            Availability.UNSUPPORTED -> R.string.status_unsupported
            else -> R.string.status_unknown
        }
        val secure = BiometricAuthManager.isDeviceSecure(this)
        findViewById<TextView>(R.id.statusFingerprint).text =
            getString(R.string.status_fingerprint, getString(fingerprint))
        findViewById<TextView>(R.id.statusDeviceLock).text = getString(
            R.string.status_device_lock,
            getString(if (secure) R.string.status_configured else R.string.status_not_configured)
        )
        findViewById<TextView>(R.id.statusLockInterface).text = getString(
            R.string.status_lock_interface,
            getString(if (settings.lockInterfaceEnabled) R.string.status_enabled else R.string.status_disabled)
        )
        findViewById<View>(R.id.warningText).visibility =
            if (BiometricAuthManager.anyMethodUsable(this, settings)) View.GONE else View.VISIBLE
    }
}

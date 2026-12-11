package com.relapse.fingerlock.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.materialswitch.MaterialSwitch
import com.relapse.fingerlock.AppLock
import com.relapse.fingerlock.R
import com.relapse.fingerlock.auth.BiometricAuthManager
import com.relapse.fingerlock.data.SettingsRepository

class SettingsActivity : AppCompatActivity() {

    private lateinit var settings: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)
        setContentView(R.layout.activity_settings)

        bind(R.id.swLock, settings.lockInterfaceEnabled) { settings.lockInterfaceEnabled = it }
        bind(R.id.swVibrate, settings.vibrateOnFailure) { settings.vibrateOnFailure = it }
        bind(R.id.swSuccessAnim, settings.successAnimationEnabled) { settings.successAnimationEnabled = it }
        bind(R.id.swAmoled, settings.amoledTheme) { settings.amoledTheme = it }
        bind(R.id.swClock, settings.showClockAndDate) { settings.showClockAndDate = it }

        val fingerprint = findViewById<MaterialSwitch>(R.id.swFingerprint)
        val credential = findViewById<MaterialSwitch>(R.id.swCredential)
        fingerprint.isChecked = settings.fingerprintEnabled
        credential.isChecked = settings.deviceCredentialEnabled
        fingerprint.setOnCheckedChangeListener { button, checked ->
            if (!checked && !settings.deviceCredentialEnabled) {
                refuseLastMethod { button.isChecked = true } // keep one way to authenticate
            } else {
                settings.fingerprintEnabled = checked
            }
        }
        credential.setOnCheckedChangeListener { button, checked ->
            if (!checked && !settings.fingerprintEnabled) {
                refuseLastMethod { button.isChecked = true }
            } else {
                settings.deviceCredentialEnabled = checked
            }
        }

        findViewById<TextView>(R.id.aboutText).text = getString(
            R.string.about_text, versionName(), Build.VERSION.RELEASE, Build.VERSION.SDK_INT
        )
    }

    override fun onStart() {
        super.onStart()
        AppLock.onActivityStarted()
        // Coming back to Settings after the app was in the background must also require authentication.
        if (settings.lockInterfaceEnabled && !AppLock.unlocked && !AppLock.lockActive &&
            BiometricAuthManager.anyMethodUsable(this, settings)
        ) {
            startActivity(Intent(this, LockScreenActivity::class.java))
        }
    }

    override fun onStop() {
        AppLock.onActivityStopped(isChangingConfigurations)
        super.onStop()
    }

    private fun bind(id: Int, initial: Boolean, onChange: (Boolean) -> Unit) {
        val sw = findViewById<MaterialSwitch>(id)
        sw.isChecked = initial
        sw.setOnCheckedChangeListener { _, checked -> onChange(checked) }
    }

    private fun refuseLastMethod(revert: () -> Unit) {
        Toast.makeText(this, R.string.keep_one_method, Toast.LENGTH_SHORT).show()
        revert()
    }

    @Suppress("DEPRECATION")
    private fun versionName(): String =
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "1.0"
}

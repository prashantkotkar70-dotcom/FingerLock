package com.relapse.fingerlock.auth

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import com.relapse.fingerlock.R
import com.relapse.fingerlock.data.SettingsRepository

/**
 * Bridge to Android's official authentication UI. Create it in Activity.onCreate (BiometricPrompt and the
 * activity-result launcher must be registered before the activity is STARTED) and call [release] in onDestroy.
 *
 *  - Fingerprint: BiometricPrompt with BIOMETRIC_STRONG. Android shows the sensor UI and verifies the finger.
 *  - Device credential: BiometricPrompt with DEVICE_CREDENTIAL on Android 11+ (API 30+). On Android 8-10
 *    BiometricPrompt cannot offer credential-only, so the official
 *    KeyguardManager.createConfirmDeviceCredentialIntent() system screen is used instead.
 *
 * Success is reported to [AuthenticationManager] only from Android's own success callbacks.
 * Nothing is read, stored or imitated here.
 */
class BiometricAuthManager(
    private val activity: FragmentActivity,
    private val auth: AuthenticationManager,
    private val settings: SettingsRepository
) {
    @Volatile private var released = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val keyguard: KeyguardManager = activity.getSystemService(KeyguardManager::class.java)

    // Android 8-10 credential screen result. RESULT_OK is returned by the system only after it verified the credential.
    private val legacyCredentialLauncher = activity.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (released) return@registerForActivityResult
        if (result.resultCode == Activity.RESULT_OK) auth.onSucceeded(AuthMethod.DEVICE_CREDENTIAL)
        else auth.onCancelled(Reason.USER_CANCELED)
    }

    // ONE prompt object per activity: androidx keeps a single client callback per activity, so two
    // BiometricPrompt instances would overwrite each other. The callback dispatches by the running method.
    private val prompt = BiometricPrompt(
        activity,
        ContextCompat.getMainExecutor(activity),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (released) return
                val method = auth.current.method ?: return
                auth.onSucceeded(method)
            }

            override fun onAuthenticationFailed() {
                if (released) return
                auth.onAttemptRejected()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (released) return
                handleError(errorCode)
            }
        }
    )

    fun startFingerprint() {
        if (released) return
        if (!settings.fingerprintEnabled) { auth.onFailed(Reason.DISABLED); return }
        val availability = fingerprintAvailability(activity)
        if (availability != Availability.AVAILABLE) { auth.onFailed(availability.toReason()); return }
        if (!auth.begin(AuthMethod.FINGERPRINT)) return

        val credentialPossible = settings.deviceCredentialEnabled && isDeviceSecure(activity)
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.prompt_title))
            .setSubtitle(activity.getString(R.string.prompt_subtitle))
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            // Required when DEVICE_CREDENTIAL is not allowed. Pressing it switches to the PIN/password flow.
            .setNegativeButtonText(
                activity.getString(if (credentialPossible) R.string.use_pin_password else R.string.cancel)
            )
            .setConfirmationRequired(false)
            .build()
        try {
            prompt.authenticate(info)
        } catch (e: Exception) {
            auth.onFailed(Reason.ERROR)
        }
    }

    fun startDeviceCredential() {
        if (released) return
        if (!settings.deviceCredentialEnabled) { auth.onFailed(Reason.DISABLED); return }
        if (!isDeviceSecure(activity)) { auth.onFailed(Reason.NOT_SECURE); return }
        if (!auth.begin(AuthMethod.DEVICE_CREDENTIAL)) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(activity.getString(R.string.prompt_title))
                    .setSubtitle(activity.getString(R.string.prompt_credential_subtitle))
                    .setAllowedAuthenticators(DEVICE_CREDENTIAL) // no negative button allowed with this
                    .build()
                prompt.authenticate(info)
            } else {
                val intent = keyguard.createConfirmDeviceCredentialIntent(
                    activity.getString(R.string.prompt_title),
                    activity.getString(R.string.prompt_credential_subtitle)
                )
                if (intent == null) auth.onFailed(Reason.NOT_SECURE) else legacyCredentialLauncher.launch(intent)
            }
        } catch (e: Exception) {
            auth.onFailed(Reason.ERROR)
        }
    }

    fun release() {
        released = true
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun handleError(code: Int) {
        when (code) {
            BiometricPrompt.ERROR_NEGATIVE_BUTTON -> {
                val wasFingerprint = auth.current.method == AuthMethod.FINGERPRINT
                auth.onCancelled(Reason.USER_CANCELED)
                // "Use PIN / Password" was pressed: continue with the system credential screen.
                if (wasFingerprint && settings.deviceCredentialEnabled) {
                    mainHandler.post {
                        if (!released && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                            startDeviceCredential()
                        }
                    }
                }
            }
            BiometricPrompt.ERROR_USER_CANCELED -> auth.onCancelled(Reason.USER_CANCELED)
            BiometricPrompt.ERROR_CANCELED -> auth.onCancelled(Reason.SYSTEM_CANCELED) // background / screen off
            BiometricPrompt.ERROR_LOCKOUT -> auth.onFailed(Reason.LOCKOUT)
            BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> auth.onFailed(Reason.LOCKOUT_PERMANENT)
            BiometricPrompt.ERROR_TIMEOUT -> auth.onFailed(Reason.TIMEOUT)
            BiometricPrompt.ERROR_HW_NOT_PRESENT -> auth.onFailed(Reason.NO_HARDWARE)
            BiometricPrompt.ERROR_HW_UNAVAILABLE -> auth.onFailed(Reason.HARDWARE_UNAVAILABLE)
            BiometricPrompt.ERROR_NO_BIOMETRICS -> auth.onFailed(Reason.NO_ENROLLED)
            BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> auth.onFailed(Reason.NOT_SECURE)
            BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED -> auth.onFailed(Reason.UPDATE_REQUIRED)
            else -> auth.onFailed(Reason.ERROR)
        }
    }

    companion object {
        fun fingerprintAvailability(context: Context): Availability {
            if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) {
                return Availability.NO_HARDWARE
            }
            return when (BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG)) {
                BiometricManager.BIOMETRIC_SUCCESS -> Availability.AVAILABLE
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> Availability.NO_HARDWARE
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> Availability.HARDWARE_UNAVAILABLE
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> Availability.NO_ENROLLED
                BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED -> Availability.UPDATE_REQUIRED
                BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED -> Availability.UNSUPPORTED
                else -> Availability.UNKNOWN
            }
        }

        /** True when a PIN / pattern / password is configured on the phone. */
        fun isDeviceSecure(context: Context): Boolean =
            context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

        /** Can the app authenticate the user at all with the methods that are enabled in settings? */
        fun anyMethodUsable(context: Context, settings: SettingsRepository): Boolean {
            val fingerprint = settings.fingerprintEnabled &&
                fingerprintAvailability(context) == Availability.AVAILABLE
            val credential = settings.deviceCredentialEnabled && isDeviceSecure(context)
            return fingerprint || credential
        }
    }
}

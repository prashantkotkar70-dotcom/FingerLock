package com.relapse.fingerlock.ui

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import com.relapse.fingerlock.AppLock
import com.relapse.fingerlock.R
import com.relapse.fingerlock.auth.AuthMethod
import com.relapse.fingerlock.auth.AuthSnapshot
import com.relapse.fingerlock.auth.AuthenticationState
import com.relapse.fingerlock.auth.Availability
import com.relapse.fingerlock.auth.BiometricAuthManager
import com.relapse.fingerlock.auth.Reason
import com.relapse.fingerlock.data.SettingsRepository

/**
 * The custom lock interface (a normal foreground Activity). It does not replace the system lock screen.
 * It closes itself only when the ViewModel's AuthenticationManager reports AUTHENTICATION_SUCCESS.
 */
class LockScreenActivity : AppCompatActivity() {

    private val viewModel: LockViewModel by viewModels()
    private lateinit var settings: SettingsRepository
    private lateinit var biometric: BiometricAuthManager
    private lateinit var scanner: FingerprintScannerView
    private lateinit var statusText: TextView
    private lateinit var pinButton: Button

    private val handler = Handler(Looper.getMainLooper())
    private var shownAttempts = 0

    private val finishRunnable = Runnable {
        // Reached only through render(SUCCESS), which only exists after Android confirmed the user.
        if (viewModel.auth.current.state == AuthenticationState.AUTHENTICATION_SUCCESS && !viewModel.completed) {
            viewModel.completed = true
            AppLock.unlocked = true
            setResult(Activity.RESULT_OK)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = SettingsRepository(this)
        setContentView(R.layout.activity_lock)
        AppLock.lockActive = true

        val root = findViewById<View>(R.id.lockRoot)
        scanner = findViewById(R.id.scanner)
        statusText = findViewById(R.id.statusText)
        pinButton = findViewById(R.id.pinButton)

        root.setBackgroundColor(
            ContextCompat.getColor(this, if (settings.amoledTheme) R.color.amoled_black else R.color.dark_gray_bg)
        )
        findViewById<View>(R.id.clockGroup).visibility = if (settings.showClockAndDate) View.VISIBLE else View.INVISIBLE
        pinButton.visibility = if (settings.deviceCredentialEnabled) View.VISIBLE else View.GONE

        setupWindow(root)

        biometric = BiometricAuthManager(this, viewModel.auth, settings)
        shownAttempts = viewModel.auth.current.failedAttempts

        scanner.setOnClickListener { startPreferredMethod() } // only starts the real Android prompt
        pinButton.setOnClickListener { biometric.startDeviceCredential() }

        // Back must not leak past the lock: send the app to the background instead.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                moveTaskToBack(true)
            }
        })

        viewModel.auth.snapshot.observe(this) { render(it) }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        // Post: BiometricPrompt must be started once the activity is fully resumed.
        window.decorView.post { autoStartIfNeeded() }
    }

    override fun onStart() {
        super.onStart()
        AppLock.onActivityStarted()
    }

    override fun onStop() {
        AppLock.onActivityStopped(isChangingConfigurations)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::biometric.isInitialized) biometric.release() // late callbacks are ignored from here on
        AppLock.lockActive = false
        super.onDestroy()
    }

    private fun autoStartIfNeeded() {
        if (isFinishing || isDestroyed) return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        val s = viewModel.auth.current
        when {
            s.state == AuthenticationState.IDLE -> startPreferredMethod()
            // The system cancelled the prompt (app went to background / screen turned off): ask again.
            s.state == AuthenticationState.AUTHENTICATION_CANCELLED && s.reason == Reason.SYSTEM_CANCELED -> {
                viewModel.auth.reset()
                startPreferredMethod()
            }
        }
    }

    private fun startPreferredMethod() {
        val s = viewModel.auth.current.state
        if (s == AuthenticationState.AUTHENTICATING_FINGERPRINT ||
            s == AuthenticationState.AUTHENTICATING_DEVICE_CREDENTIAL ||
            s == AuthenticationState.AUTHENTICATION_SUCCESS
        ) return
        val fingerprintReady = settings.fingerprintEnabled &&
            BiometricAuthManager.fingerprintAvailability(this) == Availability.AVAILABLE
        when {
            fingerprintReady -> biometric.startFingerprint()
            settings.deviceCredentialEnabled -> biometric.startDeviceCredential()
            else -> biometric.startFingerprint() // reports exactly why it cannot be used
        }
    }

    private fun render(s: AuthSnapshot) {
        if (s.failedAttempts > shownAttempts) {
            shownAttempts = s.failedAttempts
            scanner.flashError()
            if (settings.vibrateOnFailure) Haptics.error(this)
        }
        if (s.state != AuthenticationState.AUTHENTICATION_FAILED) viewModel.failureFeedbackDone = false

        when (s.state) {
            AuthenticationState.IDLE -> {
                scanner.setMode(FingerprintScannerView.Mode.IDLE)
                setStatus(R.string.hint_touch_sensor, StatusTone.NORMAL)
            }
            AuthenticationState.AUTHENTICATING_FINGERPRINT -> {
                scanner.setMode(FingerprintScannerView.Mode.SCANNING)
                if (s.reason == Reason.NOT_RECOGNIZED) setStatus(R.string.fp_not_recognized, StatusTone.ERROR)
                else setStatus(R.string.hint_touch_sensor, StatusTone.NORMAL)
            }
            AuthenticationState.AUTHENTICATING_DEVICE_CREDENTIAL -> {
                scanner.setMode(FingerprintScannerView.Mode.SCANNING)
                setStatus(R.string.hint_enter_credential, StatusTone.NORMAL)
            }
            AuthenticationState.AUTHENTICATION_FAILED -> {
                scanner.setMode(FingerprintScannerView.Mode.ERROR)
                setStatus(messageFor(s.reason), StatusTone.ERROR)
                if (!viewModel.failureFeedbackDone) {
                    viewModel.failureFeedbackDone = true
                    if (settings.vibrateOnFailure) Haptics.error(this)
                }
            }
            AuthenticationState.AUTHENTICATION_CANCELLED -> {
                scanner.setMode(FingerprintScannerView.Mode.IDLE)
                setStatus(R.string.auth_cancelled, StatusTone.NORMAL)
            }
            AuthenticationState.AUTHENTICATION_SUCCESS -> {
                val animate = settings.successAnimationEnabled
                scanner.setMode(if (animate) FingerprintScannerView.Mode.SUCCESS else FingerprintScannerView.Mode.IDLE)
                setStatus(
                    if (s.method == AuthMethod.FINGERPRINT) R.string.fp_verified else R.string.device_verified,
                    StatusTone.SUCCESS
                )
                handler.removeCallbacks(finishRunnable)
                handler.postDelayed(finishRunnable, if (animate) SUCCESS_DELAY_MS else 0L)
            }
        }
    }

    private enum class StatusTone { NORMAL, ERROR, SUCCESS }

    private fun setStatus(resId: Int, tone: StatusTone) {
        statusText.setText(resId)
        statusText.setTextColor(
            ContextCompat.getColor(
                this,
                when (tone) {
                    StatusTone.NORMAL -> R.color.text_hint
                    StatusTone.ERROR -> R.color.error_red
                    StatusTone.SUCCESS -> R.color.success_green
                }
            )
        )
    }

    private fun messageFor(reason: Reason): Int = when (reason) {
        Reason.NOT_RECOGNIZED -> R.string.fp_not_recognized
        Reason.LOCKOUT -> R.string.err_lockout
        Reason.LOCKOUT_PERMANENT -> R.string.err_lockout_permanent
        Reason.TIMEOUT -> R.string.err_timeout
        Reason.NO_HARDWARE -> R.string.err_no_hw
        Reason.NO_ENROLLED -> R.string.err_no_enrolled
        Reason.HARDWARE_UNAVAILABLE -> R.string.err_hw_unavailable
        Reason.NOT_SECURE -> R.string.err_not_secure
        Reason.UPDATE_REQUIRED -> R.string.err_update_required
        Reason.UNSUPPORTED -> R.string.err_unsupported
        Reason.DISABLED -> R.string.err_disabled
        else -> R.string.err_generic
    }

    private fun setupWindow(root: View) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = lp
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private companion object {
        const val SUCCESS_DELAY_MS = 750L
    }
}

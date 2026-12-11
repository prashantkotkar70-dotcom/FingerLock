package com.relapse.fingerlock.auth

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

/**
 * The authentication state machine. Pure logic, no Android UI.
 *
 * Rules enforced here:
 *  - SUCCESS is reachable only from an AUTHENTICATING_* state and only through [onSucceeded],
 *    which BiometricAuthManager calls solely from Android's verified callbacks.
 *  - Once SUCCESS is reached every further callback is ignored (no duplicate unlocks).
 *  - Failure / cancellation can never turn into success.
 *
 * All methods must be called on the main thread (BiometricPrompt delivers callbacks there).
 */
class AuthenticationManager {

    private val _snapshot = MutableLiveData(AuthSnapshot())
    val snapshot: LiveData<AuthSnapshot> get() = _snapshot
    val current: AuthSnapshot get() = _snapshot.value ?: AuthSnapshot()

    private fun isAuthenticating(state: AuthenticationState) =
        state == AuthenticationState.AUTHENTICATING_FINGERPRINT ||
            state == AuthenticationState.AUTHENTICATING_DEVICE_CREDENTIAL

    /** Starts a session. Returns false (and changes nothing) if one is already running or finished. */
    fun begin(method: AuthMethod): Boolean {
        val c = current
        if (isAuthenticating(c.state) || c.state == AuthenticationState.AUTHENTICATION_SUCCESS) return false
        _snapshot.value = c.copy(
            state = if (method == AuthMethod.FINGERPRINT) AuthenticationState.AUTHENTICATING_FINGERPRINT
            else AuthenticationState.AUTHENTICATING_DEVICE_CREDENTIAL,
            method = method,
            reason = Reason.NONE
        )
        return true
    }

    /** Android confirmed the user. [method] must match the session that is running. */
    fun onSucceeded(method: AuthMethod) {
        val c = current
        if (!isAuthenticating(c.state) || c.method != method) return
        _snapshot.value = c.copy(state = AuthenticationState.AUTHENTICATION_SUCCESS, reason = Reason.VERIFIED)
    }

    /** A finger was read but not recognised. The system prompt stays open; the session continues. */
    fun onAttemptRejected() {
        val c = current
        if (c.state != AuthenticationState.AUTHENTICATING_FINGERPRINT) return
        _snapshot.value = c.copy(reason = Reason.NOT_RECOGNIZED, failedAttempts = c.failedAttempts + 1)
    }

    /** Terminal failure (lockout, hardware problem, nothing enrolled, ...). */
    fun onFailed(reason: Reason) {
        val c = current
        if (c.state == AuthenticationState.AUTHENTICATION_SUCCESS) return
        _snapshot.value = c.copy(state = AuthenticationState.AUTHENTICATION_FAILED, reason = reason)
    }

    /** The user or the system cancelled. Never counts as success. */
    fun onCancelled(reason: Reason) {
        val c = current
        if (!isAuthenticating(c.state)) return
        _snapshot.value = c.copy(state = AuthenticationState.AUTHENTICATION_CANCELLED, reason = reason)
    }

    /** Back to IDLE so a new attempt can start. Ignored while authenticating or after success. */
    fun reset() {
        val c = current
        if (isAuthenticating(c.state) || c.state == AuthenticationState.AUTHENTICATION_SUCCESS) return
        _snapshot.value = c.copy(state = AuthenticationState.IDLE, method = null, reason = Reason.NONE)
    }
}

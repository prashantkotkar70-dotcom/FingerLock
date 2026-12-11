package com.relapse.fingerlock.auth

/** Every state the lock interface can be in. Only AUTHENTICATION_SUCCESS may ever lead to unlocking. */
enum class AuthenticationState {
    IDLE,
    AUTHENTICATING_FINGERPRINT,
    AUTHENTICATING_DEVICE_CREDENTIAL,
    AUTHENTICATION_FAILED,
    AUTHENTICATION_CANCELLED,
    AUTHENTICATION_SUCCESS
}

enum class AuthMethod { FINGERPRINT, DEVICE_CREDENTIAL }

/** What the device can do right now (fingerprint side). */
enum class Availability {
    AVAILABLE, NO_HARDWARE, NO_ENROLLED, HARDWARE_UNAVAILABLE, NOT_SECURE, UPDATE_REQUIRED, UNSUPPORTED, UNKNOWN
}

/** Why the state is what it is. The UI maps this to text; the logic layer never touches strings. */
enum class Reason {
    NONE, VERIFIED, NOT_RECOGNIZED, LOCKOUT, LOCKOUT_PERMANENT, TIMEOUT,
    USER_CANCELED, SYSTEM_CANCELED,
    NO_HARDWARE, NO_ENROLLED, HARDWARE_UNAVAILABLE, NOT_SECURE, UPDATE_REQUIRED, UNSUPPORTED,
    DISABLED, ERROR
}

fun Availability.toReason(): Reason = when (this) {
    Availability.AVAILABLE -> Reason.NONE
    Availability.NO_HARDWARE -> Reason.NO_HARDWARE
    Availability.NO_ENROLLED -> Reason.NO_ENROLLED
    Availability.HARDWARE_UNAVAILABLE -> Reason.HARDWARE_UNAVAILABLE
    Availability.NOT_SECURE -> Reason.NOT_SECURE
    Availability.UPDATE_REQUIRED -> Reason.UPDATE_REQUIRED
    Availability.UNSUPPORTED -> Reason.UNSUPPORTED
    Availability.UNKNOWN -> Reason.ERROR
}

/** Immutable view of the authentication session, observed by the UI. */
data class AuthSnapshot(
    val state: AuthenticationState = AuthenticationState.IDLE,
    val method: AuthMethod? = null,
    val reason: Reason = Reason.NONE,
    /** Rejected fingerprint attempts in this session; the UI plays the red animation when it grows. */
    val failedAttempts: Int = 0
)

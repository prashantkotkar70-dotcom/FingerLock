package com.relapse.fingerlock.ui

import androidx.lifecycle.ViewModel
import com.relapse.fingerlock.auth.AuthenticationManager

/** Survives rotation / activity recreation so the authentication session is never lost or duplicated. */
class LockViewModel : ViewModel() {
    val auth = AuthenticationManager()

    /** The lock interface was closed after a real success. Prevents a second finish(). */
    var completed = false

    /** The "failed" haptic for the current FAILED state was already played (not repeated on rotation). */
    var failureFeedbackDone = false
}

package com.relapse.fingerlock

/**
 * App-level lock state shared by the activities (main thread only).
 *
 * [unlocked] becomes true only in LockScreenActivity after AuthenticationManager reached SUCCESS.
 * It is cleared when the last visible activity of the app stops (app goes to background), so coming back
 * asks for authentication again. Configuration changes (rotation) do not clear it.
 */
object AppLock {
    var unlocked: Boolean = false
    /** True while a LockScreenActivity instance exists, so nobody starts a second one. */
    var lockActive: Boolean = false

    private var startedActivities = 0

    fun onActivityStarted() {
        startedActivities++
    }

    fun onActivityStopped(changingConfigurations: Boolean) {
        startedActivities = (startedActivities - 1).coerceAtLeast(0)
        if (startedActivities == 0 && !changingConfigurations) unlocked = false
    }
}

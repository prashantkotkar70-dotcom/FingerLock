# FingerLock

Custom lock interface with REAL Android authentication: fingerprint (BiometricPrompt) and the phone's existing
PIN / pattern / password (system credential screen). Kotlin, XML + Material 3, minSdk 26, targetSdk 34.

## What Android does NOT allow (honest limits)
- A normal app cannot replace the system lock screen (Keyguard) and cannot unlock the phone.
- FingerLock is therefore an **app-level lock**: the lock interface protects this app and closes only after
  Android itself reports a successful fingerprint / device-credential check. The phone's own lock screen is untouched.
- BiometricPrompt cannot be limited to "fingerprint only": if a phone also has strong face unlock, Android may offer it.
- Success is a verified system callback (no CryptoObject), which is right for gating a UI; it is not a cryptographic key release.

## Structure
- `auth/AuthenticationState.kt` states, reasons, snapshot
- `auth/AuthenticationManager.kt` state machine (only AUTHENTICATION_SUCCESS unlocks, duplicates ignored)
- `auth/BiometricAuthManager.kt` BiometricPrompt + credential screen wrapper, availability checks
- `data/SettingsRepository.kt` persisted settings (SharedPreferences)
- `ui/LockScreenActivity.kt`, `LockViewModel.kt`, `FingerprintScannerView.kt`, `Haptics.kt`, `SettingsActivity.kt`
- `MainActivity.kt`, `AppLock.kt` (re-lock when the app goes to background)

## Authentication flow
- Fingerprint: BiometricPrompt, BIOMETRIC_STRONG, negative button = "Use PIN / Password".
- Device credential: Android 11+ BiometricPrompt with DEVICE_CREDENTIAL; Android 8-10 the official
  `createConfirmDeviceCredentialIntent` screen. The app never sees or stores a PIN/password/fingerprint.
- Cancel, lockout, timeout, missing hardware, nothing enrolled, no screen lock: handled, never unlocks.

## Build
GitHub Actions: push this folder (with `.github`) and download the `FingerLock-debug-apk` artifact.
Local: `cd FingerLock && gradle assembleDebug`.

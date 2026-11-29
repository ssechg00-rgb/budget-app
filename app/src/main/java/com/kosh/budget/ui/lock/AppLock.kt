package com.kosh.budget.ui.lock

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.kosh.budget.KoshApp

/** Fingerprint / phone-lock checks used by the lock screen and the Settings switches. */
object AppLock {
    /** Fingerprint or face is enrolled on the phone. */
    fun biometricAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    /** The phone has a fingerprint or at least a screen lock (PIN, pattern, password). */
    fun phoneLockAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    fun pinActive(app: KoshApp): Boolean = app.settings.state.value.pinLock && app.secrets.hasPin()

    /** True when Kosh should ask before opening. */
    fun isActive(app: KoshApp, context: Context): Boolean {
        val s = app.settings.state.value
        return pinActive(app) || (s.fingerprintLock && phoneLockAvailable(context))
    }

    /**
     * Shows the system fingerprint prompt. With Kosh's own PIN on, the prompt offers "Use PIN" instead of
     * the phone lock, so the two never overlap.
     */
    fun prompt(activity: FragmentActivity, app: KoshApp, onResult: (Boolean) -> Unit) {
        val withPin = pinActive(app)
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Kosh")
            .setSubtitle(if (withPin) "Use your fingerprint" else "Use your fingerprint or phone lock")
        if (withPin) {
            builder.setAllowedAuthenticators(BIOMETRIC_WEAK).setNegativeButtonText("Use PIN")
        } else {
            builder.setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onResult(true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onResult(false)
            }
        })
        prompt.authenticate(builder.build())
    }
}

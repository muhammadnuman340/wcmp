package com.numan.wcmp.core.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** What the phone can use to check that it is the owner. */
object DeviceAuth {

    /**
     * Android 10 does not support asking for a strong biometric or a PIN together,
     * so using that pair there would leave every locked app impossible to open.
     */
    val allowedAuthenticators: Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        } else {
            BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        }

    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(allowedAuthenticators) ==
            BiometricManager.BIOMETRIC_SUCCESS

    /**
     * Android 10 without a fingerprint or face asks on a full screen of its own. Everything else shows
     * the question on top of the screen that asks.
     */
    fun asksOnItsOwnScreen(context: Context): Boolean = Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q &&
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) != BiometricManager.BIOMETRIC_SUCCESS

    /** The app that such a screen belongs to, normally Settings. */
    fun pinScreenPackage(context: Context): String? {
        @Suppress("DEPRECATION") // Its replacement is BiometricPrompt
        return context.getSystemService(KeyguardManager::class.java)
            ?.createConfirmDeviceCredentialIntent(null, null)?.`package`
    }

    /** True when the phone has a PIN, pattern or password. */
    fun hasScreenLock(context: Context): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
}

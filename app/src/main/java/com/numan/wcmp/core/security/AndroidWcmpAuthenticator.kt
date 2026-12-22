package com.numan.wcmp.core.security

import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.domain.protection.WcmpAuthenticator
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * Asks for the phone's fingerprint, face or screen lock.
 *
 * @param maxMisreads how many times a fingerprint or face may not match before the attempt fails.
 * More than one, because the owner's own finger is often misread the first time.
 */
class AndroidWcmpAuthenticator(
    private val activity: FragmentActivity,
    private val title: String,
    private val subtitle: String,
    private val maxMisreads: Int = 2
) : WcmpAuthenticator {

    override suspend fun authenticate(): AuthenticationResult =
        suspendCancellableCoroutine { continuation ->
            if (!DeviceAuth.isAvailable(activity)) {
                continuation.resume(AuthenticationResult.UNAVAILABLE)
                return@suspendCancellableCoroutine
            }

            val misreads = AtomicInteger(0)
            fun finish(result: AuthenticationResult) {
                if (continuation.isActive) continuation.resume(result)
            }

            lateinit var prompt: BiometricPrompt
            prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        finish(AuthenticationResult.SUCCESS)
                    }

                    override fun onAuthenticationFailed() {
                        if (misreads.incrementAndGet() >= maxMisreads) {
                            finish(AuthenticationResult.FAILED)
                            prompt.cancelAuthentication()
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        finish(
                            when (errorCode) {
                                BiometricPrompt.ERROR_LOCKOUT,
                                BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> AuthenticationResult.FAILED

                                BiometricPrompt.ERROR_USER_CANCELED,
                                BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                                BiometricPrompt.ERROR_CANCELED ->
                                    if (misreads.get() > 0) AuthenticationResult.FAILED
                                    else AuthenticationResult.CANCELLED

                                else ->
                                    if (misreads.get() > 0) AuthenticationResult.FAILED
                                    else AuthenticationResult.ERROR
                            }
                        )
                    }
                }
            )

            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(DeviceAuth.allowedAuthenticators)
                    .build()
            )
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        }
}

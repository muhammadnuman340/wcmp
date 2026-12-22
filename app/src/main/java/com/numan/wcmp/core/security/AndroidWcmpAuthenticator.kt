package com.numan.wcmp.core.security

import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.withResumed
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.domain.protection.WcmpAuthenticator
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import android.hardware.biometrics.BiometricPrompt as PhonePrompt

/**
 * Asks for the phone's fingerprint, face or screen lock.
 *
 * @param maxMisreads how many times a fingerprint or face may not match before the attempt fails.
 * More than one, because the owner's own finger is often misread the first time.
 * @param onAsked called each time the question opens.
 */
class AndroidWcmpAuthenticator(
    private val activity: FragmentActivity,
    private val title: String,
    private val subtitle: String,
    private val maxMisreads: Int = 2,
    private val onAsked: () -> Unit = {}
) : WcmpAuthenticator {

    /**
     * Asks again when the phone closed the question itself. Android 14 does that when it opens while
     * the screens are still changing places, and says that the user cancelled it. Waiting for the
     * screen to be in front mostly prevents that.
     */
    override suspend fun authenticate(): AuthenticationResult {
        repeat(MAX_SELF_CLOSED) {
            awaitInFront()
            val askedAt = SystemClock.elapsedRealtime()
            val result = ask()
            val isTooFast = SystemClock.elapsedRealtime() - askedAt < FASTEST_PERSON_MILLIS
            if (result != AuthenticationResult.CANCELLED || !isTooFast) return result
            // Pressing Home closes it too, but that also takes this screen away
            delay(SCREEN_GOES_MILLIS)
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return result
        }
        awaitInFront()
        return ask()
    }

    /** The phone ignores the request, without telling us, unless this screen is in front. */
    private suspend fun awaitInFront() {
        activity.lifecycle.withResumed {}
        // Being resumed comes first, and having the focus only once the phone is done switching
        withTimeoutOrNull(MAX_FOCUS_MILLIS) {
            while (!activity.hasWindowFocus()) delay(30)
        }
    }

    private suspend fun ask(): AuthenticationResult =
        suspendCancellableCoroutine { continuation ->
            if (!DeviceAuth.isAvailable(activity)) {
                continuation.resume(AuthenticationResult.UNAVAILABLE)
                return@suspendCancellableCoroutine
            }
            onAsked()
            val question = Question(continuation)
            val close = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) askPhone(question) else askLibrary(question)
            continuation.invokeOnCancellation { close() }
        }

    /** One question and the answers to it. */
    private inner class Question(private val continuation: CancellableContinuation<AuthenticationResult>) {
        private val misreads = AtomicInteger(0)

        fun finish(result: AuthenticationResult) {
            if (continuation.isActive) continuation.resume(result)
        }

        /** @return whether that was the last chance. */
        fun onMisread(): Boolean {
            if (misreads.incrementAndGet() < maxMisreads) return false
            finish(AuthenticationResult.FAILED)
            return true
        }

        /** The phone and the library use the same codes. */
        fun onError(errorCode: Int) = finish(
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

    private fun askLibrary(question: Question): () -> Unit {
        lateinit var prompt: BiometricPrompt
        prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) =
                    question.finish(AuthenticationResult.SUCCESS)

                override fun onAuthenticationFailed() {
                    if (question.onMisread()) prompt.cancelAuthentication()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) =
                    question.onError(errorCode)
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(DeviceAuth.allowedAuthenticators)
                .build()
        )
        return prompt::cancelAuthentication
    }

    /**
     * Android 10 asks for the PIN on a screen of its own, and never answers when ours comes back over
     * it before it is drawn. The library then thinks the question is still open and refuses to ask
     * again, which leaves no way to unlock. Asking the phone directly, each question stands alone.
     */
    @Suppress("DEPRECATION") // Its replacement needs Android 11
    private fun askPhone(question: Question): () -> Unit {
        val signal = CancellationSignal()
        PhonePrompt.Builder(activity)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setDeviceCredentialAllowed(true)
            .build()
            .authenticate(
                signal,
                ContextCompat.getMainExecutor(activity),
                object : PhonePrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: PhonePrompt.AuthenticationResult?) =
                        question.finish(AuthenticationResult.SUCCESS)

                    override fun onAuthenticationFailed() {
                        if (question.onMisread()) signal.cancel()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) =
                        question.onError(errorCode)
                }
            )
        return signal::cancel
    }

    private companion object {
        const val MAX_SELF_CLOSED = 3

        /** Seeing the question, deciding, and closing it takes a person longer than this. */
        const val FASTEST_PERSON_MILLIS = 700L
        const val SCREEN_GOES_MILLIS = 300L

        /** Something else can have the focus for good, such as the notification shade. */
        const val MAX_FOCUS_MILLIS = 1_500L
    }
}

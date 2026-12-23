package com.numan.wcmp.core.security

import android.app.KeyguardManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.withResumed
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.domain.protection.WcmpAuthenticator
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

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
            if (DeviceAuth.asksOnItsOwnScreen(activity)) {
                awaitPinScreenGone()
            } else {
                // Pressing Home closes it too, but that also takes this screen away
                delay(SCREEN_GOES_MILLIS)
                if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return result
            }
        }
        awaitInFront()
        return ask()
    }

    /**
     * When Android 10 asks for the PIN on a screen of its own, it tells whoever asks at that moment that
     * such a screen has closed. If that was an earlier one, the new one is still open, but nobody hears it
     * any more. Asking again before it has closed, and has said so, would lose the next one in turn.
     */
    private suspend fun awaitPinScreenGone() {
        delay(PIN_SCREEN_MILLIS)
        activity.lifecycle.withResumed {}
        delay(PIN_SCREEN_MILLIS)
    }

    /**
     * The phone may ignore the request, without telling us, unless this screen is in front. So nothing may
     * wait between this and asking.
     */
    private suspend fun awaitInFront() {
        while (true) {
            activity.lifecycle.withResumed {}
            // While the phone turns off, or still has its own lock up, this screen can be in front for a
            // moment. The PIN meant for the phone would then go into our question
            val isKnownInUse = comesTrue(LONGEST_LOCKED_MILLIS) { isPhoneInUse() || !isInFront() }
            // Being resumed comes first, and having the focus only once the phone is done switching
            comesTrue(LONGEST_FOCUS_MILLIS) { activity.hasWindowFocus() || !isInFront() }
            if (isInFront() && (isPhoneInUse() || !isKnownInUse)) return
        }
    }

    private fun isInFront() = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private fun isPhoneInUse() = activity.getSystemService(PowerManager::class.java).isInteractive &&
        !activity.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    /** @return false if it took too long, so that no phone can keep us waiting for ever. */
    private suspend fun comesTrue(withinMillis: Long, isTrue: () -> Boolean): Boolean =
        withTimeoutOrNull(withinMillis) {
            while (!isTrue()) delay(30)
            true
        } ?: false

    private suspend fun ask(): AuthenticationResult =
        suspendCancellableCoroutine { continuation ->
            if (!DeviceAuth.isAvailable(activity)) {
                continuation.resume(AuthenticationResult.UNAVAILABLE)
                return@suspendCancellableCoroutine
            }
            onAsked()
            val close = askPhone(Question(continuation))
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

        fun onError(errorCode: Int) = finish(
            when (errorCode) {
                BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT,
                BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT -> AuthenticationResult.FAILED

                BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                BiometricPrompt.BIOMETRIC_ERROR_CANCELED ->
                    if (misreads.get() > 0) AuthenticationResult.FAILED
                    else AuthenticationResult.CANCELLED

                else ->
                    if (misreads.get() > 0) AuthenticationResult.FAILED
                    else AuthenticationResult.ERROR
            }
        )
    }

    /**
     * Asks the phone itself, so that each question stands alone. The library remembers a question that
     * the phone has dropped without an answer, and then refuses to ask again.
     *
     * @return closes the question.
     */
    private fun askPhone(question: Question): () -> Unit {
        val signal = CancellationSignal()
        val builder = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setSubtitle(subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(DeviceAuth.allowedAuthenticators)
        } else {
            @Suppress("DEPRECATION") // Its replacement needs Android 11
            builder.setDeviceCredentialAllowed(true)
        }
        val answers = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) =
                question.finish(AuthenticationResult.SUCCESS)

            override fun onAuthenticationFailed() {
                if (question.onMisread()) signal.cancel()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) =
                question.onError(errorCode)
        }
        try {
            builder.build().authenticate(signal, ContextCompat.getMainExecutor(activity), answers)
        } catch (e: RuntimeException) {
            // A fault in the phone's own code must not take the lock off the screen
            Problems.note("Asking for the screen lock", e)
            question.finish(AuthenticationResult.ERROR)
        }
        return signal::cancel
    }

    companion object {
        /**
         * The phone's question covers the screen that asked, once it is drawn. Whoever can still tap
         * that screen this long after asking sees no question, so the phone has lost it.
         */
        const val LONGEST_DRAW_MILLIS = 1_500L

        private const val MAX_SELF_CLOSED = 3

        /** Seeing the question, deciding, and closing it takes a person longer than this. */
        private const val FASTEST_PERSON_MILLIS = 700L
        private const val SCREEN_GOES_MILLIS = 300L

        /** Something else can have the focus for good, such as the notification shade. */
        private const val LONGEST_FOCUS_MILLIS = 1_500L

        /** The phone's own lock takes this screen away much sooner than this. */
        private const val LONGEST_LOCKED_MILLIS = 5_000L

        /** How long Android 10 takes to open its PIN screen, and to say that it has closed. */
        private const val PIN_SCREEN_MILLIS = 1_500L
    }
}

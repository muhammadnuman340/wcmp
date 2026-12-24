package com.numan.wcmp.core.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.withResumed
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.domain.protection.AuthenticationResult
import com.numan.wcmp.domain.protection.WcmpAuthenticator
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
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

    override suspend fun authenticate(): AuthenticationResult =
        if (DeviceAuth.asksOnItsOwnScreen(activity)) askOnPinScreen() else askOnTop()

    /**
     * Only returns once the person has answered or given up. The phone also closes the question itself:
     *
     * - When it is put away. Nobody gave up then, so it is asked again when the phone is back in use.
     * - Android 14, when the question opens while the screens are still changing places. It then says that
     *   the user cancelled it. Waiting for the screen to be in front mostly prevents that.
     */
    private suspend fun askOnTop(): AuthenticationResult {
        var timesClosed = 0
        while (true) {
            // Should a phone seem to be put away each time the question opens, one has to stay in the end
            val wasInUse = awaitInFront() && timesClosed < MAX_SELF_CLOSED
            val askedAt = SystemClock.elapsedRealtime()
            val result = if (wasInUse) askWhileInUse() else ask()
            if (result != null && result != AuthenticationResult.CANCELLED) return result

            val isPutAway = result == null || wasInUse && !isPhoneInUse()
            val isTooFast = SystemClock.elapsedRealtime() - askedAt < FASTEST_PERSON_MILLIS
            if (isTooFast) timesClosed++
            if (isPutAway) continue
            if (!isTooFast || timesClosed > MAX_SELF_CLOSED) return AuthenticationResult.CANCELLED

            // Pressing Home closes it too, but that also takes this screen away
            delay(SCREEN_GOES_MILLIS)
            if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                return AuthenticationResult.CANCELLED
            }
        }
    }

    /**
     * Android 10 without a fingerprint asks for the PIN on a screen of its own. BiometricPrompt opens that
     * one as well, but tells whoever asked last how it ended, and nobody once the phone has been asleep.
     * The right PIN then goes nowhere. Opened directly, each such screen answers the one that opened it.
     *
     * It says nothing when someone presses Home on it. AppLockController finds that out.
     */
    private suspend fun askOnPinScreen(): AuthenticationResult {
        var timesClosed = 0
        var wasPutAway = false
        val screenOffReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                wasPutAway = true
            }
        }
        val context = activity.applicationContext
        context.registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
        try {
            while (true) {
                awaitInFront()
                wasPutAway = false
                val askedAt = SystemClock.elapsedRealtime()
                val result = openPinScreen()
                if (result != AuthenticationResult.CANCELLED) return result

                // It closes itself when the phone goes to sleep just as it opens
                val isTooFast = SystemClock.elapsedRealtime() - askedAt < FASTEST_PERSON_MILLIS
                if (isTooFast) timesClosed++
                val closedItself = wasPutAway || isTooFast && timesClosed <= MAX_SELF_CLOSED
                // Opening the locked app again closes it too. This question is then called off right here
                activity.lifecycle.withResumed {}
                if (!closedItself) return result
            }
        } finally {
            context.unregisterReceiver(screenOffReceiver)
        }
    }

    private suspend fun openPinScreen(): AuthenticationResult {
        @Suppress("DEPRECATION") // Its replacement is BiometricPrompt
        val pinScreen = activity.getSystemService(KeyguardManager::class.java)
            .createConfirmDeviceCredentialIntent(title, subtitle) ?: return AuthenticationResult.UNAVAILABLE
        val answer = CompletableDeferred<AuthenticationResult>()
        val opener = activity.activityResultRegistry.register(
            UUID.randomUUID().toString(), ActivityResultContracts.StartActivityForResult()
        ) {
            val isRight = it.resultCode == Activity.RESULT_OK
            answer.complete(if (isRight) AuthenticationResult.SUCCESS else AuthenticationResult.CANCELLED)
        }
        try {
            onAsked()
            opener.launch(pinScreen)
        } catch (e: RuntimeException) {
            Problems.note("Opening the PIN screen", e)
            answer.complete(AuthenticationResult.ERROR)
        }
        return try {
            answer.await()
        } finally {
            opener.unregister()
        }
    }

    /**
     * Without this, a question that opens just as the screen turns off is still there on waking. It is on
     * top of the phone's own lock screen then, and the PIN for that one goes into ours.
     *
     * @return null if the phone was put away before there was an answer.
     */
    private suspend fun askWhileInUse(): AuthenticationResult? = coroutineScope {
        val answer = async(start = CoroutineStart.UNDISPATCHED) { ask() }
        do {
            withTimeoutOrNull(LOOK_MILLIS) { answer.join() }
        } while (answer.isActive && isPhoneInUse())
        if (answer.isCompleted) {
            answer.await()
        } else {
            answer.cancel()
            null
        }
    }

    /**
     * The phone may ignore the request, without telling us, unless this screen is in front. So nothing may
     * wait between this and asking.
     *
     * @return whether the phone is in use. If not, it doesn't seem to be, however long one waits. Looking once
     * more would be wrong: its own lock can come up in between, and our question has to close again then.
     */
    private suspend fun awaitInFront(): Boolean {
        while (true) {
            activity.lifecycle.withResumed {}
            // While the phone turns off, or still has its own lock up, this screen can be in front for a
            // moment. The PIN meant for the phone would then go into our question
            val isKnownInUse = comesTrue(LONGEST_LOCKED_MILLIS) { isPhoneInUse() || !isInFront() }
            // Being resumed comes first, and having the focus only once the phone is done switching
            comesTrue(LONGEST_FOCUS_MILLIS) { activity.hasWindowFocus() || !isInFront() }
            val isInUse = isPhoneInUse()
            if (isInFront() && (isInUse || !isKnownInUse)) return isInUse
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

        /** How often to look whether the phone is still in use. */
        private const val LOOK_MILLIS = 250L

        /** Something else can have the focus for good, such as the notification shade. */
        private const val LONGEST_FOCUS_MILLIS = 1_500L

        /** The phone's own lock takes this screen away much sooner than this. */
        private const val LONGEST_LOCKED_MILLIS = 5_000L
    }
}

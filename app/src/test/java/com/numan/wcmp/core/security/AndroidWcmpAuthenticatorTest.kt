package com.numan.wcmp.core.security

import android.app.Application
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.Looper
import android.os.PowerManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.domain.protection.AuthenticationResult
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** When the phone is asked for a fingerprint, face or PIN, and what WCMP makes of its answers. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [AndroidWcmpAuthenticatorTest.Phone::class])
class AndroidWcmpAuthenticatorTest {

    /** Keeps each question, for a test to answer. */
    @Implements(BiometricPrompt::class)
    class Phone {
        @Implementation
        fun authenticate(
            cancel: CancellationSignal,
            executor: Executor,
            callback: BiometricPrompt.AuthenticationCallback
        ) {
            questions += callback
            lastSignal = cancel
            onAsked(cancel)
        }

        companion object {
            val questions = mutableListOf<BiometricPrompt.AuthenticationCallback>()
            private var lastSignal: CancellationSignal? = null

            /** What else happens on this phone when a question opens. */
            var onAsked: (CancellationSignal) -> Unit = {}

            /** Whether WCMP took its last question off the screen. */
            val isLastClosed get() = lastSignal?.isCanceled == true
        }
    }

    private val questions = Phone.questions

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val power = shadowOf(context.getSystemService(PowerManager::class.java))
    private val phoneLock = shadowOf(context.getSystemService(KeyguardManager::class.java))
    private lateinit var screen: ActivityController<FragmentActivity>
    private var result: AuthenticationResult? = null

    /** Questions asked while the screen was not in front. The phone may drop those without an answer. */
    private var askedUnseen = 0

    @Before
    fun openScreen() {
        questions.clear()
        Phone.onAsked = {}
        phoneLock.setIsDeviceSecure(true)
        phoneLock.setKeyguardLocked(false)
        power.turnScreenOn(true)
        phoneHasFingerprint(true)
        screen = Robolectric.buildActivity(FragmentActivity::class.java).create().start().resume().visible()
        screen.windowFocusChanged(true)
    }

    private fun phoneHasFingerprint(value: Boolean) =
        Shadow.extract<ShadowBiometricManager>(context.getSystemService(BiometricManager::class.java))
            .setCanAuthenticate(value)

    private fun ask() {
        val activity = screen.get()
        val authenticator = AndroidWcmpAuthenticator(
            activity, "Title", "Subtitle",
            onAsked = { if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) askedUnseen++ }
        )
        activity.lifecycleScope.launch { result = authenticator.authenticate() }
    }

    private fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private fun closeQuestion() {
        questions.last().onAuthenticationError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "")
        pass(0)
    }

    @Test
    fun `asks as soon as the screen is in front`() {
        screen.windowFocusChanged(false)
        ask()
        pass(500)
        assertEquals(0, questions.size)
        screen.windowFocusChanged(true)
        pass(100)
        assertEquals(1, questions.size)
    }

    @Test
    fun `asks without the focus too, when something else keeps it`() {
        screen.windowFocusChanged(false)
        ask()
        pass(2_000)
        assertEquals(1, questions.size)
        assertEquals(0, askedUnseen)
    }

    /** Found on a virtual phone: the question was ignored, and the owner could not unlock WCMP any more. */
    @Test
    fun `a screen that goes away before the question gets it when it is back`() {
        screen.windowFocusChanged(false)
        ask()
        pass(500)
        screen.pause().stop()
        pass(5_000)
        assertEquals("Nobody is there to answer", 0, questions.size)

        screen.start().resume().windowFocusChanged(true)
        pass(200)
        assertEquals(1, questions.size)
        assertEquals(0, askedUnseen)
        assertNull(result)
    }

    /** Found on a virtual phone: our question was on top of the phone's own lock screen, and took its PIN. */
    @Test
    fun `asks only once the phone itself is unlocked`() {
        phoneLock.setKeyguardLocked(true)
        ask()
        pass(2_000)
        assertEquals(0, questions.size)
        phoneLock.setKeyguardLocked(false)
        pass(100)
        assertEquals(1, questions.size)
    }

    @Test
    fun `does not ask while the screen is turning off`() {
        power.turnScreenOn(false)
        ask()
        pass(1_000)
        screen.pause().stop()
        pass(60_000)
        assertEquals(0, questions.size)

        power.turnScreenOn(true)
        screen.start().resume()
        pass(100)
        assertEquals(1, questions.size)
    }

    @Test
    fun `a phone that always says that it is locked is asked in the end`() {
        phoneLock.setKeyguardLocked(true)
        ask()
        pass(6_000)
        assertEquals(1, questions.size)
    }

    @Test
    fun `asks again when the phone closed the question itself`() {
        ask()
        pass(100)
        closeQuestion()
        pass(1_000)
        assertEquals(2, questions.size)

        pass(3_000)
        closeQuestion()
        assertEquals(AuthenticationResult.CANCELLED, result)
        assertEquals(2, questions.size)
    }

    @Test
    fun `a finger that is misread twice has failed`() {
        ask()
        pass(100)
        questions.last().onAuthenticationFailed()
        pass(100)
        assertNull(result)
        questions.last().onAuthenticationFailed()
        pass(100)
        assertEquals(AuthenticationResult.FAILED, result)
    }

    /** Found on a virtual phone: it opened just as the screen turned off, and was still there on waking. */
    @Test
    fun `putting the phone away closes the question, and it comes back later`() {
        ask()
        pass(100)
        power.turnScreenOn(false)
        pass(300)
        assertTrue(Phone.isLastClosed)
        // The screen is on again before WCMP hears that it was gone
        power.turnScreenOn(true)
        phoneLock.setKeyguardLocked(true)
        pass(2_000)
        screen.pause().stop()
        pass(60_000)
        assertEquals(1, questions.size)

        phoneLock.setKeyguardLocked(false)
        screen.start().resume()
        pass(100)
        assertEquals(2, questions.size)
        assertNull("Nobody gave up", result)
    }

    @Test
    fun `the phone closing the question as it goes to sleep is not giving up`() {
        ask()
        pass(5_000)
        power.turnScreenOn(false)
        closeQuestion()
        pass(1_000)
        assertNull(result)
        power.turnScreenOn(true)
        pass(100)
        assertEquals(2, questions.size)
    }

    @Test
    fun `giving up works on a phone that always says that it is locked`() {
        phoneLock.setKeyguardLocked(true)
        ask()
        pass(6_000)
        assertFalse(Phone.isLastClosed)
        closeQuestion()
        assertEquals(AuthenticationResult.CANCELLED, result)
    }

    @Test
    fun `a phone that says that it is locked while it asks still gets an answer`() {
        Phone.onAsked = { cancel ->
            phoneLock.setKeyguardLocked(true)
            cancel.setOnCancelListener { phoneLock.setKeyguardLocked(false) }
        }
        ask()
        pass(20_000)
        assertFalse("One has to stay", Phone.isLastClosed)
        assertTrue("${questions.size} questions", questions.size <= 4)
        questions.last().onAuthenticationSucceeded(null)
        pass(300)
        assertEquals(AuthenticationResult.SUCCESS, result)
    }

    /** Found on a virtual phone: once the screen has been off, that screen is still there but no longer listens. */
    @Test
    @Config(sdk = [29])
    fun `on Android 10 a PIN screen that was asleep takes only one PIN with it`() {
        phoneHasFingerprint(false)
        ask()
        pass(100)
        screen.pause().stop()
        pass(5_000)
        power.turnScreenOn(false)
        closeQuestion()
        pass(60_000)
        power.turnScreenOn(true)
        pass(5_000)
        assertNull("Nobody gave up", result)
        assertEquals("That screen is still in front", 1, questions.size)

        // The PIN entered there goes nowhere, and a moment later that screen says that it has closed
        screen.start().resume()
        pass(1_000)
        assertEquals("Too early, it would be lost as well", 1, questions.size)
        pass(1_000)
        assertEquals(2, questions.size)
    }

    /**
     * Found on a virtual phone: Android 10 without a fingerprint asks on a screen of its own, and tells whoever
     * asks at that moment when one closes. Each new question was lost to the screen before it, without end.
     */
    @Test
    @Config(sdk = [29])
    fun `on Android 10 an earlier PIN screen that closes late takes only one question with it`() {
        phoneHasFingerprint(false)
        ask()
        pass(100)
        assertEquals(1, questions.size)
        // The earlier one says that it has closed, while the new one opens on top of this screen
        closeQuestion()
        pass(400)
        screen.pause().stop()
        pass(10_000)
        assertNull("The owner has not answered yet", result)
        assertEquals("One is still open", 1, questions.size)

        // The PIN entered there goes nowhere, and a moment later that screen says that it has closed too
        screen.start().resume()
        pass(1_000)
        assertEquals("Too early, it would be lost as well", 1, questions.size)
        pass(1_000)
        assertEquals(2, questions.size)
        questions.last().onAuthenticationSucceeded(null)
        pass(0)
        assertEquals(AuthenticationResult.SUCCESS, result)
    }
}

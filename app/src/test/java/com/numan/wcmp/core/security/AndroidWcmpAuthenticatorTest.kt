package com.numan.wcmp.core.security

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Intent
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
import org.junit.Assert.assertNotNull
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
import org.robolectric.shadows.ShadowActivity
import org.robolectric.shadows.ShadowBiometricManager
import org.robolectric.shadows.ShadowKeyguardManager
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/** When the phone is asked for a fingerprint, face or PIN, and what WCMP makes of its answers. */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35], application = Application::class,
    shadows = [AndroidWcmpAuthenticatorTest.Phone::class, AndroidWcmpAuthenticatorTest.PhoneLock::class]
)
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

    /** The phone's own lock, which can come up at any moment. */
    @Implements(KeyguardManager::class)
    class PhoneLock : ShadowKeyguardManager() {
        @Implementation
        public override fun isKeyguardLocked(): Boolean {
            val isLocked = super.isKeyguardLocked()
            if (--looksUntilLocked == 0) setKeyguardLocked(true)
            return isLocked
        }

        companion object {
            /** It comes up right after someone looked this many times. */
            var looksUntilLocked = 0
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
        PhoneLock.looksUntilLocked = 0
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

    /**
     * Found on a virtual phone, where the screen went off and on again within a second. The phone's own lock came up
     * between two looks, and then nobody looked any more. The PIN for the phone went into our question.
     */
    @Test
    fun `no question stays when the phone's own lock comes up just then`() {
        for (looks in 1..5) {
            openScreen()
            PhoneLock.looksUntilLocked = looks
            ask()
            pass(1_000)
            assertTrue("After $looks looks", questions.isEmpty() || Phone.isLastClosed)
            val before = questions.size
            phoneLock.setKeyguardLocked(false)
            pass(1_000)
            assertEquals("After $looks looks", before + 1, questions.size)
            assertFalse("After $looks looks", Phone.isLastClosed)
            closeQuestion()
        }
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

    // Android 10 without a fingerprint asks on a screen of its own

    private fun openPinScreen(): ShadowActivity.IntentForResult {
        phoneHasFingerprint(false)
        ask()
        pass(100)
        val opened = shadowOf(screen.get()).nextStartedActivityForResult
        assertEquals("android.app.action.CONFIRM_DEVICE_CREDENTIAL", opened.intent.action)
        screen.pause().stop()
        return opened
    }

    private fun closePinScreen(opened: ShadowActivity.IntentForResult, resultCode: Int) {
        screen.start()
        shadowOf(screen.get()).receiveResult(opened.intent, resultCode, null)
    }

    /**
     * Found on a virtual phone: asked through BiometricPrompt, the right PIN went nowhere once the phone had been
     * asleep, and each new question was lost to the PIN screen before it, without end.
     */
    @Test
    @Config(sdk = [29])
    fun `on Android 10 the PIN counts, also after the screen was off`() {
        val opened = openPinScreen()
        assertEquals("BiometricPrompt is left out", 0, questions.size)
        power.turnScreenOn(false)
        pass(60_000)
        power.turnScreenOn(true)
        pass(5_000)
        assertNull(result)
        closePinScreen(opened, Activity.RESULT_OK)
        assertEquals(AuthenticationResult.SUCCESS, result)
    }

    @Test
    @Config(sdk = [29])
    fun `on Android 10 closing the PIN screen is giving up`() {
        val opened = openPinScreen()
        pass(2_000)
        closePinScreen(opened, Activity.RESULT_CANCELED)
        assertNull("Until it is sure that this screen was not opened again", result)
        screen.resume()
        pass(0)
        assertEquals(AuthenticationResult.CANCELLED, result)
    }

    /** It does so when it has only just opened. */
    @Test
    @Config(sdk = [29])
    fun `on Android 10 a PIN screen that closed as the phone went to sleep comes back`() {
        val opened = openPinScreen()
        context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        pass(60_000)
        closePinScreen(opened, Activity.RESULT_CANCELED)
        screen.resume().windowFocusChanged(true)
        pass(100)
        assertNull("Nobody gave up", result)
        val again = shadowOf(screen.get()).nextStartedActivityForResult
        assertNotNull(again)

        // This time they close it themselves
        pass(3_000)
        screen.pause().stop()
        closePinScreen(again, Activity.RESULT_CANCELED)
        screen.resume()
        pass(0)
        assertEquals(AuthenticationResult.CANCELLED, result)
    }

    @Test
    @Config(sdk = [29])
    fun `on Android 10 a PIN screen that closes itself is opened again, but not for ever`() {
        var opened: ShadowActivity.IntentForResult? = openPinScreen()
        var times = 0
        while (opened != null && times < 20) {
            times++
            closePinScreen(opened, Activity.RESULT_CANCELED)
            screen.resume().windowFocusChanged(true)
            pass(100)
            opened = shadowOf(screen.get()).nextStartedActivityForResult
            if (opened != null) screen.pause().stop()
        }
        assertEquals(4, times)
        assertEquals(AuthenticationResult.CANCELLED, result)
    }

    @Test
    @Config(sdk = [29])
    fun `on Android 10 the PIN screen waits until the phone is in use`() {
        phoneHasFingerprint(false)
        phoneLock.setKeyguardLocked(true)
        ask()
        pass(1_000)
        assertNull(shadowOf(screen.get()).nextStartedActivityForResult)
        phoneLock.setKeyguardLocked(false)
        pass(100)
        assertNotNull(shadowOf(screen.get()).nextStartedActivityForResult)
    }
}

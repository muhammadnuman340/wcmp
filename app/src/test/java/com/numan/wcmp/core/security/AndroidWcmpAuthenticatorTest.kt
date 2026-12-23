package com.numan.wcmp.core.security

import android.app.Application
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.os.Looper
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import java.util.concurrent.TimeUnit

/** When the phone is asked for a fingerprint, face or PIN. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AndroidWcmpAuthenticatorTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var screen: ActivityController<FragmentActivity>
    private var questions = 0

    /** Questions asked while the screen was not in front. The phone may drop those without an answer. */
    private var ignored = 0

    @Before
    fun openScreen() {
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        Shadow.extract<ShadowBiometricManager>(context.getSystemService(BiometricManager::class.java))
            .setCanAuthenticate(true)
        screen = Robolectric.buildActivity(FragmentActivity::class.java).create().start().resume().visible()
    }

    private fun ask(): Job {
        val activity = screen.get()
        val authenticator = AndroidWcmpAuthenticator(
            activity, "Title", "Subtitle",
            onAsked = {
                questions++
                if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) ignored++
            }
        )
        return activity.lifecycleScope.launch { authenticator.authenticate() }
    }

    private fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    @Test
    fun `asks as soon as the screen is in front`() {
        screen.windowFocusChanged(false)
        ask()
        pass(500)
        assertEquals(0, questions)
        screen.windowFocusChanged(true)
        pass(100)
        assertEquals(1, questions)
    }

    @Test
    fun `asks without the focus too, when something else keeps it`() {
        screen.windowFocusChanged(false)
        ask()
        pass(2_000)
        assertEquals(1, questions)
        assertEquals(0, ignored)
    }

    /** Found on a virtual phone: the question was ignored, and the owner could not unlock WCMP any more. */
    @Test
    fun `a screen that goes away before the question gets it when it is back`() {
        screen.windowFocusChanged(false)
        val asking = ask()
        pass(500)
        screen.pause().stop()
        pass(5_000)
        assertEquals("Nobody is there to answer", 0, questions)

        screen.start().resume().windowFocusChanged(true)
        pass(200)
        assertEquals(1, questions)
        assertEquals(0, ignored)
        assertTrue(asking.isActive)
    }
}

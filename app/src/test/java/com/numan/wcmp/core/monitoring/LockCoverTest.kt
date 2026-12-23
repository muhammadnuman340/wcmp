package com.numan.wcmp.core.monitoring

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
import android.app.Application
import android.app.KeyguardManager
import android.os.Looper
import android.os.PowerManager
import android.view.WindowManager
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.domain.protection.AwaitedLock
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.TimeUnit

/** Hiding a locked app while Android makes its lock screen wait. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35], application = Application::class)
class LockCoverTest {

    private val application: Application = ApplicationProvider.getApplicationContext()
    private val scope = MainScope()
    private val service: AccessibilityService =
        Robolectric.buildService(WcmpAccessibilityService::class.java).create().get()
    private val cover = LockCover(service)
    private val awaited = MutableStateFlow<AwaitedLock?>(null)
    private val noted = mutableListOf<String>()

    @Before
    fun follow() {
        Problems.keepWith { place, _ -> noted += place }
        shadowOf(application.getSystemService(PowerManager::class.java)).turnScreenOn(true)
        scope.launch { cover.follow(awaited) }
        pass(1_000)
    }

    @After
    fun stop() {
        scope.cancel()
        Problems.keepWith { _, _ -> }
    }

    private fun pass(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private val pressed: List<Int> get() = shadowOf(service).globalActionsPerformed

    private fun words(view: Any?) = (view as TextView).text.toString()

    @Test
    fun `nothing is drawn when the lock screen opens in time`() {
        awaited.value = AwaitedLock("chat", "Messages")
        pass(250)
        assertFalse(cover.isShown)
        awaited.value = null
        pass(5_000)
        assertFalse(cover.isShown)
    }

    @Test
    fun `a lock screen that is late has the app covered until it is there`() {
        awaited.value = AwaitedLock("chat", "Messages")
        pass(350)
        val shown = cover.view!!
        assertTrue(shown.isAttachedToWindow)
        assertEquals("Messages is locked", words(shown))
        val params = shown.layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, params.type)
        assertEquals("It takes the touches", 0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)

        pass(4_000)
        assertTrue(cover.isShown)
        awaited.value = null
        pass(50)
        assertTrue("The lock screen may still be empty", cover.isShown)
        pass(150)
        assertFalse(cover.isShown)
        assertFalse(shown.isAttachedToWindow)
        assertTrue(pressed.isEmpty())
        assertTrue(noted.isEmpty())
    }

    @Test
    fun `it never stays, and the app goes with it`() {
        awaited.value = AwaitedLock("chat", "Messages")
        pass(6_200)
        assertTrue(cover.isShown)
        assertTrue(pressed.isEmpty())
        pass(200)
        assertEquals(listOf(GLOBAL_ACTION_HOME), pressed)
        assertEquals("The owner can find out why", listOf("Opening the lock screen"), noted)
        pass(600)
        assertFalse(cover.isShown)
    }

    @Test
    fun `the phone's own lock screen is never covered`() {
        val keyguard = shadowOf(application.getSystemService(KeyguardManager::class.java))
        keyguard.setKeyguardLocked(true)
        awaited.value = AwaitedLock("chat", "Messages")
        pass(20_000)
        assertFalse(cover.isShown)
        assertTrue(pressed.isEmpty())

        keyguard.setKeyguardLocked(false)
        pass(200)
        assertTrue("The phone was unlocked, with the app still in front", cover.isShown)

        keyguard.setKeyguardLocked(true)
        pass(200)
        assertFalse("The phone was locked with the screen still on", cover.isShown)

        keyguard.setKeyguardLocked(false)
        shadowOf(application.getSystemService(PowerManager::class.java)).turnScreenOn(false)
        pass(20_000)
        assertFalse(cover.isShown)
        assertTrue(pressed.isEmpty())
    }

    @Test
    fun `the next locked app is covered under its own name`() {
        awaited.value = AwaitedLock("chat", "Messages")
        pass(400)
        awaited.value = null
        pass(50)
        awaited.value = AwaitedLock("bank", "Bank")
        pass(50)
        assertTrue("It could be read in between", cover.isShown)
        pass(400)
        assertEquals("Bank is locked", words(cover.view))
    }

    /** Then the lock screen still has its time, but the app doesn't stay open without one. */
    @Test
    fun `an app that can't be covered is closed just the same`() {
        val refusing = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WindowManager::class.java)) { _, _, _ ->
            throw WindowManager.BadTokenException("Refused")
        } as WindowManager
        val refused = LockCover(service, refusing)
        val other = MutableStateFlow<AwaitedLock?>(AwaitedLock("chat", "Messages"))
        scope.launch { refused.follow(other) }
        pass(6_000)
        assertFalse(refused.isShown)
        assertEquals(listOf("Covering a locked app"), noted)
        pass(1_000)
        assertEquals(listOf(GLOBAL_ACTION_HOME), pressed)
        assertEquals(listOf("Covering a locked app", "Opening the lock screen"), noted)
    }
}

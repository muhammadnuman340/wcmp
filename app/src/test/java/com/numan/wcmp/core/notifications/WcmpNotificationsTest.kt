package com.numan.wcmp.core.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class WcmpNotificationsTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifications = WcmpNotifications(context)

    private fun allow() = shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    private fun shown() = manager.activeNotifications.map { it.notification }
    private val Notification.title get() = extras.getString(Notification.EXTRA_TITLE)

    @Test
    fun `without permission nothing is shown and nothing breaks`() {
        assertFalse(notifications.areAllowed())
        notifications.showTries(1, "Messages")
        notifications.showProtectionStopped()
        assertEquals(0, shown().size)
    }

    @Test
    fun `new tries are one silent notification that counts up`() {
        allow()
        notifications.showTries(1, "Messages")
        assertEquals("Someone tried to open Messages", shown().single().title)
        notifications.showTries(3, "Bank")
        assertEquals("3 new tries to open your apps", shown().single().title)
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel("tries").importance)
        notifications.hideTries()
        assertEquals(0, shown().size)
    }

    @Test
    fun `a new app can be locked from its notification`() {
        allow()
        notifications.showNewApp("com.new", "New app")
        notifications.showNewApp("com.other", "Other")
        assertEquals(setOf("New app was installed", "Other was installed"), shown().map { it.title }.toSet())
        val button = shown().single { it.title == "New app was installed" }.actions.single()
        assertEquals("Lock it", button.title)
        val sent = shadowOf(button.actionIntent).savedIntent
        assertEquals("package:com.new", sent.dataString)
        assertEquals(LockNewAppReceiver::class.java.name, sent.component?.className)

        notifications.showNewAppLocked("com.new", "New app")
        val locked = shown().single { it.title == "New app is locked now" }
        assertNull("Nothing left to press", locked.actions)
        assertTrue("It goes away by itself", locked.timeoutAfter > 0)
        assertEquals("In the place of the first one", 2, shown().size)
        notifications.hideNewApp("com.other")
        assertEquals("New app is locked now", shown().single().title)
    }

    @Test
    fun `the lock screen version does not name the app`() {
        allow()
        notifications.showTries(1, "Messages")
        val notification = shown().single()
        assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
        assertEquals("WCMP has something to show you", notification.publicVersion.title)
        assertNull(notification.publicVersion.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun `it opens WCMP itself, which is locked, and asks for Activity`() {
        allow()
        notifications.showTries(1, "Messages")
        val intent = shadowOf(shown().single().contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, intent.component!!.className)
        assertTrue(intent.getBooleanExtra(MainActivity.EXTRA_OPENS_ACTIVITY, false))
        assertTrue(shown().single().contentIntent.isImmutable)
    }

    @Test
    fun `the two kinds do not replace each other`() {
        allow()
        notifications.showTries(1, "Messages")
        notifications.showProtectionStopped()
        assertEquals(2, shown().size)
        notifications.hideProtectionStopped()
        assertEquals("Someone tried to open Messages", shown().single().title)
    }
}

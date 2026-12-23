package com.numan.wcmp.core.access

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Phone makers move Android's settings pages around, and lock some of them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PhoneAccessTest {

    private val opened = mutableListOf<String?>()
    private val flags = mutableListOf<Int>()

    private fun phoneThatRefuses(page: String, error: RuntimeException): Context =
        object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
            override fun startActivity(intent: Intent) {
                if (intent.action == page) throw error
                opened += intent.action
                flags += intent.flags
            }
        }

    @Test
    fun `a page that is missing or locked becomes the main settings`() {
        val page = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
        PhoneAccess.openDeveloperOptions(phoneThatRefuses(page, ActivityNotFoundException()))
        PhoneAccess.openDeveloperOptions(phoneThatRefuses(page, SecurityException("Not exported")))
        PhoneAccess.openAboutPhone(phoneThatRefuses(page, SecurityException("Not exported")))
        assertEquals(
            listOf(Settings.ACTION_SETTINGS, Settings.ACTION_SETTINGS, Settings.ACTION_DEVICE_INFO_SETTINGS), opened
        )
    }

    /** Found on virtual phones: without this, Android showed the page that Settings was last on. */
    @Test
    fun `each button opens its own page, not the last one`() {
        val phone = phoneThatRefuses("nothing", SecurityException())
        listOf(
            PhoneAccess::openAccessibilitySettings, PhoneAccess::openScreenLockSettings, PhoneAccess::openAppSettings,
            PhoneAccess::openNotificationSettings, PhoneAccess::openNotificationAccess, PhoneAccess::openAboutPhone
        ).forEach { open -> open(phone) }
        assertEquals(6, flags.size)
        val fresh = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        assertEquals(listOf(fresh), flags.map { it and fresh }.distinct())
    }
}

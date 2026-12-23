package com.numan.wcmp.feature.health

import com.numan.wcmp.core.health.PhoneReader
import com.numan.wcmp.core.health.PhoneReadings
import com.numan.wcmp.core.health.PhotoCheck
import com.numan.wcmp.core.health.PhotoFault
import com.numan.wcmp.core.health.SpecialApp
import com.numan.wcmp.feature.activity.Attempt
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HealthStateTest {

    private val today = LocalDate.of(2026, 12, 23)
    private val photo = Attempt("try", Attempt.Kind.FAILED, "chat", "Messages", 1, "photo")
    private val good = HealthState(
        phone = PhoneReadings(securityUpdate = today.minusMonths(1)),
        lockedApps = setOf("chat", "com.android.settings"),
        today = today
    )

    @Test
    fun `a phone that is set up well has nothing to look at`() {
        assertEquals(emptyList<HealthTopic>(), good.toLookAt())
    }

    @Test
    fun `each fault is noticed by itself`() {
        mapOf(
            HealthTopic.SCREEN_LOCK to good.copy(phone = good.phone.copy(hasScreenLock = false)),
            HealthTopic.ACCESS to good.copy(isAccessRunning = false),
            HealthTopic.APP_LOCK to good.copy(isAppLockOn = false),
            HealthTopic.LOCKED_APPS to good.copy(lockedApps = emptySet()),
            HealthTopic.SETTINGS_APP to good.copy(lockedApps = setOf("chat")),
            HealthTopic.BACKGROUND to good.copy(phone = good.phone.copy(isBackgroundRestricted = true)),
            HealthTopic.CAMERA to good.copy(phone = good.phone.copy(canUseCamera = false)),
            HealthTopic.SAVED_PHOTOS to
                good.copy(photos = listOf(photo), photoCheck = PhotoCheck.Done(setOf("photo"), mapOf("photo" to PhotoFault.MISSING))),
            HealthTopic.NOTIFICATIONS to
                good.copy(wantsNotifications = true, phone = good.phone.copy(canNotify = false)),
            HealthTopic.USB_DEBUGGING to good.copy(phone = good.phone.copy(hasUsbDebugging = true)),
            HealthTopic.SECURITY_UPDATE to good.copy(phone = good.phone.copy(securityUpdate = today.minusMonths(6)))
        ).forEach { (topic, state) -> assertEquals(listOf(topic), state.toLookAt()) }
    }

    @Test
    fun `what the owner chose is a fact, not a fault`() {
        val state = good.copy(takesPhotos = false, phone = good.phone.copy(canUseCamera = false, canNotify = false))
        assertEquals(emptyList<HealthTopic>(), state.toLookAt())
        assertEquals(HealthLevel.FACT, state.levelOf(HealthTopic.CAMERA))
        assertEquals(HealthLevel.FACT, state.levelOf(HealthTopic.NOTIFICATIONS))
    }

    @Test
    fun `other apps with special access are for the owner to judge`() {
        val state = good.copy(phone = good.phone.copy(screenReaders = listOf(SpecialApp("Helper", false))))
        assertEquals(HealthLevel.FACT, state.levelOf(HealthTopic.SCREEN_READERS))
        assertEquals(HealthLevel.GOOD, state.levelOf(HealthTopic.ADMINS))
    }

    @Test
    fun `photos are only called fine after they were checked`() {
        val state = good.copy(photos = listOf(photo))
        assertEquals(HealthLevel.FACT, state.levelOf(HealthTopic.SAVED_PHOTOS))
        assertEquals(HealthLevel.FACT, state.copy(photoCheck = PhotoCheck.Running(0, 1)).levelOf(HealthTopic.SAVED_PHOTOS))
        assertEquals(
            HealthLevel.GOOD,
            state.copy(photoCheck = PhotoCheck.Done(setOf("photo"), emptyMap())).levelOf(HealthTopic.SAVED_PHOTOS)
        )
    }

    @Test
    fun `a photo taken after the check is not called fine`() {
        val newer = photo.copy(id = "newer", photoId = "newer")
        val state = good.copy(photos = listOf(newer, photo), photoCheck = PhotoCheck.Done(setOf("photo"), emptyMap()))
        assertEquals(HealthLevel.FACT, state.levelOf(HealthTopic.SAVED_PHOTOS))
    }

    @Test
    fun `deleting a broken photo settles it`() {
        val check = PhotoCheck.Done(setOf("photo", "other"), mapOf("photo" to PhotoFault.DAMAGED))
        val other = photo.copy(id = "other", photoId = "other")
        val state = good.copy(photos = listOf(photo, other), photoCheck = check)
        assertEquals(listOf(photo), state.brokenPhotos)
        assertEquals(HealthLevel.GOOD, state.copy(photos = listOf(other)).levelOf(HealthTopic.SAVED_PHOTOS))
    }

    @Test
    fun `nothing is said about what is not known`() {
        val state = good.copy(phone = good.phone.copy(securityUpdate = null))
        assertNull(state.levelOf(HealthTopic.SECURITY_UPDATE))
        assertNull(state.levelOf(HealthTopic.SAVED_PHOTOS))
        assertNull(PhoneReader.parseSecurityUpdate(""))
        assertNull(PhoneReader.parseSecurityUpdate("unknown"))
        assertEquals(LocalDate.of(2026, 11, 5), PhoneReader.parseSecurityUpdate("2026-11-05"))
    }

    @Test
    fun `what the phone refuses to say is not good news`() {
        val state = good.copy(
            phone = good.phone.copy(
                isBackgroundRestricted = null, hasUsbDebugging = null,
                screenReaders = null, notificationReaders = null, admins = null
            )
        )
        assertNull(state.levelOf(HealthTopic.BACKGROUND))
        assertNull(state.levelOf(HealthTopic.USB_DEBUGGING))
        listOf(HealthTopic.SCREEN_READERS, HealthTopic.NOTIFICATION_READERS, HealthTopic.ADMINS)
            .forEach { assertEquals(HealthLevel.FACT, state.levelOf(it)) }
    }

    @Test
    fun `every line is in one place only`() {
        val state = good.copy(
            phone = good.phone.copy(hasAdvancedProtection = true), isAppLockOn = false, photos = listOf(photo)
        )
        val shown = state.toLookAt() + HealthSection.entries.flatMap(state::others)
        assertEquals(shown.distinct(), shown)
        assertEquals(HealthTopic.entries.toSet(), shown.toSet())
    }

    @Test
    fun `Advanced Protection only matters while it is on, and more so from Android 17`() {
        fun level(isOn: Boolean?, version: Int) = good.copy(
            phone = good.phone.copy(hasAdvancedProtection = isOn, androidVersion = version)
        ).levelOf(HealthTopic.ADVANCED_PROTECTION)
        assertNull(level(false, 37))
        assertNull("Nothing to say when the phone doesn't answer", level(null, 37))
        assertEquals(HealthLevel.FACT, level(true, 36))
        assertEquals(HealthLevel.LOOK, level(true, 37))
    }
}

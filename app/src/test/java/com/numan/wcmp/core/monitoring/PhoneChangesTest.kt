package com.numan.wcmp.core.monitoring

import android.app.Application
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.data.local.preferences.WcmpPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 35], application = Application::class)
class PhoneChangesTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `only a card that really came or went counts`() {
        var slots: List<Boolean?> = listOf(true, false)
        val cards = SimCards { slots }
        assertTrue("What was in from the start", cards.changes().isEmpty())
        assertTrue(cards.changes().isEmpty())
        slots = listOf(null, null)
        assertTrue("Airplane mode", cards.changes().isEmpty())
        slots = listOf(true, false)
        assertTrue("And off again", cards.changes().isEmpty())
        slots = listOf(false, false)
        assertEquals(listOf(false), cards.changes())
        slots = listOf(false, true)
        assertEquals("In the other slot", listOf(true), cards.changes())
        slots = emptyList()
        assertTrue("A phone that doesn't answer", cards.changes().isEmpty())
    }

    @Test
    fun `the slots are read without a permission`() {
        shadowOf(context.packageManager).setSystemFeature("android.hardware.telephony", true)
        val phone = shadowOf(context.getSystemService(TelephonyManager::class.java))
        phone.setPhoneCount(3)
        phone.setActiveModemCount(3)
        phone.setSimState(0, TelephonyManager.SIM_STATE_READY)
        phone.setSimState(1, TelephonyManager.SIM_STATE_ABSENT)
        phone.setSimState(2, TelephonyManager.SIM_STATE_NOT_READY)
        assertEquals(listOf(true, false, null), SimCards.readSlots(context))
        shadowOf(context.packageManager).setSystemFeature("android.hardware.telephony", false)
        assertTrue("A tablet", SimCards.readSlots(context).isEmpty())
    }

    @Test
    fun `each start of the phone is told once`() = runBlocking {
        var count = 41
        val starts = PhoneStarts(WcmpPreferences(context), { count }, now = { 1_000_000 }, sinceStart = { 60_000 })
        assertNull("The first time that WCMP looks", starts.newStart())
        assertNull("WCMP was stopped and started, not the phone", starts.newStart())
        count = 42
        assertEquals(940_000L, starts.newStart())
        assertNull(starts.newStart())
    }
}

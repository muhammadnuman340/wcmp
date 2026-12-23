package com.numan.wcmp.core.access

import android.app.KeyguardManager
import android.app.admin.DeviceAdminInfo
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import androidx.test.core.app.ApplicationProvider
import com.numan.wcmp.WcmpApplication
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.domain.protection.PhoneLockLog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = WcmpApplication::class)
class PhoneLockReceiverTest {

    private val context: WcmpApplication = ApplicationProvider.getApplicationContext()
    private val keyguard = shadowOf(context.getSystemService(KeyguardManager::class.java))
    private val security = WcmpRepositoryProvider.getSecurityRepository(context)
    private val receiver = PhoneLockReceiver()

    @After
    fun deleteAll() = runBlocking { security.deleteAllSecurityEvents() }

    private fun wrongTries(): List<String?> = runBlocking {
        // Everything before this has been written down once a job of its own is done
        WcmpRepositoryProvider.inPhoneLockLog(context) { }.join()
        repeat(50) { Thread.sleep(10) }
        security.observeSecurityEvents().first().filter { it.type == PhoneLockLog.EVENT_TYPE }.map { it.metadata }
    }

    @Test
    fun `only the phone's own lock counts`() {
        keyguard.setKeyguardLocked(false)
        receiver.onPasswordFailed(context, Intent(), Process.myUserHandle())
        assertEquals("A wrong PIN on WCMP's own lock", emptyList<String?>(), wrongTries())

        keyguard.setKeyguardLocked(true)
        receiver.onPasswordFailed(context, Intent(), UserHandle.getUserHandleForUid(1_010_001))
        assertEquals("The lock of a work profile", emptyList<String?>(), wrongTries())

        receiver.onPasswordFailed(context, Intent(), Process.myUserHandle())
        assertEquals(listOf<String?>("1"), wrongTries())
        receiver.onPasswordSucceeded(context, Intent(), Process.myUserHandle())
        assertEquals("A slip", emptyList<String?>(), wrongTries())
    }

    /** Anything more, such as locking or erasing the phone, is not for WCMP. */
    @Test
    fun `Android is asked for wrong and right tries only`() {
        val name = ComponentName(context, PhoneLockReceiver::class.java)
        val info = context.packageManager.getReceiverInfo(name, PackageManager.GET_META_DATA)
        assertEquals("android.permission.BIND_DEVICE_ADMIN", info.permission)
        assertTrue(info.metaData.containsKey(DeviceAdminReceiver.DEVICE_ADMIN_META_DATA))
        val resolved = context.packageManager
            .queryBroadcastReceivers(Intent(DeviceAdminReceiver.ACTION_DEVICE_ADMIN_ENABLED), PackageManager.GET_META_DATA)
            .single { it.activityInfo.name == PhoneLockReceiver::class.java.name }
        val admin = DeviceAdminInfo(context, resolved)
        val asked = listOf(
            DeviceAdminInfo.USES_POLICY_WATCH_LOGIN, DeviceAdminInfo.USES_POLICY_FORCE_LOCK,
            DeviceAdminInfo.USES_POLICY_WIPE_DATA, DeviceAdminInfo.USES_POLICY_RESET_PASSWORD,
            DeviceAdminInfo.USES_POLICY_LIMIT_PASSWORD, DeviceAdminInfo.USES_POLICY_DISABLE_CAMERA,
            DeviceAdminInfo.USES_POLICY_DISABLE_KEYGUARD_FEATURES
        ).filter { admin.usesPolicy(it) }
        assertEquals(listOf(DeviceAdminInfo.USES_POLICY_WATCH_LOGIN), asked)
    }

    @Test
    fun `it can be switched off without Android's settings`() {
        shadowOf(context.packageManager).setSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN, true)
        assertTrue(PhoneAccess.canHearPhoneLock(context))
        assertFalse(PhoneAccess.hearsPhoneLock(context))
        val ask = PhoneAccess.askForPhoneLock(context)
        assertEquals(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN, ask.action)
        assertEquals("Android ignores it from a new task", 0, ask.flags and Intent.FLAG_ACTIVITY_NEW_TASK)

        val admin = ComponentName(context, PhoneLockReceiver::class.java)
        shadowOf(context.getSystemService(DevicePolicyManager::class.java)).setActiveAdmin(admin)
        assertTrue(PhoneAccess.hearsPhoneLock(context))
        PhoneAccess.stopHearingPhoneLock(context)
        assertFalse(PhoneAccess.hearsPhoneLock(context))
    }
}

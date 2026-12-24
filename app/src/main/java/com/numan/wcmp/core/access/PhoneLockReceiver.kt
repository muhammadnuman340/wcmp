package com.numan.wcmp.core.access

import android.app.KeyguardManager
import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.UserHandle
import com.numan.wcmp.R
import com.numan.wcmp.WcmpApplication
import com.numan.wcmp.data.WcmpRepositoryProvider
import com.numan.wcmp.domain.protection.PhoneLockLog

/**
 * Hears from Android that a wrong PIN, pattern or password was entered, but not which one. Android only
 * tells a device admin app, and WCMP is one for as long as the owner has this switched on.
 *
 * Also runs after a restart, before the phone is unlocked for the first time. See BeforeUnlock.
 */
class PhoneLockReceiver : DeviceAdminReceiver() {

    override fun onPasswordFailed(context: Context, intent: Intent, user: UserHandle) {
        if (user != Process.myUserHandle()) return // The lock of a work profile
        // WCMP's own lock and Android's settings ask for the same PIN, and those are not the phone's lock
        if (!context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        write(context) { onWrongTry() }
    }

    override fun onPasswordSucceeded(context: Context, intent: Intent, user: UserHandle) {
        if (user == Process.myUserHandle()) write(context) { onUnlocked() }
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getString(R.string.phone_lock_off_warning)

    private fun write(context: Context, what: suspend PhoneLockLog.() -> Unit) {
        val pending: PendingResult? = goAsync()
        // A wrong try after a restart may have woken WCMP before it could really start
        (context.applicationContext as? WcmpApplication)?.startIfUnlocked()
        WcmpRepositoryProvider.inPhoneLockLog(context, what).invokeOnCompletion { pending?.finish() }
    }
}

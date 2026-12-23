package com.numan.wcmp.core.access

import android.Manifest
import android.app.StatusBarManager
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import com.numan.wcmp.R
import com.numan.wcmp.core.monitoring.WcmpAccessibilityService
import com.numan.wcmp.feature.watch.WatchTileService

/** What the user has allowed WCMP to do, and the Android settings pages where they change it. */
object PhoneAccess {

    private const val HIGHLIGHT = ":settings:fragment_args_key"

    fun canUseCamera(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    /** Whether WCMP's access is switched on in Android settings, even if Android isn't running it. */
    fun isAccessibilityAllowed(context: Context): Boolean {
        val own = ComponentName(context, WcmpAccessibilityService::class.java)
        return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty()
            .split(':')
            .any { ComponentName.unflattenFromString(it) == own }
    }

    fun openNotificationSettings(context: Context) = open(
        context,
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    )

    fun openAccessibilitySettings(context: Context) {
        val service = ComponentName(context, WcmpAccessibilityService::class.java).flattenToString()
        open(
            context,
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                // Many phones scroll to WCMP in the list and light it up. The rest ignore this.
                .putExtra(HIGHLIGHT, service)
                .putExtra(":settings:show_fragment_args", bundleOf(HIGHLIGHT to service))
        )
    }

    /**
     * Since Android 13, apps installed from a file cannot get Accessibility access until the owner
     * allows "restricted settings". Apps from Google Play are not affected.
     */
    fun mayBlockAccessibility(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val installer = try {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        return installer != "com.android.vending"
    }

    private fun phoneLock(context: Context) = ComponentName(context, PhoneLockReceiver::class.java)

    /** Whether this phone has the page where an app can be allowed to. */
    fun canHearPhoneLock(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_DEVICE_ADMIN)

    /** Whether Android tells WCMP about wrong tries at the phone's own lock. */
    fun hearsPhoneLock(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java).isAdminActive(phoneLock(context))

    /** Android's page that asks the owner. It only opens on top of the screen that asks for it. */
    fun askForPhoneLock(context: Context): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, phoneLock(context))
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, context.getString(R.string.phone_lock_admin))

    fun stopHearingPhoneLock(context: Context) =
        context.getSystemService(DevicePolicyManager::class.java).removeActiveAdmin(phoneLock(context))

    /** Whether Android lets an app offer its quick settings button. It does since version 13. */
    val canOfferTile: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** Android asks the owner itself, and says so if the button is already there. */
    fun offerWatchTile(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        context.getSystemService(StatusBarManager::class.java)?.requestAddTileService(
            ComponentName(context, WatchTileService::class.java),
            context.getString(R.string.watch_tile),
            Icon.createWithResource(context, R.drawable.ic_eye),
            ContextCompat.getMainExecutor(context)
        ) {}
    }

    /** Android's list of every app with Accessibility access, for looking at the others. */
    fun openAllAccessibility(context: Context) =
        open(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openNotificationAccess(context: Context) =
        open(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))

    fun openDeveloperOptions(context: Context) =
        open(context, Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))

    fun openAboutPhone(context: Context) =
        open(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))

    /** Android's Security page. Device admin apps are under it too. */
    fun openScreenLockSettings(context: Context) =
        open(context, Intent(Settings.ACTION_SECURITY_SETTINGS))

    fun openAppSettings(context: Context) = open(
        context,
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
    )

    private fun open(context: Context, intent: Intent) {
        // Without clearing it, Android can bring back the page that Settings was last on instead
        val fresh = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        try {
            context.startActivity(intent.addFlags(fresh))
        } catch (e: RuntimeException) {
            // Some phones lack the exact page, or keep it to themselves. Open the main settings instead
            if (e !is ActivityNotFoundException && e !is SecurityException) throw e
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(fresh))
        }
    }
}

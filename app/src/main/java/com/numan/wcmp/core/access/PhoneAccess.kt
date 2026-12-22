package com.numan.wcmp.core.access

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import com.numan.wcmp.core.monitoring.WcmpAccessibilityService

/** What the user has allowed WCMP to do, and the Android settings pages where they change it. */
object PhoneAccess {

    private const val HIGHLIGHT = ":settings:fragment_args_key"

    fun canUseCamera(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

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
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            // Some phones lack the exact page, so open the main settings instead
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

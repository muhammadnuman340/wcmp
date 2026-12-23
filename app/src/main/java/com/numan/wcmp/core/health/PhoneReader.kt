package com.numan.wcmp.core.health

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.security.advancedprotection.AdvancedProtectionManager
import androidx.core.app.NotificationManagerCompat
import com.numan.wcmp.core.access.PhoneAccess
import com.numan.wcmp.core.notifications.WcmpNotifications
import com.numan.wcmp.core.problems.Problems
import com.numan.wcmp.core.security.DeviceAuth
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Another app that the owner, or someone else, gave special access to. */
data class SpecialApp(
    val name: String,
    /** Whether it came with the phone. */
    val isBuiltIn: Boolean
)

/**
 * What Android says about this phone at one moment. Shown to the owner and never saved.
 *
 * Null means that the phone didn't say, which must never be shown as good news.
 */
data class PhoneReadings(
    val hasScreenLock: Boolean = true,
    /** Whether WCMP's access is switched on in Android settings. */
    val isAccessAllowed: Boolean = true,
    /** The owner, or the phone, set WCMP to "Restricted" battery use. */
    val isBackgroundRestricted: Boolean? = false,
    val canUseCamera: Boolean = true,
    val canNotify: Boolean = true,
    /** The phone's own Settings app, where WCMP can be switched off. */
    val settingsPackage: String = "com.android.settings",
    /** Someone with a cable can control the phone from a computer. */
    val hasUsbDebugging: Boolean? = false,
    /** Whether Android shows the page where USB debugging can be turned off. */
    val showsDeveloperOptions: Boolean = true,
    /** Whether Android's Advanced Protection is on. From Android 17 it takes away WCMP's access. */
    val hasAdvancedProtection: Boolean? = false,
    val androidVersion: Int = Build.VERSION.SDK_INT,
    /** The date of the newest security fixes. */
    val securityUpdate: LocalDate? = null,
    val screenReaders: List<SpecialApp>? = emptyList(),
    val notificationReaders: List<SpecialApp>? = emptyList(),
    val admins: List<SpecialApp>? = emptyList()
)

/** Reads the phone's settings. None of these need a permission that Android would ask the owner about. */
class PhoneReader(private val context: Context) {

    private val packages = context.packageManager

    fun read() = PhoneReadings(
        hasScreenLock = DeviceAuth.hasScreenLock(context),
        isAccessAllowed = PhoneAccess.isAccessibilityAllowed(context),
        isBackgroundRestricted = ask("the battery setting") {
            context.getSystemService(ActivityManager::class.java).isBackgroundRestricted
        },
        canUseCamera = PhoneAccess.canUseCamera(context),
        canNotify = WcmpNotifications(context).areAllowed(),
        settingsPackage = Intent(Settings.ACTION_SETTINGS).resolveActivity(packages)?.packageName
            // Android itself, when it would ask which app to use
            ?.takeIf { it != "android" }
            ?: "com.android.settings",
        hasUsbDebugging = ask("USB debugging") {
            Settings.Global.getInt(context.contentResolver, Settings.Global.ADB_ENABLED, 0) == 1
        },
        showsDeveloperOptions = ask("Developer options") {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        } != false,
        hasAdvancedProtection = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) false
        else ask("Advanced Protection") {
            context.getSystemService(AdvancedProtectionManager::class.java).isAdvancedProtectionEnabled
        },
        securityUpdate = parseSecurityUpdate(Build.VERSION.SECURITY_PATCH),
        screenReaders = ask("apps with Accessibility access") {
            val services =
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                    .orEmpty()
                    .split(':')
                    .mapNotNull { ComponentName.unflattenFromString(it) }
            apps(services.map { it.packageName }) { app ->
                packages.getServiceInfo(services.first { it.packageName == app }, 0).loadLabel(packages)
            }
        },
        notificationReaders = ask("apps that read notifications") {
            apps(NotificationManagerCompat.getEnabledListenerPackages(context))
        },
        admins = ask("device admin apps") {
            // Null when there are none
            apps(context.getSystemService(DevicePolicyManager::class.java).activeAdmins.orEmpty().map { it.packageName })
        }
    )

    /** Phone makers change Android, and one that refuses a question must not stop all the others. */
    private fun <T : Any> ask(about: String, read: () -> T): T? = try {
        read()
    } catch (e: Exception) {
        Problems.note("Reading $about", e)
        null
    }

    /**
     * Apps the owner added come first, since those are the ones to recognise.
     *
     * @param otherName what to call an app that has no name of its own, as some parts of Android don't.
     */
    private fun apps(
        packageNames: Collection<String>,
        otherName: (packageName: String) -> CharSequence = { it }
    ): List<SpecialApp> = packageNames
        .distinct()
        .filter { it != context.packageName }
        .map { describe(it, otherName) }
        .sortedWith(compareBy({ it.isBuiltIn }, { it.name.lowercase() }))

    private fun describe(packageName: String, otherName: (String) -> CharSequence): SpecialApp = try {
        val app = packages.getApplicationInfo(packageName, 0)
        val hasName = app.labelRes != 0 || app.nonLocalizedLabel != null
        SpecialApp(
            name = (if (hasName) packages.getApplicationLabel(app) else otherName(packageName)).toString(),
            isBuiltIn = app.flags and ApplicationInfo.FLAG_SYSTEM != 0
        )
    } catch (_: PackageManager.NameNotFoundException) {
        // Android hides some apps. The owner still has to hear that one has access
        SpecialApp(packageName, isBuiltIn = false)
    }

    internal companion object {
        fun parseSecurityUpdate(text: String?): LocalDate? = try {
            text?.takeIf { it.isNotBlank() }?.let(LocalDate::parse)
        } catch (_: DateTimeParseException) {
            null
        }
    }
}

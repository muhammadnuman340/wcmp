package com.numan.wcmp.core.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** What an app calls itself, or null when it isn't on the phone or Android hides it. */
fun appLabel(context: Context, packageName: String): String? = try {
    val packages = context.packageManager
    packages.getApplicationLabel(packages.getApplicationInfo(packageName, 0)).toString()
} catch (_: PackageManager.NameNotFoundException) {
    null
}

/** The name of an app someone can open. Null for the home screen, system parts and WCMP itself. */
fun openableAppName(context: Context, packageName: String): String? {
    if (packageName == context.packageName) return null
    val packages = context.packageManager
    if (packages.getLaunchIntentForPackage(packageName) == null) return null

    val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val homeApp = packages.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    if (packageName == homeApp) return null

    return appLabel(context, packageName)
}

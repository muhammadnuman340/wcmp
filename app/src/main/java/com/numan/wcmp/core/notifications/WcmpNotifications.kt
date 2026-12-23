package com.numan.wcmp.core.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.numan.wcmp.MainActivity
import com.numan.wcmp.R

/** The notifications the owner can switch on. What they say never includes a photo. */
class WcmpNotifications(private val context: Context) {

    private enum class Channel(val id: String, @StringRes val title: Int, val importance: Int) {
        /** Silent, so it does not tell the person holding the phone that they were noticed. */
        TRIES("tries", R.string.notify_tries, NotificationManagerCompat.IMPORTANCE_LOW),
        PROTECTION("protection", R.string.notify_protection, NotificationManagerCompat.IMPORTANCE_DEFAULT),
        NEW_APPS("new_apps", R.string.notify_new_apps, NotificationManagerCompat.IMPORTANCE_LOW)
    }

    private val manager = NotificationManagerCompat.from(context)

    /** Whether Android lets WCMP show notifications at all. */
    fun areAllowed(): Boolean = manager.areNotificationsEnabled() && (
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        )

    /** @param appName the app of the newest try. */
    fun showTries(count: Int, appName: String?) {
        if (count <= 0) return
        val title = if (count == 1) {
            context.getString(R.string.notify_one_try, appName ?: context.getString(R.string.a_locked_app))
        } else {
            context.resources.getQuantityString(R.plurals.notify_more_tries, count, count)
        }
        show(Channel.TRIES, title, context.getString(R.string.notify_tries_text), opensActivity = true)
    }

    fun hideTries() = manager.cancel(Channel.TRIES.id, ID)

    fun showProtectionStopped() = show(
        Channel.PROTECTION,
        context.getString(R.string.notify_stopped),
        context.getString(R.string.notify_stopped_text),
        opensActivity = false
    )

    fun hideProtectionStopped() = manager.cancel(Channel.PROTECTION.id, ID)

    /** With a button that locks it. Each new app has a notification of its own. */
    fun showNewApp(packageName: String, name: String) = show(
        Channel.NEW_APPS,
        context.getString(R.string.notify_new_app, name),
        context.getString(R.string.notify_new_app_text),
        opensActivity = false,
        tag = newAppTag(packageName),
        action = NotificationCompat.Action(
            R.drawable.ic_lock, context.getString(R.string.notify_new_app_lock), LockNewAppReceiver.lock(context, packageName)
        )
    )

    fun showNewAppLocked(packageName: String, name: String) = show(
        Channel.NEW_APPS,
        context.getString(R.string.notify_new_app_locked, name),
        context.getString(R.string.notify_new_app_locked_text),
        opensActivity = false,
        tag = newAppTag(packageName),
        goesAfter = LOCKED_STAYS_MILLIS
    )

    fun hideNewApp(packageName: String) = manager.cancel(newAppTag(packageName), ID)

    private fun newAppTag(packageName: String) = "${Channel.NEW_APPS.id}:$packageName"

    @SuppressLint("MissingPermission") // Checked by areAllowed
    private fun show(
        channel: Channel,
        title: String,
        text: String,
        opensActivity: Boolean,
        tag: String = channel.id,
        action: NotificationCompat.Action? = null,
        goesAfter: Long = 0
    ) {
        if (!areAllowed()) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(channel.id, channel.importance)
                .setName(context.getString(channel.title))
                .build()
        )
        val open = PendingIntent.getActivity(
            context,
            channel.ordinal,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPENS_ACTIVITY, opensActivity)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        fun basic() = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_lock)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
        manager.notify(
            tag,
            ID,
            basic()
                .apply { if (action != null) addAction(action) }
                .setTimeoutAfter(goesAfter)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                // Phones that hide private notifications on the lock screen show this instead
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(basic().setContentTitle(context.getString(R.string.notify_hidden)).build())
                .build()
        )
    }

    private companion object {
        const val ID = 1
        const val LOCKED_STAYS_MILLIS = 8_000L
    }
}

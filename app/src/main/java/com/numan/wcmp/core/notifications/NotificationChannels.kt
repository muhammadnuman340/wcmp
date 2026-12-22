package com.numan.wcmp.core.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.numan.wcmp.R

/**
 * Definition of system notification channels for WCMP.
 */
object NotificationChannels {
    const val CHANNEL_PROTECTION_SERVICE = "wcmp_protection_service"


    fun createSilentSecurityNotification(context: Context): Notification {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_PROTECTION_SERVICE,
                "Failed unlock photos",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shown while WCMP takes a security photo"
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }

        return NotificationCompat.Builder(context, CHANNEL_PROTECTION_SERVICE)
            .setContentTitle("WCMP")
            .setContentText("Taking a photo after a failed unlock")
            .setSmallIcon(R.drawable.ic_lock)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }
}

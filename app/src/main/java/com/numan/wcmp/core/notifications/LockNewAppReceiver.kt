package com.numan.wcmp.core.notifications

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.numan.wcmp.data.WcmpRepositoryProvider

/** The button on the notification about a new app. It only ever locks, so it needs no PIN. */
class LockNewAppReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val packageName = intent.data?.schemeSpecificPart ?: return
        val pending: PendingResult? = goAsync()
        WcmpRepositoryProvider.lockNewApp(context, packageName).invokeOnCompletion { pending?.finish() }
    }

    companion object {
        fun lock(context: Context, packageName: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            // The app is part of the address, so that each button keeps its own
            Intent(context, LockNewAppReceiver::class.java).setData(Uri.fromParts("package", packageName, null)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}

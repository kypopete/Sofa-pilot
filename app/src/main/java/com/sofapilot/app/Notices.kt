package com.sofapilot.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.app.Notification

/** The app's notifications about updates. */
object Notices {
    private const val CHANNEL = "updates"
    private const val ID = 2

    fun updateAvailable(context: Context, build: Int) {
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        post(context, "Sofa Pilot update ready", "Build $build is available. Tap to install.", open)
    }

    fun installReady(context: Context, confirm: Intent) {
        val tap = PendingIntent.getActivity(context, 1, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        post(context, "Sofa Pilot update downloaded", "Tap to finish installing.", tap)
    }

    private fun post(context: Context, title: String, text: String, tap: PendingIntent) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT))
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_power)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(ID, n) } // no-op if notifications are turned off
    }
}

package com.sofapilot.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Carries out a tile tap in the background: switch everything off if it's on, otherwise run
 * the tile's scene. Waking the TV can take 20-30 seconds, so this runs as a short foreground
 * service with a small notice.
 */
class SceneService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = sofa
        val name = intent?.getStringExtra(EXTRA_SCENE)
        goForeground()

        val scene = app.scenes().firstOrNull { it.name == name }
        if (scene == null || app.status() == TileStatus.Busy) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        Haptics(this).click()

        app.scope.launch {
            val done = withTimeoutOrNull(60_000) { app.toggle(scene) }
            if (done == null) app.setStatus(app.checkStatus()) // timed out: show what's really there
            // Free the Denon's connection for other apps unless the remote screen is open.
            if (!app.screenVisible) {
                app.tv.disconnect()
                app.denon.disconnect()
            }
            withContext(Dispatchers.Main) { stopSelf(startId) }
        }
        return START_NOT_STICKY
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Tiles", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown briefly while a tile switches things on or off"
            },
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_power)
            .setContentTitle("Sofa Pilot")
            .setContentText("Working…")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        private const val EXTRA_SCENE = "scene"
        private const val CHANNEL = "scenes"
        private const val NOTIFICATION_ID = 1

        fun intent(context: Context, sceneName: String) =
            Intent(context, SceneService::class.java).putExtra(EXTRA_SCENE, sceneName)

        fun pendingIntent(context: Context, requestCode: Int, sceneName: String): PendingIntent =
            PendingIntent.getForegroundService(
                context, requestCode, intent(context, sceneName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}

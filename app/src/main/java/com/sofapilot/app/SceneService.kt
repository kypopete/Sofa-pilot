package com.sofapilot.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs a scene in the background when a home-screen tile is tapped. Waking the TV can take
 * 20-30 seconds, so this runs as a short foreground service with a small "Running…" notice.
 */
class SceneService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = sofa
        val name = intent?.getStringExtra(EXTRA_SCENE)
        goForeground(name ?: "scene")

        val scene = app.scenes().firstOrNull { it.name == name }
        if (scene == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        Haptics(this).click()

        app.scope.launch {
            withTimeoutOrNull(60_000) { app.runScene(scene) }
            // Free the Denon's connection for other apps unless the remote screen is open.
            if (!app.screenVisible) {
                app.tv.disconnect()
                app.denon.disconnect()
            }
            withContext(Dispatchers.Main) { stopSelf(startId) }
        }
        return START_NOT_STICKY
    }

    private fun goForeground(sceneName: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Scenes", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown briefly while a home-screen tile runs a scene"
            },
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_power)
            .setContentTitle("Sofa Pilot")
            .setContentText("Starting $sceneName…")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val EXTRA_SCENE = "scene"
        private const val CHANNEL = "scenes"
        private const val NOTIFICATION_ID = 1
    }
}

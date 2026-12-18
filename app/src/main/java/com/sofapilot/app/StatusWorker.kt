package com.sofapilot.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Checks whether the TV / Denon are on about every 10 minutes and updates the tiles.
 * Only runs on Wi-Fi, and only talks to the boxes when on the home network.
 * Stops rescheduling itself once no tile is in use.
 */
class StatusWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext.sofa
        if (!anyTileInUse(app)) return Result.success()

        // Don't fight a tap that's in progress, or the open app (it keeps its own live state).
        if (app.status() != TileStatus.Busy && !app.screenVisible) {
            app.setStatus(app.checkStatus())
            app.tv.disconnect()
            app.denon.disconnect()
        }
        schedule(applicationContext, delayMinutes = INTERVAL_MINUTES, policy = ExistingWorkPolicy.APPEND_OR_REPLACE)
        return Result.success()
    }

    companion object {
        private const val NAME = "tile-status"
        private const val INTERVAL_MINUTES = 10L

        /** Start the regular checks if they aren't already running. */
        fun start(context: Context) = schedule(context, delayMinutes = 0, policy = ExistingWorkPolicy.KEEP)

        /** Check shortly (e.g. after the app closes), then carry on every 10 minutes. */
        fun checkSoon(context: Context) {
            if (anyTileInUse(context.sofa)) schedule(context, delayMinutes = 0, policy = ExistingWorkPolicy.REPLACE)
        }

        fun stopIfUnused(context: Context) {
            if (!anyTileInUse(context.sofa)) WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }

        private fun schedule(context: Context, delayMinutes: Long, policy: ExistingWorkPolicy) {
            val request = OneTimeWorkRequestBuilder<StatusWorker>()
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, policy, request)
        }

        private fun anyTileInUse(app: SofaApp) = SceneWidget.count(app) > 0 || app.prefs.pullDownTileAdded
    }
}

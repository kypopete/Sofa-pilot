package com.sofapilot.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Once a day on Wi-Fi: look for a new build. If it can install without a tap (and you're not
 * using the app), it just updates; otherwise it posts a notification.
 */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext.sofa
        val updater = app.updater
        val release = updater.check() ?: return Result.success()
        if (app.prefs.autoUpdate && updater.canInstallSilently() && !app.screenVisible) {
            updater.install(release)
        } else {
            Notices.updateAvailable(applicationContext, release.build)
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork("app-update", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

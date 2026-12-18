package com.sofapilot.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Updates the app from this project's GitHub Releases (every push to main publishes one).
 *
 * - Checks the latest release and compares its build number with this one.
 * - Downloads the APK and hands it to Android's installer.
 * - The first update asks you to confirm. After that Sofa Pilot is its own installer, so on
 *   Android 12+ later updates can install silently in the background.
 *
 * Android also refuses any update not signed with the same key, so only builds from this
 * project can replace the app.
 */
class Updater(private val app: SofaApp) {

    data class Release(val build: Int, val notes: String, val apkUrl: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val percent: Int) : State
        data object Installing : State
        data class Failed(val message: String) : State
    }

    val state = MutableStateFlow<State>(State.Idle)

    /** Only builds made on GitHub know where to look for updates. */
    val enabled get() = BuildConfig.UPDATE_REPO.isNotEmpty()
    val currentBuild get() = BuildConfig.VERSION_CODE

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Has Android been told Sofa Pilot may install apps? */
    fun canInstall() = app.packageManager.canRequestPackageInstalls()

    /** Can updates go in without a confirmation tap? (Android 12+, and we installed the current version.) */
    fun canInstallSilently(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canInstall() && runCatching {
            app.packageManager.getInstallSourceInfo(app.packageName).installingPackageName == app.packageName
        }.getOrDefault(false)

    /** Checks GitHub. Returns the release if it's newer than this build. */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        if (!enabled) {
            state.value = State.Failed("This copy was built by hand, so it can't update itself. Install one from GitHub.")
            return@withContext null
        }
        state.value = State.Checking
        try {
            val request = Request.Builder()
                .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .build()
            val json = http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("GitHub replied ${resp.code}")
                JSONObject(resp.body?.string() ?: throw IOException("empty reply"))
            }
            val build = json.optString("tag_name").removePrefix("build-").toIntOrNull()
                ?: throw IOException("release has no build number")
            val assets = json.optJSONArray("assets")
            val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk") }
                ?: throw IOException("release has no APK")
            app.prefs.lastUpdateCheck = System.currentTimeMillis()

            val release = Release(build, json.optString("body").trim(), apk.getString("browser_download_url"))
            if (build > currentBuild) {
                state.value = State.Available(release)
                release
            } else {
                state.value = State.UpToDate
                null
            }
        } catch (e: Exception) {
            state.value = State.Failed("Couldn't check for updates (${e.message})")
            null
        }
    }

    /**
     * One check each time the app comes back on screen. Skipped if an update is already found,
     * downloading or installing, or if it checked in the last minute (quick app switches).
     */
    suspend fun checkOnOpen() {
        if (!enabled) return
        val busy = state.value.let { it is State.Checking || it is State.Available || it is State.Downloading || it is State.Installing }
        if (busy || System.currentTimeMillis() - app.prefs.lastUpdateCheck < 60_000L) return
        check()
    }

    /** Downloads and installs [release]. The installer's answer arrives in [InstallResultReceiver]. */
    suspend fun install(release: Release) = withContext(Dispatchers.IO) {
        try {
            val file = File(app.cacheDir, "update.apk")
            state.value = State.Downloading(release, 0)
            http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("download failed (${resp.code})")
                val body = resp.body ?: throw IOException("empty download")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var lastPercent = -1
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            done += n
                            val percent = if (total > 0) (done * 100 / total).toInt() else 0
                            if (percent != lastPercent) {
                                state.value = State.Downloading(release, percent)
                                lastPercent = percent
                            }
                        }
                    }
                }
            }

            state.value = State.Installing
            val installer = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(app.packageName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("sofa-pilot.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val callback = PendingIntent.getBroadcast(
                    app, sessionId, Intent(app, InstallResultReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0),
                )
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
            state.value = State.Failed("Update failed (${e.message})")
        }
    }
}

/** Android's installer reports back here: needs a confirmation tap, succeeded, or failed. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.sofa
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                } ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (app.screenVisible) {
                    context.startActivity(confirm)
                } else {
                    // Android won't open the confirmation over other apps; ask via a notification.
                    Notices.installReady(context, confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> app.updater.state.value = Updater.State.UpToDate // app restarts as the new version
            else -> {
                val why = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "cancelled"
                app.updater.state.value = Updater.State.Failed("Update not installed ($why)")
            }
        }
    }
}

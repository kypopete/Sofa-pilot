package com.sofapilot.app

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One TV and one Denon connection for the whole app, shared by the screen and the tiles.
 * Older Denons accept a single control connection, so sharing matters.
 */
class SofaApp : Application(), Configuration.Provider {
    /** Lets background work start even where Android hasn't set it up already (tests). */
    override val workManagerConfiguration = Configuration.Builder().build()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs by lazy { Prefs(this) }
    val tv by lazy { LgTv(this, prefs, scope) }
    val denon by lazy { Denon(prefs, scope) }
    val updater by lazy { Updater(this) }

    /** True while the remote screen is open. */
    @Volatile var screenVisible = false

    override fun onCreate() {
        super.onCreate()
        // A tap can't still be running in a fresh process.
        if (status() == TileStatus.Busy) prefs.tileStatus = TileStatus.Unknown.name
        if (updater.enabled) UpdateWorker.schedule(this)
    }

    fun scenes(): List<Scene> = Scene.listFromJson(prefs.scenesJson)

    /** The pull-down tile's scene, falling back to the first scene. */
    fun pullDownScene(): Scene? = scenes().let { list -> list.firstOrNull { it.name == prefs.pullDownScene } ?: list.firstOrNull() }

    // ---- Actions ----

    /** Power both on and switch each to the scene's input. Returns when done (or the TV gave up). */
    suspend fun runScene(s: Scene) = coroutineScope {
        launch {
            denon.sendNow("PWON")
            delay(1500) // Denons ignore commands for a moment after waking
            if (s.denonCode.isNotEmpty()) denon.sendNow("SI${s.denonCode}")
            s.volume?.let { denon.sendNow("MV%02d".format(it.coerceIn(0, 98))) }
        }
        launch {
            if (tv.ensureOn()) {
                when (s.tvKind) {
                    "input" -> tv.switchInput(s.tvId)
                    "app" -> tv.launchApp(s.tvId)
                }
                delay(500) // let the command leave the socket
            }
        }
    }

    suspend fun turnAllOff() = coroutineScope {
        launch {
            if (tv.queryOn() == true) {
                tv.powerOff()
                delay(500)
            }
        }
        launch { denon.sendNow("PWSTANDBY") }
    }

    /** Tile tap: if anything's on, switch both off; otherwise run the scene. */
    suspend fun toggle(scene: Scene) {
        val before = checkStatus()
        if (before == TileStatus.Away) {
            setStatus(TileStatus.Away)
            return
        }
        setStatus(TileStatus.Busy)
        if (before == TileStatus.On) {
            turnAllOff()
            setStatus(TileStatus.Off)
        } else {
            runScene(scene)
            setStatus(TileStatus.On)
        }
    }

    // ---- Status ----

    /** Asks both boxes whether they're on. Only talks to them when on the home network. */
    suspend fun checkStatus(): TileStatus = coroutineScope {
        if (!onHomeNetwork(this@SofaApp, prefs)) return@coroutineScope TileStatus.Away
        val denonOn = async { denon.queryPower() }
        val tvOn = async { tv.queryOn() }
        val d = denonOn.await()
        val t = tvOn.await()
        when {
            d == true || t == true -> TileStatus.On
            d == null && t == null -> TileStatus.Away
            else -> TileStatus.Off
        }
    }

    fun status(): TileStatus = TileStatus.parse(prefs.tileStatus)

    fun setStatus(s: TileStatus) {
        if (status() == s) return
        prefs.tileStatus = s.name
        refreshTiles()
    }

    /** Redraws the home-screen tiles and asks the pull-down tile to redraw. */
    fun refreshTiles() {
        SceneWidget.updateAll(this)
        PullDownTile.refresh(this)
    }
}

val Context.sofa: SofaApp get() = applicationContext as SofaApp

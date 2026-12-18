package com.sofapilot.app

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One TV and one Denon connection for the whole app, shared by the screen and the home-screen
 * widget. Older Denons accept a single control connection, so sharing matters.
 */
class SofaApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs by lazy { Prefs(this) }
    val tv by lazy { LgTv(this, prefs, scope) }
    val denon by lazy { Denon(prefs, scope) }

    /** True while the remote screen is open. */
    @Volatile var screenVisible = false

    fun scenes(): List<Scene> = Scene.listFromJson(prefs.scenesJson)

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
}

val Context.sofa: SofaApp get() = applicationContext as SofaApp

package com.sofapilot.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class RemoteViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SofaApp
    val prefs = app.prefs
    val tv = app.tv
    val denon = app.denon

    fun connectAll() {
        if (prefs.tvIp.isNotBlank()) tv.connect()
        if (prefs.denonIp.isNotBlank()) denon.connect()
    }

    fun disconnectAll() {
        tv.disconnect()
        denon.disconnect()
    }

    fun reconnectAll() {
        tv.reconnect()
        denon.disconnect()
        denon.connect()
    }

    fun allOn() {
        denon.powerOn()
        tv.powerOn()
        app.setStatus(TileStatus.On)
    }

    fun allOff() {
        tv.powerOff()
        denon.powerOff()
        app.setStatus(TileStatus.Off)
    }

    // ---- Network discovery ----

    private val discovery = Discovery(application)
    val scanning = MutableStateFlow(false)
    val found = MutableStateFlow<List<Discovery.Found>?>(null)

    fun findDevices() {
        if (scanning.value) return
        scanning.value = true
        viewModelScope.launch {
            found.value = runCatching { discovery.scan() }.getOrDefault(emptyList())
            scanning.value = false
        }
    }

    // ---- Scenes ----

    val scenes = MutableStateFlow(app.scenes())

    fun saveScene(scene: Scene, replacing: Scene?, pullDown: Boolean) {
        val list = scenes.value.toMutableList()
        val i = if (replacing != null) list.indexOf(replacing) else -1
        if (i >= 0) list[i] = scene else list.add(scene)
        storeScenes(list)
        // Keep tiles pointing at a renamed scene.
        if (replacing != null && replacing.name != scene.name) prefs.renameScene(replacing.name, scene.name)
        if (pullDown) prefs.pullDownScene = scene.name
        else if (prefs.pullDownScene == scene.name) prefs.pullDownScene = ""
        app.refreshTiles()
    }

    fun deleteScene(scene: Scene) {
        storeScenes(scenes.value - scene)
        app.refreshTiles()
    }

    private fun storeScenes(list: List<Scene>) {
        scenes.value = list
        prefs.scenesJson = Scene.listToJson(list)
    }

    fun runScene(s: Scene) {
        app.scope.launch {
            app.runScene(s)
            app.setStatus(TileStatus.On)
        }
    }

    // ---- App updates ----

    val updater = app.updater

    fun checkForUpdate() {
        viewModelScope.launch { updater.check() }
    }

    fun checkForUpdateOnOpen() {
        viewModelScope.launch { updater.checkOnOpen() }
    }

    /**
     * Starts installing the available update. Returns false if Android first needs Sofa Pilot
     * to be allowed to install apps (the screen then opens that setting).
     */
    fun installUpdate(): Boolean {
        val release = (updater.state.value as? Updater.State.Available)?.release ?: return true
        if (!updater.canInstall()) return false
        app.scope.launch { updater.install(release) }
        return true
    }

    // ---- Settings ----

    fun saveSettings(tvIp: String, denonIp: String, tvMac: String) {
        val tvChanged = tvIp.trim() != prefs.tvIp
        prefs.tvIp = tvIp
        prefs.denonIp = denonIp
        prefs.tvMacs = tvMac
        if (tvChanged) prefs.lgClientKey = ""
        reconnectAll()
    }
}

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
    }

    fun allOff() {
        tv.powerOff()
        denon.powerOff()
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

    fun saveScene(scene: Scene, replacing: Scene?) {
        val list = scenes.value.toMutableList()
        val i = if (replacing != null) list.indexOf(replacing) else -1
        if (i >= 0) list[i] = scene else list.add(scene)
        storeScenes(list)
        // Keep home-screen tiles pointing at a renamed scene.
        if (replacing != null && replacing.name != scene.name) prefs.renameWidgetScene(replacing.name, scene.name)
        SceneWidget.updateAll(app)
    }

    fun deleteScene(scene: Scene) {
        storeScenes(scenes.value - scene)
        SceneWidget.updateAll(app)
    }

    private fun storeScenes(list: List<Scene>) {
        scenes.value = list
        prefs.scenesJson = Scene.listToJson(list)
    }

    fun runScene(s: Scene) {
        app.scope.launch { app.runScene(s) }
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

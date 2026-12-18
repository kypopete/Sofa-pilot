package com.sofapilot.app

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val tv = LgTv(app, prefs, viewModelScope)
    val denon = Denon(prefs, viewModelScope)

    fun connectAll() {
        if (prefs.tvIp.isNotBlank()) tv.connect()
        if (prefs.denonIp.isNotBlank()) denon.connect()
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

    private val discovery = Discovery(app)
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

    val scenes = MutableStateFlow(Scene.listFromJson(prefs.scenesJson))

    fun saveScene(scene: Scene, replacing: Scene?) {
        val list = scenes.value.toMutableList()
        val i = if (replacing != null) list.indexOf(replacing) else -1
        if (i >= 0) list[i] = scene else list.add(scene)
        scenes.value = list
        prefs.scenesJson = Scene.listToJson(list)
    }

    fun deleteScene(scene: Scene) {
        scenes.value = scenes.value - scene
        prefs.scenesJson = Scene.listToJson(scenes.value)
    }

    /** Power both on and switch each to the scene's input. */
    fun runScene(s: Scene) {
        denon.powerOn()
        viewModelScope.launch {
            delay(1500) // Denons ignore commands for a moment after waking
            if (s.denonCode.isNotEmpty()) denon.selectSource(s.denonCode)
            s.volume?.let { delay(300); denon.setVolume(it) }
        }
        tv.whenOn {
            when (s.tvKind) {
                "input" -> switchInput(s.tvId)
                "app" -> launchApp(s.tvId)
            }
        }
    }

    fun saveSettings(tvIp: String, denonIp: String, tvMac: String) {
        val tvChanged = tvIp.trim() != prefs.tvIp
        prefs.tvIp = tvIp
        prefs.denonIp = denonIp
        prefs.tvMacs = tvMac
        if (tvChanged) prefs.lgClientKey = ""
        reconnectAll()
    }

    override fun onCleared() {
        tv.disconnect()
        denon.disconnect()
    }
}

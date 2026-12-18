package com.sofapilot.app

import android.content.Context
import android.content.SharedPreferences
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Everything specific to your home (IP addresses, MACs, the TV pairing key, scenes)
 * lives here, on the phone only. Nothing personal is baked into the code.
 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("sofa_pilot", Context.MODE_PRIVATE)

    var tvIp by stored(sp, "tv_ip")
    var denonIp by stored(sp, "denon_ip")

    /** One or more MAC addresses, comma separated. Filled in automatically once the TV pairs. */
    var tvMacs by stored(sp, "tv_macs")
    var lgClientKey by stored(sp, "lg_client_key")
    var scenesJson by stored(sp, "scenes", default = "[]")

    // Which scene each home-screen tile runs, by widget id.
    fun widgetScene(widgetId: Int): String? = sp.getString("widget_$widgetId", null)

    fun setWidgetScene(widgetId: Int, sceneName: String?) {
        sp.edit().apply { if (sceneName == null) remove("widget_$widgetId") else putString("widget_$widgetId", sceneName) }.apply()
    }

    /** Scene run by the pull-down (Quick Settings) tile. Blank = first scene. */
    var pullDownScene by stored(sp, "pull_down_scene")

    /** Last known on/off state, shown on the tiles. */
    var tileStatus by stored(sp, "tile_status", default = TileStatus.Unknown.name)

    /** Whether the pull-down tile is in the user's panel (so the status check keeps running). */
    var pullDownTileAdded: Boolean
        get() = sp.getBoolean("pull_down_added", false)
        set(v) = sp.edit().putBoolean("pull_down_added", v).apply()

    var lastUpdateCheck: Long
        get() = sp.getLong("last_update_check", 0L)
        set(v) = sp.edit().putLong("last_update_check", v).apply()

    /** Install updates in the background when Android allows it without a tap. */
    var autoUpdate: Boolean
        get() = sp.getBoolean("auto_update", true)
        set(v) = sp.edit().putBoolean("auto_update", v).apply()

    var askedForNotifications: Boolean
        get() = sp.getBoolean("asked_notifications", false)
        set(v) = sp.edit().putBoolean("asked_notifications", v).apply()

    fun renameScene(from: String, to: String) {
        val edit = sp.edit()
        sp.all.forEach { (key, value) -> if (key.startsWith("widget_") && value == from) edit.putString(key, to) }
        if (pullDownScene == from) edit.putString("pull_down_scene", to)
        edit.apply()
    }
}

private fun stored(sp: SharedPreferences, key: String, default: String = "") =
    object : ReadWriteProperty<Any, String> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = sp.getString(key, default) ?: default
        override fun setValue(thisRef: Any, property: KProperty<*>, value: String) =
            sp.edit().putString(key, value.trim()).apply()
    }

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
}

private fun stored(sp: SharedPreferences, key: String, default: String = "") =
    object : ReadWriteProperty<Any, String> {
        override fun getValue(thisRef: Any, property: KProperty<*>) = sp.getString(key, default) ?: default
        override fun setValue(thisRef: Any, property: KProperty<*>, value: String) =
            sp.edit().putString(key, value.trim()).apply()
    }

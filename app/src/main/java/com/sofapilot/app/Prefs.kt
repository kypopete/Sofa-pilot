package com.sofapilot.app

import android.content.Context

/**
 * Everything specific to your home (IP addresses, MACs, the TV pairing key)
 * lives here, on the phone only. Nothing personal is baked into the code.
 */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("sofa_pilot", Context.MODE_PRIVATE)

    var tvIp: String
        get() = sp.getString("tv_ip", "") ?: ""
        set(v) = sp.edit().putString("tv_ip", v.trim()).apply()

    var denonIp: String
        get() = sp.getString("denon_ip", "") ?: ""
        set(v) = sp.edit().putString("denon_ip", v.trim()).apply()

    /** One or more MAC addresses, comma separated. Filled in automatically once the TV pairs. */
    var tvMacs: String
        get() = sp.getString("tv_macs", "") ?: ""
        set(v) = sp.edit().putString("tv_macs", v.trim()).apply()

    var scenesJson: String
        get() = sp.getString("scenes", "[]") ?: "[]"
        set(v) = sp.edit().putString("scenes", v).apply()

    var lgClientKey: String
        get() = sp.getString("lg_client_key", "") ?: ""
        set(v) = sp.edit().putString("lg_client_key", v).apply()
}

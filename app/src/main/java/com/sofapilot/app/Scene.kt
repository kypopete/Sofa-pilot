package com.sofapilot.app

import org.json.JSONArray
import org.json.JSONObject

/**
 * A one-tap setup, e.g. "Xbox": power both on, TV to HDMI 2, Denon to GAME.
 * tvKind is "input", "app" or "" (leave the TV alone).
 */
data class Scene(
    val name: String,
    val tvKind: String,
    val tvId: String,
    val tvLabel: String,
    val denonCode: String,
    val volume: Int? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name).put("tvKind", tvKind).put("tvId", tvId)
        .put("tvLabel", tvLabel).put("denonCode", denonCode)
        .apply { if (volume != null) put("volume", volume) }

    companion object {
        fun fromJson(o: JSONObject) = Scene(
            name = o.optString("name"),
            tvKind = o.optString("tvKind"),
            tvId = o.optString("tvId"),
            tvLabel = o.optString("tvLabel"),
            denonCode = o.optString("denonCode"),
            volume = if (o.has("volume")) o.optInt("volume") else null,
        )

        fun listFromJson(s: String): List<Scene> = runCatching {
            val arr = JSONArray(s)
            (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())

        fun listToJson(list: List<Scene>): String = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

        /** Fallback TV inputs (LG ids) for when the TV isn't connected while you edit a scene. */
        val DEFAULT_TV_INPUTS = listOf(
            LgTv.Item("HDMI_1", "HDMI 1"),
            LgTv.Item("HDMI_2", "HDMI 2"),
            LgTv.Item("HDMI_3", "HDMI 3"),
            LgTv.Item("HDMI_4", "HDMI 4"),
        )
    }
}

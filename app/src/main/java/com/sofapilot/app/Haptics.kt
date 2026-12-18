package com.sofapilot.app

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Button "feel". Uses the phone's built-in click/tick effects where available (Android 10+),
 * which are short and crisp on phones with good vibration motors.
 */
class Haptics(context: Context) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    /** A normal button press. */
    fun click() = play(VibrationEffect.EFFECT_CLICK, fallbackMs = 12)

    /** Light tick: slider steps and held-button repeats. */
    fun tick() = play(VibrationEffect.EFFECT_TICK, fallbackMs = 5)

    /** Heavier thump: long-press actions. */
    fun heavy() = play(VibrationEffect.EFFECT_HEAVY_CLICK, fallbackMs = 25)

    private fun play(effect: Int, fallbackMs: Long) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(effect))
            } else {
                v.vibrate(VibrationEffect.createOneShot(fallbackMs, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }
}

val LocalHaptics = staticCompositionLocalOf<Haptics> { error("Haptics not provided; wrap in SofaTheme") }

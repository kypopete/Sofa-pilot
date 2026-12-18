package com.sofapilot.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** All the colours in one place, so restyling later means editing this file. */
object Palette {
    val BgTop = Color(0xFF1D1D2C)
    val Bg = Color(0xFF13131D)
    val Card = Color(0xFF1B1B29)

    val ButtonTop = Color(0xFF30304A)
    val ButtonBottom = Color(0xFF212133)

    val Text = Color(0xFFE9E9F3)
    val TextDim = Color(0xFFA3A3BC)
    val Error = Color(0xFFFF7A7A)

    val RedTop = Color(0xFFF2453D)
    val Red = Color(0xFFC0221B)

    val GreenTop = Color(0xFF63E57B)
    val Green = Color(0xFF2EB44B)
    val GreenDark = Color(0xFF1C8B36)

    val AccentTop = Color(0xFF7E70F0)
    val Accent = Color(0xFF5646CF)

    val Blue = Color(0xFF45A2FF)
    val BlueDeep = Color(0xFF1E6FE0)

    val Online = Color(0xFF4CD964)
    val Pending = Color(0xFFFFC145)
    val Offline = Color(0xFF5C5C72)
}

@Composable
fun SofaTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val haptics = remember { Haptics(context.applicationContext) }
    val scheme = darkColorScheme(
        primary = Palette.AccentTop,
        onPrimary = Color.White,
        secondaryContainer = Palette.Accent,
        onSecondaryContainer = Color.White,
        background = Palette.Bg,
        surface = Palette.Card,
        surfaceContainerHigh = Palette.Card,
        onSurface = Palette.Text,
        onSurfaceVariant = Palette.TextDim,
        error = Palette.Error,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalHaptics provides haptics) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Palette.BgTop, Palette.Bg))),
            ) { content() }
        }
    }
}

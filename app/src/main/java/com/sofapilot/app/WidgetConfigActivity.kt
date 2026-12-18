package com.sofapilot.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shown when you add a Sofa Pilot tile (and when you reconfigure one): pick its scene. */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // If they back out, the launcher doesn't add the tile.
        setResult(RESULT_CANCELED)

        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val scenes = sofa.scenes()
        val current = sofa.prefs.widgetScene(widgetId)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        setContent {
            SofaTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text("Tile scene", color = Palette.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    if (scenes.isEmpty()) {
                        Text(
                            "You haven't made any scenes yet. Open Sofa Pilot, add a scene, then add the tile again.",
                            color = Palette.TextDim, fontSize = 14.sp,
                        )
                        PillButton(onClick = {
                            startActivity(Intent(this@WidgetConfigActivity, MainActivity::class.java))
                            finish()
                        }) { PillText("Open Sofa Pilot") }
                    } else {
                        Text("Tapping the tile will run:", color = Palette.TextDim, fontSize = 14.sp)
                        scenes.forEach { s ->
                            val selected = s.name == current
                            PillButton(
                                onClick = { choose(widgetId, s) },
                                modifier = Modifier.fillMaxWidth(),
                                top = if (selected) Palette.AccentTop else Palette.ButtonTop,
                                bottom = if (selected) Palette.Accent else Palette.ButtonBottom,
                            ) { PillText(s.name, if (selected) Color.White else Palette.Text) }
                        }
                    }
                }
            }
        }
    }

    private fun choose(widgetId: Int, scene: Scene) {
        sofa.prefs.setWidgetScene(widgetId, scene.name)
        SceneWidget.update(this, AppWidgetManager.getInstance(this), widgetId)
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }
}

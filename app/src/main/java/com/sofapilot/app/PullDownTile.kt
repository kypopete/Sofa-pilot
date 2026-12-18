package com.sofapilot.app

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.launch

/**
 * Tile in the pull-down Quick Settings panel. Lit when the TV or Denon is on; tap toggles
 * (anything on → all off, all off → run the pull-down scene, set in the scene editor).
 */
class PullDownTile : TileService() {

    override fun onTileAdded() {
        sofa.prefs.pullDownTileAdded = true
        StatusWorker.start(this)
    }

    override fun onTileRemoved() {
        sofa.prefs.pullDownTileAdded = false
        StatusWorker.stopIfUnused(this)
    }

    override fun onStartListening() {
        render()
    }

    override fun onClick() {
        val scene = sofa.pullDownScene()
        if (scene == null) {
            openApp() // no scenes yet
            return
        }
        try {
            startForegroundService(SceneService.intent(this, scene.name))
        } catch (e: Exception) {
            // Some phones refuse a background start from here; fall back to doing it in-process.
            sofa.scope.launch { sofa.toggle(scene) }
        }
        val tile = qsTile ?: return
        tile.state = Tile.STATE_ACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "…"
        tile.updateTile()
    }

    private fun render() {
        val tile = qsTile ?: return
        val app = sofa
        val scene = app.pullDownScene()
        val status = app.status()
        tile.label = scene?.name ?: "Sofa Pilot"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_power)
        tile.state = when {
            scene == null -> Tile.STATE_INACTIVE
            status == TileStatus.On || status == TileStatus.Busy -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (scene == null) "Add a scene" else when (status) {
                TileStatus.On -> "On"
                TileStatus.Off -> "Off"
                TileStatus.Away -> "Not at home"
                TileStatus.Unknown -> "Tap to start"
                TileStatus.Busy -> "…"
            }
        }
        tile.updateTile()
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** Ask the system to redraw the tile (it calls onStartListening). */
        fun refresh(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, PullDownTile::class.java)) }
        }
    }
}

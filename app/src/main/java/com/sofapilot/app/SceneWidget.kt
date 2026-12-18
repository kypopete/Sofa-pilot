package com.sofapilot.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * 1x1 home-screen tile, linked to one scene (picked when you add it; long-press to change it
 * on Android 12+). Shows whether things are on, and one tap toggles: anything on → all off,
 * all off → run the scene.
 */
class SceneWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, manager, it) }
        StatusWorker.start(context)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { context.sofa.prefs.setWidgetScene(it, null) }
    }

    override fun onDisabled(context: Context) {
        StatusWorker.stopIfUnused(context)
    }

    companion object {
        fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val app = context.sofa
            val name = app.prefs.widgetScene(widgetId)
            val scene = app.scenes().firstOrNull { it.name == name }
            val status = app.status()

            val views = RemoteViews(context.packageName, R.layout.widget_scene)
            views.setTextViewText(R.id.widget_label, scene?.name ?: "Set scene")
            views.setTextViewText(R.id.widget_status, if (scene == null) "" else statusText(status))
            val lit = status == TileStatus.On || status == TileStatus.Busy
            views.setInt(R.id.widget_root, "setBackgroundResource", if (lit) R.drawable.widget_bg else R.drawable.widget_bg_off)
            views.setInt(R.id.widget_icon, "setImageAlpha", if (status == TileStatus.Away || status == TileStatus.Unknown) 110 else 255)

            val tap = if (scene != null) {
                SceneService.pendingIntent(context, requestCode = widgetId, sceneName = scene.name)
            } else {
                // Scene missing (never set, or deleted): tapping opens the picker.
                PendingIntent.getActivity(
                    context, widgetId,
                    Intent(context, WidgetConfigActivity::class.java)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            views.setOnClickPendingIntent(R.id.widget_root, tap)
            manager.updateAppWidget(widgetId, views)
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            ids(context).forEach { update(context, manager, it) }
        }

        fun count(context: Context) = ids(context).size

        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, SceneWidget::class.java))

        fun statusText(s: TileStatus) = when (s) {
            TileStatus.On -> "ON"
            TileStatus.Off -> "OFF"
            TileStatus.Away -> "AWAY"
            TileStatus.Unknown -> "–"
            TileStatus.Busy -> "…"
        }
    }
}

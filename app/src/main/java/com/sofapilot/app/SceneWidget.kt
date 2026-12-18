package com.sofapilot.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * 1x1 home-screen tile. Each tile is linked to one scene (picked when you add it, changeable
 * by long-pressing the tile on Android 12+). One tap runs the scene without opening the app.
 */
class SceneWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { update(context, manager, it) }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { context.sofa.prefs.setWidgetScene(it, null) }
    }

    companion object {
        fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val name = context.sofa.prefs.widgetScene(widgetId)
            val scene = context.sofa.scenes().firstOrNull { it.name == name }

            val views = RemoteViews(context.packageName, R.layout.widget_scene)
            views.setTextViewText(R.id.widget_label, scene?.name ?: "Set scene")

            val tap = if (scene != null) {
                PendingIntent.getForegroundService(
                    context, widgetId,
                    Intent(context, SceneService::class.java).putExtra(SceneService.EXTRA_SCENE, scene.name),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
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
            manager.getAppWidgetIds(ComponentName(context, SceneWidget::class.java))
                .forEach { update(context, manager, it) }
        }
    }
}

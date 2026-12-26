package com.widgets.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class CustomWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            if (!WidgetPrefs.hasConfigForWidgetId(context, appWidgetId)) {
                val cfg = WidgetPrefs.consumePendingPin(context) ?: WidgetPrefs.load(context)
                WidgetPrefs.saveForWidgetId(context, appWidgetId, cfg)
            }
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
        scheduleNextMinuteTick(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (appWidgetId in appWidgetIds) {
            WidgetPrefs.deleteForWidgetId(context, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TICK) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, CustomWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                for (id in ids) updateAppWidget(context, manager, id)
                scheduleNextMinuteTick(context)
            }
        }
    }

    companion object {
        private const val ACTION_TICK = "com.widgets.app.ACTION_WIDGET_TICK"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val config = WidgetPrefs.loadForWidgetId(context, appWidgetId)
            val views = RemoteViews(context.packageName, R.layout.widget_layout)

            val rendered = WidgetRenderer.createFullPreviewBitmap(context, config)
            views.setImageViewBitmap(R.id.widgetCanvasImage, rendered)

            val mainIntent = Intent(context, MainActivity::class.java)
            val mainPending = PendingIntent.getActivity(
                context, appWidgetId, mainIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetRoot, mainPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        fun scheduleNextMinuteTick(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, CustomWidgetProvider::class.java).apply {
                action = ACTION_TICK
            }
            val pending = PendingIntent.getBroadcast(
                context, 99, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val nextMinute = ((System.currentTimeMillis() / 60000L) + 1L) * 60000L
            alarmManager.set(AlarmManager.RTC, nextMinute, pending)
        }
    }
}

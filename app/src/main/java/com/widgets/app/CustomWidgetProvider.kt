package com.widgets.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews

class CustomWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val config = WidgetPrefs.load(context)
            val views = RemoteViews(context.packageName, R.layout.widget_layout)

            val allIds = listOf(
                R.id.clockModern, R.id.clockHandwriting, R.id.clockDigital, R.id.clockSerif,
                R.id.titleModern, R.id.titleHandwriting, R.id.titleDigital, R.id.titleSerif,
                R.id.bodyModern, R.id.bodyHandwriting, R.id.bodyDigital, R.id.bodySerif
            )
            for (id in allIds) views.setViewVisibility(id, View.GONE)

            val txtColor = try { Color.parseColor(config.textColor) } catch (e: Exception) { Color.WHITE }

            views.setTextViewText(R.id.widgetMetaLeft, config.emoji)
            views.setTextColor(R.id.widgetMetaLeft, txtColor)
            views.setViewVisibility(R.id.widgetMetaLeft, if (config.emoji.isNotBlank()) View.VISIBLE else View.GONE)

            views.setTextColor(R.id.widgetDate, txtColor)
            views.setViewVisibility(R.id.widgetDate, if (config.showDate) View.VISIBLE else View.GONE)

            val pct = WidgetRenderer.getBatteryPercent(context)
            views.setTextViewText(R.id.widgetBattery, "⚡$pct%")
            views.setTextColor(R.id.widgetBattery, txtColor)
            views.setViewVisibility(R.id.widgetBattery, if (config.showBattery) View.VISIBLE else View.GONE)

            val clockId = when (config.fontStyle) {
                "handwriting" -> R.id.clockHandwriting
                "digital" -> R.id.clockDigital
                "serif" -> R.id.clockSerif
                else -> R.id.clockModern
            }
            val titleId = when (config.fontStyle) {
                "handwriting" -> R.id.titleHandwriting
                "digital" -> R.id.titleDigital
                "serif" -> R.id.titleSerif
                else -> R.id.titleModern
            }
            val bodyId = when (config.fontStyle) {
                "handwriting" -> R.id.bodyHandwriting
                "digital" -> R.id.bodyDigital
                "serif" -> R.id.bodySerif
                else -> R.id.bodyModern
            }

            if (config.widgetType == "clock") {
                views.setViewVisibility(clockId, View.VISIBLE)
                views.setTextColor(clockId, txtColor)
            } else if (config.title.isNotBlank()) {
                views.setViewVisibility(titleId, View.VISIBLE)
                views.setTextViewText(titleId, config.title)
                views.setTextColor(titleId, txtColor)
            }

            if (config.body.isNotBlank()) {
                views.setViewVisibility(bodyId, View.VISIBLE)
                views.setTextViewText(bodyId, config.body)
                views.setTextColor(bodyId, txtColor)
            }

            views.setImageViewBitmap(R.id.widgetBgImage, WidgetRenderer.createBackgroundBitmap(config))

            // Tapping the widget body opens the app
            val mainIntent = Intent(context, MainActivity::class.java)
            val mainPending = PendingIntent.getActivity(
                context, 0, mainIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetRoot, mainPending)

            // Tapping the top-right pencil opens the Editor directly
            val editIntent = Intent(context, MainActivity::class.java).apply {
                putExtra("open_editor", true)
            }
            val editPending = PendingIntent.getActivity(
                context, 1, editIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetEditBtn, editPending)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

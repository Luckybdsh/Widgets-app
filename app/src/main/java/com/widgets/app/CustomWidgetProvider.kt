package com.widgets.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.*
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

            // Hide all font variants first
            val allIds = listOf(
                R.id.clockModern, R.id.clockHandwriting, R.id.clockDigital, R.id.clockSerif,
                R.id.titleModern, R.id.titleHandwriting, R.id.titleDigital, R.id.titleSerif,
                R.id.bodyModern, R.id.bodyHandwriting, R.id.bodyDigital, R.id.bodySerif
            )
            for (id in allIds) {
                views.setViewVisibility(id, View.GONE)
            }

            val txtColor = try { Color.parseColor(config.textColor) } catch (e: Exception) { Color.WHITE }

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

            val bgBitmap = createRoundedBgBitmap(config.bgColor, config.alpha, config.radius.toFloat())
            views.setImageViewBitmap(R.id.widgetBgImage, bgBitmap)

            val intent = Intent(context, MainActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetRoot, pendingIntent)

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun createRoundedBgBitmap(hexColor: String, alpha: Int, radius: Float): Bitmap {
            val width = 400
            val height = 220
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val baseColor = try { Color.parseColor(hexColor) } catch (e: Exception) { Color.DKGRAY }
            paint.color = Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawRoundRect(rect, radius, radius, paint)
            return bitmap
        }
    }
}

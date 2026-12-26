package com.widgets.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.*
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

            views.setTextViewText(R.id.widgetTitle, config.title)
            views.setTextViewText(R.id.widgetBody, config.body)

            val txtColor = try { Color.parseColor(config.textColor) } catch (e: Exception) { Color.WHITE }
            views.setTextColor(R.id.widgetTitle, txtColor)
            views.setTextColor(R.id.widgetBody, txtColor)

            // Draw rounded & transparent background bitmap
            val bgBitmap = createRoundedBgBitmap(config.bgColor, config.alpha, config.radius.toFloat())
            views.setImageViewBitmap(R.id.widgetBgImage, bgBitmap)

            // Tapping the widget opens the editor app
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

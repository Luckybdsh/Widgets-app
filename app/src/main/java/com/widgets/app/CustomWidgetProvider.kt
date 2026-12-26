package com.widgets.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.widget.RemoteViews

class CustomWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        if (appWidgetIds.isEmpty()) {
            pendingResult.finish()
            return
        }

        var remaining = appWidgetIds.size
        for (appWidgetId in appWidgetIds) {
            if (!WidgetPrefs.hasConfigForWidgetId(context, appWidgetId)) {
                val cfg = WidgetPrefs.consumePendingPin(context) ?: WidgetPrefs.load(context)
                WidgetPrefs.saveForWidgetId(context, appWidgetId, cfg)
            }
            updateAppWidget(context, appWidgetManager, appWidgetId) {
                remaining--
                if (remaining <= 0) pendingResult.finish()
            }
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
        when (intent.action) {
            ACTION_TICK -> {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, CustomWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    val pendingResult = goAsync()
                    var remaining = ids.size
                    for (id in ids) {
                        updateAppWidget(context, manager, id) {
                            remaining--
                            if (remaining <= 0) pendingResult.finish()
                        }
                    }
                    scheduleNextMinuteTick(context)
                }
            }
            ACTION_QUICK_CONTROL -> {
                val actionType = intent.getStringExtra(EXTRA_CONTROL_ACTION) ?: return
                val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
                executeQuickControl(context, actionType)
                if (widgetId != -1) {
                    val pendingResult = goAsync()
                    updateAppWidget(context, AppWidgetManager.getInstance(context), widgetId) {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun executeQuickControl(context: Context, action: String) {
        try {
            when (action) {
                "torch" -> {
                    val cam = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                    val camId = cam.cameraIdList.firstOrNull() ?: return
                    val nextState = !WidgetPrefs.isTorchOn(context)
                    cam.setTorchMode(camId, nextState)
                    WidgetPrefs.setTorchOn(context, nextState)
                }
                "sound" -> {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    am.ringerMode = if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                        AudioManager.RINGER_MODE_VIBRATE
                    } else {
                        AudioManager.RINGER_MODE_NORMAL
                    }
                }
                "wifi" -> {
                    val i = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                    } else {
                        Intent(Settings.ACTION_WIFI_SETTINGS)
                    }
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(i)
                }
                "bluetooth" -> {
                    val i = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(i)
                }
                "settings" -> {
                    val i = Intent(Settings.ACTION_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(i)
                }
            }
        } catch (_: Exception) {}
    }

    companion object {
        private const val ACTION_TICK = "com.widgets.app.ACTION_WIDGET_TICK"
        private const val ACTION_QUICK_CONTROL = "com.widgets.app.ACTION_QUICK_CONTROL"
        private const val EXTRA_CONTROL_ACTION = "extra_control_action"

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            onDone: () -> Unit = {}
        ) {
            val config = WidgetPrefs.loadForWidgetId(context, appWidgetId)
            HtmlWidgetRenderer.renderToBitmap(context, config) { rendered ->
                val views = RemoteViews(context.packageName, R.layout.widget_layout)
                views.setImageViewBitmap(R.id.widgetCanvasImage, rendered)

                val clickPending = if (config.quickAction.isNotBlank()) {
                    val ctrlIntent = Intent(context, CustomWidgetProvider::class.java).apply {
                        action = ACTION_QUICK_CONTROL
                        putExtra(EXTRA_CONTROL_ACTION, config.quickAction)
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    }
                    PendingIntent.getBroadcast(
                        context, appWidgetId + 1000, ctrlIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                } else {
                    val mainIntent = Intent(context, MainActivity::class.java)
                    PendingIntent.getActivity(
                        context, appWidgetId, mainIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
                views.setOnClickPendingIntent(R.id.widgetRoot, clickPending)
                appWidgetManager.updateAppWidget(appWidgetId, views)
                onDone()
            }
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

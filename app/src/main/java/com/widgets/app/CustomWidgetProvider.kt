package com.widgets.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.Settings
import android.widget.RemoteViews
import java.util.concurrent.atomic.AtomicInteger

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

        val remaining = AtomicInteger(appWidgetIds.size)
        for (appWidgetId in appWidgetIds) {
            if (!WidgetPrefs.hasConfigForWidgetId(context, appWidgetId)) {
                val cfg = WidgetPrefs.consumePendingPin(context) ?: WidgetPrefs.load(context)
                WidgetPrefs.saveForWidgetId(context, appWidgetId, cfg)
            }
            updateAppWidget(context, appWidgetManager, appWidgetId) {
                if (remaining.decrementAndGet() <= 0) pendingResult.finish()
            }
        }
        scheduleNextMinuteTick(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val pendingResult = goAsync()
        updateAppWidget(context, appWidgetManager, appWidgetId) {
            pendingResult.finish()
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (appWidgetId in appWidgetIds) {
            WidgetPrefs.deleteForWidgetId(context, appWidgetId)
        }
        scheduleNextMinuteTick(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TICK,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, CustomWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    val pendingResult = goAsync()
                    val remaining = AtomicInteger(ids.size)
                    for (id in ids) {
                        updateAppWidget(context, manager, id) {
                            if (remaining.decrementAndGet() <= 0) pendingResult.finish()
                        }
                    }
                    scheduleNextMinuteTick(context)
                }
            }
            ACTION_QUICK_CONTROL -> {
                val actionType = intent.getStringExtra(EXTRA_CONTROL_ACTION) ?: return
                val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
                executeToggleControl(context, actionType)
                if (widgetId != -1) {
                    val pendingResult = goAsync()
                    updateAppWidget(context, AppWidgetManager.getInstance(context), widgetId) {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_TASK_TOGGLE -> {
                val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
                val taskIndex = intent.getIntExtra(EXTRA_TASK_INDEX, -1)
                if (widgetId != -1 && taskIndex >= 0) {
                    val current = WidgetPrefs.loadForWidgetId(context, widgetId)
                    WidgetPrefs.toggleTask(context, current, taskIndex, widgetId)
                    val pendingResult = goAsync()
                    updateAppWidget(context, AppWidgetManager.getInstance(context), widgetId) {
                        pendingResult.finish()
                    }
                }
            }
            ACTION_TASK_RESET -> {
                val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
                if (widgetId != -1) {
                    val current = WidgetPrefs.loadForWidgetId(context, widgetId)
                    WidgetPrefs.resetTasks(context, current, widgetId)
                    val pendingResult = goAsync()
                    updateAppWidget(context, AppWidgetManager.getInstance(context), widgetId) {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    private fun executeToggleControl(context: Context, action: String) {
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
            }
        } catch (_: Exception) {}
    }

    companion object {
        private const val ACTION_TICK = "com.widgets.app.ACTION_WIDGET_TICK"
        private const val ACTION_QUICK_CONTROL = "com.widgets.app.ACTION_QUICK_CONTROL"
        private const val EXTRA_CONTROL_ACTION = "extra_control_action"
        private const val ACTION_TASK_TOGGLE = "com.widgets.app.ACTION_TASK_TOGGLE"
        private const val ACTION_TASK_RESET = "com.widgets.app.ACTION_TASK_RESET"
        private const val EXTRA_TASK_INDEX = "extra_task_index"

        private val GRID_CELL_IDS = arrayOf(
            intArrayOf(R.id.cell_0_0, R.id.cell_0_1, R.id.cell_0_2, R.id.cell_0_3),
            intArrayOf(R.id.cell_1_0, R.id.cell_1_1, R.id.cell_1_2, R.id.cell_1_3),
            intArrayOf(R.id.cell_2_0, R.id.cell_2_1, R.id.cell_2_2, R.id.cell_2_3),
            intArrayOf(R.id.cell_3_0, R.id.cell_3_1, R.id.cell_3_2, R.id.cell_3_3)
        )

        private val TIME_TOKENS = listOf(
            "{{time", "{{hour", "{{min", "{{h1}}", "{{h2}}", "{{m1}}", "{{m2}}", "{{ampm}}", "{{next_alarm}}"
        )

        private fun hasAnyClockWidget(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, CustomWidgetProvider::class.java))
            if (ids.isEmpty()) return false
            return ids.any { id ->
                val html = WidgetPrefs.loadForWidgetId(context, id).html.lowercase()
                TIME_TOKENS.any { token -> html.contains(token) }
            }
        }

        private fun resolveAction(config: WidgetConfig): String {
            if (config.isInteractive || config.isChecklist) return "open_interactive"

            val explicit = config.quickAction.trim().lowercase()
            if (explicit.isNotBlank()) return explicit

            val html = config.html.lowercase()
            return when {
                html.contains("{{bt_name}}") || html.contains("{{bt_battery}}") || html.contains("earbud") || html.contains("airpod") -> "bluetooth"
                html.contains("{{battery}}") || html.contains("{{charge_eta}}") || html.contains("charged") -> "battery"
                html.contains("{{ram_") || html.contains("{{storage_") -> "settings"
                html.contains("weather") || html.contains("°c") || html.contains("°f") || html.contains("forecast") -> "weather"
                html.contains("{{time") || html.contains("{{hour") || html.contains("{{h1}}") || html.contains("{{next_alarm}}") -> "clock"
                html.contains("{{date}}") || html.contains("{{day") -> "calendar"
                else -> ""
            }
        }

        private fun resolveActionAtPoint(config: WidgetConfig, cx: Float, cy: Float, fallback: String): String {
            val match = config.hotspots
                .filter { hs ->
                    cx >= hs.x && cx <= (hs.x + hs.w) && cy >= hs.y && cy <= (hs.y + hs.h)
                }
                .minByOrNull { it.w * it.h }
            return match?.action?.ifBlank { fallback } ?: fallback
        }

        private fun buildRedirectIntent(context: Context, action: String): Intent {
            return when (action) {
                "clock" -> Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                "weather" -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=weather")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                "battery" -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                "wifi" -> {
                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                    } else {
                        Intent(Settings.ACTION_WIFI_SETTINGS)
                    }
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                "calendar" -> Intent(Intent.ACTION_VIEW, Uri.parse("content://com.android.calendar/time/")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                "music" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                "settings" -> Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                else -> Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }

        private fun buildPendingIntentForAction(
            context: Context,
            appWidgetId: Int,
            cellIndex: Int,
            action: String
        ): PendingIntent {
            val reqCode = appWidgetId * 60 + cellIndex
            return when {
                action.startsWith("task_toggle:") -> {
                    val idx = action.substringAfter("task_toggle:").toIntOrNull() ?: 0
                    val toggleIntent = Intent(context, CustomWidgetProvider::class.java).apply {
                        this.action = ACTION_TASK_TOGGLE
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                        putExtra(EXTRA_TASK_INDEX, idx)
                    }
                    PendingIntent.getBroadcast(
                        context, reqCode + 40, toggleIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
                action == "task_reset" -> {
                    val resetIntent = Intent(context, CustomWidgetProvider::class.java).apply {
                        this.action = ACTION_TASK_RESET
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    }
                    PendingIntent.getBroadcast(
                        context, reqCode + 50, resetIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
                action == "open_interactive" -> {
                    val openIntent = InteractiveWidgetActivity.buildIntent(context, appWidgetId)
                    PendingIntent.getActivity(
                        context, reqCode + 30, openIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
                action == "torch" || action == "sound" -> {
                    val ctrlIntent = Intent(context, CustomWidgetProvider::class.java).apply {
                        this.action = ACTION_QUICK_CONTROL
                        putExtra(EXTRA_CONTROL_ACTION, action)
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    }
                    PendingIntent.getBroadcast(
                        context, reqCode + 20, ctrlIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
                else -> {
                    val targetIntent = buildRedirectIntent(context, action)
                    PendingIntent.getActivity(
                        context, reqCode, targetIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                }
            }
        }

        private fun computeDynamicSize(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ): Pair<Int, Int> {
            val opts = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val isLandscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

            val dpW = if (isLandscape) {
                opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0)
                    .takeIf { it > 0 } ?: opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            } else {
                opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            }

            val dpH = if (isLandscape) {
                opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            } else {
                opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0)
                    .takeIf { it > 0 } ?: opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            }

            if (dpW <= 0 || dpH <= 0) return Pair(0, 0)

            val density = context.resources.displayMetrics.density
            val pxW = dpW * density
            val pxH = dpH * density

            // Render at native physical pixels, capped safely under RemoteViews Binder memory limits
            val maxDim = 1120f
            val downscale = minOf(1f, maxDim / maxOf(pxW, pxH))
            return Pair((pxW * downscale).toInt(), (pxH * downscale).toInt())
        }

        fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            onDone: () -> Unit = {}
        ) {
            val config = WidgetPrefs.loadForWidgetId(context, appWidgetId)
            val (dynW, dynH) = computeDynamicSize(context, appWidgetManager, appWidgetId)

            HtmlWidgetRenderer.renderToBitmap(context, config, dynW, dynH) { rendered ->
                val views = RemoteViews(context.packageName, R.layout.widget_layout)
                views.setImageViewBitmap(R.id.widgetCanvasImage, rendered)

                val fallback = resolveAction(config)
                var cellIndex = 0
                for (row in 0..3) {
                    val cy = row * 25f + 12.5f
                    for (col in 0..3) {
                        val cx = col * 25f + 12.5f
                        val action = resolveActionAtPoint(config, cx, cy, fallback)
                        val pending = buildPendingIntentForAction(context, appWidgetId, cellIndex, action)
                        views.setOnClickPendingIntent(GRID_CELL_IDS[row][col], pending)
                        cellIndex++
                    }
                }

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

            // Cancel per-minute ticks if no clock widgets are currently on the home screen
            if (!hasAnyClockWidget(context)) {
                alarmManager.cancel(pending)
                return
            }

            val nextMinute = ((System.currentTimeMillis() / 60000L) + 1L) * 60000L
            try {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                        if (alarmManager.canScheduleExactAlarms()) {
                            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC, nextMinute, pending)
                        } else {
                            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC, nextMinute, pending)
                        }
                    }
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.M -> {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC, nextMinute, pending)
                    }
                    else -> {
                        alarmManager.setExact(AlarmManager.RTC, nextMinute, pending)
                    }
                }
            } catch (_: SecurityException) {
                alarmManager.set(AlarmManager.RTC, nextMinute, pending)
            }
        }
    }
}

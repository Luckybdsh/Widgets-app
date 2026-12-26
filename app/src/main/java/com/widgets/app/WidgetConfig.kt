package com.widgets.app

import android.content.Context

data class WidgetConfig(
    val widgetType: String = "text",   // "text" or "clock"
    val fontStyle: String = "modern",  // "modern", "handwriting", "digital", "serif"
    val title: String = "Daily Focus",
    val body: String = "Stay consistent. Small steps every day.",
    val bgColor: String = "#1E1E2E",
    val textColor: String = "#FFFFFF",
    val alpha: Int = 230,
    val radius: Int = 32
)

object WidgetPrefs {
    private const val PREF_NAME = "widgets_ai_prefs"

    fun save(context: Context, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().apply {
            putString("widgetType", config.widgetType)
            putString("fontStyle", config.fontStyle)
            putString("title", config.title)
            putString("body", config.body)
            putString("bgColor", config.bgColor)
            putString("textColor", config.textColor)
            putInt("alpha", config.alpha)
            putInt("radius", config.radius)
            apply()
        }
    }

    fun load(context: Context): WidgetConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return WidgetConfig(
            widgetType = prefs.getString("widgetType", "text") ?: "text",
            fontStyle = prefs.getString("fontStyle", "modern") ?: "modern",
            title = prefs.getString("title", "Daily Focus") ?: "Daily Focus",
            body = prefs.getString("body", "Stay consistent. Small steps every day.") ?: "",
            bgColor = prefs.getString("bgColor", "#1E1E2E") ?: "#1E1E2E",
            textColor = prefs.getString("textColor", "#FFFFFF") ?: "#FFFFFF",
            alpha = prefs.getInt("alpha", 230),
            radius = prefs.getInt("radius", 32)
        )
    }
}

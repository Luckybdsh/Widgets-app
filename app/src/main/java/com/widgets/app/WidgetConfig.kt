package com.widgets.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.*

data class WidgetConfig(
    val widgetType: String = "clock",    // "clock" or "text"
    val fontStyle: String = "modern",    // "modern", "handwriting", "digital", "serif"
    val stylePreset: String = "orb",     // "orb", "neon", "glass", "minimal"
    val emoji: String = "✨",
    val title: String = "Daily Focus",
    val body: String = "Stay consistent.",
    val bgColor: String = "#1A103C",
    val bgColor2: String = "#3B1D5E",
    val borderColor: String = "#C084FC",
    val textColor: String = "#FFFFFF",
    val showDate: Boolean = true,
    val showBattery: Boolean = true,
    val alpha: Int = 235,
    val radius: Int = 44
)

object WidgetPrefs {
    private const val PREF_NAME = "widgets_ai_prefs"

    fun save(context: Context, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().apply {
            putString("widgetType", config.widgetType)
            putString("fontStyle", config.fontStyle)
            putString("stylePreset", config.stylePreset)
            putString("emoji", config.emoji)
            putString("title", config.title)
            putString("body", config.body)
            putString("bgColor", config.bgColor)
            putString("bgColor2", config.bgColor2)
            putString("borderColor", config.borderColor)
            putString("textColor", config.textColor)
            putBoolean("showDate", config.showDate)
            putBoolean("showBattery", config.showBattery)
            putInt("alpha", config.alpha)
            putInt("radius", config.radius)
            apply()
        }
    }

    fun load(context: Context): WidgetConfig {
        val p = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return WidgetConfig(
            widgetType = p.getString("widgetType", "clock") ?: "clock",
            fontStyle = p.getString("fontStyle", "modern") ?: "modern",
            stylePreset = p.getString("stylePreset", "orb") ?: "orb",
            emoji = p.getString("emoji", "✨") ?: "✨",
            title = p.getString("title", "Daily Focus") ?: "Daily Focus",
            body = p.getString("body", "Stay consistent.") ?: "",
            bgColor = p.getString("bgColor", "#1A103C") ?: "#1A103C",
            bgColor2 = p.getString("bgColor2", "#3B1D5E") ?: "#3B1D5E",
            borderColor = p.getString("borderColor", "#C084FC") ?: "#C084FC",
            textColor = p.getString("textColor", "#FFFFFF") ?: "#FFFFFF",
            showDate = p.getBoolean("showDate", true),
            showBattery = p.getBoolean("showBattery", true),
            alpha = p.getInt("alpha", 235),
            radius = p.getInt("radius", 44)
        )
    }
}

object WidgetRenderer {
    fun getBatteryPercent(context: Context): Int {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100) / scale else 100
    }

    fun createBackgroundBitmap(config: WidgetConfig, width: Int = 600, height: Int = 320): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pad = 6f
        val rect = RectF(pad, pad, width - pad, height - pad)
        val r = config.radius.toFloat() * 1.4f

        val c1 = safeColor(config.bgColor, "#1A103C", config.alpha)
        val c2 = safeColor(config.bgColor2, "#3B1D5E", config.alpha)
        val borderBase = safeColor(config.borderColor, "#C084FC", 255)

        val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        }
        canvas.drawRoundRect(rect, r, r, bgPaint)

        when (config.stylePreset) {
            "orb" -> {
                val orb1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        width * 0.85f, height * 0.2f, width * 0.45f,
                        Color.argb(120, Color.red(borderBase), Color.green(borderBase), Color.blue(borderBase)),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP
                    )
                }
                val orb2 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        width * 0.15f, height * 0.9f, width * 0.4f,
                        Color.argb(80, 255, 255, 255),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(rect, orb1)
                canvas.drawRect(rect, orb2)
            }
            "glass" -> {
                val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, height * 0.6f,
                        Color.argb(70, 255, 255, 255),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(rect, sheen)
            }
            "neon" -> {
                val innerGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 18f
                    color = Color.argb(75, Color.red(borderBase), Color.green(borderBase), Color.blue(borderBase))
                }
                canvas.drawRoundRect(rect, r, r, innerGlow)
            }
        }
        canvas.restore()

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (config.stylePreset == "neon") 5f else 2.5f
            color = when (config.stylePreset) {
                "neon" -> borderBase
                "glass" -> Color.argb(140, 255, 255, 255)
                "minimal" -> Color.TRANSPARENT
                else -> Color.argb(95, Color.red(borderBase), Color.green(borderBase), Color.blue(borderBase))
            }
        }
        if (borderPaint.color != Color.TRANSPARENT) {
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }

        return bitmap
    }

    // Renders a complete visual "photo" preview of the widget for the AI gallery
    fun createFullPreviewBitmap(context: Context, config: WidgetConfig): Bitmap {
        val width = 600
        val height = 320
        val bitmap = createBackgroundBitmap(config, width, height)
        val canvas = Canvas(bitmap)
        val txtColor = safeColor(config.textColor, "#FFFFFF", 255)

        val typeface = when (config.fontStyle) {
            "handwriting" -> Typeface.create("cursive", Typeface.NORMAL)
            "digital" -> Typeface.MONOSPACE
            "serif" -> Typeface.SERIF
            else -> Typeface.SANS_SERIF
        }

        // Top meta line (Emoji + Date + Battery)
        val metaParts = mutableListOf<String>()
        if (config.emoji.isNotBlank()) metaParts.add(config.emoji)
        if (config.showDate) {
            metaParts.add(SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date()).uppercase())
        }
        if (config.showBattery) metaParts.add("⚡${getBatteryPercent(context)}%")

        if (metaParts.isNotEmpty()) {
            val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(210, Color.red(txtColor), Color.green(txtColor), Color.blue(txtColor))
                textSize = 26f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            canvas.drawText(metaParts.joinToString("  •  "), width / 2f, 82f, metaPaint)
        }

        // Main Text (Live Time or Title)
        val mainText = if (config.widgetType == "clock") {
            SimpleDateFormat("hh:mm", Locale.getDefault()).format(Date())
        } else {
            config.title.ifBlank { "Widgets AI" }
        }

        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = txtColor
            this.typeface = typeface
            textSize = if (config.widgetType == "clock") 110f else 54f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = config.fontStyle != "handwriting"
        }
        canvas.drawText(mainText, width / 2f, 195f, mainPaint)

        // Subtitle / Body
        if (config.body.isNotBlank()) {
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(220, Color.red(txtColor), Color.green(txtColor), Color.blue(txtColor))
                this.typeface = typeface
                textSize = if (config.fontStyle == "handwriting") 38f else 30f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(config.body, width / 2f, 255f, bodyPaint)
        }

        return bitmap
    }

    private fun safeColor(hex: String, fallback: String, alpha: Int): Int {
        val base = try { Color.parseColor(hex) } catch (e: Exception) { Color.parseColor(fallback) }
        return Color.argb(alpha.coerceIn(0, 255), Color.red(base), Color.green(base), Color.blue(base))
    }
}

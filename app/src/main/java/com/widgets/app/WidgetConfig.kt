package com.widgets.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.os.BatteryManager
import androidx.core.content.res.ResourcesCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*

data class WidgetElement(
    val type: String = "text",          // "time", "date", "battery", "text"
    val text: String = "",              // Static text/emoji OR time format (e.g. "hh:mm")
    val x: Float = 0.5f,                // 0.0 (left) to 1.0 (right)
    val y: Float = 0.5f,                // 0.0 (top) to 1.0 (bottom)
    val size: Float = 0.18f,            // Relative to widget height (0.04 to 0.55)
    val color: String = "#FFFFFF",
    val align: String = "center",       // "left", "center", "right"
    val fontName: String = "Montserrat",// Any Google Font name
    val bold: Boolean = false
)

data class WidgetConfig(
    val stylePreset: String = "orb",    // "orb", "neon", "glass", "minimal"
    val bgColor: String = "#1A103C",
    val bgColor2: String = "#3B1D5E",
    val borderColor: String = "#C084FC",
    val usePhotoBg: Boolean = false,
    val alpha: Int = 235,
    val radius: Int = 44,
    val fontStyle: String = "modern",   // Used when user overrides font in Editor
    val elements: List<WidgetElement> = listOf(
        WidgetElement("date", "EEE, MMM d", 0.5f, 0.24f, 0.08f, "#E2E8F0", "center", "Montserrat", true),
        WidgetElement("time", "hh:mm", 0.5f, 0.62f, 0.32f, "#FFFFFF", "center", "Orbitron", true),
        WidgetElement("battery", "⚡%d%%", 0.5f, 0.84f, 0.08f, "#CBD5E1", "center", "Montserrat", false)
    )
)

object WidgetPrefs {
    private const val PREF_NAME = "widgets_ai_canvas_prefs"

    fun save(context: Context, config: WidgetConfig) {
        val json = JSONObject().apply {
            put("stylePreset", config.stylePreset)
            put("bgColor", config.bgColor)
            put("bgColor2", config.bgColor2)
            put("borderColor", config.borderColor)
            put("usePhotoBg", config.usePhotoBg)
            put("alpha", config.alpha)
            put("radius", config.radius)
            put("fontStyle", config.fontStyle)
            val arr = JSONArray()
            for (el in config.elements) {
                arr.put(JSONObject().apply {
                    put("type", el.type)
                    put("text", el.text)
                    put("x", el.x.toDouble())
                    put("y", el.y.toDouble())
                    put("size", el.size.toDouble())
                    put("color", el.color)
                    put("align", el.align)
                    put("fontName", el.fontName)
                    put("bold", el.bold)
                })
            }
            put("elements", arr)
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("config_json", json.toString()).apply()
    }

    fun load(context: Context): WidgetConfig {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("config_json", null) ?: return WidgetConfig()
        return try {
            fromJson(JSONObject(raw))
        } catch (e: Exception) {
            WidgetConfig()
        }
    }

    fun fromJson(obj: JSONObject): WidgetConfig {
        val els = mutableListOf<WidgetElement>()
        val arr = obj.optJSONArray("elements")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                els.add(
                    WidgetElement(
                        type = e.optString("type", "text"),
                        text = e.optString("text", ""),
                        x = e.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        y = e.optDouble("y", 0.5).toFloat().coerceIn(0.08f, 0.95f),
                        size = e.optDouble("size", 0.15).toFloat().coerceIn(0.04f, 0.55f),
                        color = e.optString("color", "#FFFFFF"),
                        align = e.optString("align", "center"),
                        fontName = e.optString("fontName", "Montserrat"),
                        bold = e.optBoolean("bold", false)
                    )
                )
            }
        }
        return WidgetConfig(
            stylePreset = obj.optString("stylePreset", "orb"),
            bgColor = obj.optString("bgColor", "#1A103C"),
            bgColor2 = obj.optString("bgColor2", "#3B1D5E"),
            borderColor = obj.optString("borderColor", "#C084FC"),
            usePhotoBg = obj.optBoolean("usePhotoBg", false),
            alpha = obj.optInt("alpha", 235).coerceIn(0, 255),
            radius = obj.optInt("radius", 44).coerceIn(0, 80),
            fontStyle = obj.optString("fontStyle", "custom"),
            elements = if (els.isNotEmpty()) els else WidgetConfig().elements
        )
    }

    fun getPhotoBgFile(context: Context): File = File(context.filesDir, "cloned_bg.jpg")
}

object FontDownloader {
    fun prefetchFonts(context: Context, config: WidgetConfig) {
        for (el in config.elements) {
            if (el.fontName.isNotBlank()) {
                downloadFontIfNeeded(context, el.fontName)
            }
        }
    }

    fun downloadFontIfNeeded(context: Context, fontName: String): File? {
        val safeName = fontName.replace(Regex("[^a-zA-Z0-9]"), "_").lowercase()
        val dir = File(context.cacheDir, "fonts").apply { mkdirs() }
        val file = File(dir, "$safeName.ttf")
        if (file.exists() && file.length() > 1000) return file

        return try {
            val encoded = URLEncoder.encode(fontName.trim(), "UTF-8")
            val cssUrl = URL("https://fonts.googleapis.com/css2?family=$encoded")
            val conn = (cssUrl.openConnection() as HttpURLConnection).apply {
                // Non-woff2 user-agent makes Google Fonts return a direct .ttf URL
                setRequestProperty("User-Agent", "Java/17")
                connectTimeout = 5000
                readTimeout = 5000
            }
            val css = conn.inputStream.bufferedReader().readText()
            val match = Regex("url\\((https://[^)]+\\.ttf)\\)").find(css) ?: return null
            val ttfUrl = URL(match.groupValues[1])
            ttfUrl.openStream().use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            file
        } catch (e: Exception) {
            null
        }
    }

    fun loadTypeface(context: Context, fontName: String, fallbackStyle: String): Typeface {
        val safeName = fontName.replace(Regex("[^a-zA-Z0-9]"), "_").lowercase()
        val cached = File(File(context.cacheDir, "fonts"), "$safeName.ttf")
        if (cached.exists() && cached.length() > 1000) {
            try { return Typeface.createFromFile(cached) } catch (_: Exception) {}
        }
        return when (fallbackStyle) {
            "handwriting" -> ResourcesCompat.getFont(context, R.font.handwriting) ?: Typeface.SANS_SERIF
            "digital" -> ResourcesCompat.getFont(context, R.font.digital) ?: Typeface.MONOSPACE
            "serif" -> ResourcesCompat.getFont(context, R.font.luxury) ?: Typeface.SERIF
            else -> Typeface.SANS_SERIF
        }
    }
}

object WidgetRenderer {
    fun getBatteryPercent(context: Context): Int {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100) / scale else 100
    }

    fun createFullPreviewBitmap(context: Context, config: WidgetConfig, width: Int = 800, height: Int = 440): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pad = 8f
        val rect = RectF(pad, pad, width - pad, height - pad)
        val r = config.radius.toFloat() * 1.8f

        val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Background (Exact Cloned Photo OR Gradient + Effects)
        val photoFile = WidgetPrefs.getPhotoBgFile(context)
        if (config.usePhotoBg && photoFile.exists()) {
            val photoBmp = BitmapFactory.decodeFile(photoFile.absolutePath)
            if (photoBmp != null) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = config.alpha
                }
                canvas.drawBitmap(photoBmp, null, rect, paint)
            }
        } else {
            val c1 = safeColor(config.bgColor, "#1A103C", config.alpha)
            val c2 = safeColor(config.bgColor2, "#3B1D5E", config.alpha)
            val borderBase = safeColor(config.borderColor, "#C084FC", 255)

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
                    canvas.drawRect(rect, orb1)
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
                        strokeWidth = 22f
                        color = Color.argb(75, Color.red(borderBase), Color.green(borderBase), Color.blue(borderBase))
                    }
                    canvas.drawRoundRect(rect, r, r, innerGlow)
                }
            }
        }
        canvas.restore()

        // 2. Border
        val borderBase = safeColor(config.borderColor, "#C084FC", 255)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (config.stylePreset == "neon") 6f else 3f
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

        // 3. Draw Every Element at Exact (X, Y) Coordinates with Exact Font & Size
        val now = Date()
        val battery = getBatteryPercent(context)

        for (el in config.elements) {
            val content = when (el.type) {
                "time" -> {
                    val fmt = el.text.ifBlank { "hh:mm" }
                    try { SimpleDateFormat(fmt, Locale.getDefault()).format(now) }
                    catch (e: Exception) { SimpleDateFormat("hh:mm", Locale.getDefault()).format(now) }
                }
                "date" -> {
                    val fmt = el.text.ifBlank { "EEE, MMM d" }
                    try { SimpleDateFormat(fmt, Locale.getDefault()).format(now) }
                    catch (e: Exception) { SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now) }
                }
                "battery" -> {
                    if (el.text.contains("%d")) String.format(el.text, battery)
                    else "⚡$battery%"
                }
                else -> el.text
            }

            if (content.isBlank()) continue

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = safeColor(el.color, "#FFFFFF", 255)
                textSize = height * el.size
                typeface = FontDownloader.loadTypeface(context, el.fontName, config.fontStyle)
                isFakeBoldText = el.bold
                textAlign = when (el.align) {
                    "left" -> Paint.Align.LEFT
                    "right" -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
            }
            canvas.drawText(content, width * el.x, height * el.y, paint)
        }

        return bitmap
    }

    private fun safeColor(hex: String, fallback: String, alpha: Int): Int {
        val base = try { Color.parseColor(hex) } catch (e: Exception) { Color.parseColor(fallback) }
        return Color.argb(alpha.coerceIn(0, 255), Color.red(base), Color.green(base), Color.blue(base))
    }
}

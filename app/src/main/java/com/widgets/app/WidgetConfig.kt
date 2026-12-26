package com.widgets.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.os.BatteryManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*

data class WidgetShape(
    val shape: String = "circle",       // "circle", "rect", "line"
    val x: Float = 0.5f,                // Center X (0.0 - 1.0)
    val y: Float = 0.5f,                // Center Y (0.0 - 1.0)
    val w: Float = 0.1f,                // Width ratio (or radius for circle)
    val h: Float = 0.1f,                // Height ratio
    val color: String = "#FFFFFF",
    val alpha: Int = 255,
    val radius: Float = 0f,             // Corner radius for rect
    val glowRadius: Float = 0f,
    val glowColor: String = "#FFFFFF"
)

data class WidgetElement(
    val type: String = "text",          // "time", "date", "battery", "text"
    val text: String = "",              // Static text OR SimpleDateFormat pattern
    val x: Float = 0.5f,                // 0.0 to 1.0
    val y: Float = 0.5f,                // 0.0 to 1.0
    val size: Float = 0.25f,            // 0.04 to 0.95 of widget height
    val color: String = "#FFFFFF",
    val alpha: Int = 255,               // 0 to 255 (supports translucent overlapping text)
    val align: String = "center",       // "left", "center", "right"
    val fontName: String = "Montserrat",
    val fontWeight: Int = 700,          // 400 to 900
    val bold: Boolean = false,
    val letterSpacing: Float = 0f,      // Negative (-0.15) overlaps letters; positive spreads them
    val rotation: Float = 0f,           // Degrees (-45 to 45)
    val glowRadius: Float = 0f,         // 0 to 40 for LED/neon glow
    val glowColor: String = "#FFFFFF",
    val strokeWidth: Float = 0f,
    val strokeColor: String = "#000000",
    val blendMode: String = "normal"    // "normal", "screen", "add"
)

data class WidgetConfig(
    val bgType: String = "solid",       // "solid", "gradient", "transparent", "photo"
    val stylePreset: String = "minimal",// "minimal", "orb", "neon", "glass"
    val bgColor: String = "#000000",
    val bgColor2: String = "#000000",
    val borderColor: String = "#FFFFFF",
    val alpha: Int = 255,
    val radius: Int = 40,
    val fontStyle: String = "custom",
    val shapes: List<WidgetShape> = emptyList(),
    val elements: List<WidgetElement> = listOf(
        WidgetElement("time", "hh:mm", 0.5f, 0.65f, 0.55f, "#FFFFFF", 255, "center", "Orbitron", 700, true)
    )
)

object WidgetPrefs {
    private const val PREF_NAME = "widgets_ai_universal_prefs"

    fun save(context: Context, config: WidgetConfig) {
        val json = JSONObject().apply {
            put("bgType", config.bgType)
            put("stylePreset", config.stylePreset)
            put("bgColor", config.bgColor)
            put("bgColor2", config.bgColor2)
            put("borderColor", config.borderColor)
            put("alpha", config.alpha)
            put("radius", config.radius)
            put("fontStyle", config.fontStyle)

            val shapeArr = JSONArray()
            for (s in config.shapes) {
                shapeArr.put(JSONObject().apply {
                    put("shape", s.shape)
                    put("x", s.x.toDouble())
                    put("y", s.y.toDouble())
                    put("w", s.w.toDouble())
                    put("h", s.h.toDouble())
                    put("color", s.color)
                    put("alpha", s.alpha)
                    put("radius", s.radius.toDouble())
                    put("glowRadius", s.glowRadius.toDouble())
                    put("glowColor", s.glowColor)
                })
            }
            put("shapes", shapeArr)

            val arr = JSONArray()
            for (el in config.elements) {
                arr.put(JSONObject().apply {
                    put("type", el.type)
                    put("text", el.text)
                    put("x", el.x.toDouble())
                    put("y", el.y.toDouble())
                    put("size", el.size.toDouble())
                    put("color", el.color)
                    put("alpha", el.alpha)
                    put("align", el.align)
                    put("fontName", el.fontName)
                    put("fontWeight", el.fontWeight)
                    put("bold", el.bold)
                    put("letterSpacing", el.letterSpacing.toDouble())
                    put("rotation", el.rotation.toDouble())
                    put("glowRadius", el.glowRadius.toDouble())
                    put("glowColor", el.glowColor)
                    put("strokeWidth", el.strokeWidth.toDouble())
                    put("strokeColor", el.strokeColor)
                    put("blendMode", el.blendMode)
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
        val shapes = mutableListOf<WidgetShape>()
        val sArr = obj.optJSONArray("shapes")
        if (sArr != null) {
            for (i in 0 until sArr.length()) {
                val s = sArr.getJSONObject(i)
                shapes.add(
                    WidgetShape(
                        shape = s.optString("shape", "circle"),
                        x = s.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
                        y = s.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f),
                        w = s.optDouble("w", 0.08).toFloat().coerceIn(0.005f, 1f),
                        h = s.optDouble("h", 0.08).toFloat().coerceIn(0.005f, 1f),
                        color = s.optString("color", "#FFFFFF"),
                        alpha = s.optInt("alpha", 255).coerceIn(0, 255),
                        radius = s.optDouble("radius", 0.0).toFloat(),
                        glowRadius = s.optDouble("glowRadius", 0.0).toFloat().coerceIn(0f, 50f),
                        glowColor = s.optString("glowColor", s.optString("color", "#FFFFFF"))
                    )
                )
            }
        }

        val els = mutableListOf<WidgetElement>()
        val arr = obj.optJSONArray("elements")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                els.add(
                    WidgetElement(
                        type = e.optString("type", "text"),
                        text = e.optString("text", ""),
                        x = e.optDouble("x", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                        y = e.optDouble("y", 0.5).toFloat().coerceIn(0.05f, 0.98f),
                        size = e.optDouble("size", 0.25).toFloat().coerceIn(0.04f, 0.95f),
                        color = e.optString("color", "#FFFFFF"),
                        alpha = e.optInt("alpha", 255).coerceIn(0, 255),
                        align = e.optString("align", "center"),
                        fontName = e.optString("fontName", "Montserrat"),
                        fontWeight = e.optInt("fontWeight", 700).coerceIn(100, 900),
                        bold = e.optBoolean("bold", false),
                        letterSpacing = e.optDouble("letterSpacing", 0.0).toFloat().coerceIn(-0.25f, 0.6f),
                        rotation = e.optDouble("rotation", 0.0).toFloat().coerceIn(-45f, 45f),
                        glowRadius = e.optDouble("glowRadius", 0.0).toFloat().coerceIn(0f, 50f),
                        glowColor = e.optString("glowColor", e.optString("color", "#FFFFFF")),
                        strokeWidth = e.optDouble("strokeWidth", 0.0).toFloat().coerceIn(0f, 20f),
                        strokeColor = e.optString("strokeColor", "#000000"),
                        blendMode = e.optString("blendMode", "normal")
                    )
                )
            }
        }
        return WidgetConfig(
            bgType = obj.optString("bgType", if (obj.optBoolean("usePhotoBg", false)) "photo" else "solid"),
            stylePreset = obj.optString("stylePreset", "minimal"),
            bgColor = obj.optString("bgColor", "#000000"),
            bgColor2 = obj.optString("bgColor2", obj.optString("bgColor", "#000000")),
            borderColor = obj.optString("borderColor", "#FFFFFF"),
            alpha = obj.optInt("alpha", 255).coerceIn(0, 255),
            radius = obj.optInt("radius", 40).coerceIn(0, 80),
            fontStyle = obj.optString("fontStyle", "custom"),
            shapes = shapes,
            elements = if (els.isNotEmpty()) els else WidgetConfig().elements
        )
    }

    fun getPhotoBgFile(context: Context): File = File(context.filesDir, "cloned_bg.jpg")
}

object FontDownloader {
    fun prefetchFonts(context: Context, config: WidgetConfig) {
        for (el in config.elements) {
            if (el.fontName.isNotBlank()) {
                downloadFontIfNeeded(context, el.fontName, el.fontWeight)
            }
        }
    }

    private fun cacheFile(context: Context, fontName: String, weight: Int): File {
        val safeName = fontName.replace(Regex("[^a-zA-Z0-9]"), "_").lowercase()
        val dir = File(context.cacheDir, "fonts").apply { mkdirs() }
        return File(dir, "${safeName}_${weight}.ttf")
    }

    fun downloadFontIfNeeded(context: Context, fontName: String, weight: Int = 700): File? {
        val file = cacheFile(context, fontName, weight)
        if (file.exists() && file.length() > 1000) return file

        val encoded = URLEncoder.encode(fontName.trim(), "UTF-8")
        // Try exact requested weight first, then fall back to default family
        val urlsToTry = listOf(
            "https://fonts.googleapis.com/css2?family=$encoded:wght@$weight",
            "https://fonts.googleapis.com/css2?family=$encoded"
        )

        for (u in urlsToTry) {
            try {
                val conn = (URL(u).openConnection() as HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "Java/17")
                    connectTimeout = 5000
                    readTimeout = 5000
                }
                if (conn.responseCode !in 200..299) continue
                val css = conn.inputStream.bufferedReader().readText()
                val match = Regex("url\\((https://[^)]+\\.ttf)\\)").find(css) ?: continue
                URL(match.groupValues[1]).openStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                if (file.exists() && file.length() > 1000) return file
            } catch (_: Exception) {
                continue
            }
        }
        return null
    }

    fun loadTypeface(context: Context, fontName: String, weight: Int, fallbackStyle: String): Typeface {
        val cached = cacheFile(context, fontName, weight)
        if (cached.exists() && cached.length() > 1000) {
            try { return Typeface.createFromFile(cached) } catch (_: Exception) {}
        }
        return when (fallbackStyle) {
            "handwriting" -> Typeface.create("cursive", Typeface.NORMAL)
            "digital" -> Typeface.MONOSPACE
            "serif" -> Typeface.SERIF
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
        val pad = 6f
        val rect = RectF(pad, pad, width - pad, height - pad)
        val r = config.radius.toFloat() * 1.8f

        val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Background
        val photoFile = WidgetPrefs.getPhotoBgFile(context)
        when (config.bgType) {
            "transparent" -> { /* Leave completely transparent */ }
            "photo" -> {
                if (photoFile.exists()) {
                    val photoBmp = BitmapFactory.decodeFile(photoFile.absolutePath)
                    if (photoBmp != null) {
                        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = config.alpha }
                        canvas.drawBitmap(photoBmp, null, rect, p)
                    }
                }
            }
            "solid" -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = safeColor(config.bgColor, "#000000", config.alpha)
                }
                canvas.drawRoundRect(rect, r, r, p)
            }
            else -> {
                val c1 = safeColor(config.bgColor, "#1A103C", config.alpha)
                val c2 = safeColor(config.bgColor2, "#3B1D5E", config.alpha)
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), c1, c2, Shader.TileMode.CLAMP)
                }
                canvas.drawRoundRect(rect, r, r, bgPaint)
            }
        }

        // Optional Preset Overlay Effects
        val borderBase = safeColor(config.borderColor, "#FFFFFF", 255)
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
                        Color.argb(65, 255, 255, 255),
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

        // 2. Universal Vector Shapes (glowing dots, dividers, cards)
        for (s in config.shapes) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = safeColor(s.color, "#FFFFFF", s.alpha)
                if (s.glowRadius > 0f) {
                    setShadowLayer(s.glowRadius, 0f, 0f, safeColor(s.glowColor, s.color, 255))
                }
            }
            val cx = width * s.x
            val cy = height * s.y
            when (s.shape) {
                "circle" -> canvas.drawCircle(cx, cy, height * s.w * 0.5f, sp)
                "line" -> {
                    sp.strokeWidth = (height * s.h).coerceAtLeast(2f)
                    val halfW = width * s.w * 0.5f
                    canvas.drawLine(cx - halfW, cy, cx + halfW, cy, sp)
                }
                else -> {
                    val halfW = width * s.w * 0.5f
                    val halfH = height * s.h * 0.5f
                    canvas.drawRoundRect(RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH), s.radius, s.radius, sp)
                }
            }
        }

        // 3. Universal Typography Elements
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
                color = safeColor(el.color, "#FFFFFF", el.alpha)
                textSize = height * el.size
                typeface = FontDownloader.loadTypeface(context, el.fontName, el.fontWeight, config.fontStyle)
                isFakeBoldText = el.bold
                letterSpacing = el.letterSpacing
                textAlign = when (el.align) {
                    "left" -> Paint.Align.LEFT
                    "right" -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                if (el.glowRadius > 0f) {
                    setShadowLayer(el.glowRadius, 0f, 0f, safeColor(el.glowColor, el.color, 255))
                }
                when (el.blendMode) {
                    "screen" -> xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                    "add" -> xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                }
            }

            val tx = width * el.x
            val ty = height * el.y

            canvas.save()
            if (el.rotation != 0f) canvas.rotate(el.rotation, tx, ty)

            if (el.strokeWidth > 0f) {
                val strokePaint = Paint(paint).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = el.strokeWidth
                    color = safeColor(el.strokeColor, "#000000", el.alpha)
                    clearShadowLayer()
                }
                canvas.drawText(content, tx, ty, strokePaint)
            }
            canvas.drawText(content, tx, ty, paint)
            canvas.restore()
        }

        canvas.restore()

        // 4. Outer Border (only for neon/glass/orb)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (config.stylePreset == "neon") 6f else 3f
            color = when (config.stylePreset) {
                "neon" -> borderBase
                "glass" -> Color.argb(140, 255, 255, 255)
                "orb" -> Color.argb(95, Color.red(borderBase), Color.green(borderBase), Color.blue(borderBase))
                else -> Color.TRANSPARENT
            }
        }
        if (borderPaint.color != Color.TRANSPARENT) {
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }

        return bitmap
    }

    private fun safeColor(hex: String, fallback: String, alpha: Int): Int {
        val base = try { Color.parseColor(hex) } catch (e: Exception) { Color.parseColor(fallback) }
        return Color.argb(alpha.coerceIn(0, 255), Color.red(base), Color.green(base), Color.blue(base))
    }
}

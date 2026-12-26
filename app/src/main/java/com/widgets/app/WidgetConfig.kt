package com.widgets.app

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.*
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.PI
import kotlin.math.sin

data class AnalogClockConfig(
    val enabled: Boolean = false,
    val cx: Float = 0.5f,
    val cy: Float = 0.5f,
    val radius: Float = 0.42f,
    val dialColor: String = "#111111",
    val dialAlpha: Int = 255,
    val ringColor: String = "#FFFFFF",
    val ringWidth: Float = 6f,
    val tickStyle: String = "lines",    // "none", "dots", "lines", "minimal4"
    val tickColor: String = "#FFFFFF",
    val hourHandColor: String = "#FFFFFF",
    val minuteHandColor: String = "#FFFFFF",
    val centerDotColor: String = "#FF3B30",
    val handStyle: String = "rounded"   // "rounded", "sharp"
)

data class WidgetProgress(
    val style: String = "ring",         // "ring", "bar", "segmented"
    val source: String = "battery",     // "battery", "bt_battery", "fixed"
    val fixedValue: Int = 75,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val w: Float = 0.35f,
    val h: Float = 0.08f,
    val strokeWidth: Float = 18f,
    val segments: Int = 5,
    val fillColor: String = "#22C55E",
    val fillColor2: String = "",
    val trackColor: String = "#333333",
    val frameColor: String = "",
    val frameWidth: Float = 0f,
    val glowRadius: Float = 0f,
    val alpha: Int = 255
)

data class WidgetVector(
    val iconName: String = "",          // built-in crisp icon: "bolt", "phone", "watch", "earbuds", "case", "cloud", "sun", "heart", "drop", "flame"
    val path: String = "",              // custom SVG path fallback
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val w: Float = 0.25f,
    val h: Float = 0.25f,
    val fillColor: String = "#FFFFFF",
    val fillColor2: String = "",
    val trackColor: String = "",
    val strokeColor: String = "",
    val strokeWidth: Float = 0f,
    val alpha: Int = 255,
    val glowRadius: Float = 0f,
    val glowColor: String = "",
    val fillSource: String = "none",    // "none", "battery", "bt_battery"
    val fillDir: String = "bottom",     // "bottom", "left"
    val wave: Boolean = false
)

data class WidgetControl(
    val action: String = "torch",       // "wifi", "bluetooth", "torch", "sound", "settings"
    val label: String = "Flash",
    val icon: String = "🔦",
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val w: Float = 0.22f,
    val h: Float = 0.42f,
    val bgColor: String = "#1F2937",
    val activeColor: String = "#2563EB",
    val textColor: String = "#FFFFFF",
    val radius: Float = 28f
)

data class WidgetShape(
    val shape: String = "circle",       // "circle", "rect", "line"
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val w: Float = 0.1f,
    val h: Float = 0.1f,
    val color: String = "#FFFFFF",
    val alpha: Int = 255,
    val radius: Float = 0f,
    val glowRadius: Float = 0f,
    val glowColor: String = "#FFFFFF"
)

data class WidgetElement(
    val type: String = "text",          // "time", "date", "battery", "battery_status", "charge_eta", "bt_name", "bt_battery", "text"
    val text: String = "",
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val size: Float = 0.25f,
    val color: String = "#FFFFFF",
    val alpha: Int = 255,
    val align: String = "center",
    val fontName: String = "Montserrat",
    val fontWeight: Int = 700,
    val bold: Boolean = false,
    val letterSpacing: Float = 0f,
    val rotation: Float = 0f,
    val glowRadius: Float = 0f,
    val glowColor: String = "#FFFFFF",
    val strokeWidth: Float = 0f,
    val strokeColor: String = "#000000",
    val blendMode: String = "normal",
    val color2: String = "",
    val shadowDx: Float = 0f,
    val shadowDy: Float = 0f,
    val shadowColor: String = "#000000"
)

data class WidgetConfig(
    val id: String = UUID.randomUUID().toString(),
    val photoPath: String = "",
    val aspectRatio: String = "wide",   // "wide", "square", "tall"
    val quickAction: String = "",
    val bgType: String = "solid",
    val stylePreset: String = "minimal",
    val bgColor: String = "#000000",
    val bgColor2: String = "#000000",
    val borderColor: String = "#FFFFFF",
    val alpha: Int = 255,
    val radius: Int = 40,
    val fontStyle: String = "custom",
    val analogClock: AnalogClockConfig? = null,
    val progressItems: List<WidgetProgress> = emptyList(),
    val vectors: List<WidgetVector> = emptyList(),
    val controls: List<WidgetControl> = emptyList(),
    val shapes: List<WidgetShape> = emptyList(),
    val elements: List<WidgetElement> = listOf(
        WidgetElement("time", "hh:mm", 0.5f, 0.5f, 0.55f, "#FFFFFF", 255, "center", "Orbitron", 700, true)
    )
)

object WidgetPrefs {
    private const val PREF_NAME = "widgets_ai_universal_prefs"
    private const val KEY_ACTIVE = "config_json"
    private const val KEY_LIBRARY = "widget_library_json"
    private const val KEY_PENDING_PIN = "pending_pin_json"
    private const val KEY_TORCH_ON = "torch_is_on"

    fun isTorchOn(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_TORCH_ON, false)

    fun setTorchOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_TORCH_ON, on).apply()
    }

    fun toJson(config: WidgetConfig): JSONObject {
        return JSONObject().apply {
            put("id", config.id)
            put("photoPath", config.photoPath)
            put("aspectRatio", config.aspectRatio)
            put("quickAction", config.quickAction)
            put("bgType", config.bgType)
            put("stylePreset", config.stylePreset)
            put("bgColor", config.bgColor)
            put("bgColor2", config.bgColor2)
            put("borderColor", config.borderColor)
            put("alpha", config.alpha)
            put("radius", config.radius)
            put("fontStyle", config.fontStyle)

            if (config.analogClock != null && config.analogClock.enabled) {
                val ac = config.analogClock
                put("analogClock", JSONObject().apply {
                    put("enabled", true)
                    put("cx", ac.cx.toDouble())
                    put("cy", ac.cy.toDouble())
                    put("radius", ac.radius.toDouble())
                    put("dialColor", ac.dialColor)
                    put("dialAlpha", ac.dialAlpha)
                    put("ringColor", ac.ringColor)
                    put("ringWidth", ac.ringWidth.toDouble())
                    put("tickStyle", ac.tickStyle)
                    put("tickColor", ac.tickColor)
                    put("hourHandColor", ac.hourHandColor)
                    put("minuteHandColor", ac.minuteHandColor)
                    put("centerDotColor", ac.centerDotColor)
                    put("handStyle", ac.handStyle)
                })
            }

            val progArr = JSONArray()
            for (p in config.progressItems) {
                progArr.put(JSONObject().apply {
                    put("style", p.style)
                    put("source", p.source)
                    put("fixedValue", p.fixedValue)
                    put("x", p.x.toDouble())
                    put("y", p.y.toDouble())
                    put("w", p.w.toDouble())
                    put("h", p.h.toDouble())
                    put("strokeWidth", p.strokeWidth.toDouble())
                    put("segments", p.segments)
                    put("fillColor", p.fillColor)
                    put("fillColor2", p.fillColor2)
                    put("trackColor", p.trackColor)
                    put("frameColor", p.frameColor)
                    put("frameWidth", p.frameWidth.toDouble())
                    put("glowRadius", p.glowRadius.toDouble())
                    put("alpha", p.alpha)
                })
            }
            put("progressItems", progArr)

            val vecArr = JSONArray()
            for (v in config.vectors) {
                vecArr.put(JSONObject().apply {
                    put("iconName", v.iconName)
                    put("path", v.path)
                    put("x", v.x.toDouble())
                    put("y", v.y.toDouble())
                    put("w", v.w.toDouble())
                    put("h", v.h.toDouble())
                    put("fillColor", v.fillColor)
                    put("fillColor2", v.fillColor2)
                    put("trackColor", v.trackColor)
                    put("strokeColor", v.strokeColor)
                    put("strokeWidth", v.strokeWidth.toDouble())
                    put("alpha", v.alpha)
                    put("glowRadius", v.glowRadius.toDouble())
                    put("glowColor", v.glowColor)
                    put("fillSource", v.fillSource)
                    put("fillDir", v.fillDir)
                    put("wave", v.wave)
                })
            }
            put("vectors", vecArr)

            val ctrlArr = JSONArray()
            for (c in config.controls) {
                ctrlArr.put(JSONObject().apply {
                    put("action", c.action)
                    put("label", c.label)
                    put("icon", c.icon)
                    put("x", c.x.toDouble())
                    put("y", c.y.toDouble())
                    put("w", c.w.toDouble())
                    put("h", c.h.toDouble())
                    put("bgColor", c.bgColor)
                    put("activeColor", c.activeColor)
                    put("textColor", c.textColor)
                    put("radius", c.radius.toDouble())
                })
            }
            put("controls", ctrlArr)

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
                    put("color2", el.color2)
                    put("shadowDx", el.shadowDx.toDouble())
                    put("shadowDy", el.shadowDy.toDouble())
                    put("shadowColor", el.shadowColor)
                })
            }
            put("elements", arr)
        }
    }

    fun save(context: Context, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACTIVE, toJson(config).toString()).apply()
    }

    fun load(context: Context): WidgetConfig {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE, null) ?: return WidgetConfig()
        return try {
            fromJson(JSONObject(raw))
        } catch (e: Exception) {
            WidgetConfig()
        }
    }

    fun hasConfigForWidgetId(context: Context, appWidgetId: Int): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .contains("widget_$appWidgetId")
    }

    fun saveForWidgetId(context: Context, appWidgetId: Int, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("widget_$appWidgetId", toJson(config).toString()).apply()
    }

    fun loadForWidgetId(context: Context, appWidgetId: Int): WidgetConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("widget_$appWidgetId", null) ?: return load(context)
        return try {
            fromJson(JSONObject(raw))
        } catch (e: Exception) {
            load(context)
        }
    }

    fun deleteForWidgetId(context: Context, appWidgetId: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().remove("widget_$appWidgetId").apply()
    }

    fun savePendingPin(context: Context, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_PENDING_PIN, toJson(config).toString()).apply()
    }

    fun consumePendingPin(context: Context): WidgetConfig? {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PENDING_PIN, null) ?: return null
        prefs.edit().remove(KEY_PENDING_PIN).apply()
        return try {
            fromJson(JSONObject(raw))
        } catch (e: Exception) {
            null
        }
    }

    fun loadLibrary(context: Context): MutableList<WidgetConfig> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LIBRARY, null) ?: return mutableListOf()
        val list = mutableListOf<WidgetConfig>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                list.add(fromJson(arr.getJSONObject(i)))
            }
        } catch (_: Exception) {}
        return list
    }

    fun saveLibrary(context: Context, list: List<WidgetConfig>) {
        val arr = JSONArray()
        for (item in list) arr.put(toJson(item))
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LIBRARY, arr.toString()).apply()
    }

    fun addToLibrary(context: Context, config: WidgetConfig) {
        val list = loadLibrary(context)
        list.removeAll { it.id == config.id }
        list.add(0, config)
        saveLibrary(context, list)
    }

    fun removeFromLibrary(context: Context, id: String) {
        val list = loadLibrary(context)
        list.removeAll { it.id == id }
        saveLibrary(context, list)
    }

    fun fromJson(obj: JSONObject): WidgetConfig {
        val analogObj = obj.optJSONObject("analogClock")
        val analogClock = if (analogObj != null && analogObj.optBoolean("enabled", false)) {
            AnalogClockConfig(
                enabled = true,
                cx = analogObj.optDouble("cx", 0.5).toFloat().coerceIn(0.1f, 0.9f),
                cy = analogObj.optDouble("cy", 0.5).toFloat().coerceIn(0.1f, 0.9f),
                radius = analogObj.optDouble("radius", 0.42).toFloat().coerceIn(0.15f, 0.48f),
                dialColor = analogObj.optString("dialColor", "#111111"),
                dialAlpha = analogObj.optInt("dialAlpha", 255).coerceIn(0, 255),
                ringColor = analogObj.optString("ringColor", "#FFFFFF"),
                ringWidth = analogObj.optDouble("ringWidth", 6.0).toFloat().coerceIn(0f, 30f),
                tickStyle = analogObj.optString("tickStyle", "lines"),
                tickColor = analogObj.optString("tickColor", "#FFFFFF"),
                hourHandColor = analogObj.optString("hourHandColor", "#FFFFFF"),
                minuteHandColor = analogObj.optString("minuteHandColor", "#FFFFFF"),
                centerDotColor = analogObj.optString("centerDotColor", "#FF3B30"),
                handStyle = analogObj.optString("handStyle", "rounded")
            )
        } else null

        val progressItems = mutableListOf<WidgetProgress>()
        val pArr = obj.optJSONArray("progressItems")
        if (pArr != null) {
            for (i in 0 until pArr.length()) {
                val p = pArr.getJSONObject(i)
                progressItems.add(
                    WidgetProgress(
                        style = p.optString("style", "ring"),
                        source = p.optString("source", "battery"),
                        fixedValue = p.optInt("fixedValue", 75).coerceIn(0, 100),
                        x = p.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        y = p.optDouble("y", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        w = p.optDouble("w", 0.35).toFloat().coerceIn(0.08f, 0.95f),
                        h = p.optDouble("h", 0.08).toFloat().coerceIn(0.02f, 0.6f),
                        strokeWidth = p.optDouble("strokeWidth", 18.0).toFloat().coerceIn(4f, 50f),
                        segments = p.optInt("segments", 5).coerceIn(2, 12),
                        fillColor = p.optString("fillColor", "#22C55E"),
                        fillColor2 = p.optString("fillColor2", ""),
                        trackColor = p.optString("trackColor", "#333333"),
                        frameColor = p.optString("frameColor", ""),
                        frameWidth = p.optDouble("frameWidth", 0.0).toFloat().coerceIn(0f, 20f),
                        glowRadius = p.optDouble("glowRadius", 0.0).toFloat().coerceIn(0f, 40f),
                        alpha = p.optInt("alpha", 255).coerceIn(0, 255)
                    )
                )
            }
        }

        val vectors = mutableListOf<WidgetVector>()
        val vArr = obj.optJSONArray("vectors")
        if (vArr != null) {
            for (i in 0 until vArr.length()) {
                val v = vArr.getJSONObject(i)
                val iconName = v.optString("iconName", "").trim().lowercase()
                val pathStr = v.optString("path", "").trim()
                if (iconName.isBlank() && pathStr.isBlank()) continue
                vectors.add(
                    WidgetVector(
                        iconName = iconName,
                        path = pathStr,
                        x = v.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f),
                        y = v.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f),
                        w = v.optDouble("w", 0.25).toFloat().coerceIn(0.02f, 1.2f),
                        h = v.optDouble("h", 0.25).toFloat().coerceIn(0.02f, 1.2f),
                        fillColor = v.optString("fillColor", "#FFFFFF"),
                        fillColor2 = v.optString("fillColor2", ""),
                        trackColor = v.optString("trackColor", ""),
                        strokeColor = v.optString("strokeColor", ""),
                        strokeWidth = v.optDouble("strokeWidth", 0.0).toFloat().coerceIn(0f, 20f),
                        alpha = v.optInt("alpha", 255).coerceIn(0, 255),
                        glowRadius = v.optDouble("glowRadius", 0.0).toFloat().coerceIn(0f, 45f),
                        glowColor = v.optString("glowColor", ""),
                        fillSource = v.optString("fillSource", "none"),
                        fillDir = v.optString("fillDir", "bottom"),
                        wave = v.optBoolean("wave", false)
                    )
                )
            }
        }

        val controls = mutableListOf<WidgetControl>()
        val cArr = obj.optJSONArray("controls")
        if (cArr != null) {
            for (i in 0 until cArr.length()) {
                val c = cArr.getJSONObject(i)
                controls.add(
                    WidgetControl(
                        action = c.optString("action", "torch"),
                        label = c.optString("label", "Control"),
                        icon = c.optString("icon", "⚡"),
                        x = c.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        y = c.optDouble("y", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        w = c.optDouble("w", 0.22).toFloat().coerceIn(0.1f, 0.9f),
                        h = c.optDouble("h", 0.42).toFloat().coerceIn(0.15f, 0.9f),
                        bgColor = c.optString("bgColor", "#1F2937"),
                        activeColor = c.optString("activeColor", "#2563EB"),
                        textColor = c.optString("textColor", "#FFFFFF"),
                        radius = c.optDouble("radius", 28.0).toFloat().coerceIn(0f, 80f)
                    )
                )
            }
        }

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
                        size = e.optDouble("size", 0.25).toFloat().coerceIn(0.03f, 0.95f),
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
                        strokeWidth = e.optDouble("strokeWidth", 0.0).toFloat().coerceIn(0f, 35f),
                        strokeColor = e.optString("strokeColor", "#000000"),
                        blendMode = e.optString("blendMode", "normal"),
                        color2 = e.optString("color2", ""),
                        shadowDx = e.optDouble("shadowDx", 0.0).toFloat().coerceIn(-25f, 25f),
                        shadowDy = e.optDouble("shadowDy", 0.0).toFloat().coerceIn(-25f, 25f),
                        shadowColor = e.optString("shadowColor", "#000000")
                    )
                )
            }
        }

        val hasVisual = els.isNotEmpty() || analogClock != null || progressItems.isNotEmpty() ||
            vectors.isNotEmpty() || controls.isNotEmpty()
        val finalElements = if (hasVisual) els else WidgetConfig().elements
        val derivedQuickAction = obj.optString("quickAction", "").ifBlank {
            controls.firstOrNull()?.action ?: ""
        }

        return WidgetConfig(
            id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
            photoPath = obj.optString("photoPath", ""),
            aspectRatio = obj.optString("aspectRatio", "wide"),
            quickAction = derivedQuickAction,
            bgType = obj.optString("bgType", if (obj.optBoolean("usePhotoBg", false)) "photo" else "solid"),
            stylePreset = obj.optString("stylePreset", "minimal"),
            bgColor = obj.optString("bgColor", "#000000"),
            bgColor2 = obj.optString("bgColor2", obj.optString("bgColor", "#000000")),
            borderColor = obj.optString("borderColor", "#FFFFFF"),
            alpha = obj.optInt("alpha", 255).coerceIn(0, 255),
            radius = obj.optInt("radius", 40).coerceIn(0, 120),
            fontStyle = obj.optString("fontStyle", "custom"),
            analogClock = analogClock,
            progressItems = progressItems,
            vectors = vectors,
            controls = controls,
            shapes = shapes,
            elements = finalElements
        )
    }

    fun getPhotoBgFile(context: Context): File = File(context.filesDir, "cloned_bg.jpg")

    fun createUniquePhotoBgFile(context: Context): File =
        File(context.filesDir, "cloned_bg_${System.currentTimeMillis()}.jpg")
}

object SvgPathParser {
    private val TOKEN_REGEX = Regex("[MmLlHhVvCcQqZz]|[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

    fun getPresetPath(name: String): String = when (name.lowercase()) {
        "bolt", "lightning" ->
            "M 62 0 L 14 54 Q 8 60 16 60 L 48 60 L 36 100 L 88 42 Q 94 36 86 36 L 54 36 Z"
        "phone", "smartphone" ->
            "M 28 5 H 72 Q 80 5 80 13 V 87 Q 80 95 72 95 H 28 Q 20 95 20 87 V 13 Q 20 5 28 5 Z M 28 15 V 85 H 72 V 15 Z"
        "watch", "smartwatch" ->
            "M 34 5 H 66 L 70 20 H 76 Q 84 20 84 28 V 72 Q 84 80 76 80 H 70 L 66 95 H 34 L 30 80 H 24 Q 16 80 16 72 V 28 Q 16 20 24 20 H 30 Z M 28 30 V 70 H 72 V 30 Z"
        "earbuds", "airpods" ->
            "M 26 18 C 12 18 8 30 12 42 C 15 50 22 52 28 52 V 88 H 40 V 36 C 40 24 35 18 26 18 Z M 74 18 C 88 18 92 30 88 42 C 85 50 78 52 72 52 V 88 H 60 V 36 C 60 24 65 18 74 18 Z"
        "case", "charging_case" ->
            "M 16 24 Q 16 14 28 14 H 72 Q 84 14 84 24 V 38 H 16 Z M 16 44 H 84 V 74 Q 84 86 72 86 H 28 Q 16 86 16 74 Z"
        "heart" ->
            "M 50 88 C 20 68 8 48 8 32 C 8 18 19 8 32 8 C 41 8 47 13 50 20 C 53 13 59 8 68 8 C 81 8 92 18 92 32 C 92 48 80 68 50 88 Z"
        "cloud" ->
            "M 26 78 H 76 C 88 78 94 70 94 60 C 94 50 86 43 76 42 C 74 26 60 16 44 18 C 30 20 20 31 20 45 C 11 47 6 54 6 62 C 6 71 15 78 26 78 Z"
        "sun" ->
            "M 50 24 C 64 24 76 36 76 50 C 76 64 64 76 50 76 C 36 76 24 64 24 50 C 24 36 36 24 50 24 Z"
        "drop", "water" ->
            "M 50 6 C 50 6 16 48 16 66 C 16 84 31 96 50 96 C 69 96 84 84 84 66 C 84 48 50 6 50 6 Z"
        "flame", "fire" ->
            "M 52 6 C 52 6 82 32 82 62 C 82 82 68 96 50 96 C 32 96 18 82 18 62 C 18 46 30 34 38 24 C 38 36 46 42 46 42 C 46 28 52 6 52 6 Z"
        else -> ""
    }

    fun parseToRect(pathData: String, dst: RectF): Path {
        val raw = Path()
        val tokens = TOKEN_REGEX.findAll(pathData).map { it.value }.toList()
        var idx = 0
        var cmd = ' '
        var cx = 0f
        var cy = 0f
        var sx = 0f
        var sy = 0f

        fun hasNum(): Boolean = idx < tokens.size && tokens[idx].firstOrNull()?.let {
            it in '0'..'9' || it == '-' || it == '+' || it == '.'
        } == true

        fun nextFloat(): Float = if (idx < tokens.size) tokens[idx++].toFloatOrNull() ?: 0f else 0f

        try {
            while (idx < tokens.size) {
                val t = tokens[idx]
                if (t.length == 1 && t[0].isLetter()) {
                    cmd = t[0]
                    idx++
                }
                when (cmd) {
                    'M', 'm' -> {
                        var first = true
                        while (hasNum()) {
                            val x = nextFloat()
                            val y = nextFloat()
                            if (cmd == 'm') { cx += x; cy += y } else { cx = x; cy = y }
                            if (first) { raw.moveTo(cx, cy); sx = cx; sy = cy; first = false }
                            else raw.lineTo(cx, cy)
                        }
                    }
                    'L', 'l' -> {
                        while (hasNum()) {
                            val x = nextFloat()
                            val y = nextFloat()
                            if (cmd == 'l') { cx += x; cy += y } else { cx = x; cy = y }
                            raw.lineTo(cx, cy)
                        }
                    }
                    'H', 'h' -> {
                        while (hasNum()) {
                            val x = nextFloat()
                            cx = if (cmd == 'h') cx + x else x
                            raw.lineTo(cx, cy)
                        }
                    }
                    'V', 'v' -> {
                        while (hasNum()) {
                            val y = nextFloat()
                            cy = if (cmd == 'v') cy + y else y
                            raw.lineTo(cx, cy)
                        }
                    }
                    'C', 'c' -> {
                        while (hasNum()) {
                            val x1 = nextFloat(); val y1 = nextFloat()
                            val x2 = nextFloat(); val y2 = nextFloat()
                            val x = nextFloat(); val y = nextFloat()
                            if (cmd == 'c') {
                                raw.cubicTo(cx + x1, cy + y1, cx + x2, cy + y2, cx + x, cy + y)
                                cx += x; cy += y
                            } else {
                                raw.cubicTo(x1, y1, x2, y2, x, y)
                                cx = x; cy = y
                            }
                        }
                    }
                    'Q', 'q' -> {
                        while (hasNum()) {
                            val x1 = nextFloat(); val y1 = nextFloat()
                            val x = nextFloat(); val y = nextFloat()
                            if (cmd == 'q') {
                                raw.quadTo(cx + x1, cy + y1, cx + x, cy + y)
                                cx += x; cy += y
                            } else {
                                raw.quadTo(x1, y1, x, y)
                                cx = x; cy = y
                            }
                        }
                    }
                    'Z', 'z' -> {
                        raw.close()
                        cx = sx; cy = sy
                    }
                    else -> idx++
                }
            }
        } catch (_: Exception) {}

        val srcBounds = RectF()
        raw.computeBounds(srcBounds, true)
        if (srcBounds.width() > 0.1f && srcBounds.height() > 0.1f) {
            val matrix = Matrix()
            matrix.setRectToRect(srcBounds, dst, Matrix.ScaleToFit.CENTER)
            raw.transform(matrix)
        }
        return raw
    }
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
    data class BtInfo(val name: String, val battery: Int, val connected: Boolean)

    fun getBatteryInfo(context: Context): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return Pair(pct, charging)
    }

    fun getBluetoothInfo(context: Context): BtInfo {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val granted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return BtInfo("Earbuds", 85, false)
            }
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: return BtInfo("No Device", 0, false)
            if (!adapter.isEnabled) return BtInfo("BT Off", 0, false)

            val bonded = adapter.bondedDevices ?: return BtInfo("No Device", 0, false)
            for (device in bonded) {
                val isConnected = try {
                    val m = device.javaClass.getMethod("isConnected")
                    (m.invoke(device) as? Boolean) == true
                } catch (_: Exception) { false }

                if (isConnected) {
                    val level = try {
                        val m = BluetoothDevice::class.java.getMethod("getBatteryLevel")
                        (m.invoke(device) as? Int) ?: -1
                    } catch (_: Exception) { -1 }
                    val safePct = if (level in 0..100) level else 100
                    return BtInfo(device.name ?: "Bluetooth Audio", safePct, true)
                }
            }
        } catch (_: SecurityException) {
            return BtInfo("Earbuds", 85, false)
        } catch (_: Exception) {}
        return BtInfo("Not Connected", 0, false)
    }

    private fun isControlActive(context: Context, action: String): Boolean {
        return when (action) {
            "torch" -> WidgetPrefs.isTorchOn(context)
            "sound" -> {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                am?.ringerMode == AudioManager.RINGER_MODE_NORMAL
            }
            "bluetooth" -> getBluetoothInfo(context).connected
            else -> false
        }
    }

    fun createFullPreviewBitmap(context: Context, config: WidgetConfig, width: Int = 0, height: Int = 0): Bitmap {
        val w = if (width > 0) width else when (config.aspectRatio) {
            "square" -> 600
            "tall" -> 500
            else -> 800
        }
        val h = if (height > 0) height else when (config.aspectRatio) {
            "square" -> 600
            "tall" -> 700
            else -> 440
        }

        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val pad = 6f
        val rect = RectF(pad, pad, w - pad, h - pad)
        val r = config.radius.toFloat() * 1.8f

        val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Background
        val photoFile = if (config.photoPath.isNotBlank()) File(config.photoPath) else WidgetPrefs.getPhotoBgFile(context)
        when (config.bgType) {
            "transparent" -> {}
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
                    shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), c1, c2, Shader.TileMode.CLAMP)
                }
                canvas.drawRoundRect(rect, r, r, bgPaint)
            }
        }

        val borderBase = safeColor(config.borderColor, "#FFFFFF", 255)
        when (config.stylePreset) {
            "orb" -> {
                val orb1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        w * 0.85f, h * 0.2f, w * 0.45f,
                        Color.argb(120, Color.red(borderBase), Color.green(borderBase), Color.blue(borderBase)),
                        Color.TRANSPARENT, Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(rect, orb1)
            }
            "glass" -> {
                val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h * 0.6f,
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

        val (batteryPct, isCharging) = getBatteryInfo(context)
        val btInfo = getBluetoothInfo(context)

        // 2. Universal Vector Shapes
        for (s in config.shapes) {
            val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = safeColor(s.color, "#FFFFFF", s.alpha)
                if (s.glowRadius > 0f) {
                    setShadowLayer(s.glowRadius, 0f, 0f, safeColor(s.glowColor, s.color, 255))
                }
            }
            val cx = w * s.x
            val cy = h * s.y
            when (s.shape) {
                "circle" -> canvas.drawCircle(cx, cy, minOf(w, h) * s.w * 0.5f, sp)
                "line" -> {
                    sp.strokeWidth = (h * s.h).coerceAtLeast(2f)
                    val halfW = w * s.w * 0.5f
                    canvas.drawLine(cx - halfW, cy, cx + halfW, cy, sp)
                }
                else -> {
                    val halfW = w * s.w * 0.5f
                    val halfH = h * s.h * 0.5f
                    canvas.drawRoundRect(RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH), s.radius, s.radius, sp)
                }
            }
        }

        // 3. Progress Rings, Bars & Segmented Gauges
        for (p in config.progressItems) {
            val pct = when (p.source) {
                "bt_battery" -> if (btInfo.connected) btInfo.battery else p.fixedValue
                "fixed" -> p.fixedValue
                else -> batteryPct
            }
            val ratio = pct.coerceIn(0, 100) / 100f
            val cx = w * p.x
            val cy = h * p.y

            when (p.style) {
                "segmented" -> {
                    val boxW = w * p.w
                    val boxH = h * p.h
                    val left = cx - boxW / 2f
                    val top = cy - boxH / 2f
                    val outerRect = RectF(left, top, left + boxW, top + boxH)
                    val outerRadius = (boxH * 0.24f).coerceAtLeast(16f)

                    if (p.frameColor.isNotBlank() && p.frameWidth > 0f) {
                        val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            style = Paint.Style.STROKE
                            strokeWidth = p.frameWidth
                            color = safeColor(p.frameColor, "#333333", p.alpha)
                        }
                        canvas.drawRoundRect(outerRect, outerRadius, outerRadius, fp)
                    }

                    val inset = (p.frameWidth + 10f).coerceAtLeast(10f)
                    val innerLeft = left + inset
                    val innerTop = top + inset
                    val innerW = (boxW - inset * 2f).coerceAtLeast(20f)
                    val innerH = (boxH - inset * 2f).coerceAtLeast(20f)
                    val gap = (innerW * 0.03f).coerceAtLeast(6f)
                    val count = p.segments.coerceIn(2, 12)
                    val segW = (innerW - gap * (count - 1)) / count
                    val segR = (segW * 0.26f).coerceAtLeast(10f)
                    val exactProgress = ratio * count

                    for (i in 0 until count) {
                        val sx = innerLeft + i * (segW + gap)
                        val segRect = RectF(sx, innerTop, sx + segW, innerTop + innerH)
                        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = safeColor(p.trackColor, "#222222", p.alpha)
                        }
                        canvas.drawRoundRect(segRect, segR, segR, tp)

                        val segFill = (exactProgress - i).coerceIn(0f, 1f)
                        if (segFill > 0.01f) {
                            val fillTop = innerTop + innerH * (1f - segFill)
                            val fillRect = RectF(sx, fillTop, sx + segW, innerTop + innerH)
                            val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                val c1 = safeColor(p.fillColor, "#A855F7", p.alpha)
                                if (p.fillColor2.isNotBlank()) {
                                    val c2 = safeColor(p.fillColor2, p.fillColor, p.alpha)
                                    shader = LinearGradient(sx, fillTop, sx, innerTop + innerH, c1, c2, Shader.TileMode.CLAMP)
                                } else {
                                    color = c1
                                }
                                if (p.glowRadius > 0f) {
                                    setShadowLayer(p.glowRadius, 0f, 0f, c1)
                                }
                            }
                            canvas.save()
                            val segClip = Path().apply { addRoundRect(segRect, segR, segR, Path.Direction.CW) }
                            canvas.clipPath(segClip)
                            canvas.drawRoundRect(fillRect, segR, segR, fp)
                            canvas.restore()
                        }
                    }
                }
                "bar" -> {
                    val barW = w * p.w
                    val barH = h * p.h
                    val left = cx - barW / 2f
                    val top = cy - barH / 2f
                    val corner = barH / 2f

                    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = safeColor(p.trackColor, "#333333", p.alpha)
                    }
                    canvas.drawRoundRect(RectF(left, top, left + barW, top + barH), corner, corner, trackPaint)

                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        val c1 = safeColor(p.fillColor, "#22C55E", p.alpha)
                        if (p.fillColor2.isNotBlank()) {
                            val c2 = safeColor(p.fillColor2, p.fillColor, p.alpha)
                            shader = LinearGradient(left, top, left + barW, top, c1, c2, Shader.TileMode.CLAMP)
                        } else {
                            color = c1
                        }
                    }
                    val fillW = (barW * ratio).coerceAtLeast(barH * 0.5f)
                    canvas.drawRoundRect(RectF(left, top, left + fillW, top + barH), corner, corner, fillPaint)
                }
                else -> {
                    val rad = minOf(w, h) * p.w * 0.5f
                    val oval = RectF(cx - rad, cy - rad, cx + rad, cy + rad)

                    val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = p.strokeWidth
                        color = safeColor(p.trackColor, "#333333", p.alpha)
                    }
                    canvas.drawArc(oval, 0f, 360f, false, trackPaint)

                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = p.strokeWidth
                        strokeCap = Paint.Cap.ROUND
                        color = safeColor(p.fillColor, "#22C55E", p.alpha)
                        if (p.glowRadius > 0f) {
                            setShadowLayer(p.glowRadius, 0f, 0f, color)
                        }
                    }
                    canvas.drawArc(oval, -90f, 360f * ratio, false, fillPaint)
                }
            }
        }

        // 4. Universal SVG Vector Layers (Built-in Icons + Dynamic Liquid Fill)
        for (v in config.vectors) {
            val resolvedPath = if (v.iconName.isNotBlank()) {
                SvgPathParser.getPresetPath(v.iconName).ifBlank { v.path }
            } else v.path
            if (resolvedPath.isBlank()) continue

            val vw = w * v.w
            val vh = h * v.h
            val dst = RectF(w * v.x - vw / 2f, h * v.y - vh / 2f, w * v.x + vw / 2f, h * v.y + vh / 2f)
            val path = SvgPathParser.parseToRect(resolvedPath, dst)

            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                val c1 = safeColor(v.fillColor, "#FFFFFF", v.alpha)
                if (v.fillColor2.isNotBlank()) {
                    val c2 = safeColor(v.fillColor2, v.fillColor, v.alpha)
                    shader = LinearGradient(dst.left, dst.top, dst.left, dst.bottom, c1, c2, Shader.TileMode.CLAMP)
                } else {
                    color = c1
                }
                if (v.glowRadius > 0f) {
                    setShadowLayer(v.glowRadius, 0f, 0f, safeColor(v.glowColor.ifBlank { v.fillColor }, v.fillColor, 255))
                }
            }

            if (v.fillSource != "none") {
                if (v.trackColor.isNotBlank()) {
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = safeColor(v.trackColor, "#333333", v.alpha)
                    }
                    canvas.drawPath(path, tp)
                }
                val pct = if (v.fillSource == "bt_battery") btInfo.battery else batteryPct
                val ratio = pct.coerceIn(0, 100) / 100f

                canvas.save()
                canvas.clipPath(path)
                if (v.fillDir == "left") {
                    canvas.drawRect(dst.left, dst.top, dst.left + dst.width() * ratio, dst.bottom, fillPaint)
                } else {
                    val fillY = dst.bottom - dst.height() * ratio
                    if (v.wave) {
                        val wavePath = Path()
                        val amp = (dst.height() * 0.032f).coerceIn(4f, 18f)
                        wavePath.moveTo(dst.left - 10f, dst.bottom + 10f)
                        wavePath.lineTo(dst.left - 10f, fillY)
                        val steps = 28
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps
                            val px = dst.left + t * dst.width()
                            val py = fillY + (sin(t * 2.0 * PI) * amp).toFloat()
                            wavePath.lineTo(px, py)
                        }
                        wavePath.lineTo(dst.right + 10f, dst.bottom + 10f)
                        wavePath.close()
                        canvas.drawPath(wavePath, fillPaint)
                    } else {
                        canvas.drawRect(dst.left, fillY, dst.right, dst.bottom, fillPaint)
                    }
                }
                canvas.restore()
            } else {
                canvas.drawPath(path, fillPaint)
            }

            if (v.strokeColor.isNotBlank() && v.strokeWidth > 0f) {
                val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = v.strokeWidth
                    strokeJoin = Paint.Join.ROUND
                    color = safeColor(v.strokeColor, "#FFFFFF", v.alpha)
                }
                canvas.drawPath(path, sp)
            }
        }

        // 5. Quick Control Tiles
        for (c in config.controls) {
            val cx = w * c.x
            val cy = h * c.y
            val halfW = w * c.w * 0.5f
            val halfH = h * c.h * 0.5f
            val tileRect = RectF(cx - halfW, cy - halfH, cx + halfW, cy + halfH)

            val active = isControlActive(context, c.action)
            val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = safeColor(if (active) c.activeColor else c.bgColor, "#1F2937", 235)
            }
            canvas.drawRoundRect(tileRect, c.radius, c.radius, tilePaint)

            val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = safeColor(c.textColor, "#FFFFFF", 255)
                textSize = (halfH * 0.72f).coerceIn(28f, 90f)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(c.icon, cx, cy - halfH * 0.05f, iconPaint)

            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = safeColor(c.textColor, "#FFFFFF", 220)
                textSize = (halfH * 0.30f).coerceIn(18f, 34f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(c.label, cx, cy + halfH * 0.62f, labelPaint)
        }

        // 6. Analog / Non-Text Clock
        config.analogClock?.takeIf { it.enabled }?.let { ac ->
            val cx = w * ac.cx
            val cy = h * ac.cy
            val rad = minOf(w, h) * ac.radius

            if (ac.dialAlpha > 0) {
                val dialPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = safeColor(ac.dialColor, "#111111", ac.dialAlpha)
                }
                canvas.drawCircle(cx, cy, rad, dialPaint)
            }

            if (ac.ringWidth > 0f) {
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = ac.ringWidth
                    color = safeColor(ac.ringColor, "#FFFFFF", 255)
                }
                canvas.drawCircle(cx, cy, rad, ringPaint)
            }

            if (ac.tickStyle != "none") {
                val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = safeColor(ac.tickColor, "#FFFFFF", 220)
                    strokeCap = Paint.Cap.ROUND
                }
                val count = if (ac.tickStyle == "minimal4") 4 else 12
                for (i in 0 until count) {
                    val angle = Math.toRadians((i * (360.0 / count)) - 90.0)
                    val cosA = Math.cos(angle).toFloat()
                    val sinA = Math.sin(angle).toFloat()
                    if (ac.tickStyle == "dots") {
                        canvas.drawCircle(cx + cosA * (rad * 0.84f), cy + sinA * (rad * 0.84f), rad * 0.04f, tickPaint)
                    } else {
                        tickPaint.strokeWidth = if (i % 3 == 0) rad * 0.045f else rad * 0.025f
                        canvas.drawLine(
                            cx + cosA * (rad * 0.78f), cy + sinA * (rad * 0.78f),
                            cx + cosA * (rad * 0.90f), cy + sinA * (rad * 0.90f),
                            tickPaint
                        )
                    }
                }
            }

            val cal = Calendar.getInstance()
            val hourAngle = ((cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f) * 30f) - 90f
            val minAngle = (cal.get(Calendar.MINUTE) * 6f) - 90f

            fun drawHand(angleDeg: Float, length: Float, thickness: Float, colorHex: String) {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = safeColor(colorHex, "#FFFFFF", 255)
                    strokeWidth = thickness
                    strokeCap = if (ac.handStyle == "sharp") Paint.Cap.BUTT else Paint.Cap.ROUND
                }
                val radAngle = Math.toRadians(angleDeg.toDouble())
                canvas.drawLine(
                    cx, cy,
                    cx + Math.cos(radAngle).toFloat() * length,
                    cy + Math.sin(radAngle).toFloat() * length,
                    p
                )
            }

            drawHand(hourAngle, rad * 0.52f, rad * 0.08f, ac.hourHandColor)
            drawHand(minAngle, rad * 0.76f, rad * 0.055f, ac.minuteHandColor)

            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = safeColor(ac.centerDotColor, "#FF3B30", 255)
            }
            canvas.drawCircle(cx, cy, rad * 0.065f, dotPaint)
        }

        // 7. Universal Typography Elements
        val now = Date()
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
                    if (el.text.contains("%d")) String.format(el.text, batteryPct)
                    else "$batteryPct%"
                }
                "battery_status" -> if (isCharging) "Charging" else "Charged"
                "charge_eta" -> {
                    val hrs = (((100 - batteryPct).coerceAtLeast(5)) / 40.0)
                    val formatted = String.format(Locale.getDefault(), "%.1f", hrs)
                    if (el.text.contains("%s")) String.format(el.text, formatted)
                    else "~ $formatted hours"
                }
                "bt_name" -> btInfo.name
                "bt_battery" -> {
                    if (el.text.contains("%d")) String.format(el.text, btInfo.battery)
                    else "${btInfo.battery}%"
                }
                else -> el.text
            }
            if (content.isBlank()) continue

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = safeColor(el.color, "#FFFFFF", el.alpha)
                textSize = h * el.size
                typeface = FontDownloader.loadTypeface(context, el.fontName, el.fontWeight, config.fontStyle)
                isFakeBoldText = el.bold
                letterSpacing = el.letterSpacing
                textAlign = when (el.align) {
                    "left" -> Paint.Align.LEFT
                    "right" -> Paint.Align.RIGHT
                    else -> Paint.Align.CENTER
                }
                when (el.blendMode) {
                    "screen" -> xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                    "add" -> xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                }
            }

            val lines = content.split("\n")
            val lineHeight = paint.textSize * 1.2f
            val totalH = lineHeight * (lines.size - 1)
            val tx = w * el.x
            val baseCenterY = (h * el.y) - (totalH / 2f) - ((paint.descent() + paint.ascent()) / 2f)

            if (el.color2.isNotBlank()) {
                val c1 = safeColor(el.color, "#FFFFFF", el.alpha)
                val c2 = safeColor(el.color2, el.color, el.alpha)
                paint.shader = LinearGradient(
                    tx, baseCenterY + paint.ascent(), tx, baseCenterY + totalH + paint.descent(),
                    c1, c2, Shader.TileMode.CLAMP
                )
            }

            if (el.shadowDx != 0f || el.shadowDy != 0f) {
                paint.setShadowLayer(
                    el.glowRadius.coerceAtLeast(2f),
                    el.shadowDx, el.shadowDy,
                    safeColor(el.shadowColor, "#000000", 220)
                )
            } else if (el.glowRadius > 0f) {
                paint.setShadowLayer(el.glowRadius, 0f, 0f, safeColor(el.glowColor, el.color, 255))
            }

            canvas.save()
            if (el.rotation != 0f) canvas.rotate(el.rotation, tx, h * el.y)

            val strokePaint = if (el.strokeWidth > 0f) {
                Paint(paint).apply {
                    style = Paint.Style.STROKE
                    strokeJoin = Paint.Join.ROUND
                    strokeWidth = el.strokeWidth * 2f
                    color = safeColor(el.strokeColor, "#000000", el.alpha)
                    shader = null
                    xfermode = null
                    clearShadowLayer()
                }
            } else null

            for ((lineIdx, line) in lines.withIndex()) {
                val ly = baseCenterY + lineIdx * lineHeight
                if (strokePaint != null) canvas.drawText(line, tx, ly, strokePaint)
                canvas.drawText(line, tx, ly, paint)
            }
            canvas.restore()
        }

        canvas.restore()

        // 8. Outer Border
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

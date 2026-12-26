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
    val type: String = "text",          // "time", "date", "battery", "text"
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
    val bgType: String = "solid",       // "solid", "gradient", "transparent", "photo"
    val stylePreset: String = "minimal",// "minimal", "orb", "neon", "glass"
    val bgColor: String = "#000000",
    val bgColor2: String = "#000000",
    val borderColor: String = "#FFFFFF",
    val alpha: Int = 255,
    val radius: Int = 40,
    val fontStyle: String = "custom",
    val analogClock: AnalogClockConfig? = null,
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

    fun toJson(config: WidgetConfig): JSONObject {
        return JSONObject().apply {
            put("id", config.id)
            put("photoPath", config.photoPath)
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

    // --- Per Home Screen Widget ID Storage ---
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

    // --- Pending Pin Storage (used when user taps + to add a new widget) ---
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

    // --- Widget Library Storage ---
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

        

package com.widgets.app

import android.Manifest
import android.app.ActivityManager
import android.app.AlarmManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.*
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean

data class Hotspot(
    val action: String, // "clock", "weather", "battery", "bluetooth", "calendar", "music", "wifi", "torch", "sound", "settings"
    val x: Int,         // left % (0..100)
    val y: Int,         // top % (0..100)
    val w: Int,         // width % (1..100)
    val h: Int          // height % (1..100)
)

data class WidgetConfig(
    val id: String = UUID.randomUUID().toString(),
    val html: String = DEFAULT_HTML,
    val aspectRatio: String = "wide",
    val quickAction: String = "clock",
    val hotspots: List<Hotspot> = DEFAULT_HOTSPOTS,
    val stylePreset: String = "minimal",
    // --- Opacity stack (all 0..255) -------------------------------------
    // bgAlpha     : opacity of the widget card background (gradient/solid fill)
    // widgetAlpha : opacity of the whole widget (background + photo + content)
    // photoAlpha  : opacity of the custom background photo layer
    val bgAlpha: Int = 255,
    val widgetAlpha: Int = 255,
    val photoAlpha: Int = 255,
    // Background photo blur strength (0..24) and frame glow/shadow strength (0..100)
    val bgBlur: Int = 0,
    val frameGlow: Int = 0,
    // Typography preset: "auto" (keep the design's own fonts) | "modern" | "hand" | "digital" | "serif"
    val fontPreset: String = "auto",
    val radius: Int = 40,
    val bgPhotoPath: String = ""
) {
    companion object {
        val DEFAULT_HOTSPOTS = listOf(
            Hotspot(action = "calendar", x = 0, y = 0, w = 35, h = 100),
            Hotspot(action = "clock", x = 35, y = 45, w = 42, h = 55),
            Hotspot(action = "battery", x = 75, y = 60, w = 25, h = 40)
        )

        const val DEFAULT_HTML = """
            <style>
              * { box-sizing: border-box; margin: 0; padding: 0; }
              .wrap {
                width: 100%; height: 100%;
                display: flex; flex-direction: row;
                font-family: 'Plus Jakarta Sans', 'Inter', sans-serif;
                overflow: hidden;
              }
              .left {
                width: 34%; height: 100%;
                background: #FFFFFF;
                display: flex; flex-direction: column;
                align-items: center; justify-content: center;
                padding: 28px 20px;
                text-align: center;
              }
              .day {
                font-size: 22px; font-weight: 800;
                color: #0F172A; letter-spacing: 1.6px;
                text-transform: uppercase;
              }
              .day-num {
                font-size: 138px; font-weight: 800;
                color: #0F172A; line-height: 0.96;
                letter-spacing: -5px;
                margin: 12px 0 10px 0;
                font-variant-numeric: tabular-nums;
              }
              .month {
                font-size: 21px; font-weight: 700;
                color: #64748B; letter-spacing: 1.4px;
                text-transform: uppercase;
              }
              .right {
                width: 66%; height: 100%;
                background-color: #1D4ED8;
                background-image:
                  linear-gradient(to right, rgba(255,255,255,0.06) 1px, transparent 1px),
                  linear-gradient(to bottom, rgba(255,255,255,0.06) 1px, transparent 1px),
                  linear-gradient(155deg, #1E52E0 0%, #173EB5 100%);
                background-size: 36px 36px, 36px 36px, 100% 100%;
                display: flex; flex-direction: column;
                justify-content: space-between;
                padding: 34px 36px;
                color: #FFFFFF;
              }
              .status-top {
                display: flex; flex-direction: column;
                align-items: flex-end; text-align: right;
              }
              .greeting {
                font-size: 28px; font-weight: 800;
                color: #FFFFFF; letter-spacing: -0.5px;
              }
              .eta {
                margin-top: 4px;
                font-size: 18px; font-weight: 600;
                color: rgba(255,255,255,0.78);
              }
              .bottom-row {
                display: flex; flex-direction: row;
                justify-content: space-between;
                align-items: flex-end;
                gap: 12px;
              }
              .clock-block {
                display: flex; flex-direction: column;
              }
              .time-line {
                display: flex; align-items: baseline; gap: 10px;
              }
              .time {
                font-size: 86px; font-weight: 800;
                line-height: 0.92; letter-spacing: -3px;
                color: #FFFFFF;
                font-variant-numeric: tabular-nums;
              }
              .ampm {
                font-size: 26px; font-weight: 800;
                color: rgba(255,255,255,0.88);
              }
              .alarm {
                margin-top: 10px;
                font-size: 18px; font-weight: 600;
                color: rgba(255,255,255,0.78);
              }
              .batt-pill {
                display: inline-flex; align-items: center; gap: 8px;
                background: #FACC15; color: #0F172A;
                padding: 12px 20px; border-radius: 999px;
                font-size: 23px; font-weight: 800;
                font-variant-numeric: tabular-nums;
                flex-shrink: 0;
              }
            </style>
            <div class="wrap">
              <div class="left">
                <div class="day">{{DAY}}</div>
                <div class="day-num">{{DAY_NUM}}</div>
                <div class="month">{{MONTH}}</div>
              </div>
              <div class="right">
                <div class="status-top">
                  <div class="greeting">{{GREETING}}</div>
                  <div class="eta">{{BATTERY_STATUS}} • {{CHARGE_ETA}}</div>
                </div>
                <div class="bottom-row">
                  <div class="clock-block">
                    <div class="time-line">
                      <span class="time">{{TIME}}</span>
                      <span class="ampm">{{AMPM}}</span>
                    </div>
                    <div class="alarm">Next alarm: {{NEXT_ALARM}}</div>
                  </div>
                  <div class="batt-pill">
                    <span>{{BATTERY}}%</span>
                    <svg width="24" height="14" viewBox="0 0 24 14" fill="none">
                      <rect x="1" y="1.5" width="18" height="11" rx="2.5" stroke="#0F172A" stroke-width="2"/>
                      <rect x="4" y="4.5" width="12" height="5" rx="1" fill="#0F172A"/>
                      <rect x="20.5" y="4.5" width="2.5" height="5" rx="1" fill="#0F172A"/>
                    </svg>
                  </div>
                </div>
              </div>
            </div>
        """
    }
}

object WidgetPrefs {
    private const val PREF_NAME = "widgets_ai_html_prefs"
    private const val KEY_ACTIVE = "active_config_json"
    private const val KEY_LIBRARY = "widget_library_json"
    private const val KEY_PENDING_PIN = "pending_pin_json"
    private const val KEY_TORCH_ON = "torch_is_on"

    fun isTorchOn(context: Context): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).getBoolean(KEY_TORCH_ON, false)

    fun setTorchOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_TORCH_ON, on).apply()
    }

    fun toJson(config: WidgetConfig): JSONObject = JSONObject().apply {
        put("id", config.id)
        put("html", config.html)
        put("aspectRatio", config.aspectRatio)
        put("quickAction", config.quickAction)
        val hsArr = JSONArray()
        for (hs in config.hotspots) {
            if (hs.action.isNotBlank()) {
                hsArr.put(JSONObject().apply {
                    put("action", hs.action.trim().lowercase())
                    put("x", hs.x.coerceIn(0, 100))
                    put("y", hs.y.coerceIn(0, 100))
                    put("w", hs.w.coerceIn(1, 100))
                    put("h", hs.h.coerceIn(1, 100))
                })
            }
        }
        put("hotspots", hsArr)
        put("stylePreset", config.stylePreset)
        // Legacy single-alpha key kept for share codes / older installs.
        put("alpha", config.bgAlpha)
        put("bgAlpha", config.bgAlpha)
        put("widgetAlpha", config.widgetAlpha)
        put("photoAlpha", config.photoAlpha)
        put("bgBlur", config.bgBlur)
        put("frameGlow", config.frameGlow)
        put("fontPreset", config.fontPreset)
        put("radius", config.radius)
        put("bgPhotoPath", config.bgPhotoPath)
    }

    fun fromJson(obj: JSONObject): WidgetConfig {
        val rawHtml = obj.optString("html", "").trim()
        val hotspotsList = mutableListOf<Hotspot>()
        val hsArr = obj.optJSONArray("hotspots")
        if (hsArr != null) {
            for (i in 0 until hsArr.length()) {
                val item = hsArr.optJSONObject(i) ?: continue
                val act = item.optString("action", "").trim().lowercase()
                if (act.isNotBlank()) {
                    hotspotsList.add(
                        Hotspot(
                            action = act,
                            x = item.optInt("x", 0).coerceIn(0, 100),
                            y = item.optInt("y", 0).coerceIn(0, 100),
                            w = item.optInt("w", 100).coerceIn(1, 100),
                            h = item.optInt("h", 100).coerceIn(1, 100)
                        )
                    )
                }
            }
        }
        val bgPhoto = obj.optString("bgPhotoPath", "")
        // Migration: designs saved before the split-opacity update only had `alpha`.
        // Those with a photo always rendered their card background at ~45% so the
        // photo stayed visible — keep that look until the user moves the sliders.
        val legacyAlpha = obj.optInt("alpha", 255).coerceIn(0, 255)
        val defaultBgAlpha = if (bgPhoto.isNotBlank() && !obj.has("bgAlpha")) 115 else legacyAlpha
        return WidgetConfig(
            id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
            html = if (rawHtml.isNotBlank()) rawHtml else WidgetConfig.DEFAULT_HTML,
            aspectRatio = obj.optString("aspectRatio", "wide"),
            quickAction = obj.optString("quickAction", ""),
            hotspots = hotspotsList,
            stylePreset = obj.optString("stylePreset", "minimal"),
            bgAlpha = obj.optInt("bgAlpha", defaultBgAlpha).coerceIn(0, 255),
            widgetAlpha = obj.optInt("widgetAlpha", 255).coerceIn(0, 255),
            photoAlpha = obj.optInt("photoAlpha", 255).coerceIn(0, 255),
            bgBlur = obj.optInt("bgBlur", 0).coerceIn(0, 24),
            frameGlow = obj.optInt("frameGlow", 0).coerceIn(0, 100),
            fontPreset = obj.optString("fontPreset", "auto"),
            radius = obj.optInt("radius", 40).coerceIn(0, 120),
            bgPhotoPath = bgPhoto
        )
    }

    fun save(context: Context, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACTIVE, toJson(config).toString()).apply()
    }

    fun load(context: Context): WidgetConfig {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE, null) ?: return WidgetConfig()
        return try {
            val loaded = fromJson(JSONObject(raw))
            // Auto-replace the old dark default widget with the new Option 4 starter widget
            if (loaded.html.contains("rgba(56,189,248,0.22)") && loaded.html.contains("#16181F")) {
                WidgetConfig().also { save(context, it) }
            } else {
                loaded
            }
        } catch (_: Exception) {
            WidgetConfig()
        }
    }

    fun hasConfigForWidgetId(context: Context, appWidgetId: Int): Boolean =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).contains("widget_$appWidgetId")

    fun saveForWidgetId(context: Context, appWidgetId: Int, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString("widget_$appWidgetId", toJson(config).toString()).apply()
    }

    fun loadForWidgetId(context: Context, appWidgetId: Int): WidgetConfig {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("widget_$appWidgetId", null) ?: return load(context)
        return try { fromJson(JSONObject(raw)) } catch (_: Exception) { load(context) }
    }

    fun deleteForWidgetId(context: Context, appWidgetId: Int) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().remove("widget_$appWidgetId").apply()
    }

    fun updateMatchingHomeWidgets(context: Context, config: WidgetConfig, widgetIds: IntArray): List<Int> {
        val updatedIds = mutableListOf<Int>()
        for (wid in widgetIds) {
            val existing = loadForWidgetId(context, wid)
            if (existing.id == config.id) {
                saveForWidgetId(context, wid, config)
                updatedIds.add(wid)
            }
        }
        return updatedIds
    }

    fun savePendingPin(context: Context, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_PENDING_PIN, toJson(config).toString()).apply()
    }

    fun consumePendingPin(context: Context): WidgetConfig? {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PENDING_PIN, null) ?: return null
        prefs.edit().remove(KEY_PENDING_PIN).apply()
        return try { fromJson(JSONObject(raw)) } catch (_: Exception) { null }
    }

    fun loadLibrary(context: Context): MutableList<WidgetConfig> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LIBRARY, null) ?: return mutableListOf()
        val list = mutableListOf<WidgetConfig>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) list.add(fromJson(arr.getJSONObject(i)))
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
        val idx = list.indexOfFirst { it.id == config.id }
        if (idx >= 0) {
            list[idx] = config
        } else {
            list.add(0, config)
        }
        saveLibrary(context, list)
    }

    fun removeFromLibrary(context: Context, id: String) {
        val list = loadLibrary(context)
        list.removeAll { it.id == id }
        saveLibrary(context, list)
    }
}

object HtmlWidgetRenderer {
    private val mainHandler = Handler(Looper.getMainLooper())

    data class BtInfo(val name: String, val battery: Int, val connected: Boolean)
    private data class BatteryInfo(val pct: Int, val statusLabel: String, val etaLabel: String)
    private data class DynamicPalette(val accent: String, val surface: String, val onSurface: String, val surfaceVariant: String)

    // Bundled local font declarations (files located in app/src/main/assets/fonts/)
    private const val BUNDLED_FONT_CSS = """
        @font-face { font-family: 'Plus Jakarta Sans'; src: url('file:///android_asset/fonts/PlusJakartaSans-Bold.ttf'); font-weight: 100 900; font-display: block; }
        @font-face { font-family: 'Inter'; src: url('file:///android_asset/fonts/Inter-SemiBold.ttf'); font-weight: 100 900; font-display: block; }
        @font-face { font-family: 'Bebas Neue'; src: url('file:///android_asset/fonts/BebasNeue-Regular.ttf'); font-weight: 100 900; font-display: block; }
        @font-face { font-family: 'DotGothic16'; src: url('file:///android_asset/fonts/DotGothic16-Regular.ttf'); font-weight: 100 900; font-display: block; }
        @font-face { font-family: 'Space Grotesk'; src: url('file:///android_asset/fonts/SpaceGrotesk-Bold.ttf'); font-weight: 100 900; font-display: block; }
        @font-face { font-family: 'JetBrains Mono'; src: url('file:///android_asset/fonts/JetBrainsMono-Bold.ttf'); font-weight: 100 900; font-display: block; }
        @font-face { font-family: 'Playfair Display'; src: url('file:///android_asset/fonts/PlayfairDisplay-Bold.ttf'); font-weight: 100 900; font-display: block; }
    """

    private fun colorToHex(color: Int): String = String.format("#%06X", 0xFFFFFF and color)

    /** Font family used by the "FONT STYLE" chips in the style sheet. */
    fun fontFamilyForPreset(preset: String): String = when (preset.lowercase(Locale.US)) {
        "hand" -> "'DotGothic16'"
        "digital" -> "'JetBrains Mono'"
        "serif" -> "'Playfair Display'"
        "modern" -> "'Plus Jakarta Sans'"
        else -> ""
    }

    private fun fontOverrideCss(preset: String): String {
        val family = fontFamilyForPreset(preset)
        // "auto" keeps whatever typography the design itself declares.
        if (family.isBlank()) return ""
        return "#widget-stage, #widget-stage * { font-family: $family, 'Inter', sans-serif !important; }"
    }

    private fun getDynamicPalette(context: Context): DynamicPalette {
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return try {
                val accent = ContextCompat.getColor(context, if (isDark) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)
                val surface = ContextCompat.getColor(context, if (isDark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_50)
                val onSurface = ContextCompat.getColor(context, if (isDark) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900)
                val variant = ContextCompat.getColor(context, if (isDark) android.R.color.system_neutral2_800 else android.R.color.system_neutral2_100)
                DynamicPalette(colorToHex(accent), colorToHex(surface), colorToHex(onSurface), colorToHex(variant))
            } catch (_: Exception) {
                fallbackPalette(isDark)
            }
        }
        return fallbackPalette(isDark)
    }

    private fun fallbackPalette(isDark: Boolean): DynamicPalette =
        if (isDark) DynamicPalette("#38BDF8", "#111318", "#F8FAFC", "#1E222B")
        else DynamicPalette("#0284C7", "#F8FAFC", "#0F172A", "#E2E8F0")

    private fun getBatteryInfo(context: Context): BatteryInfo {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING

        val statusLabel = when {
            isFull -> "Full"
            isCharging -> "Charging"
            else -> "On Battery"
        }

        val etaLabel = if (isCharging) {
            val remainingMs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    (context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
                        ?.computeChargeTimeRemaining() ?: -1L
                } catch (_: Exception) { -1L }
            } else -1L

            if (remainingMs > 0L) {
                val mins = (remainingMs / 60000L).coerceAtLeast(1L)
                val hrs = mins / 60L
                val remMins = mins - (hrs * 60L)
                if (mins >= 60L) "${hrs}h ${remMins}m" else "${mins}m left"
            } else {
                val estMins = ((100 - pct).coerceAtLeast(5) * 1.2).toInt()
                val estHrs = estMins / 60
                val estRemMins = estMins - (estHrs * 60)
                if (estMins >= 60) "${estHrs}h ${estRemMins}m" else "${estMins}m left"
            }
        } else if (isFull) {
            "Charged"
        } else {
            val estHrs = String.format(Locale.US, "%.1f", (pct / 12.0).coerceAtLeast(0.5))
            "~${estHrs}h left"
        }

        return BatteryInfo(pct, statusLabel, etaLabel)
    }

    private fun getBluetoothInfo(context: Context): BtInfo {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val granted = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return BtInfo("Tap to Allow BT", 0, false)
            }
            val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = btManager?.adapter ?: return BtInfo("No Device", 0, false)
            if (!adapter.isEnabled) return BtInfo("BT Off", 0, false)

            val bonded = adapter.bondedDevices ?: return BtInfo("No Device", 0, false)
            for (device in bonded) {
                val isConnected = try {
                    (device.javaClass.getMethod("isConnected").invoke(device) as? Boolean) == true
                } catch (_: Exception) { false }
                if (isConnected) {
                    val level = try {
                        (BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(device) as? Int) ?: -1
                    } catch (_: Exception) { -1 }
                    val safePct = if (level in 0..100) level else 100
                    return BtInfo(device.name ?: "Bluetooth Audio", safePct, true)
                }
            }
        } catch (_: Exception) {}
        return BtInfo("Not Connected", 0, false)
    }

    private fun getRamInfo(context: Context): Triple<String, String, Int> {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val totalGb = mi.totalMem / (1024.0 * 1024.0 * 1024.0)
            val usedGb = (mi.totalMem - mi.availMem) / (1024.0 * 1024.0 * 1024.0)
            val pct = if (mi.totalMem > 0) (((mi.totalMem - mi.availMem) * 100) / mi.totalMem).toInt() else 0
            Triple(
                String.format(Locale.US, "%.1f GB", usedGb),
                String.format(Locale.US, "%.1f GB", totalGb),
                pct.coerceIn(0, 100)
            )
        } catch (_: Exception) {
            Triple("4.0 GB", "8.0 GB", 50)
        }
    }

    private fun getStorageInfo(): Triple<String, String, Int> {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val totalBytes = stat.totalBytes.toDouble()
            val freeBytes = stat.availableBytes.toDouble()
            val totalGb = totalBytes / (1024.0 * 1024.0 * 1024.0)
            val freeGb = freeBytes / (1024.0 * 1024.0 * 1024.0)
            val usedPct = if (totalBytes > 0) (((totalBytes - freeBytes) * 100.0) / totalBytes).toInt() else 0
            Triple(
                String.format(Locale.US, "%.0f GB", freeGb),
                String.format(Locale.US, "%.0f GB", totalGb),
                usedPct.coerceIn(0, 100)
            )
        } catch (_: Exception) {
            Triple("45 GB", "128 GB", 65)
        }
    }

    private fun getNextAlarm(context: Context): String {
        return try {
            val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val next = am.nextAlarmClock ?: return "No Alarm"
            SimpleDateFormat("EEE hh:mm a", Locale.getDefault()).format(Date(next.triggerTime))
        } catch (_: Exception) {
            "No Alarm"
        }
    }

    private fun injectLiveValues(context: Context, rawHtml: String): String {
        val now = Date()
        val cal = Calendar.getInstance()
        val battery = getBatteryInfo(context)
        val bt = getBluetoothInfo(context)
        val (ramUsed, ramTotal, ramPct) = getRamInfo(context)
        val (storageFree, storageTotal, storagePct) = getStorageInfo()
        val nextAlarm = getNextAlarm(context)
        val palette = getDynamicPalette(context)

        val time12 = SimpleDateFormat("hh:mm", Locale.getDefault()).format(now)
        val time24 = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val hour = SimpleDateFormat("hh", Locale.getDefault()).format(now)
        val minute = SimpleDateFormat("mm", Locale.getDefault()).format(now)
        val ampm = SimpleDateFormat("a", Locale.getDefault()).format(now)
        val dateStr = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)
        val dayStr = SimpleDateFormat("EEEE", Locale.getDefault()).format(now)
        val dayShort = SimpleDateFormat("EEE", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
        val hourDeg = ((cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f) * 30f).toInt()
        val minDeg = (cal.get(Calendar.MINUTE) * 6f).toInt()
        val hour12NoPad = SimpleDateFormat("h", Locale.getDefault()).format(now)
        val hour24 = SimpleDateFormat("HH", Locale.getDefault()).format(now)
        val h1 = hour.getOrNull(0)?.toString() ?: "0"
        val h2 = hour.getOrNull(1)?.toString() ?: "0"
        val m1 = minute.getOrNull(0)?.toString() ?: "0"
        val m2 = minute.getOrNull(1)?.toString() ?: "0"
        val monthUpper = SimpleDateFormat("MMMM", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
        val monthShort = SimpleDateFormat("MMM", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
        val dayNum = SimpleDateFormat("d", Locale.getDefault()).format(now)
        val yearStr = SimpleDateFormat("yyyy", Locale.getDefault()).format(now)
        val hourOfDay = cal.get(Calendar.HOUR_OF_DAY)
        val greeting = when (hourOfDay) {
            in 5..11 -> "Good Morning"
            in 12..16 -> "Good Afternoon"
            in 17..20 -> "Good Evening"
            else -> "Good Night"
        }

        var out = rawHtml
            .replace("{{TIME}}", time12, ignoreCase = true)
            .replace("{{TIME_12}}", time12, ignoreCase = true)
            .replace("{{TIME_24}}", time24, ignoreCase = true)
            .replace("{{HOUR_12}}", hour12NoPad, ignoreCase = true)
            .replace("{{HOUR_24}}", hour24, ignoreCase = true)
            .replace("{{HOUR}}", hour, ignoreCase = true)
            .replace("{{MINUTE}}", minute, ignoreCase = true)
            .replace("{{MIN}}", minute, ignoreCase = true)
            .replace("{{AMPM}}", ampm, ignoreCase = true)
            .replace("{{DATE}}", dateStr, ignoreCase = true)
            .replace("{{DAY_SHORT}}", dayShort, ignoreCase = true)
            .replace("{{DAY}}", dayStr, ignoreCase = true)
            .replace("{{MONTH_SHORT}}", monthShort, ignoreCase = true)
            .replace("{{MONTH}}", monthUpper, ignoreCase = true)
            .replace("{{DAY_NUM}}", dayNum, ignoreCase = true)
            .replace("{{YEAR}}", yearStr, ignoreCase = true)
            .replace("{{GREETING}}", greeting, ignoreCase = true)
            .replace("{{BATTERY}}", battery.pct.toString(), ignoreCase = true)
            .replace("{{BATTERY_STATUS}}", battery.statusLabel, ignoreCase = true)
            .replace("{{CHARGE_ETA}}", battery.etaLabel, ignoreCase = true)
            .replace("{{BT_NAME}}", bt.name, ignoreCase = true)
            .replace("{{BT_BATTERY}}", bt.battery.toString(), ignoreCase = true)
            .replace("{{HOUR_DEG}}", hourDeg.toString(), ignoreCase = true)
            .replace("{{MIN_DEG}}", minDeg.toString(), ignoreCase = true)
            .replace("{{RAM_USED}}", ramUsed, ignoreCase = true)
            .replace("{{RAM_TOTAL}}", ramTotal, ignoreCase = true)
            .replace("{{RAM_PCT}}", ramPct.toString(), ignoreCase = true)
            .replace("{{STORAGE_FREE}}", storageFree, ignoreCase = true)
            .replace("{{STORAGE_TOTAL}}", storageTotal, ignoreCase = true)
            .replace("{{STORAGE_PCT}}", storagePct.toString(), ignoreCase = true)
            .replace("{{NEXT_ALARM}}", nextAlarm, ignoreCase = true)
            .replace("{{H1}}", h1, ignoreCase = true)
            .replace("{{H2}}", h2, ignoreCase = true)
            .replace("{{M1}}", m1, ignoreCase = true)
            .replace("{{M2}}", m2, ignoreCase = true)
            .replace("{{ACCENT}}", palette.accent, ignoreCase = true)
            .replace("{{SURFACE}}", palette.surface, ignoreCase = true)
            .replace("{{ON_SURFACE}}", palette.onSurface, ignoreCase = true)
            .replace("{{SURFACE_VARIANT}}", palette.surfaceVariant, ignoreCase = true)

        out = Regex("\\{\\{[^}]+\\}\\}").replace(out, "")
        return out
    }

    fun renderToBitmap(
        context: Context,
        config: WidgetConfig,
        targetW: Int = 0,
        targetH: Int = 0,
        onReady: (Bitmap) -> Unit
    ) {
        val (designW, designH) = when (config.aspectRatio) {
            "square" -> 600 to 600
            "tall" -> 500 to 700
            else -> 800 to 440
        }

        val w = if (targetW > 0) targetW.coerceIn(280, 1120) else designW
        val h = if (targetH > 0) targetH.coerceIn(200, 1120) else designH

        // Proportionally scale the canonical design canvas to fill the exact launcher pixel bounds
        val scale = minOf(w.toFloat() / designW.toFloat(), h.toFloat() / designH.toFloat())
        val stageW = w.toFloat() / scale
        val stageH = h.toFloat() / scale
        val stageWCss = String.format(Locale.US, "%.2f", stageW)
        val stageHCss = String.format(Locale.US, "%.2f", stageH)
        val scaleCss = String.format(Locale.US, "%.4f", scale)

        // Card background opacity is now fully user controlled (0..255).
        val effectiveBgAlpha = config.bgAlpha.coerceIn(0, 255) / 255f
        val bgAlphaCss = String.format(Locale.US, "%.2f", effectiveBgAlpha)
        val fontCss = fontOverrideCss(config.fontPreset)
        // Blur the photo natively (rendered in applyFrameEffects); only the
        // card background needs the JS opacity pass below.
        val liveBody = injectLiveValues(context, config.html)

        val fullDoc = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=$w, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <style>
                $BUNDLED_FONT_CSS
                $fontCss
                * { box-sizing: border-box; -webkit-font-smoothing: antialiased; }
                html, body {
                  width: ${w}px;
                  height: ${h}px;
                  margin: 0;
                  padding: 0;
                  overflow: hidden;
                  background: transparent;
                  font-family: 'Plus Jakarta Sans', 'Inter', -apple-system, Roboto, sans-serif;
                }
                #widget-stage {
                  width: ${stageWCss}px;
                  height: ${stageHCss}px;
                  transform: scale($scaleCss);
                  transform-origin: 0 0;
                  position: relative;
                  overflow: hidden;
                }
              </style>
            </head>
            <body>
              <div id="widget-stage">$liveBody</div>
              <script>
                (function() {
                  var a = $bgAlphaCss;
                  function applyBgAlpha(el) {
                    if (!el) return false;
                    var cs = window.getComputedStyle(el);
                    var bgImg = cs.backgroundImage;
                    var bgCol = cs.backgroundColor;
                    if (bgImg && bgImg !== 'none') {
                      var layer = document.createElement('div');
                      layer.style.position = 'absolute';
                      layer.style.top = '0';
                      layer.style.left = '0';
                      layer.style.right = '0';
                      layer.style.bottom = '0';
                      layer.style.backgroundImage = bgImg;
                      layer.style.backgroundSize = cs.backgroundSize;
                      layer.style.backgroundPosition = cs.backgroundPosition;
                      layer.style.opacity = String(a);
                      layer.style.zIndex = '-1';
                      layer.style.pointerEvents = 'none';
                      if (cs.position === 'static') el.style.position = 'relative';
                      el.style.zIndex = '0';
                      el.style.backgroundImage = 'none';
                      el.style.backgroundColor = 'transparent';
                      el.insertBefore(layer, el.firstChild);
                      return true;
                    }
                    if (bgCol && bgCol !== 'transparent' && bgCol !== 'rgba(0, 0, 0, 0)') {
                      var m = bgCol.match(/rgba?\((\d+),\s*(\d+),\s*(\d+)/);
                      if (m) {
                        el.style.backgroundColor = 'rgba(' + m[1] + ',' + m[2] + ',' + m[3] + ',' + a + ')';
                        return true;
                      }
                    }
                    return false;
                  }

                  if (a < 0.99) {
                    var stage = document.getElementById('widget-stage');
                    var first = stage ? stage.firstElementChild : document.body.firstElementChild;
                    while (first && (first.tagName === 'STYLE' || first.tagName === 'SCRIPT' || first.tagName === 'LINK')) {
                      first = first.nextElementSibling;
                    }
                    if (!applyBgAlpha(first)) applyBgAlpha(stage);
                  }

                  function signalReady() {
                    requestAnimationFrame(function() {
                      requestAnimationFrame(function() {
                        if (window.AndroidBridge && window.AndroidBridge.onReady) {
                          window.AndroidBridge.onReady();
                        }
                      });
                    });
                  }

                  if (document.fonts && document.fonts.ready) {
                    document.fonts.ready.then(signalReady, signalReady);
                  } else {
                    signalReady();
                  }
                })();
              </script>
            </body>
            </html>
        """.trimIndent()

        mainHandler.post {
            try {
                val webView = WebView(context.applicationContext)
                webView.setBackgroundColor(Color.TRANSPARENT)
                webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                webView.setInitialScale(100)
                webView.settings.apply {
                    javaScriptEnabled = true
                    allowFileAccess = true
                    blockNetworkLoads = false
                    cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                    useWideViewPort = true
                    loadWithOverviewMode = false
                    textZoom = 100
                }

                webView.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
                )
                webView.layout(0, 0, w, h)

                val delivered = AtomicBoolean(false)
                fun snapBitmap() {
                    if (!delivered.compareAndSet(false, true)) return
                    try {
                        val rawBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val rawCanvas = Canvas(rawBmp)
                        webView.draw(rawCanvas)

                        val finalBmp = applyFrameEffects(rawBmp, config)
                        rawBmp.recycle()
                        webView.removeJavascriptInterface("AndroidBridge")
                        webView.destroy()
                        onReady(finalBmp)
                    } catch (_: Exception) {
                        onReady(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888))
                    }
                }

                webView.addJavascriptInterface(object {
                    @JavascriptInterface
                    fun onReady() {
                        mainHandler.post { snapBitmap() }
                    }
                }, "AndroidBridge")

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        mainHandler.postDelayed({ snapBitmap() }, 1200L)
                    }
                }

                mainHandler.postDelayed({ snapBitmap() }, 3500L)
                webView.loadDataWithBaseURL("file:///android_asset/", fullDoc, "text/html", "UTF-8", null)
            } catch (_: Exception) {
                onReady(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888))
            }
        }
    }

    private fun applyFrameEffects(src: Bitmap, config: WidgetConfig): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val minDim = minOf(w, h).toFloat()
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        val r = (config.radius.toFloat() * (minDim / 440f)).coerceIn(0f, minDim / 2f)
        val strokeScale = (minDim / 440f).coerceIn(0.8f, 2.2f)

        val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Custom background photo (own opacity + optional blur)
        val photoAlpha = config.photoAlpha.coerceIn(0, 255)
        if (config.bgPhotoPath.isNotBlank() && photoAlpha > 0) {
            val file = File(config.bgPhotoPath)
            if (file.exists()) {
                val bgBmp = BitmapFactory.decodeFile(file.absolutePath)
                if (bgBmp != null) {
                    val blurred = blurBitmap(bgBmp, config.bgBlur.coerceIn(0, 24))
                    val scale = maxOf(w.toFloat() / blurred.width, h.toFloat() / blurred.height)
                    val sw = blurred.width * scale
                    val sh = blurred.height * scale
                    val left = (w - sw) / 2f
                    val top = (h - sh) / 2f
                    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = photoAlpha
                    }
                    canvas.drawBitmap(blurred, null, RectF(left, top, left + sw, top + sh), p)
                    if (blurred !== bgBmp) blurred.recycle()
                    bgBmp.recycle()
                }
            }
        }

        // 2. Widget content (its card background already honours `bgAlpha`)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, 0f, 0f, paint)
        canvas.restore()

        // 3. Visual effect border
        val borderColor = when (config.stylePreset) {
            "neon" -> Color.parseColor("#38BDF8")
            "glass" -> Color.argb(120, 255, 255, 255)
            "orb" -> Color.argb(110, 168, 85, 247)
            else -> Color.TRANSPARENT
        }
        if (borderColor != Color.TRANSPARENT) {
            val strokeW = (if (config.stylePreset == "neon") 4f else 1.5f) * strokeScale
            val inset = strokeW / 2f
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokeW
                color = borderColor
            }
            canvas.drawRoundRect(
                RectF(inset, inset, w - inset, h - inset),
                (r - inset).coerceAtLeast(0f),
                (r - inset).coerceAtLeast(0f),
                borderPaint
            )
        }

        // 4. Glow / shadow halo around the card edge
        val glow = config.frameGlow.coerceIn(0, 100)
        if (glow > 0) {
            val intensity = glow / 100f
            val glowColor = when (config.stylePreset) {
                "neon" -> Color.parseColor("#38BDF8")
                "orb" -> Color.parseColor("#A855F7")
                "glass" -> Color.parseColor("#FFFFFF")
                else -> Color.parseColor("#8B7CFF")
            }
            val baseWidth = 5f * strokeScale * (0.5f + intensity)
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = baseWidth
                color = glowColor
                alpha = (150 * intensity).toInt().coerceIn(0, 255)
                maskFilter = BlurMaskFilter(baseWidth * 1.4f, BlurMaskFilter.Blur.NORMAL)
            }
            val glowInset = baseWidth / 2f
            canvas.drawRoundRect(
                RectF(glowInset, glowInset, w - glowInset, h - glowInset),
                (r - glowInset).coerceAtLeast(0f),
                (r - glowInset).coerceAtLeast(0f),
                glowPaint
            )
        }

        // 5. Whole-widget opacity (fades background, photo, content and frame together)
        val widgetAlpha = config.widgetAlpha.coerceIn(0, 255)
        if (widgetAlpha >= 255) return out

        val faded = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = widgetAlpha
        }
        Canvas(faded).drawBitmap(out, 0f, 0f, fadePaint)
        out.recycle()
        return faded
    }

    /**
     * Cheap two-pass box blur: shrink the bitmap, then scale it back up with
     * bilinear filtering. Fast enough to run on every re-render and gives a
     * soft, frosted look for custom background photos.
     */
    private fun blurBitmap(source: Bitmap, strength: Int): Bitmap {
        if (strength <= 0) return source
        var current = source
        var ownsCurrent = false
        repeat(2) { pass ->
            val divisor = 2f + strength * (if (pass == 0) 0.45f else 0.9f)
            val tw = (current.width / divisor).toInt().coerceAtLeast(1)
            val th = (current.height / divisor).toInt().coerceAtLeast(1)
            if (tw >= current.width && th >= current.height) return current
            val small = Bitmap.createScaledBitmap(current, tw, th, true)
            val back = Bitmap.createScaledBitmap(small, source.width, source.height, true)
            if (small !== back && small !== current) small.recycle()
            if (ownsCurrent) current.recycle()
            current = back
            ownsCurrent = true
        }
        return current
    }
}

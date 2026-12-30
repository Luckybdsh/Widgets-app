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
    val quickAction: String = "",
    val hotspots: List<Hotspot> = emptyList(),
    val stylePreset: String = "minimal",
    val alpha: Int = 255,
    val radius: Int = 40,
    val bgPhotoPath: String = ""
) {
    companion object {
        const val DEFAULT_HTML = """
            <style>
              * { box-sizing: border-box; margin: 0; padding: 0; }
              .wrap {
                width: 100%; height: 100%;
                background: radial-gradient(circle at 85% 15%, rgba(56,189,248,0.22), transparent 52%),
                            linear-gradient(145deg, #16181F 0%, #0D0E12 100%);
                display: flex; flex-direction: column; justify-content: space-between;
                padding: 40px 48px;
                font-family: 'Plus Jakarta Sans', 'Inter', sans-serif; color: #F8FAFC;
              }
              .top {
                display: flex; justify-content: space-between; align-items: center;
                font-size: 24px; font-weight: 600; color: rgba(248,250,252,0.62);
                letter-spacing: 0.6px; text-transform: uppercase;
              }
              .pill {
                background: rgba(255,255,255,0.08);
                border: 1px solid rgba(255,255,255,0.12);
                padding: 8px 18px; border-radius: 999px;
                color: #38BDF8; font-size: 22px; font-weight: 700;
              }
              .time-row {
                display: flex; align-items: baseline; gap: 14px;
              }
              .time {
                font-size: 148px; font-weight: 800; letter-spacing: -5px; line-height: 0.95;
                font-variant-numeric: tabular-nums;
              }
              .ampm {
                font-size: 32px; font-weight: 700; color: rgba(248,250,252,0.45);
              }
              .bar-track {
                width: 100%; height: 8px; border-radius: 999px;
                background: rgba(255,255,255,0.10); overflow: hidden;
              }
              .bar-fill {
                width: {{BATTERY}}%; height: 100%; border-radius: 999px;
                background: linear-gradient(90deg, #38BDF8, #818CF8);
              }
            </style>
            <div class="wrap">
              <div class="top">
                <span>{{DATE}}</span>
                <span class="pill">{{BATTERY}}% • {{BATTERY_STATUS}}</span>
              </div>
              <div class="time-row">
                <div class="time">{{TIME}}</div>
                <div class="ampm">{{AMPM}}</div>
              </div>
              <div class="bar-track"><div class="bar-fill"></div></div>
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
        put("alpha", config.alpha)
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
        return WidgetConfig(
            id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
            html = if (rawHtml.isNotBlank()) rawHtml else WidgetConfig.DEFAULT_HTML,
            aspectRatio = obj.optString("aspectRatio", "wide"),
            quickAction = obj.optString("quickAction", ""),
            hotspots = hotspotsList,
            stylePreset = obj.optString("stylePreset", "minimal"),
            alpha = obj.optInt("alpha", 255).coerceIn(0, 255),
            radius = obj.optInt("radius", 40).coerceIn(0, 120),
            bgPhotoPath = obj.optString("bgPhotoPath", "")
        )
    }

    fun save(context: Context, config: WidgetConfig) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACTIVE, toJson(config).toString()).apply()
    }

    fun load(context: Context): WidgetConfig {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE, null) ?: return WidgetConfig()
        return try { fromJson(JSONObject(raw)) } catch (_: Exception) { WidgetConfig() }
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

        val hasBgPhoto = config.bgPhotoPath.isNotBlank() && File(config.bgPhotoPath).exists()
        val effectiveBgAlpha = if (hasBgPhoto) 0.45f else (config.alpha.coerceIn(0, 255) / 255f)
        val bgAlphaCss = String.format(Locale.US, "%.2f", effectiveBgAlpha)
        val liveBody = injectLiveValues(context, config.html)

        val token = "r${renderCounter.incrementAndGet()}"

        val fullDoc = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=$w, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <style>
                $BUNDLED_FONT_CSS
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
                          window.AndroidBridge.onReady('$token');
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

        // The document already contains the live values for this minute. Keying
        // by its hash (plus size and frame settings) lets repeated previews and
        // rebuilt grids reuse the finished bitmap instead of rasterising again.
        val cacheKey = "${w}x$h|${config.radius}|${config.stylePreset}|${config.bgPhotoPath}|${fullDoc.hashCode()}"
        val task = RenderTask(context, fullDoc, w, h, config, token, cacheKey, onReady)

        mainHandler.post {
            val cached = renderCache[cacheKey]
            if (cached != null && !cached.isRecycled) {
                try { onReady(cached) } catch (_: Throwable) { }
                return@post
            }
            pendingTasks.addLast(task)
            pumpQueue()
        }
    }

    // -----------------------------------------------------------------------
    // Serialised render queue
    //
    // Rendering a widget means rasterising an HTML page through a WebView on
    // the UI thread and then applying frame effects. Kicking off many of those
    // at once (live preview + library grid + explore grid) blocked the main
    // thread for several seconds and produced "App not responding" dialogs.
    //
    // Every request is now queued and executed one at a time through a single
    // reused WebView, so the UI thread always gets a chance to breathe.
    // -----------------------------------------------------------------------
    private class RenderTask(
        val context: Context,
        val doc: String,
        val w: Int,
        val h: Int,
        val config: WidgetConfig,
        val token: String,
        val cacheKey: String,
        val onReady: (Bitmap) -> Unit
    )

    private val renderCounter = java.util.concurrent.atomic.AtomicLong(0L)
    private val pendingTasks = java.util.ArrayDeque<RenderTask>()
    private var activeTask: RenderTask? = null
    private var sharedWebView: WebView? = null
    private var taskDelivered = false
    private var timeoutRunnable: Runnable? = null
    private val renderCache = LinkedHashMap<String, Bitmap>()

    private const val RENDER_TIMEOUT_MS = 6000L
    private const val PAGE_SETTLE_MS = 900L
    private const val FIRST_WEBVIEW_DELAY_MS = 180L

    /** Creates the reusable WebView, or returns null when no provider is available. */
    private fun createWebView(context: Context): WebView? {
        return try {
            WebView(context.applicationContext).apply {
                setBackgroundColor(Color.TRANSPARENT)
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                setInitialScale(100)
                settings.apply {
                    javaScriptEnabled = true
                    allowFileAccess = true
                    blockNetworkLoads = false
                    cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
                    useWideViewPort = true
                    loadWithOverviewMode = false
                    textZoom = 100
                }
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun onReady(renderToken: String) {
                        mainHandler.post { deliverCurrent(renderToken) }
                    }
                }, "AndroidBridge")
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        // Capture this page's token now. Reading activeTask when the
                        // delayed runnable runs could complete the *next* render early.
                        val finishedToken = activeTask?.token ?: return
                        mainHandler.postDelayed({ deliverCurrent(finishedToken) }, PAGE_SETTLE_MS)
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    /** Starts the next queued render (main thread only). */
    private fun pumpQueue() {
        if (activeTask != null) return
        val task = pendingTasks.pollFirst() ?: return
        activeTask = task
        taskDelivered = false

        val existing = sharedWebView
        if (existing != null) {
            startTask(task, existing)
            return
        }

        // The very first WebView spins up the Chromium provider, which can block
        // the UI thread for a moment. Let the first frame land before that.
        mainHandler.postDelayed({
            if (activeTask !== task) return@postDelayed
            val web = createWebView(task.context)
            sharedWebView = web
            if (web == null) {
                deliverBlank(task)
            } else {
                startTask(task, web)
            }
        }, FIRST_WEBVIEW_DELAY_MS)
    }

    /** Loads the document into the shared WebView and arms the timeout. */
    private fun startTask(task: RenderTask, web: WebView) {
        try {
            web.measure(
                View.MeasureSpec.makeMeasureSpec(task.w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(task.h, View.MeasureSpec.EXACTLY)
            )
            web.layout(0, 0, task.w, task.h)
        } catch (_: Throwable) {
        }

        timeoutRunnable = Runnable { deliverCurrent(task.token) }
        mainHandler.postDelayed(timeoutRunnable!!, RENDER_TIMEOUT_MS)

        try {
            web.loadDataWithBaseURL("file:///android_asset/", task.doc, "text/html", "UTF-8", null)
        } catch (_: Throwable) {
            deliverCurrent(task.token)
        }
    }

    /** Snapshots the loaded page and hands the finished bitmap back (main thread only). */
    private fun deliverCurrent(expectedToken: String?) {
        val task = activeTask ?: return
        if (expectedToken != null && expectedToken != task.token) return
        if (taskDelivered) return
        taskDelivered = true
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null

        val raw = try {
            Bitmap.createBitmap(task.w, task.h, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        try {
            sharedWebView?.draw(Canvas(raw))
        } catch (_: Throwable) {
        }

        // Frame effects (rounded corners, photo backdrop, border) are pure pixel
        // work — keep them off the UI thread so the app stays responsive.
        val cfg = task.config
        Thread {
            val finalBmp = try {
                applyFrameEffects(raw, cfg)
            } catch (_: Throwable) {
                raw
            }
            if (finalBmp !== raw) {
                try { raw.recycle() } catch (_: Throwable) { }
            }
            mainHandler.post {
                if (!finalBmp.isRecycled) {
                    renderCache[task.cacheKey] = finalBmp
                    while (renderCache.size > 24) {
                        val eldestKey = renderCache.entries.first().key
                        renderCache.remove(eldestKey)
                    }
                }
                try { task.onReady(finalBmp) } catch (_: Throwable) { }
                activeTask = null
                pumpQueue()
            }
        }.start()
    }

    /** Used when no WebView provider exists — never stalls the queue. */
    private fun deliverBlank(task: RenderTask) {
        val bmp = try {
            Bitmap.createBitmap(task.w, task.h, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        try { task.onReady(bmp) } catch (_: Throwable) { }
        activeTask = null
        pumpQueue()
    }

    private fun applyFrameEffects(src: Bitmap, config: WidgetConfig): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val minDim = minOf(w, h).toFloat()
        val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
        val r = (config.radius.toFloat() * (minDim / 440f)).coerceIn(0f, minDim / 2f)

        val clipPath = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clipPath)

        if (config.bgPhotoPath.isNotBlank()) {
            val file = File(config.bgPhotoPath)
            if (file.exists()) {
                val bgBmp = BitmapFactory.decodeFile(file.absolutePath)
                if (bgBmp != null) {
                    val scale = maxOf(w.toFloat() / bgBmp.width, h.toFloat() / bgBmp.height)
                    val sw = bgBmp.width * scale
                    val sh = bgBmp.height * scale
                    val left = (w - sw) / 2f
                    val top = (h - sh) / 2f
                    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        alpha = config.alpha.coerceIn(0, 255)
                    }
                    canvas.drawBitmap(bgBmp, null, RectF(left, top, left + sw, top + sh), p)
                    bgBmp.recycle()
                }
            }
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(src, 0f, 0f, paint)
        canvas.restore()

        val strokeScale = (minDim / 440f).coerceIn(0.8f, 2.2f)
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
        return out
    }
}

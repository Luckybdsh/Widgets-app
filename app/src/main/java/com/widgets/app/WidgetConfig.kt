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
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.concurrent.Executors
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

    // The library JSON can be large. Parse it once per process and serve copies
    // of the cached list so ordinary UI refreshes never re-parse it on the
    // main thread. All writes go through saveLibrary(), which updates the cache.
    @Volatile
    private var cachedLibrary: List<WidgetConfig>? = null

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

    fun isLibraryCached(): Boolean = cachedLibrary != null

    @Synchronized
    fun loadLibrary(context: Context): MutableList<WidgetConfig> {
        cachedLibrary?.let { return it.toMutableList() }
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LIBRARY, null)
        if (raw == null) {
            cachedLibrary = emptyList()
            return mutableListOf()
        }
        val list = mutableListOf<WidgetConfig>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) list.add(fromJson(arr.getJSONObject(i)))
        } catch (_: Exception) {}
        cachedLibrary = list.toList()
        return list
    }

    @Synchronized
    fun saveLibrary(context: Context, list: List<WidgetConfig>) {
        cachedLibrary = list.toList()
        val arr = JSONArray()
        for (item in list) arr.put(toJson(item))
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LIBRARY, arr.toString()).apply()
    }

    @Synchronized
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

    @Synchronized
    fun removeFromLibrary(context: Context, id: String) {
        val list = loadLibrary(context)
        list.removeAll { it.id == id }
        saveLibrary(context, list)
    }
}

object HtmlWidgetRenderer {
    const val PRIORITY_LOW = 0
    const val PRIORITY_NORMAL = 1
    const val PRIORITY_HIGH = 2

    private val mainHandler = Handler(Looper.getMainLooper())

    // Document preparation (live-value injection, Bluetooth/system lookups,
    // template expansion and hashing) used to run synchronously inside every
    // renderToBitmap() call. When a grid requested dozens of thumbnails that
    // work blocked the UI thread in one burst and triggered ANRs. Preparation
    // now happens on this small pool; only WebView load/draw stays on main.
    private val renderPrepExecutor = Executors.newFixedThreadPool(3) { runnable ->
        Thread(runnable, "WidgetRenderPrep").apply { isDaemon = true }
    }
    private val renderSequence = java.util.concurrent.atomic.AtomicLong(0L)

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
        if (!rawHtml.contains("{{")) return rawHtml

        val upper = rawHtml.uppercase(Locale.US)
        val now = Date()
        val cal = Calendar.getInstance().apply { time = now }
        val values = HashMap<String, String>(48)

        val hourOfDay = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        var hour12 = cal.get(Calendar.HOUR)
        if (hour12 == 0) hour12 = 12

        val hour12Padded = String.format(Locale.US, "%02d", hour12)
        val hour24Padded = String.format(Locale.US, "%02d", hourOfDay)
        val minutePadded = String.format(Locale.US, "%02d", minute)

        values["TIME"] = "$hour12Padded:$minutePadded"
        values["TIME_12"] = values["TIME"]!!
        values["TIME_24"] = "$hour24Padded:$minutePadded"
        values["HOUR_12"] = hour12.toString()
        values["HOUR_24"] = hour24Padded
        values["HOUR"] = hour12Padded
        values["MINUTE"] = minutePadded
        values["MIN"] = minutePadded
        values["H1"] = hour12Padded.getOrNull(0)?.toString() ?: "0"
        values["H2"] = hour12Padded.getOrNull(1)?.toString() ?: "0"
        values["M1"] = minutePadded.getOrNull(0)?.toString() ?: "0"
        values["M2"] = minutePadded.getOrNull(1)?.toString() ?: "0"
        values["DAY_NUM"] = cal.get(Calendar.DAY_OF_MONTH).toString()
        values["YEAR"] = cal.get(Calendar.YEAR).toString()
        values["HOUR_DEG"] = (((hour12 % 12) + minute / 60f) * 30f).toInt().toString()
        values["MIN_DEG"] = (minute * 6).toString()
        values["GREETING"] = when (hourOfDay) {
            in 5..11 -> "Good Morning"
            in 12..16 -> "Good Afternoon"
            in 17..20 -> "Good Evening"
            else -> "Good Night"
        }

        if (upper.contains("{{AMPM}}")) {
            values["AMPM"] = SimpleDateFormat("a", Locale.getDefault()).format(now)
        }

        if (upper.contains("{{DATE}}") || upper.contains("{{DAY") || upper.contains("{{MONTH")) {
            values["DATE"] = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)
            values["DAY"] = SimpleDateFormat("EEEE", Locale.getDefault()).format(now)
            values["DAY_SHORT"] = SimpleDateFormat("EEE", Locale.getDefault()).format(now)
                .uppercase(Locale.getDefault())
            values["MONTH"] = SimpleDateFormat("MMMM", Locale.getDefault()).format(now)
                .uppercase(Locale.getDefault())
            values["MONTH_SHORT"] = SimpleDateFormat("MMM", Locale.getDefault()).format(now)
                .uppercase(Locale.getDefault())
        }

        // Expensive Binder/system lookups are only performed when the widget
        // actually references them. The previous implementation queried
        // Bluetooth, RAM, storage and alarms for every single thumbnail.
        if (upper.contains("BATTERY") || upper.contains("CHARGE_ETA")) {
            val battery = getBatteryInfo(context)
            values["BATTERY"] = battery.pct.toString()
            values["BATTERY_STATUS"] = battery.statusLabel
            values["CHARGE_ETA"] = battery.etaLabel
        }

        if (upper.contains("{{BT_")) {
            val bt = getBluetoothInfo(context)
            values["BT_NAME"] = bt.name
            values["BT_BATTERY"] = bt.battery.toString()
        }

        if (upper.contains("{{RAM_")) {
            val (ramUsed, ramTotal, ramPct) = getRamInfo(context)
            values["RAM_USED"] = ramUsed
            values["RAM_TOTAL"] = ramTotal
            values["RAM_PCT"] = ramPct.toString()
        }

        if (upper.contains("{{STORAGE_")) {
            val (storageFree, storageTotal, storagePct) = getStorageInfo()
            values["STORAGE_FREE"] = storageFree
            values["STORAGE_TOTAL"] = storageTotal
            values["STORAGE_PCT"] = storagePct.toString()
        }

        if (upper.contains("{{NEXT_ALARM}}")) {
            values["NEXT_ALARM"] = getNextAlarm(context)
        }

        if (upper.contains("ACCENT") || upper.contains("SURFACE")) {
            val palette = getDynamicPalette(context)
            values["ACCENT"] = palette.accent
            values["SURFACE"] = palette.surface
            values["ON_SURFACE"] = palette.onSurface
            values["SURFACE_VARIANT"] = palette.surfaceVariant
        }

        // One pass replaces every known token and drops unknown {{...}} tokens,
        // instead of running ~40 full-string replacements per render.
        val tokenRegex = Regex("\\{\\{[^}]+}}")
        return tokenRegex.replace(rawHtml) { match ->
            val key = match.value.substring(2, match.value.length - 2)
                .trim().uppercase(Locale.US)
            values[key] ?: ""
        }
    }

    fun renderToBitmap(
        context: Context,
        config: WidgetConfig,
        targetW: Int = 0,
        targetH: Int = 0,
        priority: Int = PRIORITY_NORMAL,
        cacheable: Boolean = true,
        timeoutMs: Long = 0L,
        tag: String? = null,
        onReady: (Bitmap) -> Unit
    ) {
        val token = "r${renderCounter.incrementAndGet()}"
        val sequence = renderSequence.incrementAndGet()
        val effectiveTimeoutMs = when {
            timeoutMs > 0L -> timeoutMs
            priority <= PRIORITY_LOW -> 3000L
            priority >= PRIORITY_HIGH -> 6000L
            else -> 5000L
        }
        val appContext = context.applicationContext
        val fallbackSize = fallbackBitmapSize(config, targetW, targetH)

        // Return immediately. Potentially expensive preparation (system/Binder
        // lookups, regex work and hashing) runs on WidgetRenderPrep threads;
        // the finished task is then handed to the serialised main-thread queue.
        renderPrepExecutor.execute {
            val task = try {
                buildRenderTask(
                    appContext,
                    config,
                    targetW,
                    targetH,
                    token,
                    sequence,
                    priority,
                    cacheable,
                    effectiveTimeoutMs,
                    tag,
                    onReady
                )
            } catch (_: Throwable) {
                null
            }
            mainHandler.post {
                if (task != null) {
                    enqueueTask(task)
                } else {
                    val bmp = try {
                        Bitmap.createBitmap(
                            fallbackSize.first,
                            fallbackSize.second,
                            Bitmap.Config.ARGB_8888
                        )
                    } catch (_: Throwable) {
                        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                    }
                    try { onReady(bmp) } catch (_: Throwable) { }
                }
            }
        }
    }

    private fun fallbackBitmapSize(config: WidgetConfig, targetW: Int, targetH: Int): Pair<Int, Int> {
        val (designW, designH) = when (config.aspectRatio) {
            "square" -> 600 to 600
            "tall" -> 500 to 700
            else -> 800 to 440
        }
        val w = if (targetW > 0) targetW.coerceIn(280, 1120) else designW
        val h = if (targetH > 0) targetH.coerceIn(200, 1120) else designH
        return w to h
    }

    private fun buildRenderTask(
        context: Context,
        config: WidgetConfig,
        targetW: Int,
        targetH: Int,
        token: String,
        sequence: Long,
        priority: Int,
        cacheable: Boolean,
        timeoutMs: Long,
        tag: String?,
        onReady: (Bitmap) -> Unit
    ): RenderTask {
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

        val bgFile = if (config.bgPhotoPath.isNotBlank()) File(config.bgPhotoPath) else null
        val hasBgPhoto = bgFile?.exists() == true
        val fontWaitMs = when (priority) {
            PRIORITY_LOW -> 350
            PRIORITY_HIGH -> 900
            else -> 600
        }
        val effectiveBgAlpha = if (hasBgPhoto) 0.45f else (config.alpha.coerceIn(0, 255) / 255f)
        val bgAlphaCss = String.format(Locale.US, "%.2f", effectiveBgAlpha)
        val liveBody = injectLiveValues(context, config.html)


        val fullDoc = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=$w, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <style>
                $BUNDLED_FONT_CSS
                * { box-sizing: border-box; -webkit-font-smoothing: antialiased; animation: none !important; transition: none !important; }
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

                  var signalled = false;
                  function signalReady() {
                    if (signalled) return;
                    signalled = true;
                    requestAnimationFrame(function() {
                      requestAnimationFrame(function() {
                        if (window.AndroidBridge && window.AndroidBridge.onReady) {
                          window.AndroidBridge.onReady('$token');
                        }
                      });
                    });
                  }

                  setTimeout(signalReady, $fontWaitMs);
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

        val cacheKey = if (cacheable) {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(liveBody.toByteArray(Charsets.UTF_8))
            val liveHash = digest.joinToString("") { "%02x".format(it) }
            val bgStamp = if (hasBgPhoto && bgFile != null) {
                "${bgFile.length()}:${bgFile.lastModified()}"
            } else {
                "none"
            }
            val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val densityDpi = context.resources.displayMetrics.densityDpi
            "$w" + "x$h|$nightMask|$densityDpi|${config.alpha}|${config.radius}|${config.stylePreset}|$bgStamp|$liveHash"
        } else {
            null
        }

        return RenderTask(
            context,
            fullDoc,
            w,
            h,
            config,
            token,
            cacheKey,
            priority,
            timeoutMs,
            sequence,
            tag,
            onReady
        )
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
    private class RenderCallback(
        val tag: String?,
        val callback: (Bitmap) -> Unit
    )

    private class RenderTask(
        val context: Context,
        val doc: String,
        val w: Int,
        val h: Int,
        val config: WidgetConfig,
        val token: String,
        val cacheKey: String?,
        var priority: Int,
        val timeoutMs: Long,
        val sequence: Long,
        val tag: String?,
        onReady: (Bitmap) -> Unit
    ) {
        val callbacks: MutableList<RenderCallback> = mutableListOf(RenderCallback(tag, onReady))
        var visualFallback: Runnable? = null
        var captureRequested: Boolean = false
        var captureDone: Boolean = false
    }

    private val pendingTaskComparator = object : Comparator<RenderTask> {
        override fun compare(left: RenderTask, right: RenderTask): Int {
            if (left.priority != right.priority) {
                return right.priority.compareTo(left.priority)
            }
            return left.sequence.compareTo(right.sequence)
        }
    }

    private val renderCounter = java.util.concurrent.atomic.AtomicLong(0L)
    private val pendingTasks = PriorityQueue<RenderTask>(11, pendingTaskComparator)
    private val inFlightTasks = HashMap<String, RenderTask>()
    private var activeTask: RenderTask? = null
    private var sharedWebView: WebView? = null
    private var taskDelivered = false
    private var timeoutRunnable: Runnable? = null
    private val renderCache = LinkedHashMap<String, Bitmap>()
    private var renderCachePixels = 0L

    private const val PAGE_SETTLE_MS = 500L
    private const val FIRST_WEBVIEW_DELAY_MS = 450L
    private const val VISUAL_STATE_FALLBACK_MS = 250L
    private const val MAX_CACHE_ENTRIES = 24
    private const val MAX_CACHE_PIXELS = 14_000_000L

    private fun cachedBitmap(key: String): Bitmap? {
        val bmp = renderCache[key] ?: return null
        if (bmp.isRecycled) {
            renderCache.remove(key)
            renderCachePixels -= bmp.width.toLong() * bmp.height.toLong()
            if (renderCachePixels < 0L) renderCachePixels = 0L
            return null
        }
        return bmp
    }

    private fun storeCachedBitmap(key: String, bmp: Bitmap) {
        if (bmp.isRecycled) return
        renderCache.remove(key)?.let { old ->
            renderCachePixels -= old.width.toLong() * old.height.toLong()
        }
        renderCache[key] = bmp
        renderCachePixels += bmp.width.toLong() * bmp.height.toLong()
        while (renderCache.isNotEmpty() &&
            (renderCache.size > MAX_CACHE_ENTRIES || renderCachePixels > MAX_CACHE_PIXELS)
        ) {
            val eldest = renderCache.entries.first()
            renderCache.remove(eldest.key)
            renderCachePixels -= eldest.value.width.toLong() * eldest.value.height.toLong()
        }
        if (renderCachePixels < 0L) renderCachePixels = 0L
    }

    /** Main-thread only. Serves cache hits and coalesces duplicate in-flight work. */
    private fun enqueueTask(task: RenderTask) {
        val key = task.cacheKey
        if (key != null) {
            val cached = cachedBitmap(key)
            if (cached != null) {
                task.callbacks.forEach { entry ->
                    try { entry.callback(cached) } catch (_: Throwable) { }
                }
                return
            }

            val existing = inFlightTasks[key]
            if (existing != null && (existing === activeTask || pendingTasks.contains(existing))) {
                if (existing.priority < task.priority && pendingTasks.remove(existing)) {
                    existing.priority = task.priority
                    pendingTasks.add(existing)
                }
                existing.callbacks.addAll(task.callbacks)
                return
            }
            inFlightTasks[key] = task
        }

        pendingTasks.add(task)
        pumpQueue()
    }

    /**
     * Drops queued thumbnail callbacks for one rebuilt grid/variant strip.
     * Work already being prepared or rendered is allowed to finish, but stale
     * queued renders for detached ImageViews no longer consume the serial
     * WebView queue. Other tabs' thumbnails are untouched; if a coalesced task
     * also serves another tag, only this tag's callback is removed.
     */
    fun cancelPendingLowPriority(tag: String? = null) {
        mainHandler.post {
            val stale = mutableListOf<RenderTask>()
            pendingTasks.forEach { task ->
                if (task.priority <= PRIORITY_LOW) {
                    task.callbacks.removeAll { entry -> tag == null || entry.tag == tag }
                    if (task.callbacks.isEmpty()) stale.add(task)
                }
            }
            stale.forEach { task ->
                task.cacheKey?.let { key ->
                    if (inFlightTasks[key] === task) inFlightTasks.remove(key)
                }
                pendingTasks.remove(task)
            }
        }
    }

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
        val task = pendingTasks.poll() ?: return
        activeTask = task
        taskDelivered = false

        val existing = sharedWebView
        if (existing != null) {
            startTask(task, existing)
            return
        }

        // The very first WebView spins up the Chromium provider, which can block
        // the UI thread for a moment. Give the activity time to draw its first
        // frame before paying that cost.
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

        val timeout = Runnable { deliverCurrent(task.token) }
        timeoutRunnable = timeout
        mainHandler.postDelayed(timeout, task.timeoutMs)

        try {
            web.onResume()
        } catch (_: Throwable) {
        }

        try {
            web.loadDataWithBaseURL("file:///android_asset/", task.doc, "text/html", "UTF-8", null)
        } catch (_: Throwable) {
            deliverCurrent(task.token)
        }
    }

    /**
     * Marks the active page ready and asks WebView to tell us when its visual
     * state has been committed. Drawing before that commit is what can force a
     * long synchronous raster/blank frame on the UI thread. A short fallback
     * keeps detached/provider-rendered WebViews from ever stalling the queue.
     */
    private fun deliverCurrent(expectedToken: String?) {
        val task = activeTask ?: return
        if (expectedToken != null && expectedToken != task.token) return
        if (taskDelivered) return
        taskDelivered = true
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        requestCapture(task)
    }

    private fun requestCapture(task: RenderTask) {
        if (task.captureRequested) return
        task.captureRequested = true

        val fallback = Runnable { captureCurrent(task) }
        task.visualFallback = fallback
        mainHandler.postDelayed(fallback, VISUAL_STATE_FALLBACK_MS)

        val web = sharedWebView
        if (web == null) {
            captureCurrent(task)
            return
        }

        try {
            web.postVisualStateCallback(task.sequence, object : WebView.VisualStateCallback() {
                override fun onComplete(requestCode: Long) {
                    mainHandler.post { captureCurrent(task) }
                }
            })
        } catch (_: Throwable) {
            captureCurrent(task)
        }
    }

    /** Snapshots the committed page (main thread only). */
    private fun captureCurrent(task: RenderTask) {
        if (activeTask !== task || task.captureDone) return
        task.captureDone = true
        task.visualFallback?.let { mainHandler.removeCallbacks(it) }
        task.visualFallback = null

        val raw = try {
            Bitmap.createBitmap(task.w, task.h, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        try {
            sharedWebView?.draw(Canvas(raw))
        } catch (_: Throwable) {
        }
        try {
            // Stop timers/animations in the off-screen page between renders so
            // it cannot consume CPU while the UI is doing something else.
            sharedWebView?.onPause()
        } catch (_: Throwable) {
        }

        finishRender(task, raw)
    }

    private fun finishRender(task: RenderTask, raw: Bitmap) {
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
                if (activeTask !== task) return@post
                val key = task.cacheKey
                if (key != null) {
                    storeCachedBitmap(key, finalBmp)
                    if (inFlightTasks[key] === task) inFlightTasks.remove(key)
                }
                activeTask = null
                task.callbacks.forEach { entry ->
                    try { entry.callback(finalBmp) } catch (_: Throwable) { }
                }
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
        task.cacheKey?.let { key ->
            if (inFlightTasks[key] === task) inFlightTasks.remove(key)
        }
        if (activeTask === task) activeTask = null
        task.callbacks.forEach { entry ->
            try { entry.callback(bmp) } catch (_: Throwable) { }
        }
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

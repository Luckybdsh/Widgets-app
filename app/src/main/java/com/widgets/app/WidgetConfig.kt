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
import android.graphics.*
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.view.View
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
                width: 100%; height: 100%; background: #111114;
                display: flex; flex-direction: column; align-items: center; justify-content: center;
                font-family: sans-serif; color: #fff;
              }
              .time { font-size: 130px; font-weight: 800; letter-spacing: -4px; line-height: 1; }
              .meta { margin-top: 16px; font-size: 28px; color: #9CA3AF; font-weight: 600; }
            </style>
            <div class="wrap">
              <div class="time">{{TIME}}</div>
              <div class="meta">{{DATE}} • ⚡ {{BATTERY}}%</div>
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

    private fun getBatteryInfo(context: Context): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return Pair(pct, charging)
    }

    private fun getBluetoothInfo(context: Context): BtInfo {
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
        val (batteryPct, isCharging) = getBatteryInfo(context)
        val bt = getBluetoothInfo(context)
        val (ramUsed, ramTotal, ramPct) = getRamInfo(context)
        val (storageFree, storageTotal, storagePct) = getStorageInfo()
        val nextAlarm = getNextAlarm(context)

        val time12 = SimpleDateFormat("hh:mm", Locale.getDefault()).format(now)
        val time24 = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val hour = SimpleDateFormat("hh", Locale.getDefault()).format(now)
        val minute = SimpleDateFormat("mm", Locale.getDefault()).format(now)
        val ampm = SimpleDateFormat("a", Locale.getDefault()).format(now)
        val dateStr = SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(now)
        val dayStr = SimpleDateFormat("EEEE", Locale.getDefault()).format(now)
        val etaHrs = String.format(Locale.getDefault(), "%.1f", ((100 - batteryPct).coerceAtLeast(5)) / 40.0)
        val hourDeg = ((cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f) * 30f).toInt()
        val minDeg = (cal.get(Calendar.MINUTE) * 6f).toInt()
        val hour12NoPad = SimpleDateFormat("h", Locale.getDefault()).format(now)
        val hour24 = SimpleDateFormat("HH", Locale.getDefault()).format(now)
                val h1 = hour.getOrNull(0)?.toString() ?: "0"
        val h2 = hour.getOrNull(1)?.toString() ?: "0"
        val m1 = minute.getOrNull(0)?.toString() ?: "0"
        val m2 = minute.getOrNull(1)?.toString() ?: "0"
        val monthUpper = SimpleDateFormat("MMMM", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
        val dayNum = SimpleDateFormat("d", Locale.getDefault()).format(now)
        val yearStr = SimpleDateFormat("yyyy", Locale.getDefault()).format(now)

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
            .replace("{{DAY}}", dayStr, ignoreCase = true)
            .replace("{{BATTERY}}", batteryPct.toString(), ignoreCase = true)
            .replace("{{BATTERY_STATUS}}", if (isCharging) "Charging" else "Charged", ignoreCase = true)
            .replace("{{CHARGE_ETA}}", "$etaHrs hours", ignoreCase = true)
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
            .replace("{{MONTH}}", monthUpper, ignoreCase = true)
            .replace("{{DAY_NUM}}", dayNum, ignoreCase = true)
            .replace("{{YEAR}}", yearStr, ignoreCase = true)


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
        val w = if (targetW > 0) targetW.coerceIn(260, 840) else when (config.aspectRatio) {
            "square" -> 600
            "tall" -> 500
            else -> 800
        }
        val h = if (targetH > 0) targetH.coerceIn(200, 840) else when (config.aspectRatio) {
            "square" -> 600
            "tall" -> 700
            else -> 440
        }

        val hasBgPhoto = config.bgPhotoPath.isNotBlank() && File(config.bgPhotoPath).exists()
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
                * { box-sizing: border-box; }
                html, body {
                  width: ${w}px;
                  height: ${h}px;
                  margin: 0;
                  padding: 0;
                  overflow: hidden;
                  background: transparent;
                  font-family: -apple-system, BlinkMacSystemFont, Roboto, sans-serif;
                }
              </style>
            </head>
            <body>
              $liveBody
              <script>
                (function() {
                  var a = $bgAlphaCss;
                  if (a >= 0.99) return;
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
                  var first = document.body.firstElementChild;
                  if (first && first.tagName === 'STYLE') first = first.nextElementSibling;
                  if (!applyBgAlpha(first)) applyBgAlpha(document.body);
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
                    cacheMode = WebSettings.LOAD_DEFAULT
                    useWideViewPort = true
                    loadWithOverviewMode = false
                    textZoom = 100
                }

                webView.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
                )
                webView.layout(0, 0, w, h)

                var delivered = false
                fun snapBitmap() {
                    if (delivered) return
                    delivered = true
                    try {
                        val rawBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val rawCanvas = Canvas(rawBmp)
                        webView.draw(rawCanvas)

                        val finalBmp = applyFrameEffects(rawBmp, config)
                        rawBmp.recycle()
                        webView.destroy()
                        onReady(finalBmp)
                    } catch (_: Exception) {
                        onReady(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888))
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        mainHandler.postDelayed({ snapBitmap() }, 220L)
                    }
                }

                mainHandler.postDelayed({ snapBitmap() }, 2000L)
                webView.loadDataWithBaseURL("https://localhost/", fullDoc, "text/html", "UTF-8", null)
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
        val pad = 4f
        val rect = RectF(pad, pad, w - pad, h - pad)
        val r = config.radius.toFloat() * 1.8f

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

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (config.stylePreset == "neon") 6f else 3f
            color = when (config.stylePreset) {
                "neon" -> Color.parseColor("#38BDF8")
                "glass" -> Color.argb(140, 255, 255, 255)
                "orb" -> Color.argb(110, 168, 85, 247)
                else -> Color.TRANSPARENT
            }
        }
        if (borderPaint.color != Color.TRANSPARENT) {
            canvas.drawRoundRect(rect, r, r, borderPaint)
        }
        return out
    }
}

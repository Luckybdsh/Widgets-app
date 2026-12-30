package com.widgets.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Base64
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class WidgetCloneService : Service() {

    companion object {
        const val CHANNEL_ID = "widget_clone_channel"
        const val NOTIF_ID = 7001
        const val DONE_NOTIF_ID = 7002

        const val EXTRA_IMAGE_URI = "extra_image_uri"
        const val EXTRA_IS_REGENERATE = "extra_is_regenerate"

        const val ACTION_CLONE_STATUS = "com.widgets.app.ACTION_CLONE_STATUS"
        const val EXTRA_STATUS_STEP = "extra_status_step"   // "pass1", "pass2", "done", "error"
        const val EXTRA_STATUS_MSG = "extra_status_msg"

        fun startClone(context: Context, imageUri: Uri, isRegenerate: Boolean = false) {
            val intent = Intent(context, WidgetCloneService::class.java).apply {
                putExtra(EXTRA_IMAGE_URI, imageUri.toString())
                putExtra(EXTRA_IS_REGENERATE, isRegenerate)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val uriString = intent?.getStringExtra(EXTRA_IMAGE_URI)
        val isRegenerate = intent?.getBooleanExtra(EXTRA_IS_REGENERATE, false) ?: false

        if (uriString.isNullOrBlank()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val initialNotif = buildNotification("Step 1/2: Analyzing widget...", "Cloning runs safely in the background", indeterminate = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, initialNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, initialNotif)
        }

        thread {
            runClonePipeline(Uri.parse(uriString), isRegenerate)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }

        return START_NOT_STICKY
    }

    private fun runClonePipeline(uri: Uri, isRegenerate: Boolean) {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            broadcastStatus("error", "API key missing in GitHub Secrets.")
            showFinishedNotification("Clone Failed", "API key missing in GitHub Secrets.")
            return
        }

        try {
            broadcastStatus("pass1", "Reading style, transparency & typography...")
            updateNotification("Step 1/2: Building Base Widget", "You can safely leave the app")

            val refBase64 = uriToBase64(uri)
            val retryNote = if (isRegenerate) {
                "\nRETRY: Pay extra attention to whether the widget is transparent/floating vs boxed, exact font personality, stroke/outline thickness, vertical fade masks, and digit overlap."
            } else ""

            val pass1Instruction = """
                You are a pixel-accurate mobile widget & lock-screen clock reverse-engineer. Recreate the attached widget/clock photo as faithfully as possible using HTML + CSS + inline SVG.
                Return ONLY raw JSON (no markdown) with these exact keys:
                "aspectRatio": "square" (600x600) if ~1:1, "tall" (500x700) if portrait, or "wide" (800x440) if landscape,
                "radius": integer 0-90 matching the widget card corner roundness (use 0 if floating with transparent background),
                "quickAction": default fallback action ("clock"|"weather"|"battery"|"bluetooth"|"calendar"|"music"|"wifi"|"torch"|"sound"|"settings"|""),
                "hotspots": array of {"action": string, "x": 0-100, "y": 0-100, "w": 1-100, "h": 1-100} giving the exact percentage bounding box of each distinct feature area,
                "html": HTML snippet with optional <link> for Google Fonts + <style> + a single root <div style="width:100%;height:100%;..."> (no <html>, <head>, or <body> tags).

                CRITICAL ACCURACY RULES:
                1. FLOATING TRANSPARENT vs BOXED CARD:
                   - Inspect whether the widget has an actual card container OR floats directly over a phone wallpaper (like iOS/Android lock-screen clocks).
                   - If it FLOATS directly over wallpaper with NO card box: set `background: transparent;` on the root div and `"radius": 0`. NEVER paint the wallpaper's color as a solid rectangle behind floating text!
                   - If it IS a boxed widget card: make the root div fill 100% width and 100% height edge-to-edge with zero outer margin and ignore any wallpaper outside the card.
                2. TYPOGRAPHY (MATCH THE EXACT FONT PERSONALITY):
                   - Offline local fonts always available: 'Plus Jakarta Sans', 'Inter', 'Bebas Neue', 'DotGothic16', 'Space Grotesk', 'JetBrains Mono', 'Playfair Display'.
                   - If the reference uses a specialty display font NOT in that list (e.g., puffy bubble digits, ultra-tall condensed, retro pixel, script, chunky rounded), include a Google Fonts `<link href="https://fonts.googleapis.com/css2?family=...&display=swap" rel="stylesheet">` at the top of `html`.
                   - Examples: Puffy/Bubble clocks -> 'Modak' or 'Titan One' or 'Rubik Bubbles' or 'Fredoka:wght@700'; Ultra-tall condensed -> 'Six Caps' or 'Bebas Neue' or 'Anton'; Retro -> 'Silkscreen'.
                3. STYLIZED / ARTISTIC CLOCK TECHNIQUES:
                   - PUFFY / OVERLAPPING / OUTLINED BUBBLE DIGITS (e.g., 2x2 stacked digits): NEVER put normal numbers inside rounded square boxes! Render HUGE individual digits using `{{H1}}`, `{{H2}}`, `{{M1}}`, `{{M2}}` inside an inline `<svg viewBox="0 0 600 600">` with `<text paint-order="stroke fill" stroke="..." stroke-width="..." stroke-linejoin="round">` (or CSS `-webkit-text-stroke`) so the actual letterforms have fat rounded shapes, clean outlines, alternating fills, and subtle overlap.
                   - HOLLOW / OUTLINED / TALL STRETCHED CLOCKS: Use `fill="none"` with crisp `stroke` in SVG `<text>` (or `color: transparent; -webkit-text-stroke: 3px rgba(255,255,255,0.9);`) and stretch vertically with `transform: scaleY(...)` to fill 85-95% of the canvas width and height.
                   - FADING / GRADIENT-MASKED TEXT: If digits fade smoothly at the bottom into the wallpaper, apply `-webkit-mask-image: linear-gradient(to bottom, rgba(0,0,0,1) 45%, rgba(0,0,0,0.05) 100%); mask-image: linear-gradient(to bottom, rgba(0,0,0,1) 45%, rgba(0,0,0,0.05) 100%);` (or an SVG `<linearGradient>` stroke).
                4. LIVE PLACEHOLDERS (use ONLY these exact tokens, never invent new ones):
                   - Time: {{TIME}}, {{TIME_24}}, {{HOUR}}, {{MINUTE}}, {{AMPM}}, {{NEXT_ALARM}}
                   - Individual Clock Digits: {{H1}}, {{H2}}, {{M1}}, {{M2}}
                   - Date: {{DATE}}, {{DAY}}, {{DAY_SHORT}}, {{MONTH}}, {{MONTH_SHORT}}, {{DAY_NUM}}, {{YEAR}}, {{GREETING}}
                   - Battery: {{BATTERY}}, {{BATTERY_STATUS}}, {{CHARGE_ETA}}
                   - Bluetooth: {{BT_NAME}}, {{BT_BATTERY}}
                   - System: {{RAM_USED}}, {{RAM_TOTAL}}, {{RAM_PCT}}, {{STORAGE_FREE}}, {{STORAGE_TOTAL}}, {{STORAGE_PCT}}
                   - Analog Clock Hands: rotate({{HOUR_DEG}}deg) and rotate({{MIN_DEG}}deg)
                5. VECTOR CRAFT: Draw icons, dials, arcs, weather glyphs, and progress gauges as crisp inline <svg>. No external image URLs (only Google Fonts CSS links are allowed).$retryNote
            """.trimIndent()

            val pass1Parts = JSONArray()
                .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", refBase64)))
                .put(JSONObject().put("text", pass1Instruction))

            val pass1Payload = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", pass1Parts)))
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", if (isRegenerate) 0.25 else 0.1)
                        .put("responseMimeType", "application/json")
                )

            val pass1Raw = callGeminiWithRetry(apiKey, pass1Payload)
            val pass1Config = WidgetPrefs.fromJson(JSONObject(pass1Raw)).copy(id = UUID.randomUUID().toString())

            WidgetPrefs.save(this, pass1Config)
            broadcastStatus("pass2", "Comparing preview vs reference photo & polishing...")
            updateNotification("Step 2/2: Deep Visual Polish", "Fixing transparency, fonts & proportions...")

            var finalConfig = pass1Config
            try {
                val renderedBmp = renderConfigSync(pass1Config)
                if (renderedBmp != null) {
                    val renderedBase64 = bitmapToPngBase64(renderedBmp, maxDim = 800)
                    renderedBmp.recycle()

                    val pass2Instruction = """
                        You are performing a strict pixel-level visual QA audit.
                        IMAGE 1 is the target reference widget/clock photo.
                        IMAGE 2 is the current PNG preview rendered from the HTML/SVG below.

                        CURRENT CONFIG:
                        aspectRatio: "${pass1Config.aspectRatio}"
                        radius: ${pass1Config.radius}
                        quickAction: "${pass1Config.quickAction}"
                        hotspots: ${WidgetPrefs.toJson(pass1Config).optJSONArray("hotspots")}
                        html:
                        ${pass1Config.html}

                        Return ONLY raw JSON (no markdown) with these exact keys IN THIS ORDER:
                        1. "visualDiff": an array of 4 to 6 specific visual differences where IMAGE 2 fails to match IMAGE 1. Explicitly check:
                           - Did IMAGE 2 add an unwanted solid background rectangle behind a transparent floating clock?
                           - Did IMAGE 2 turn puffy/outlined digits into plain boxes/tiles instead of actual styled letterforms?
                           - Does the font weight, width/height stretch, outline stroke, overlap, or bottom fade-out mask match IMAGE 1?
                           - Do the digits fill the same proportion of the canvas as IMAGE 1?
                        2. "aspectRatio": corrected "square" | "tall" | "wide"
                        3. "radius": corrected integer 0-90 (0 for transparent floating widgets)
                        4. "quickAction": corrected fallback action string
                        5. "hotspots": array of {"action": string, "x": 0-100, "y": 0-100, "w": 1-100, "h": 1-100}
                        6. "html": completely rewritten/fixed HTML (with Google Fonts <link> if needed + <style> + single root <div style="width:100%;height:100%;...">) that resolves EVERY SINGLE item in "visualDiff".

                        Do NOT return the same HTML unchanged. Keep all live placeholders intact. No external image URLs (only Google Fonts CSS links allowed).
                    """.trimIndent()

                    val pass2Parts = JSONArray()
                        .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", refBase64)))
                        .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/png").put("data", renderedBase64)))
                        .put(JSONObject().put("text", pass2Instruction))

                    val pass2Payload = JSONObject()
                        .put("contents", JSONArray().put(JSONObject().put("parts", pass2Parts)))
                        .put(
                            "generationConfig",
                            JSONObject()
                                .put("temperature", 0.1)
                                .put("responseMimeType", "application/json")
                        )

                    val pass2Raw = callGeminiWithRetry(apiKey, pass2Payload)
                    finalConfig = WidgetPrefs.fromJson(JSONObject(pass2Raw)).copy(id = pass1Config.id)
                }
            } catch (_: Exception) {
                finalConfig = pass1Config
            }

            WidgetPrefs.save(this, finalConfig)
            WidgetPrefs.addToLibrary(this, finalConfig)

            broadcastStatus("done", "Cloned & saved to Library!")
            showFinishedNotification("Widget Clone Ready!", "Tap to open your polished widget in Studio")
        } catch (e: Exception) {
            broadcastStatus("error", e.message ?: "Unknown clone error")
            showFinishedNotification("Clone Failed", e.message ?: "Something went wrong")
        }
    }

    private fun extractCleanJson(raw: String): String {
        val cleaned = raw.replace("```json", "", ignoreCase = true).replace("```", "").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        return if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
    }

    private fun callGeminiWithRetry(apiKey: String, payload: JSONObject): String {
        val models = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-2.5-flash")
        var lastError = "Unknown error"

        for (model in models) {
            for (attempt in 1..2) {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 20000
                    readTimeout = 60000
                    doOutput = true
                }
                try {
                    OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val responseText = stream?.bufferedReader()?.readText() ?: ""

                    if (code in 200..299) {
                        val raw = JSONObject(responseText)
                            .getJSONArray("candidates").getJSONObject(0)
                            .getJSONObject("content").getJSONArray("parts")
                            .getJSONObject(0).getString("text")
                        return extractCleanJson(raw)
                    }
                    lastError = "HTTP $code: $responseText"
                    if (code == 503 || code == 429) Thread.sleep(1500L * attempt) else break
                } catch (e: Exception) {
                    lastError = e.message ?: "Network timeout"
                    break
                } finally {
                    conn.disconnect()
                }
            }
        }
        throw Exception(lastError)
    }

    private fun bitmapToBase64(bitmap: Bitmap, maxDim: Int, quality: Int): String {
        val scale = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height, 1f)
        val resized = if (scale < 1f) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
        } else bitmap
        val out = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (resized !== bitmap) resized.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun bitmapToPngBase64(bitmap: Bitmap, maxDim: Int): String {
        val scale = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height, 1f)
        val resized = if (scale < 1f) {
            Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
        } else bitmap
        val out = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.PNG, 100, out)
        if (resized !== bitmap) resized.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun uriToBase64(uri: Uri): String {
        val input = contentResolver.openInputStream(uri) ?: throw Exception("Cannot read image")
        val original = BitmapFactory.decodeStream(input) ?: throw Exception("Invalid image")
        input.close()
        val encoded = bitmapToBase64(original, maxDim = 1024, quality = 92)
        original.recycle()
        return encoded
    }

    private fun renderConfigSync(config: WidgetConfig): Bitmap? {
        val latch = CountDownLatch(1)
        var result: Bitmap? = null
        HtmlWidgetRenderer.renderToBitmap(this, config, cacheable = false) { bmp ->
            result = bmp
            latch.countDown()
        }
        latch.await(10, TimeUnit.SECONDS)
        return result
    }

    private fun broadcastStatus(step: String, message: String) {
        val intent = Intent(ACTION_CLONE_STATUS).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATUS_STEP, step)
            putExtra(EXTRA_STATUS_MSG, message)
        }
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Widget Cloning", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, text: String, indeterminate: Boolean): android.app.Notification {
        val openAppIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(0, 0, indeterminate)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .build()
    }

    private fun updateNotification(title: String, text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(title, text, true))
    }

    private fun showFinishedNotification(title: String, text: String) {
        val openAppIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()
        getSystemService(NotificationManager::class.java).notify(DONE_NOTIF_ID, notif)
    }
}

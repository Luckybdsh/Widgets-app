package com.widgets.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class WidgetGenerateService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prompt = intent?.getStringExtra(EXTRA_PROMPT)?.trim().orEmpty()
        val aspect = intent?.getStringExtra(EXTRA_ASPECT)?.trim().orEmpty().ifBlank { "wide" }

        if (prompt.isEmpty()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val progressNotif = buildNotification(
            title = "Designing 3 widgets…",
            text = "Running in background — we'll notify you when ready.",
            ongoing = true
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID_PROGRESS, progressNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID_PROGRESS, progressNotif)
        }

        isRunning.set(true)
        sendStatus("progress", "Crafting layouts & tap zones…")

        thread {
            try {
                val apiKey = BuildConfig.GEMINI_API_KEY.trim()
                if (apiKey.isEmpty()) throw Exception("API key missing in GitHub Secrets.")

                val designs = WidgetDesigner.design(applicationContext, prompt, aspect) { payload ->
                    callGeminiWithRetry(
                        apiKey = apiKey,
                        payload = payload,
                        expectArray = payload.toString().contains("JSON array")
                    )
                }

                if (designs.isEmpty()) throw Exception("AI returned no designs.")

                savePendingDesigns(applicationContext, designs)
                WidgetPrefs.save(applicationContext, designs[0])

                isRunning.set(false)
                sendStatus("done", "3 widgets ready!")
                showDoneNotification("Your 3 AI widgets are ready!", "Tap to preview and place on your Home Screen.")
            } catch (e: Exception) {
                isRunning.set(false)
                val msg = e.message ?: "Generation failed"
                sendStatus("error", msg)
                showDoneNotification("Widget generation failed", msg)
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    private fun sendStatus(step: String, msg: String) {
        val intent = Intent(ACTION_GENERATE_STATUS).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATUS_STEP, step)
            putExtra(EXTRA_STATUS_MSG, msg)
        }
        sendBroadcast(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                "AI Widget Generation",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, text: String, ongoing: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this, 202, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_ws_sparkles)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(pi)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
    }

    private fun showDoneNotification(title: String, text: String) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIF_ID_DONE, buildNotification(title, text, ongoing = false))
        } catch (_: Exception) {}
    }

    private fun extractCleanJson(raw: String, expectArray: Boolean): String {
        val cleaned = raw
            .replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val openChar = if (expectArray) '[' else '{'
        val closeChar = if (expectArray) ']' else '}'
        val start = cleaned.indexOf(openChar)
        val end = cleaned.lastIndexOf(closeChar)
        return if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
    }

    private fun callGeminiWithRetry(
        apiKey: String,
        payload: JSONObject,
        expectArray: Boolean = false,
        models: List<String> = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")
    ): String {
        var lastError = "Unknown error"
        for (model in models) {
            for (attempt in 1..2) {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 20000
                    readTimeout = 120000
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
                        return extractCleanJson(raw, expectArray)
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

    companion object {
        const val ACTION_GENERATE_STATUS = "com.widgets.app.ACTION_GENERATE_STATUS"
        const val EXTRA_STATUS_STEP = "extra_gen_step"
        const val EXTRA_STATUS_MSG = "extra_gen_msg"

        private const val EXTRA_PROMPT = "extra_gen_prompt"
        private const val EXTRA_ASPECT = "extra_gen_aspect"
        private const val CHANNEL_ID = "widget_generate_channel"
        private const val NOTIF_ID_PROGRESS = 401
        private const val NOTIF_ID_DONE = 402
        private const val PREF_NAME = "widget_gen_service_prefs"
        private const val KEY_PENDING_DESIGNS = "pending_designs_json"

        val isRunning = AtomicBoolean(false)

        fun startGenerate(context: Context, prompt: String, aspect: String) {
            val intent = Intent(context, WidgetGenerateService::class.java).apply {
                putExtra(EXTRA_PROMPT, prompt)
                putExtra(EXTRA_ASPECT, aspect)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        private fun savePendingDesigns(context: Context, designs: List<WidgetConfig>) {
            val arr = JSONArray()
            for (cfg in designs) arr.put(WidgetPrefs.toJson(cfg))
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_PENDING_DESIGNS, arr.toString()).apply()
        }

        fun consumePendingDesigns(context: Context): List<WidgetConfig>? {
            val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_PENDING_DESIGNS, null) ?: return null
            prefs.edit().remove(KEY_PENDING_DESIGNS).apply()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).map { WidgetPrefs.fromJson(arr.getJSONObject(it)) }
            } catch (_: Exception) {
                null
            }
        }
    }
}

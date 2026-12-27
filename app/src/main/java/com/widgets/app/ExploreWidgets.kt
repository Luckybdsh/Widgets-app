package com.widgets.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

object ExploreWidgets {

    private const val REMOTE_CONFIG_URL =
        "https://raw.githubusercontent.com/Luckybdsh/Widgets-app/main/explore.json"

    @Volatile
    private var cachedWidgets: List<WidgetConfig>? = null

    @Volatile
    var lastError: String = ""

    fun clearCache() {
        cachedWidgets = null
        lastError = ""
    }

    private fun fetchRemoteCodes(): List<String> {
        val codes = mutableListOf<String>()
        val url = URL("$REMOTE_CONFIG_URL?t=${System.currentTimeMillis() / 10000L}")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("User-Agent", "WidgetsAI-Android/1.0")
            connectTimeout = 10000
            readTimeout = 10000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                lastError = "explore.json HTTP $code"
                return emptyList()
            }
            val body = conn.inputStream.bufferedReader().readText().trim()
            val arr = JSONObject(body).optJSONArray("codes")
            if (arr == null) {
                lastError = "explore.json missing \"codes\" array"
                return emptyList()
            }
            for (i in 0 until arr.length()) {
                val c = arr.optString(i, "").trim()
                if (c.isNotBlank()) codes.add(c)
            }
        } catch (e: Exception) {
            lastError = "explore.json error: ${e.message}"
        } finally {
            conn.disconnect()
        }
        return codes
    }

    fun fetchAll(forceRefresh: Boolean = false, onResult: (List<WidgetConfig>) -> Unit) {
        if (!forceRefresh && cachedWidgets != null) {
            onResult(cachedWidgets!!)
            return
        }

        lastError = ""
        thread {
            val remoteCodes = fetchRemoteCodes()
            val loaded = mutableListOf<WidgetConfig>()

            for (rawCode in remoteCodes) {
                val cleanId = rawCode
                    .substringAfterLast("/")
                    .replace("WGT-", "", ignoreCase = true)
                    .replace("LIB-", "", ignoreCase = true)
                    .trim()

                if (cleanId.isBlank()) continue

                try {
                    val url = URL("https://api.pastes.dev/$cleanId")
                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", "WidgetsAI-Android/1.0")
                        connectTimeout = 10000
                        readTimeout = 10000
                    }

                    val respCode = conn.responseCode
                    if (respCode in 200..299) {
                        val body = conn.inputStream.bufferedReader().readText().trim()
                        val obj = JSONObject(body)

                        if (obj.optString("type") == "library_backup" || obj.has("widgets")) {
                            val arr = obj.getJSONArray("widgets")
                            for (i in 0 until arr.length()) {
                                val cfg = WidgetPrefs.fromJson(arr.getJSONObject(i)).copy(
                                    id = UUID.randomUUID().toString(),
                                    bgPhotoPath = ""
                                )
                                loaded.add(cfg)
                            }
                        } else {
                            val cfg = WidgetPrefs.fromJson(obj).copy(
                                id = UUID.randomUUID().toString(),
                                bgPhotoPath = ""
                            )
                            loaded.add(cfg)
                        }
                    } else {
                        lastError = "Code $rawCode HTTP $respCode"
                    }
                    conn.disconnect()
                } catch (e: Exception) {
                    lastError = "Code $rawCode error: ${e.message}"
                }
            }

            if (loaded.isNotEmpty()) {
                cachedWidgets = loaded
            }
            onResult(loaded)
        }
    }
}

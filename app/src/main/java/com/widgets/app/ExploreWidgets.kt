package com.widgets.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

object ExploreWidgets {

    // Live GitHub raw URL — editing explore.json on GitHub updates all users instantly
    private const val REMOTE_CONFIG_URL =
        "https://raw.githubusercontent.com/Luckybdsh/Widgets-app/main/explore.json"

    @Volatile
    private var cachedWidgets: List<WidgetConfig>? = null

    fun clearCache() {
        cachedWidgets = null
    }

    private fun fetchRemoteCodes(): List<String> {
        val codes = mutableListOf<String>()
        try {
            // Cache-buster query param ensures users get fresh edits right away
            val url = URL("$REMOTE_CONFIG_URL?t=${System.currentTimeMillis() / 60000L}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "WidgetsAI-Android/1.0")
                connectTimeout = 10000
                readTimeout = 10000
            }
            if (conn.responseCode in 200..299) {
                val body = conn.inputStream.bufferedReader().readText().trim()
                val arr = JSONObject(body).optJSONArray("codes")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val code = arr.optString(i, "").trim()
                        if (code.isNotBlank()) codes.add(code)
                    }
                }
            }
            conn.disconnect()
        } catch (_: Exception) {}
        return codes
    }

    fun fetchAll(forceRefresh: Boolean = false, onResult: (List<WidgetConfig>) -> Unit) {
        if (!forceRefresh && cachedWidgets != null) {
            onResult(cachedWidgets!!)
            return
        }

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

                    if (conn.responseCode in 200..299) {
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
                    }
                    conn.disconnect()
                } catch (_: Exception) {}
            }

            if (loaded.isNotEmpty()) {
                cachedWidgets = loaded
            }
            onResult(loaded)
        }
    }
}

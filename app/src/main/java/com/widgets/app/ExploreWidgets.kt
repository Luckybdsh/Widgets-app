package com.widgets.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

object ExploreWidgets {

    /**
     * 👇 PASTE YOUR WIDGET IMPORT CODES HERE 👇
     * Supports:
     *  - Single widget codes: "WGT-xxxxxx"
     *  - Full library backup codes: "LIB-xxxxxx" (adds ALL widgets inside that backup)
     */
    val EXPLORE_IMPORT_CODES = listOf(
        // "WGT-abc1234",
        // "LIB-xyz9876"
    )

    @Volatile
    private var cachedWidgets: List<WidgetConfig>? = null

    fun clearCache() {
        cachedWidgets = null
    }

    fun fetchAll(forceRefresh: Boolean = false, onResult: (List<WidgetConfig>) -> Unit) {
        if (!forceRefresh && cachedWidgets != null) {
            onResult(cachedWidgets!!)
            return
        }

        if (EXPLORE_IMPORT_CODES.isEmpty()) {
            onResult(emptyList())
            return
        }

        thread {
            val loaded = mutableListOf<WidgetConfig>()
            for (rawCode in EXPLORE_IMPORT_CODES) {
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
                } catch (_: Exception) {
                    // Skip broken/offline code without crashing the rest
                }
            }

            if (loaded.isNotEmpty()) {
                cachedWidgets = loaded
            }
            onResult(loaded)
        }
    }
}

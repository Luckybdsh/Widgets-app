package com.widgets.app

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.concurrent.thread

object ExploreWidgets {

    // NOTE: this repository's default branch is `Res` (there is no `main`
    // branch), so the feed must be fetched from HEAD/the default branch.
    // The previous hard-coded `/main/explore.json` URL returned HTTP 404,
    // which left the Explore tab empty.
    private val REMOTE_CONFIG_URLS = listOf(
        "https://raw.githubusercontent.com/Luckybdsh/Widgets-app/HEAD/explore.json",
        "https://raw.githubusercontent.com/Luckybdsh/Widgets-app/Res/explore.json"
    )

    private const val BUNDLED_CONFIG_ASSET = "explore.json"

    @Volatile
    private var cachedWidgets: List<WidgetConfig>? = null

    @Volatile
    var lastError: String = ""

    fun clearCache() {
        cachedWidgets = null
        lastError = ""
    }

    private fun parseCodes(body: String, sourceLabel: String): List<String> {
        val arr = JSONObject(body).optJSONArray("codes")
        if (arr == null) {
            lastError = "$sourceLabel missing \"codes\" array"
            return emptyList()
        }

        val codes = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val c = arr.optString(i, "").trim()
            if (c.isNotBlank()) codes.add(c)
        }
        return codes
    }

    private fun fetchCodesFromUrl(baseUrl: String): List<String> {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("$baseUrl?t=${System.currentTimeMillis()}")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("User-Agent", "WidgetsAI-Android/1.0")
                connectTimeout = 10000
                readTimeout = 10000
            }

            val code = conn.responseCode
            if (code !in 200..299) {
                lastError = "explore.json HTTP $code"
                emptyList()
            } else {
                parseCodes(
                    conn.inputStream.bufferedReader().readText().trim(),
                    "explore.json"
                )
            }
        } catch (e: Exception) {
            lastError = "explore.json error: ${e.message}"
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchBundledCodes(context: Context): List<String> {
        return try {
            val body = context.assets.open(BUNDLED_CONFIG_ASSET)
                .bufferedReader()
                .use { it.readText() }
                .trim()
            parseCodes(body, "Bundled explore.json").also { codes ->
                if (codes.isNotEmpty()) lastError = ""
            }
        } catch (e: Exception) {
            lastError = "Bundled explore.json error: ${e.message}"
            emptyList()
        }
    }

    private fun fetchExploreCodes(context: Context): List<String> {
        for (url in REMOTE_CONFIG_URLS) {
            val codes = fetchCodesFromUrl(url)
            if (codes.isNotEmpty()) return codes
        }

        val bundledCodes = fetchBundledCodes(context)
        if (bundledCodes.isNotEmpty()) return bundledCodes

        return emptyList()
    }

    fun fetchAll(
        context: Context,
        forceRefresh: Boolean = false,
        onResult: (List<WidgetConfig>) -> Unit
    ) {
        if (!forceRefresh && cachedWidgets != null) {
            onResult(cachedWidgets!!)
            return
        }

        val appContext = context.applicationContext
        lastError = ""
        thread {
            val loaded = mutableListOf<WidgetConfig>()

            try {
                val remoteCodes = fetchExploreCodes(appContext)

                for (rawCode in remoteCodes) {
                    val cleanId = rawCode
                        .substringAfterLast("/")
                        .replace("WGT-", "", ignoreCase = true)
                        .replace("LIB-", "", ignoreCase = true)
                        .trim()

                    if (cleanId.isBlank()) continue

                    var conn: HttpURLConnection? = null
                    try {
                        val url = URL("https://api.pastes.dev/$cleanId")
                        conn = (url.openConnection() as HttpURLConnection).apply {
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
                    } catch (e: Exception) {
                        lastError = "Code $rawCode error: ${e.message}"
                    } finally {
                        conn?.disconnect()
                    }
                }
            } catch (e: Exception) {
                if (lastError.isBlank()) {
                    lastError = "Explore widgets error: ${e.message}"
                }
            }

            if (loaded.isNotEmpty()) {
                cachedWidgets = loaded
            }
            onResult(loaded)
        }
    }
}

package com.widgets.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * Sandboxed dynamic renderer for AI-generated interactive micro-utilities and mini-games.
 * - Blocks all network access, file access, DOM storage, popups, and URL navigation.
 * - Exposes a minimal scoped `window.WidgetBridge` for persistent state and theme tokens.
 * - Isolates runtime errors with a native fallback card so malformed widgets never crash the host app.
 */
class SandboxedWidgetView(
    context: Context,
    private val appWidgetId: Int = -1,
    private val onStatePersisted: (WidgetConfig) -> Unit = {}
) : FrameLayout(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentConfig: WidgetConfig? = null
    private var webView: WebView? = null
    private val errorOverlay: LinearLayout
    private val errorDetailTv: TextView

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    init {
        clipToOutline = true

        errorOverlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(16), dp(18), dp(16))
            setBackgroundColor(Color.parseColor("#FFFFFF"))
            visibility = View.GONE
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        val errTitle = TextView(context).apply {
            text = "Widget paused due to an error"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }

        errorDetailTv = TextView(context).apply {
            text = ""
            setTextColor(Color.parseColor("#64748B"))
            textSize = 11.5f
            gravity = Gravity.CENTER
            maxLines = 3
            setPadding(0, dp(4), 0, dp(12))
        }

        val btnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnRetry = TextView(context).apply {
            text = "Retry"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#1D4ED8"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(8) }
            setOnClickListener { currentConfig?.let { loadConfig(it) } }
        }

        val btnReset = TextView(context).apply {
            text = "Reset State"
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#F1F5F9"))
            }
            setOnClickListener {
                currentConfig?.let { cfg ->
                    val cleared = WidgetPrefs.persistConfigMutation(context, cfg.copy(widgetStateJson = "{}"), appWidgetId)
                    onStatePersisted(cleared)
                    loadConfig(cleared)
                }
            }
        }

        btnRow.addView(btnRetry)
        btnRow.addView(btnReset)
        errorOverlay.addView(errTitle)
        errorOverlay.addView(errorDetailTv)
        errorOverlay.addView(btnRow)
        addView(errorOverlay)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun loadConfig(config: WidgetConfig) {
        currentConfig = config
        errorOverlay.visibility = View.GONE

        val cornerPx = dp((config.radius / 2).coerceIn(12, 28)).toFloat()
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerPx)
            }
        }
        invalidateOutline()

        destroyWebView()

        val wv = WebView(context).apply {
            setBackgroundColor(Color.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            settings.apply {
                javaScriptEnabled = true
                // Strict sandbox: no network, no file/content access, no DOM storage, no popups
                blockNetworkLoads = true
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                domStorageEnabled = false
                databaseEnabled = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                setGeolocationEnabled(false)
                cacheMode = WebSettings.LOAD_NO_CACHE
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                textZoom = 100
            }
        }

        wv.addJavascriptInterface(WidgetHostBridge(config.id), "WidgetHostBridge")

        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                showError("Renderer restarted unexpectedly.")
                return true
            }
        }

        wv.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(msg: ConsoleMessage?): Boolean {
                if (msg?.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    val text = msg.message().orEmpty()
                    if (text.contains("SyntaxError") || text.contains("ReferenceError") || text.contains("TypeError")) {
                        showError(text)
                    }
                }
                return true
            }
        }

        webView = wv
        addView(wv, 0)

        val doc = buildSandboxedDocument(config)
        wv.loadDataWithBaseURL("https://widget.local/", doc, "text/html", "UTF-8", null)
    }

    private fun buildSandboxedDocument(config: WidgetConfig): String {
        val palette = HtmlWidgetRenderer.getDynamicPalette(context)
        val savedState = WidgetPrefs.loadSavedState(context, config.id, config.widgetStateJson)
        val safeStateLiteral = JSONObject.quote(savedState)
        val bodyHtml = HtmlWidgetRenderer.injectLiveValues(context, config.html)

        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data:;" />
              <style>
                :root {
                  --w-accent: ${palette.accent};
                  --w-surface: ${palette.surface};
                  --w-on-surface: ${palette.onSurface};
                  --w-surface-variant: ${palette.surfaceVariant};
                  --w-radius: ${config.radius}px;
                }
                * { box-sizing: border-box; -webkit-tap-highlight-color: transparent; user-select: none; }
                html, body {
                  width: 100%; height: 100%; margin: 0; padding: 0;
                  overflow: hidden; background: var(--w-surface); color: var(--w-on-surface);
                  font-family: -apple-system, BlinkMacSystemFont, 'Roboto', 'Segoe UI', sans-serif;
                }
                input, textarea { user-select: text; }
                #widget-root { width: 100%; height: 100%; overflow: hidden; position: relative; }
              </style>
              <script>
                (function() {
                  var __state = {};
                  try { __state = JSON.parse($safeStateLiteral) || {}; } catch(e) { __state = {}; }
                  var __theme = {
                    accent: "${palette.accent}",
                    surface: "${palette.surface}",
                    onSurface: "${palette.onSurface}",
                    surfaceVariant: "${palette.surfaceVariant}",
                    isDark: ${palette.isDark}
                  };
                  function persist() {
                    try {
                      if (window.WidgetHostBridge && window.WidgetHostBridge.saveState) {
                        window.WidgetHostBridge.saveState(JSON.stringify(__state));
                      }
                    } catch(e) {}
                  }
                  window.WidgetBridge = {
                    getState: function(defaults) {
                      return Object.assign({}, defaults || {}, __state);
                    },
                    setState: function(patch) {
                      __state = Object.assign({}, __state, patch || {});
                      persist();
                      return __state;
                    },
                    resetState: function(defaults) {
                      __state = Object.assign({}, defaults || {});
                      persist();
                      return __state;
                    },
                    getTheme: function() { return __theme; }
                  };
                  window.onerror = function(msg) {
                    if (window.WidgetHostBridge && window.WidgetHostBridge.reportError) {
                      window.WidgetHostBridge.reportError(String(msg || "Runtime error"));
                    }
                    return true;
                  };
                  window.addEventListener('unhandledrejection', function(ev) {
                    if (window.WidgetHostBridge && window.WidgetHostBridge.reportError) {
                      window.WidgetHostBridge.reportError(String((ev && ev.reason) || "Unhandled error"));
                    }
                  });
                })();
              </script>
            </head>
            <body>
              <div id="widget-root">$bodyHtml</div>
            </body>
            </html>
        """.trimIndent()
    }

    private inner class WidgetHostBridge(private val expectedId: String) {
        @JavascriptInterface
        fun saveState(json: String) {
            if (json.length > 32_768) return
            try {
                // Validate JSON before saving
                val normalized = JSONObject(json).toString()
                mainHandler.post {
                    val cfg = currentConfig ?: return@post
                    if (cfg.id != expectedId) return@post
                    val updated = WidgetPrefs.persistConfigMutation(
                        context,
                        cfg.copy(widgetStateJson = normalized),
                        appWidgetId
                    )
                    currentConfig = updated
                    onStatePersisted(updated)
                }
            } catch (_: Exception) {}
        }

        @JavascriptInterface
        fun reportError(message: String) {
            mainHandler.post { showError(message) }
        }
    }

    private fun showError(detail: String) {
        webView?.visibility = View.GONE
        errorDetailTv.text = detail.take(140)
        errorOverlay.visibility = View.VISIBLE
    }

    fun destroyWebView() {
        webView?.let { wv ->
            removeView(wv)
            wv.removeJavascriptInterface("WidgetHostBridge")
            wv.stopLoading()
            wv.destroy()
        }
        webView = null
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        destroyWebView()
    }
}

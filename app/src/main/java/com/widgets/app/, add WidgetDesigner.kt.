package com.widgets.app

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Designs widgets one per request, then lets the model review a real render of each. */
object WidgetDesigner {

    private val STYLES = listOf(
        "Bold typography: one huge hero value fills most of the card, with very little else. Font: Bebas Neue or Space Grotesk.",
        "Data visual: one large SVG ring, arc or bar is the centerpiece, with 2 or 3 supporting values. Font: Plus Jakarta Sans.",
        "Editorial: light or richly colored card, asymmetric layout, generous space. Font: Playfair Display with Inter."
    )

    fun design(
        context: Context,
        request: String,
        aspect: String,
        ask: (JSONObject) -> String
    ): List<WidgetConfig> {
        val results = arrayOfNulls<WidgetConfig>(STYLES.size)
        val errors = arrayOfNulls<Exception>(STYLES.size)
        STYLES.mapIndexed { i, style ->
            thread {
                try {
                    val brief = brief(request, aspect, style)
                    val draft = parse(ask(payload(brief, null)), aspect)
                    results[i] = draft
                    results[i] = polish(context, brief, draft, aspect, ask)
                } catch (e: Exception) {
                    errors[i] = e
                }
            }
        }.forEach { it.join() }

        val designs = results.filterNotNull()
        if (designs.isEmpty()) throw errors.filterNotNull().firstOrNull() ?: Exception("No design returned")
        return designs
    }

    private fun brief(request: String, aspect: String, style: String): String {
        val size = when (aspect) {
            "square" -> "600x600"
            "tall" -> "500x700"
            else -> "800x440"
        }
        return """
            You design Android home screen widgets in HTML, CSS and inline SVG.
            User request: $request
            Style direction (the user's request wins if they conflict): $style

            The canvas is exactly $size px and is shown on a phone at less than half size, so:
            - Hero value 110-200px. Secondary values 36-56px. Smallest text 26px.
            - Padding 36-48px on all sides. At most one hero and 3 supporting items.
            - Root: <div style="width:100%;height:100%;box-sizing:border-box;overflow:hidden">. Lay out with flexbox or grid; use absolute positioning only for overlays. Use min-width:0 and white-space:nowrap on text.
            - Text may be long (device names, "Wednesday"), so leave room and truncate with ellipsis.
            - One background, one text color, one accent. Strong contrast. No emoji; draw icons as inline SVG with a viewBox and explicit size.
            - Static image only: no scripts, animation, hover or scrolling.
            - Fonts available offline: 'Plus Jakarta Sans', 'Inter', 'Bebas Neue', 'DotGothic16', 'Space Grotesk', 'JetBrains Mono', 'Playfair Display'. No external files.
            - Show only real data through these placeholders. Never invent values such as weather or steps:
              {{TIME}} {{TIME_24}} {{AMPM}} {{H1}} {{H2}} {{M1}} {{M2}} {{DATE}} {{DAY}} {{DAY_SHORT}} {{DAY_NUM}} {{MONTH}} {{MONTH_SHORT}} {{YEAR}} {{GREETING}} {{NEXT_ALARM}} {{BATTERY}} {{BATTERY_STATUS}} {{CHARGE_ETA}} {{BT_NAME}} {{BT_BATTERY}} {{RAM_USED}} {{RAM_TOTAL}} {{RAM_PCT}} {{STORAGE_FREE}} {{STORAGE_TOTAL}} {{STORAGE_PCT}} {{HOUR_DEG}} {{MIN_DEG}}

            Return ONLY one raw JSON object with keys:
            "html" (the <style> and root div), "radius" (30-75),
            "quickAction" ("clock","weather","battery","bluetooth","calendar","music","wifi","torch","sound","settings" or ""),
            "hotspots" (array of {"action","x","y","w","h"} in percent, one per tappable area).
        """.trimIndent()
    }

    private fun payload(text: String, pngBase64: String?): JSONObject {
        val parts = JSONArray()
        if (pngBase64 != null) {
            parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/png").put("data", pngBase64)))
        }
        parts.put(JSONObject().put("text", text))
        return JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", 1.0).put("responseMimeType", "application/json"))
    }

    private fun parse(raw: String, aspect: String): WidgetConfig {
        val json = JSONObject(raw)
        if (!json.optString("html").contains("<")) throw Exception("AI returned no layout")
        return WidgetPrefs.fromJson(json.put("aspectRatio", aspect).put("id", ""))
    }

    private fun polish(
        context: Context,
        brief: String,
        draft: WidgetConfig,
        aspect: String,
        ask: (JSONObject) -> String
    ): WidgetConfig {
        val latch = CountDownLatch(1)
        var shot: Bitmap? = null
        HtmlWidgetRenderer.renderToBitmap(context, draft) {
            shot = it
            latch.countDown()
        }
        latch.await(10, TimeUnit.SECONDS)
        val bitmap = shot ?: return draft

        return try {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            val png = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            val review = """
                $brief

                The image is the real render of the HTML below. Check for clipped or overlapping text, content off the canvas, large empty areas, tiny text, low contrast and weak hierarchy. Fix every problem and return the full JSON object again.

                ${draft.html}
            """.trimIndent()
            parse(ask(payload(review, png)), aspect)
        } catch (_: Exception) {
            draft
        }
    }
}

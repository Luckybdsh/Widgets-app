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

/** First run: 3 parallel drafts and 1 shared visual review. Regenerate: 1 request. */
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
                    val draft = parse(ask(payload(brief, emptyList())), aspect)
                    results[i] = draft
                } catch (e: Exception) {
                    errors[i] = e
                }
            }
        }.forEach { it.join() }

        val designs = results.filterNotNull()
        if (designs.isEmpty()) throw errors.filterNotNull().firstOrNull() ?: Exception("No design returned")
        return review(context, request, aspect, designs, ask)
    }

    /** One new take on a single widget, informed by a render of the current one. */
    fun redesign(
        context: Context,
        request: String,
        aspect: String,
        current: WidgetConfig,
        ask: (JSONObject) -> String
    ): WidgetConfig {
        val png = render(context, current.copy(aspectRatio = aspect, bgPhotoPath = "", widgetAlpha = 255, photoAlpha = 255))
        val text = brief(request, aspect, "A clearly different layout and palette from the current widget.") +
            "\n\nThe user rejected the current widget" + (if (png != null) " (shown in the image)" else "") +
            ". Fix its weaknesses and do not repeat its composition. Current HTML:\n" + current.html
        return parse(ask(payload(text, listOfNotNull(png))), aspect)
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

    private fun payload(text: String, images: List<String>): JSONObject {
        val parts = JSONArray()
        for (png in images) {
            parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/png").put("data", png)))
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

    private fun render(context: Context, config: WidgetConfig): String? {
        val latch = CountDownLatch(1)
        var shot: Bitmap? = null
        HtmlWidgetRenderer.renderToBitmap(context, config) {
            shot = it
            latch.countDown()
        }
        latch.await(10, TimeUnit.SECONDS)
        val bitmap = shot ?: return null
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun review(
        context: Context,
        request: String,
        aspect: String,
        drafts: List<WidgetConfig>,
        ask: (JSONObject) -> String
    ): List<WidgetConfig> {
        return try {
            val images = drafts.map { render(context, it) ?: return drafts }
            val htmls = drafts.mapIndexed { i, d -> "WIDGET ${i + 1}:\n${d.html}" }.joinToString("\n\n")
            val text = brief(request, aspect, "Keep each widget's own style.") +
                "\n\nThe ${drafts.size} images are real renders of the widgets below, in order. " +
                "Fix clipped or overlapping text, content off the canvas, empty areas, tiny text and low contrast. " +
                "Ignore the single-object instruction above: return ONLY a JSON array with one object per widget, same order.\n\n" +
                htmls
            val array = JSONArray(ask(payload(text, images)))
            drafts.mapIndexed { i, draft ->
                try {
                    parse(array.getJSONObject(i).toString(), aspect)
                } catch (_: Exception) {
                    draft
                }
            }
        } catch (_: Exception) {
            drafts
        }
    }
}

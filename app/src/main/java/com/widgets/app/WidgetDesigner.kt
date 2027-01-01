package com.widgets.app

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Routes requests cleanly to Standard, Interactive Checklist, or Dynamic Micro-Utility / Mini-Game pipelines. */
object WidgetDesigner {

    private val STANDARD_STYLES = listOf(
        "Bold typography: one huge hero value fills most of the card, with very little else. Font: Bebas Neue or Space Grotesk.",
        "Data visual: one large SVG ring, arc or bar is the centerpiece, with 2 or 3 supporting values. Font: Plus Jakarta Sans.",
        "Editorial: light or richly colored card, asymmetric layout, generous space. Font: Playfair Display with Inter."
    )

    private val INTERACTIVE_STYLES = listOf(
        "Clean light card with crisp tactile buttons, bold royal-blue accent, and high contrast.",
        "Sleek dark studio card with subtle elevated tiles, vibrant cyan/yellow accent, and tabular numbers.",
        "Playful soft-tinted editorial card with rounded pills, generous breathing room, and clear visual feedback."
    )

    private val CHECKLIST_THEMES = listOf(
        """{"bg":"#FFFFFF","surface":"#F1F5F9","text":"#0F172A","muted":"#64748B","accent":"#1D4ED8","accentText":"#FFFFFF"}""",
        """{"bg":"#0F172A","surface":"#1E293B","text":"#F8FAFC","muted":"#94A3B8","accent":"#38BDF8","accentText":"#0F172A"}""",
        """{"bg":"#FEFCE8","surface":"#FEF3C7","text":"#1E293B","muted":"#64748B","accent":"#D97706","accentText":"#FFFFFF"}"""
    )

    /** 3-way intent classifier: uses a fast LLM classification call with deterministic fallback. */
    fun classifyRequest(request: String, ask: (JSONObject) -> String): String {
        val lower = request.lowercase(Locale.US)
        // High-confidence fast path for checklists
        val checklistRegex = Regex("\\b(to[- ]?do|checklist|task list|tasks|shopping list|grocery list|packing list|habit list|chore list)\\b")
        if (checklistRegex.containsMatchIn(lower)) return WidgetConfig.TYPE_CHECKLIST

        // AI router for general-purpose classification (handles any utility, tool, tracker, or mini-game)
        return try {
            val routerPrompt = """
                Classify this Android widget request into EXACTLY ONE category:
                - "checklist": task list, to-do list, checklist, shopping/packing/routine items to check off.
                - "interactive": ANY interactive utility, tool, calculator, converter, timer, stopwatch, pomodoro, counter, tally, tracker, randomizer, dice/coin/spinner, scorekeeper, soundboard, or mini-game (anything needing clicks, taps, inputs, grids, turns, or internal state).
                - "standard": passive/display widget showing live clock, date, calendar, battery, system stats, weather, or static aesthetic info.

                Request: "$request"
                Return ONLY raw JSON: {"type": "standard" | "checklist" | "interactive"}
            """.trimIndent()
            val raw = ask(payload(routerPrompt, emptyList(), temperature = 0.0))
            when (JSONObject(raw).optString("type", "").lowercase(Locale.US)) {
                WidgetConfig.TYPE_CHECKLIST -> WidgetConfig.TYPE_CHECKLIST
                WidgetConfig.TYPE_INTERACTIVE -> WidgetConfig.TYPE_INTERACTIVE
                else -> WidgetConfig.TYPE_STANDARD
            }
        } catch (_: Exception) {
            val interactiveHints = listOf(
                "game", "tic tac", "play", "dice", "coin", "flip", "spin", "random", "counter",
                "tally", "timer", "stopwatch", "pomodoro", "calculator", "converter", "tracker",
                "score", "clicker", "quiz", "memory", "2048", "snake", "breathe", "picker", "utility"
            )
            if (interactiveHints.any { lower.contains(it) }) WidgetConfig.TYPE_INTERACTIVE
            else WidgetConfig.TYPE_STANDARD
        }
    }

    fun design(
        context: Context,
        request: String,
        aspect: String,
        ask: (JSONObject) -> String
    ): List<WidgetConfig> {
        return when (classifyRequest(request, ask)) {
            WidgetConfig.TYPE_CHECKLIST -> designChecklist(request, aspect, ask)
            WidgetConfig.TYPE_INTERACTIVE -> designInteractive(request, aspect, ask)
            else -> designStandard(context, request, aspect, ask)
        }
    }

    /** Redesigns a single widget while preserving its category (standard / checklist / interactive). */
    fun redesign(
        context: Context,
        request: String,
        aspect: String,
        current: WidgetConfig,
        ask: (JSONObject) -> String
    ): WidgetConfig {
        return when (current.widgetType) {
            WidgetConfig.TYPE_CHECKLIST -> designChecklist(request, aspect, ask).first()
            WidgetConfig.TYPE_INTERACTIVE -> {
                val prompt = interactiveBrief(request, aspect, "A fresh, clearly different visual layout and color palette from the previous attempt.")
                parseInteractive(ask(payload(prompt, emptyList(), temperature = 0.9)), aspect)
            }
            else -> {
                val png = render(context, current.copy(aspectRatio = aspect, bgPhotoPath = "", widgetAlpha = 255, photoAlpha = 255))
                val text = standardBrief(request, aspect, "A clearly different layout and palette from the current widget.") +
                    "\n\nThe user rejected the current widget" + (if (png != null) " (shown in the image)" else "") +
                    ". Fix its weaknesses and do not repeat its composition. Current HTML:\n" + current.html
                parseStandard(ask(payload(text, listOfNotNull(png))), aspect)
            }
        }
    }

    // --- Pipeline 1: Interactive Checklist Widgets ---
    private fun designChecklist(
        request: String,
        aspect: String,
        ask: (JSONObject) -> String
    ): List<WidgetConfig> {
        val prompt = """
            Generate a clean, practical interactive checklist widget for this user request:
            "$request"

            Return ONLY a raw JSON object with:
            - "title": short widget title (2-4 words)
            - "tasks": array of 4 to 6 concise, actionable task strings (max 36 chars each)
        """.trimIndent()

        val obj = JSONObject(ask(payload(prompt, emptyList(), temperature = 0.6)))
        val title = obj.optString("title", "Tasks").ifBlank { "Tasks" }
        val arr = obj.optJSONArray("tasks") ?: JSONArray()
        val tasks = mutableListOf<TaskItem>()
        for (i in 0 until arr.length()) {
            val text = arr.optString(i, "").trim()
            if (text.isNotBlank()) tasks.add(TaskItem(text = text, done = false))
        }
        if (tasks.isEmpty()) {
            tasks.addAll(listOf(TaskItem(text = "First task"), TaskItem(text = "Second task"), TaskItem(text = "Third task")))
        }

        // Produce 3 distinct themed checklist variants
        return CHECKLIST_THEMES.map { themeJson ->
            val base = WidgetConfig(
                id = UUID.randomUUID().toString(),
                widgetType = WidgetConfig.TYPE_CHECKLIST,
                aspectRatio = aspect,
                checklistTitle = title,
                tasks = tasks.map { it.copy(id = UUID.randomUUID().toString()) },
                widgetStateJson = """{"theme":$themeJson}""",
                radius = 40
            )
            ChecklistHtmlBuilder.withUpdatedHotspots(base)
        }
    }

    // --- Pipeline 2: General-Purpose Interactive Micro-Utility & Mini-Game Widgets ---
    private fun designInteractive(
        request: String,
        aspect: String,
        ask: (JSONObject) -> String
    ): List<WidgetConfig> {
        val results = arrayOfNulls<WidgetConfig>(INTERACTIVE_STYLES.size)
        val errors = arrayOfNulls<Exception>(INTERACTIVE_STYLES.size)
        INTERACTIVE_STYLES.mapIndexed { i, style ->
            thread {
                try {
                    val prompt = interactiveBrief(request, aspect, style)
                    results[i] = parseInteractive(ask(payload(prompt, emptyList(), temperature = 0.85)), aspect)
                } catch (e: Exception) {
                    errors[i] = e
                }
            }
        }.forEach { it.join() }

        val designs = results.filterNotNull()
        if (designs.isEmpty()) throw errors.filterNotNull().firstOrNull() ?: Exception("No interactive widget returned")
        return designs
    }

    private fun interactiveBrief(request: String, aspect: String, style: String): String {
        val dims = when (aspect) {
            "square" -> "square (1:1)"
            "tall" -> "tall portrait (5:7)"
            else -> "wide landscape (16:9)"
        }
        return """
            You build self-contained, interactive micro-utility and mini-game widgets using HTML, CSS, and vanilla JavaScript.
            User request: $request
            Visual direction: $style
            Target card shape: $dims (responsive 100% width x 100% height).

            STRICT TECHNICAL REQUIREMENTS:
            1. Everything must fit inside a 100% x 100% container with overflow:hidden — NEVER overflow or require page scrolling.
            2. Use CSS variables for theme integration where helpful: var(--w-accent), var(--w-surface), var(--w-on-surface), var(--w-surface-variant).
            3. Use touch-friendly tap targets (at least 36px) and crisp visual feedback on active/click.
            4. Persist meaningful state (scores, counter values, timer state, board/turns, last roll/result, history) using the host bridge:
               - const state = window.WidgetBridge.getState({ ...defaults });
               - window.WidgetBridge.setState(nextState);
               - window.WidgetBridge.resetState({ ...defaults });
               Do NOT use localStorage, sessionStorage, cookies, fetch, or external URLs (all network access is blocked in the sandbox).
            5. Include a clean Reset / Restart control where appropriate.
            6. Wrap all JS inside an IIFE `(function(){ ... })();` and guard DOM queries so it never throws runtime errors.
            7. Output ONLY the inner HTML snippet (<style>...</style> + root container + <script>...</script>) — no <html>, <head>, or <body> tags.

            Return ONLY one raw JSON object with keys:
            "html" (string containing the self-contained <style>, markup, and <script>),
            "radius" (integer 28-56).
        """.trimIndent()
    }

    private fun parseInteractive(raw: String, aspect: String): WidgetConfig {
        val json = JSONObject(raw)
        val html = json.optString("html", "").trim()
        if (!html.contains("<")) throw Exception("AI returned no interactive layout")
        return WidgetConfig(
            id = UUID.randomUUID().toString(),
            html = html,
            aspectRatio = aspect,
            widgetType = WidgetConfig.TYPE_INTERACTIVE,
            quickAction = "open_interactive",
            hotspots = listOf(Hotspot(action = "open_interactive", x = 0, y = 0, w = 100, h = 100)),
            radius = json.optInt("radius", 40).coerceIn(16, 80)
        )
    }

    // --- Pipeline 3: Existing Standard Widgets ---
    private fun designStandard(
        context: Context,
        request: String,
        aspect: String,
        ask: (JSONObject) -> String
    ): List<WidgetConfig> {
        val results = arrayOfNulls<WidgetConfig>(STANDARD_STYLES.size)
        val errors = arrayOfNulls<Exception>(STANDARD_STYLES.size)
        STANDARD_STYLES.mapIndexed { i, style ->
            thread {
                try {
                    val brief = standardBrief(request, aspect, style)
                    results[i] = parseStandard(ask(payload(brief, emptyList())), aspect)
                } catch (e: Exception) {
                    errors[i] = e
                }
            }
        }.forEach { it.join() }

        val designs = results.filterNotNull()
        if (designs.isEmpty()) throw errors.filterNotNull().firstOrNull() ?: Exception("No design returned")
        return review(context, request, aspect, designs, ask)
    }

    private fun standardBrief(request: String, aspect: String, style: String): String {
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

    private fun payload(text: String, images: List<String>, temperature: Double = 1.0): JSONObject {
        val parts = JSONArray()
        for (png in images) {
            parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/png").put("data", png)))
        }
        parts.put(JSONObject().put("text", text))
        return JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", JSONObject().put("temperature", temperature).put("responseMimeType", "application/json"))
    }

    private fun parseStandard(raw: String, aspect: String): WidgetConfig {
        val json = JSONObject(raw)
        if (!json.optString("html").contains("<")) throw Exception("AI returned no layout")
        return WidgetPrefs.fromJson(json.put("aspectRatio", aspect).put("id", "").put("widgetType", WidgetConfig.TYPE_STANDARD))
    }

    private fun render(context: Context, config: WidgetConfig): String? {
        val latch = CountDownLatch(1)
        var shot: Bitmap? = null
        HtmlWidgetRenderer.renderToBitmap(context, config) { shot = it; latch.countDown() }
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
            val text = standardBrief(request, aspect, "Keep each widget's own style.") +
                "\n\nThe ${drafts.size} images are real renders of the widgets below, in order. " +
                "Fix clipped or overlapping text, content off the canvas, empty areas, tiny text and low contrast. " +
                "Ignore the single-object instruction above: return ONLY a JSON array with one object per widget, same order.\n\n" +
                htmls
            val array = JSONArray(ask(payload(text, images)))
            drafts.mapIndexed { i, draft ->
                try { parseStandard(array.getJSONObject(i).toString(), aspect) } catch (_: Exception) { draft }
            }
        } catch (_: Exception) {
            drafts
        }
    }
}

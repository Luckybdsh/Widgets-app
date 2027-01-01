package com.widgets.app

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

data class ChecklistTheme(
    val bg: String = "#FFFFFF",
    val surface: String = "#F1F5F9",
    val text: String = "#0F172A",
    val muted: String = "#64748B",
    val accent: String = "#1D4ED8",
    val accentText: String = "#FFFFFF"
) {
    companion object {
        fun fromConfig(config: WidgetConfig): ChecklistTheme {
            return try {
                val root = JSONObject(config.widgetStateJson)
                val t = root.optJSONObject("theme") ?: root
                ChecklistTheme(
                    bg = t.optString("bg", "#FFFFFF").ifBlank { "#FFFFFF" },
                    surface = t.optString("surface", "#F1F5F9").ifBlank { "#F1F5F9" },
                    text = t.optString("text", "#0F172A").ifBlank { "#0F172A" },
                    muted = t.optString("muted", "#64748B").ifBlank { "#64748B" },
                    accent = t.optString("accent", "#1D4ED8").ifBlank { "#1D4ED8" },
                    accentText = t.optString("accentText", "#FFFFFF").ifBlank { "#FFFFFF" }
                )
            } catch (_: Exception) {
                ChecklistTheme()
            }
        }
    }
}

object ChecklistHtmlBuilder {

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /** Maps the 4x4 home-screen hit-grid to header controls and visible task rows. */
    fun withUpdatedHotspots(config: WidgetConfig): WidgetConfig {
        val maxVisible = when (config.aspectRatio) {
            "tall" -> 6
            "square" -> 4
            else -> 3
        }
        val visibleCount = config.tasks.size.coerceAtMost(maxVisible)
        val spots = mutableListOf<Hotspot>()
        // Top header row: left 75% opens modal to add/edit tasks, right 25% resets checkmarks
        spots.add(Hotspot(action = "open_interactive", x = 0, y = 0, w = 75, h = 25))
        spots.add(Hotspot(action = "task_reset", x = 75, y = 0, w = 25, h = 25))

        if (visibleCount > 0) {
            val rowHeight = (75f / visibleCount).toInt().coerceAtLeast(12)
            for (i in 0 until visibleCount) {
                val y = 25 + i * rowHeight
                val h = if (i == visibleCount - 1) (100 - y).coerceAtLeast(10) else rowHeight
                spots.add(Hotspot(action = "task_toggle:$i", x = 0, y = y, w = 100, h = h))
            }
        }
        return config.copy(hotspots = spots, quickAction = "open_interactive")
    }

    /** Renders a crisp home-screen bitmap matching the live InteractiveChecklistView. */
    fun buildHtml(config: WidgetConfig): String {
        val theme = ChecklistTheme.fromConfig(config)
        val title = escapeHtml(config.checklistTitle.ifBlank { "Tasks" })
        val total = config.tasks.size
        val doneCount = config.tasks.count { it.done }
        val maxVisible = when (config.aspectRatio) {
            "tall" -> 6
            "square" -> 4
            else -> 3
        }
        val visibleTasks = config.tasks.take(maxVisible)
        val overflow = (total - visibleTasks.size).coerceAtLeast(0)

        val rowsHtml = if (visibleTasks.isEmpty()) {
            """<div class="empty">Tap to add your first task</div>"""
        } else {
            visibleTasks.joinToString("\n") { task ->
                val cls = if (task.done) "row done" else "row"
                val checkSvg = if (task.done) {
                    """<svg width="24" height="24" viewBox="0 0 24 24" fill="none"><path d="M5 12.5L9.5 17L19 7.5" stroke="${theme.accentText}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/></svg>"""
                } else ""
                """
                <div class="$cls">
                  <div class="box">$checkSvg</div>
                  <div class="label">${escapeHtml(task.text)}</div>
                </div>
                """.trimIndent()
            }
        }

        val overflowBadge = if (overflow > 0) """<span class="more">+$overflow more</span>""" else ""

        return """
            <style>
              * { box-sizing: border-box; margin: 0; padding: 0; }
              .cl-card {
                width: 100%; height: 100%;
                background: ${theme.bg}; color: ${theme.text};
                display: flex; flex-direction: column;
                padding: 32px 34px; gap: 16px;
                font-family: 'Plus Jakarta Sans', 'Inter', sans-serif;
                overflow: hidden;
              }
              .cl-head {
                display: flex; align-items: center; justify-content: space-between;
                gap: 14px; flex-shrink: 0;
              }
              .cl-title-wrap { display: flex; align-items: center; gap: 12px; min-width: 0; flex: 1; }
              .cl-title {
                font-size: 34px; font-weight: 800; letter-spacing: -0.6px;
                white-space: nowrap; overflow: hidden; text-overflow: ellipsis;
              }
              .cl-count {
                font-size: 20px; font-weight: 800;
                background: ${theme.accent}; color: ${theme.accentText};
                padding: 6px 16px; border-radius: 999px; flex-shrink: 0;
                font-variant-numeric: tabular-nums;
              }
              .cl-reset {
                font-size: 19px; font-weight: 700; color: ${theme.muted};
                background: ${theme.surface}; padding: 8px 16px; border-radius: 999px;
                flex-shrink: 0;
              }
              .cl-list {
                display: flex; flex-direction: column; gap: 12px;
                flex: 1; justify-content: center; overflow: hidden;
              }
              .row {
                display: flex; align-items: center; gap: 18px;
                background: ${theme.surface}; border-radius: 20px;
                padding: 16px 20px; min-width: 0;
              }
              .box {
                width: 36px; height: 36px; border-radius: 11px;
                border: 3px solid ${theme.accent};
                display: flex; align-items: center; justify-content: center;
                flex-shrink: 0; background: transparent;
              }
              .row.done .box { background: ${theme.accent}; border-color: ${theme.accent}; }
              .label {
                font-size: 26px; font-weight: 700; color: ${theme.text};
                white-space: nowrap; overflow: hidden; text-overflow: ellipsis; min-width: 0; flex: 1;
              }
              .row.done .label {
                text-decoration: line-through; color: ${theme.muted}; opacity: 0.72;
              }
              .empty {
                font-size: 24px; color: ${theme.muted}; text-align: center; padding: 24px;
              }
              .more {
                font-size: 18px; font-weight: 700; color: ${theme.muted};
                align-self: flex-end; margin-top: -4px;
              }
            </style>
            <div class="cl-card">
              <div class="cl-head">
                <div class="cl-title-wrap">
                  <div class="cl-title">$title</div>
                  <div class="cl-count">$doneCount/$total done</div>
                </div>
                <div class="cl-reset">Reset</div>
              </div>
              <div class="cl-list">
                $rowsHtml
                $overflowBadge
              </div>
            </div>
        """.trimIndent()
    }
}

/**
 * Native, zero-latency interactive checklist card used in Studio preview and InteractiveWidgetActivity.
 * Persists every toggle, reset, and added task directly via WidgetPrefs.
 */
class InteractiveChecklistView(
    context: Context,
    private val appWidgetId: Int = -1,
    private val onConfigChanged: (WidgetConfig) -> Unit
) : FrameLayout(context) {

    private var config: WidgetConfig = WidgetConfig(widgetType = WidgetConfig.TYPE_CHECKLIST)
    private val cardRoot: LinearLayout
    private val titleTv: TextView
    private val counterPill: TextView
    private val resetBtn: TextView
    private val itemsContainer: LinearLayout
    private val quickAddInput: EditText
    private val quickAddBtn: TextView

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun parseColorSafe(hex: String, fallback: Int): Int =
        try { Color.parseColor(hex) } catch (_: Exception) { fallback }

    init {
        cardRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(10))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }

        // Header row: Title + "2/5 done" pill + Reset button
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }

        titleTv = TextView(context).apply {
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        counterPill = TextView(context).apply {
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            setPadding(dp(8), dp(3), dp(8), dp(3))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(6); marginEnd = dp(6) }
        }

        resetBtn = TextView(context).apply {
            text = "Reset"
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            includeFontPadding = false
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener {
                val updated = WidgetPrefs.resetTasks(context, config, appWidgetId)
                bind(updated)
                onConfigChanged(updated)
            }
        }

        header.addView(titleTv)
        header.addView(counterPill)
        header.addView(resetBtn)

        // Scrollable task list
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        itemsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        }
        scroll.addView(itemsContainer)

        // Compact quick-add footer
        val addRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
        }

        quickAddInput = EditText(context).apply {
            hint = "Add a quick item…"
            textSize = 12f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(6) }
            setOnEditorActionListener { _, actionId, event ->
                if (actionId == EditorInfo.IME_ACTION_DONE || event?.keyCode == KeyEvent.KEYCODE_ENTER) {
                    submitQuickAdd()
                    true
                } else false
            }
        }

        quickAddBtn = TextView(context).apply {
            text = "+"
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
            setOnClickListener { submitQuickAdd() }
        }

        addRow.addView(quickAddInput)
        addRow.addView(quickAddBtn)

        cardRoot.addView(header)
        cardRoot.addView(scroll)
        cardRoot.addView(addRow)
        addView(cardRoot)
    }

    private fun submitQuickAdd() {
        val text = quickAddInput.text.toString().trim()
        if (text.isEmpty()) return
        quickAddInput.setText("")
        val updated = WidgetPrefs.addTask(context, config, text, appWidgetId)
        bind(updated)
        onConfigChanged(updated)
    }

    fun bind(newConfig: WidgetConfig) {
        this.config = newConfig
        val theme = ChecklistTheme.fromConfig(newConfig)
        val colBg = parseColorSafe(theme.bg, Color.WHITE)
        val colSurface = parseColorSafe(theme.surface, Color.parseColor("#F1F5F9"))
        val colText = parseColorSafe(theme.text, Color.parseColor("#0F172A"))
        val colMuted = parseColorSafe(theme.muted, Color.parseColor("#64748B"))
        val colAccent = parseColorSafe(theme.accent, Color.parseColor("#1D4ED8"))
        val colAccentText = parseColorSafe(theme.accentText, Color.WHITE)

        val cornerPx = dp((newConfig.radius / 2).coerceIn(12, 28)).toFloat()
        cardRoot.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerPx
            setColor(colBg)
        }

        titleTv.text = newConfig.checklistTitle.ifBlank { "Checklist" }
        titleTv.setTextColor(colText)

        val doneCount = newConfig.tasks.count { it.done }
        counterPill.text = "$doneCount/${newConfig.tasks.size} done"
        counterPill.setTextColor(colAccentText)
        counterPill.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(colAccent)
        }

        resetBtn.setTextColor(colMuted)
        resetBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(colSurface)
        }

        quickAddInput.setTextColor(colText)
        quickAddInput.setHintTextColor(colMuted)
        quickAddInput.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(colSurface)
        }

        quickAddBtn.setTextColor(colAccentText)
        quickAddBtn.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(colAccent)
        }

        itemsContainer.removeAllViews()
        newConfig.tasks.forEachIndexed { index, task ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12).toFloat()
                    setColor(colSurface)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6) }
                setOnClickListener {
                    val updated = WidgetPrefs.toggleTask(context, config, index, appWidgetId)
                    bind(updated)
                    onConfigChanged(updated)
                }
            }

            val checkbox = TextView(context).apply {
                text = if (task.done) "✓" else ""
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(colAccentText)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(6).toFloat()
                    if (task.done) {
                        setColor(colAccent)
                    } else {
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(2), colAccent)
                    }
                }
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(10) }
            }

            val label = TextView(context).apply {
                text = task.text
                textSize = 13f
                setTypeface(null, if (task.done) Typeface.NORMAL else Typeface.BOLD)
                setTextColor(if (task.done) colMuted else colText)
                alpha = if (task.done) 0.65f else 1f
                paintFlags = if (task.done) (paintFlags or Paint.STRIKE_THRU_TEXT_FLAG)
                else (paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv())
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            row.addView(checkbox)
            row.addView(label)
            itemsContainer.addView(row)
        }
    }
}

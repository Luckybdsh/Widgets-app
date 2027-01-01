package com.widgets.app

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class InteractiveWidgetActivity : AppCompatActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var sandboxedView: SandboxedWidgetView? = null
    private var hasStateChanged = false

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val config = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            WidgetPrefs.loadForWidgetId(this, appWidgetId)
        } else {
            WidgetPrefs.load(this)
        }

        val backdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#990F172A"))
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setOnClickListener { finish() }
        }

        val modalCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setPadding(dp(14), dp(12), dp(14), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26).toFloat()
                setColor(Color.parseColor("#F5F7FB"))
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        // Compact header bar with Close button
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }

        val titleTv = TextView(this).apply {
            text = when {
                config.isChecklist -> config.checklistTitle.ifBlank { "Checklist" }
                else -> "Interactive Widget"
            }
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnClose = TextView(this).apply {
            text = "Done"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#1D4ED8"))
            }
            setOnClickListener { finish() }
        }

        topRow.addView(titleTv)
        topRow.addView(btnClose)
        modalCard.addView(topRow)

        val stageHeightDp = when (config.aspectRatio) {
            "tall" -> 420
            "square" -> 320
            else -> 240
        }

        val stage = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(stageHeightDp)
            )
        }

        if (config.isChecklist) {
            val checklistView = InteractiveChecklistView(this, appWidgetId) {
                hasStateChanged = true
            }
            checklistView.bind(config)
            stage.addView(checklistView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        } else {
            val sbv = SandboxedWidgetView(this, appWidgetId) {
                hasStateChanged = true
            }
            sbv.loadConfig(config)
            sandboxedView = sbv
            stage.addView(sbv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }

        modalCard.addView(stage)
        backdrop.addView(modalCard)
        setContentView(backdrop)
    }

    override fun onPause() {
        super.onPause()
        syncHomeWidgetIfNeeded()
    }

    override fun onDestroy() {
        sandboxedView?.destroyWebView()
        super.onDestroy()
    }

    private fun syncHomeWidgetIfNeeded() {
        if (hasStateChanged && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            hasStateChanged = false
            CustomWidgetProvider.updateAppWidget(this, AppWidgetManager.getInstance(this), appWidgetId)
        }
    }

    companion object {
        fun buildIntent(context: Context, appWidgetId: Int): Intent =
            Intent(context, InteractiveWidgetActivity::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
    }
}

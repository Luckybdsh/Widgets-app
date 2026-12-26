package com.widgets.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var previewContainer: FrameLayout
    private lateinit var previewCard: LinearLayout
    private lateinit var previewClock: TextClock
    private lateinit var previewTitle: TextView
    private lateinit var previewBody: TextView

    private lateinit var etPrompt: EditText
    private lateinit var rgType: RadioGroup
    private lateinit var rgFont: RadioGroup
    private lateinit var etTitle: EditText
    private lateinit var etBody: EditText
    private lateinit var etBgColor: EditText
    private lateinit var etTextColor: EditText
    private lateinit var seekAlpha: SeekBar
    private lateinit var seekRadius: SeekBar
    private lateinit var rgRatio: RadioGroup
    private lateinit var btnGenerate: Button
    private lateinit var btnSave: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        previewContainer = findViewById(R.id.previewContainer)
        previewCard = findViewById(R.id.previewCard)
        previewClock = findViewById(R.id.previewClock)
        previewTitle = findViewById(R.id.previewTitle)
        previewBody = findViewById(R.id.previewBody)

        etPrompt = findViewById(R.id.etPrompt)
        rgType = findViewById(R.id.rgType)
        rgFont = findViewById(R.id.rgFont)
        etTitle = findViewById(R.id.etTitle)
        etBody = findViewById(R.id.etBody)
        etBgColor = findViewById(R.id.etBgColor)
        etTextColor = findViewById(R.id.etTextColor)
        seekAlpha = findViewById(R.id.seekAlpha)
        seekRadius = findViewById(R.id.seekRadius)
        rgRatio = findViewById(R.id.rgRatio)
        btnGenerate = findViewById(R.id.btnGenerate)
        btnSave = findViewById(R.id.btnSave)

        applyConfigToInputs(WidgetPrefs.load(this))
        updateLivePreview()

        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { updateLivePreview() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        }
        etTitle.addTextChangedListener(watcher)
        etBody.addTextChangedListener(watcher)
        etBgColor.addTextChangedListener(watcher)
        etTextColor.addTextChangedListener(watcher)

        rgType.setOnCheckedChangeListener { _, _ -> updateLivePreview() }
        rgFont.setOnCheckedChangeListener { _, _ -> updateLivePreview() }

        val seekListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) { updateLivePreview() }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        }
        seekAlpha.setOnSeekBarChangeListener(seekListener)
        seekRadius.setOnSeekBarChangeListener(seekListener)

        rgRatio.setOnCheckedChangeListener { _, checkedId ->
            val lp = previewContainer.layoutParams
            val density = resources.displayMetrics.density
            lp.height = when (checkedId) {
                R.id.rbSmall -> (130 * density).toInt()
                R.id.rbLarge -> (260 * density).toInt()
                else -> (160 * density).toInt()
            }
            previewContainer.layoutParams = lp
        }

        btnGenerate.setOnClickListener { generateWithAI() }

        btnSave.setOnClickListener {
            WidgetPrefs.save(this, currentConfig())
            refreshHomeScreenWidgets()
            Toast.makeText(this, "Saved! Your Home Screen Widget is updated.", Toast.LENGTH_LONG).show()
        }
    }

    private fun applyConfigToInputs(config: WidgetConfig) {
        rgType.check(if (config.widgetType == "clock") R.id.rbClock else R.id.rbText)
        rgFont.check(
            when (config.fontStyle) {
                "handwriting" -> R.id.rbFontHandwriting
                "digital" -> R.id.rbFontDigital
                "serif" -> R.id.rbFontSerif
                else -> R.id.rbFontModern
            }
        )
        etTitle.setText(config.title)
        etBody.setText(config.body)
        etBgColor.setText(config.bgColor)
        etTextColor.setText(config.textColor)
        seekAlpha.progress = config.alpha
        seekRadius.progress = config.radius
    }

    private fun currentConfig(): WidgetConfig {
        val type = if (rgType.checkedRadioButtonId == R.id.rbClock) "clock" else "text"
        val font = when (rgFont.checkedRadioButtonId) {
            R.id.rbFontHandwriting -> "handwriting"
            R.id.rbFontDigital -> "digital"
            R.id.rbFontSerif -> "serif"
            else -> "modern"
        }
        return WidgetConfig(
            widgetType = type,
            fontStyle = font,
            title = etTitle.text.toString(),
            body = etBody.text.toString(),
            bgColor = etBgColor.text.toString().ifBlank { "#1E1E2E" },
            textColor = etTextColor.text.toString().ifBlank { "#FFFFFF" },
            alpha = seekAlpha.progress,
            radius = seekRadius.progress
        )
    }

    private fun updateLivePreview() {
        val c = currentConfig()

        val typeface = when (c.fontStyle) {
            "handwriting" -> Typeface.create("cursive", Typeface.NORMAL)
            "digital" -> Typeface.MONOSPACE
            "serif" -> Typeface.SERIF
            else -> Typeface.SANS_SERIF
        }

        previewClock.typeface = typeface
        previewTitle.typeface = typeface
        previewBody.typeface = typeface

        if (c.widgetType == "clock") {
            previewClock.visibility = View.VISIBLE
            previewTitle.visibility = View.GONE
        } else {
            previewClock.visibility = View.GONE
            previewTitle.visibility = View.VISIBLE
        }

        previewTitle.text = c.title
        previewBody.text = c.body
        previewBody.visibility = if (c.body.isBlank()) View.GONE else View.VISIBLE

        val txtColor = try { Color.parseColor(c.textColor) } catch (e: Exception) { Color.WHITE }
        previewClock.setTextColor(txtColor)
        previewTitle.setTextColor(txtColor)
        previewBody.setTextColor(txtColor)

        val bgBase = try { Color.parseColor(c.bgColor) } catch (e: Exception) { Color.DKGRAY }
        val bgWithAlpha = Color.argb(c.alpha, Color.red(bgBase), Color.green(bgBase), Color.blue(bgBase))

        previewCard.background = GradientDrawable().apply {
            setColor(bgWithAlpha)
            cornerRadius = c.radius.toFloat()
        }
    }

    private fun refreshHomeScreenWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, CustomWidgetProvider::class.java))
        for (id in ids) {
            CustomWidgetProvider.updateAppWidget(this, manager, id)
        }
    }

    private fun generateWithAI() {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        val userPrompt = etPrompt.text.toString().trim()

        if (apiKey.isEmpty()) {
            Toast.makeText(this, "API key missing in GitHub Secrets.", Toast.LENGTH_LONG).show()
            return
        }
        if (userPrompt.isEmpty()) {
            Toast.makeText(this, "Describe the widget you want first.", Toast.LENGTH_SHORT).show()
            return
        }

        btnGenerate.isEnabled = false
        btnGenerate.text = "Generating..."

        thread {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }

                val systemInstruction = """
                    Return ONLY a raw JSON object (no markdown, no code fences) with these exact keys:
                    "widgetType": either "clock" (if user wants a clock/time) or "text",
                    "fontStyle": one of "modern", "handwriting", "digital", or "serif",
                    "title": short heading (leave empty "" if widgetType is "clock"),
                    "body": short subtitle, quote, or message (can be "" for a minimal clock),
                    "bgColor": hex color like #1E1E2E,
                    "textColor": hex color like #FFFFFF,
                    "alpha": integer 100-255 for opacity,
                    "radius": integer 0-80 for corner radius.
                    User request: $userPrompt
                """.trimIndent()

                val payload = JSONObject().put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", systemInstruction))
                        )
                    )
                )

                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val responseText = stream.bufferedReader().readText()

                if (conn.responseCode !in 200..299) {
                    throw Exception("HTTP ${conn.responseCode}: $responseText")
                }

                val rawText = JSONObject(responseText)
                    .getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")
                    .replace("```json", "")
                    .replace("```", "")
                    .trim()

                val json = JSONObject(rawText)
                val newConfig = WidgetConfig(
                    widgetType = json.optString("widgetType", "text"),
                    fontStyle = json.optString("fontStyle", "modern"),
                    title = json.optString("title", ""),
                    body = json.optString("body", ""),
                    bgColor = json.optString("bgColor", "#1E1E2E"),
                    textColor = json.optString("textColor", "#FFFFFF"),
                    alpha = json.optInt("alpha", 230).coerceIn(0, 255),
                    radius = json.optInt("radius", 32).coerceIn(0, 80)
                )

                runOnUiThread {
                    applyConfigToInputs(newConfig)
                    updateLivePreview()
                    btnGenerate.isEnabled = true
                    btnGenerate.text = "Generate with AI"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "AI Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnGenerate.isEnabled = true
                    btnGenerate.text = "Generate with AI"
                }
            }
        }
    }
}

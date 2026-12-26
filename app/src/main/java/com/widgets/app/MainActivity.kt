package com.widgets.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var activeWidgetPreview: ImageView
    private lateinit var btnEditPencil: TextView
    private lateinit var etPrompt: EditText
    private lateinit var btnGenerate: Button
    private lateinit var tvGalleryLabel: TextView
    private lateinit var galleryContainer: LinearLayout
    private lateinit var btnSave: Button

    private var activeConfig: WidgetConfig = WidgetConfig()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        activeWidgetPreview = findViewById(R.id.activeWidgetPreview)
        btnEditPencil = findViewById(R.id.btnEditPencil)
        etPrompt = findViewById(R.id.etPrompt)
        btnGenerate = findViewById(R.id.btnGenerate)
        tvGalleryLabel = findViewById(R.id.tvGalleryLabel)
        galleryContainer = findViewById(R.id.galleryContainer)
        btnSave = findViewById(R.id.btnSave)

        activeConfig = WidgetPrefs.load(this)
        updateActivePreview()

        btnEditPencil.setOnClickListener { openEditorSheet() }
        btnGenerate.setOnClickListener { generate3DesignsWithAI() }

        btnSave.setOnClickListener {
            WidgetPrefs.save(this, activeConfig)
            refreshHomeScreenWidgets()
            Toast.makeText(this, "Applied! Check your Home Screen.", Toast.LENGTH_SHORT).show()
        }

        // If user tapped the ✏️ pencil directly on the Home Screen widget
        if (intent?.getBooleanExtra("open_editor", false) == true) {
            openEditorSheet()
        }
    }

    private fun updateActivePreview() {
        val bmp = WidgetRenderer.createFullPreviewBitmap(this, activeConfig)
        activeWidgetPreview.setImageBitmap(bmp)
    }

    private fun openEditorSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.dialog_edit_widget, null)
        dialog.setContentView(view)

        val rgFont = view.findViewById<RadioGroup>(R.id.editRgFont)
        val rgStyle = view.findViewById<RadioGroup>(R.id.editRgStyle)
        val seekAlpha = view.findViewById<SeekBar>(R.id.editSeekAlpha)
        val seekRadius = view.findViewById<SeekBar>(R.id.editSeekRadius)
        val btnDone = view.findViewById<Button>(R.id.btnEditDone)

        rgFont.check(
            when (activeConfig.fontStyle) {
                "handwriting" -> R.id.editFontHand
                "digital" -> R.id.editFontDigital
                "serif" -> R.id.editFontSerif
                else -> R.id.editFontModern
            }
        )
        rgStyle.check(
            when (activeConfig.stylePreset) {
                "neon" -> R.id.editStyleNeon
                "glass" -> R.id.editStyleGlass
                "minimal" -> R.id.editStyleMinimal
                else -> R.id.editStyleOrb
            }
        )
        seekAlpha.progress = activeConfig.alpha
        seekRadius.progress = activeConfig.radius

        fun applyLiveEdits() {
            val font = when (rgFont.checkedRadioButtonId) {
                R.id.editFontHand -> "handwriting"
                R.id.editFontDigital -> "digital"
                R.id.editFontSerif -> "serif"
                else -> "modern"
            }
            val style = when (rgStyle.checkedRadioButtonId) {
                R.id.editStyleNeon -> "neon"
                R.id.editStyleGlass -> "glass"
                R.id.editStyleMinimal -> "minimal"
                else -> "orb"
            }
            activeConfig = activeConfig.copy(
                fontStyle = font,
                stylePreset = style,
                alpha = seekAlpha.progress,
                radius = seekRadius.progress
            )
            updateActivePreview()
        }

        rgFont.setOnCheckedChangeListener { _, _ -> applyLiveEdits() }
        rgStyle.setOnCheckedChangeListener { _, _ -> applyLiveEdits() }

        val seekListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) { applyLiveEdits() }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        }
        seekAlpha.setOnSeekBarChangeListener(seekListener)
        seekRadius.setOnSeekBarChangeListener(seekListener)

        btnDone.setOnClickListener {
            WidgetPrefs.save(this, activeConfig)
            refreshHomeScreenWidgets()
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun showGeneratedGallery(options: List<WidgetConfig>) {
        galleryContainer.removeAllViews()
        tvGalleryLabel.visibility = View.VISIBLE

        for (option in options) {
            val img = ImageView(this).apply {
                setImageBitmap(WidgetRenderer.createFullPreviewBitmap(this@MainActivity, option))
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                setPadding(0, 0, 0, 24)
                setOnClickListener {
                    activeConfig = option
                    updateActivePreview()
                    Toast.makeText(this@MainActivity, "Design selected! Tap ✏️ to tweak or Apply.", Toast.LENGTH_SHORT).show()
                }
            }
            galleryContainer.addView(img)
        }
    }

    private fun refreshHomeScreenWidgets() {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, CustomWidgetProvider::class.java))
        for (id in ids) {
            CustomWidgetProvider.updateAppWidget(this, manager, id)
        }
    }

    private fun generate3DesignsWithAI() {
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
        btnGenerate.text = "✨ Designing 3 Options..."

        thread {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }

                val systemInstruction = """
                    You are an elite mobile UI/UX widget designer.
                    Create 3 distinctly different, stunning Android widget variations for the user's request.
                    Return ONLY a raw JSON ARRAY of 3 objects (no markdown, no code fences).
                    Each object must have these exact keys:
                    "widgetType": "clock" or "text",
                    "fontStyle": "modern", "handwriting", "digital", or "serif",
                    "stylePreset": "orb", "neon", "glass", or "minimal",
                    "emoji": 1 matching emoji or "",
                    "title": short heading (empty "" if widgetType is "clock"),
                    "body": short aesthetic subtitle/quote (max 5 words),
                    "bgColor": start hex color,
                    "bgColor2": end hex color,
                    "borderColor": accent/glow hex color,
                    "textColor": high-contrast hex color,
                    "showDate": true or false,
                    "showBattery": true or false,
                    "alpha": integer 190-255,
                    "radius": integer 24-64.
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

                val jsonArray = JSONArray(rawText)
                val designs = mutableListOf<WidgetConfig>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    designs.add(
                        WidgetConfig(
                            widgetType = obj.optString("widgetType", "clock"),
                            fontStyle = obj.optString("fontStyle", "modern"),
                            stylePreset = obj.optString("stylePreset", "orb"),
                            emoji = obj.optString("emoji", "✨"),
                            title = obj.optString("title", ""),
                            body = obj.optString("body", ""),
                            bgColor = obj.optString("bgColor", "#1A103C"),
                            bgColor2 = obj.optString("bgColor2", "#3B1D5E"),
                            borderColor = obj.optString("borderColor", "#C084FC"),
                            textColor = obj.optString("textColor", "#FFFFFF"),
                            showDate = obj.optBoolean("showDate", true),
                            showBattery = obj.optBoolean("showBattery", true),
                            alpha = obj.optInt("alpha", 235).coerceIn(0, 255),
                            radius = obj.optInt("radius", 44).coerceIn(0, 80)
                        )
                    )
                }

                runOnUiThread {
                    if (designs.isNotEmpty()) {
                        activeConfig = designs[0]
                        updateActivePreview()
                        showGeneratedGallery(designs)
                    }
                    btnGenerate.isEnabled = true
                    btnGenerate.text = "✨ Generate 3 Designs"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "AI Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnGenerate.isEnabled = true
                    btnGenerate.text = "✨ Generate 3 Designs"
                }
            }
        }
    }
}

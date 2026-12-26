package com.widgets.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var activeWidgetPreview: ImageView
    private lateinit var btnEditPencil: TextView
    private lateinit var etPrompt: EditText
    private lateinit var btnGenerate: Button
    private lateinit var btnClonePhoto: Button
    private lateinit var tvGalleryLabel: TextView
    private lateinit var galleryContainer: LinearLayout
    private lateinit var btnSave: Button

    private var activeConfig: WidgetConfig = WidgetConfig()

    // Photo picker launcher
    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            cloneWidgetFromPhoto(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        activeWidgetPreview = findViewById(R.id.activeWidgetPreview)
        btnEditPencil = findViewById(R.id.btnEditPencil)
        etPrompt = findViewById(R.id.etPrompt)
        btnGenerate = findViewById(R.id.btnGenerate)
        btnClonePhoto = findViewById(R.id.btnClonePhoto)
        tvGalleryLabel = findViewById(R.id.tvGalleryLabel)
        galleryContainer = findViewById(R.id.galleryContainer)
        btnSave = findViewById(R.id.btnSave)

        activeConfig = WidgetPrefs.load(this)
        updateActivePreview()

        btnEditPencil.setOnClickListener { openEditorSheet() }
        btnGenerate.setOnClickListener { generate3DesignsWithAI() }
        btnClonePhoto.setOnClickListener { pickImageLauncher.launch("image/*") }

        btnSave.setOnClickListener {
            WidgetPrefs.save(this, activeConfig)
            refreshHomeScreenWidgets()
            Toast.makeText(this, "Applied! Check your Home Screen.", Toast.LENGTH_SHORT).show()
        }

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

    private fun uriToBase64Jpeg(uri: Uri): String {
        val input = contentResolver.openInputStream(uri) ?: throw Exception("Cannot read image")
        val original = BitmapFactory.decodeStream(input)
        input.close()

        val maxDim = 800
        val scale = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
        val resized = Bitmap.createScaledBitmap(
            original,
            (original.width * scale).toInt().coerceAtLeast(1),
            (original.height * scale).toInt().coerceAtLeast(1),
            true
        )

        val out = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun cloneWidgetFromPhoto(uri: Uri) {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "API key missing in GitHub Secrets.", Toast.LENGTH_LONG).show()
            return
        }

        btnClonePhoto.isEnabled = false
        btnClonePhoto.text = "📷 Analyzing Photo..."

        thread {
            try {
                val base64Image = uriToBase64Jpeg(uri)
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }

                val instruction = """
                    Look closely at this widget photo and recreate it as closely as possible as a working Android widget.
                    Match the exact colors, gradient, border/glow style, corner roundness, font vibe, and content.
                    Return ONLY a raw JSON object (no markdown, no code fences) with these exact keys:
                    "widgetType": "clock" (if the photo shows a clock/time) or "text",
                    "fontStyle": closest match from "modern", "handwriting", "digital", or "serif",
                    "stylePreset": closest match from "orb", "neon", "glass", or "minimal",
                    "emoji": 1 matching emoji if the widget has an icon/symbol, else "",
                    "title": exact short heading from the photo (empty "" if widgetType is "clock"),
                    "body": exact short subtitle/quote from the photo (or "" if none),
                    "bgColor": exact primary background hex color from the photo,
                    "bgColor2": exact secondary gradient hex color from the photo (same as bgColor if solid),
                    "borderColor": exact border/accent/glow hex color from the photo,
                    "textColor": exact text hex color from the photo,
                    "showDate": true if the photo shows a date/day, else false,
                    "showBattery": true if the photo shows battery %, else false,
                    "alpha": integer 150-255 matching transparency,
                    "radius": integer 0-80 matching corner roundness.
                """.trimIndent()

                val parts = JSONArray()
                    .put(
                        JSONObject().put(
                            "inline_data",
                            JSONObject()
                                .put("mime_type", "image/jpeg")
                                .put("data", base64Image)
                        )
                    )
                    .put(JSONObject().put("text", instruction))

                val payload = JSONObject().put(
                    "contents",
                    JSONArray().put(JSONObject().put("parts", parts))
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

                val obj = JSONObject(rawText)
                val cloned = WidgetConfig(
                    widgetType = obj.optString("widgetType", "clock"),
                    fontStyle = obj.optString("fontStyle", "modern"),
                    stylePreset = obj.optString("stylePreset", "minimal"),
                    emoji = obj.optString("emoji", ""),
                    title = obj.optString("title", ""),
                    body = obj.optString("body", ""),
                    bgColor = obj.optString("bgColor", "#1A103C"),
                    bgColor2 = obj.optString("bgColor2", "#1A103C"),
                    borderColor = obj.optString("borderColor", "#FFFFFF"),
                    textColor = obj.optString("textColor", "#FFFFFF"),
                    showDate = obj.optBoolean("showDate", false),
                    showBattery = obj.optBoolean("showBattery", false),
                    alpha = obj.optInt("alpha", 235).coerceIn(0, 255),
                    radius = obj.optInt("radius", 36).coerceIn(0, 80)
                )

                runOnUiThread {
                    activeConfig = cloned
                    updateActivePreview()
                    WidgetPrefs.save(this, activeConfig)
                    refreshHomeScreenWidgets()
                    btnClonePhoto.isEnabled = true
                    btnClonePhoto.text = "📷 Clone Widget from Photo"
                    Toast.makeText(this, "Cloned & applied to your Home Screen!", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Clone Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnClonePhoto.isEnabled = true
                    btnClonePhoto.text = "📷 Clone Widget from Photo"
                }
            }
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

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

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) cloneWidgetFromPhoto(uri)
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
        activeWidgetPreview.setImageBitmap(WidgetRenderer.createFullPreviewBitmap(this, activeConfig))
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

        fun applyLiveEdits(overrideFont: Boolean = false) {
            val style = when (rgStyle.checkedRadioButtonId) {
                R.id.editStyleNeon -> "neon"
                R.id.editStyleGlass -> "glass"
                R.id.editStyleMinimal -> "minimal"
                else -> "orb"
            }
            val updatedElements = if (overrideFont) {
                val chosenFont = when (rgFont.checkedRadioButtonId) {
                    R.id.editFontHand -> "Pacifico"
                    R.id.editFontDigital -> "Orbitron"
                    R.id.editFontSerif -> "Playfair Display"
                    else -> "Montserrat"
                }
                activeConfig.elements.map { it.copy(fontName = chosenFont) }
            } else activeConfig.elements

            activeConfig = activeConfig.copy(
                stylePreset = style,
                alpha = seekAlpha.progress,
                radius = seekRadius.progress,
                elements = updatedElements
            )
            if (overrideFont) {
                thread {
                    FontDownloader.prefetchFonts(this, activeConfig)
                    runOnUiThread { updateActivePreview() }
                }
            } else {
                updateActivePreview()
            }
        }

        rgFont.setOnCheckedChangeListener { _, _ -> applyLiveEdits(overrideFont = true) }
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
                    Toast.makeText(this@MainActivity, "Selected! Tap ✏️ to tweak or Apply.", Toast.LENGTH_SHORT).show()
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
        CustomWidgetProvider.scheduleNextMinuteTick(this)
    }

    private fun uriToBase64AndSaveBg(uri: Uri): String {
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
        resized.compress(Bitmap.CompressFormat.JPEG, 88, out)
        val bytes = out.toByteArray()
        WidgetPrefs.getPhotoBgFile(this).writeBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun cloneWidgetFromPhoto(uri: Uri) {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "API key missing in GitHub Secrets.", Toast.LENGTH_LONG).show()
            return
        }

        btnClonePhoto.isEnabled = false
        btnClonePhoto.text = "📷 Cloning Exact Layout & Font..."

        thread {
            try {
                val base64Image = uriToBase64AndSaveBg(uri)
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }

                val instruction = """
                    Analyze this widget photo with extreme precision to clone it identically as a live Android Canvas widget.
                    Return ONLY a raw JSON object (no markdown, no code fences) with these exact keys:
                    "stylePreset": "orb", "neon", "glass", or "minimal",
                    "bgColor": exact primary background hex color,
                    "bgColor2": exact secondary gradient hex color (same as bgColor if solid),
                    "borderColor": exact border/glow hex color,
                    "usePhotoBg": false (set true ONLY if the background is a complex illustration/photograph that cannot be recreated with a gradient),
                    "alpha": integer 150-255,
                    "radius": integer 0-80,
                    "elements": JSON array of EVERY visible text/clock/date/battery/emoji element in the photo. Each element MUST have:
                      "type": "time", "date", "battery", or "text",
                      "text": for "time" use Java SimpleDateFormat like "hh:mm" or "HH:mm"; for "date" use e.g. "EEE, MMM d"; for "battery" use "⚡%d%%"; for "text" use the exact text/emoji from the photo,
                      "x": exact horizontal position from 0.05 (left) to 0.95 (right),
                      "y": exact vertical baseline from 0.12 (top) to 0.92 (bottom),
                      "size": exact text height ratio from 0.05 (tiny) to 0.48 (huge),
                      "color": exact hex color of that text,
                      "align": "left", "center", or "right",
                      "fontName": the closest real Google Font name (e.g. "Caveat", "Pacifico", "Orbitron", "Bebas Neue", "Playfair Display", "Montserrat", "Press Start 2P", "Dancing Script"),
                      "bold": true or false.
                """.trimIndent()

                val parts = JSONArray()
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", base64Image)))
                    .put(JSONObject().put("text", instruction))

                val payload = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val responseText = stream.bufferedReader().readText()
                if (conn.responseCode !in 200..299) throw Exception("HTTP ${conn.responseCode}: $responseText")

                val rawText = JSONObject(responseText)
                    .getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                    .getJSONObject(0).getString("text")
                    .replace("```json", "").replace("```", "").trim()

                val cloned = WidgetPrefs.fromJson(JSONObject(rawText))
                FontDownloader.prefetchFonts(this, cloned)

                runOnUiThread {
                    activeConfig = cloned
                    updateActivePreview()
                    WidgetPrefs.save(this, activeConfig)
                    refreshHomeScreenWidgets()
                    btnClonePhoto.isEnabled = true
                    btnClonePhoto.text = "📷 Clone Widget from Photo"
                    Toast.makeText(this, "Exact clone applied to Home Screen!", Toast.LENGTH_LONG).show()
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
                    You are an elite Android widget designer. Create 3 distinctly different, stunning Canvas widget designs.
                    Return ONLY a raw JSON ARRAY of 3 objects (no markdown, no code fences).
                    Each object must have:
                    "stylePreset": "orb", "neon", "glass", or "minimal",
                    "bgColor": start hex color,
                    "bgColor2": end hex color,
                    "borderColor": accent/glow hex color,
                    "usePhotoBg": false,
                    "alpha": integer 190-255,
                    "radius": integer 24-64,
                    "elements": array of positioned elements (time, date, battery, text) with keys:
                      "type" ("time", "date", "battery", "text"),
                      "text" (format like "hh:mm", "EEE, MMM d", "⚡%d%%", or short text/emoji),
                      "x" (0.08 to 0.92), "y" (0.15 to 0.90), "size" (0.06 to 0.42),
                      "color" (hex), "align" ("left", "center", "right"),
                      "fontName" (real Google Font like "Caveat", "Orbitron", "Playfair Display", "Bebas Neue", "Montserrat", "Pacifico"),
                      "bold" (true/false).
                    User request: $userPrompt
                """.trimIndent()

                val payload = JSONObject().put(
                    "contents",
                    JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction))))
                )
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val responseText = stream.bufferedReader().readText()
                if (conn.responseCode !in 200..299) throw Exception("HTTP ${conn.responseCode}: $responseText")

                val rawText = JSONObject(responseText)
                    .getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                    .getJSONObject(0).getString("text")
                    .replace("```json", "").replace("```", "").trim()

                val jsonArray = JSONArray(rawText)
                val designs = mutableListOf<WidgetConfig>()
                for (i in 0 until jsonArray.length()) {
                    val cfg = WidgetPrefs.fromJson(jsonArray.getJSONObject(i))
                    FontDownloader.prefetchFonts(this, cfg)
                    designs.add(cfg)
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

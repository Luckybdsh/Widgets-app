package com.widgets.app

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
import java.util.UUID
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

    private lateinit var libraryContainer: LinearLayout
    private lateinit var tvLibraryLabel: TextView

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
        addPlusButtonOnPreview()
        setupWidgetLibrarySection()

        updateActivePreview()
        refreshLibraryUI()

        btnEditPencil.setOnClickListener { openEditorSheet() }
        btnGenerate.setOnClickListener { generate3DesignsWithAI() }
        btnClonePhoto.setOnClickListener { pickImageLauncher.launch("image/*") }

        btnSave.setOnClickListener {
            val savedCopy = activeConfig.copy(id = UUID.randomUUID().toString())
            activeConfig = savedCopy
            WidgetPrefs.save(this, activeConfig)
            WidgetPrefs.addToLibrary(this, activeConfig)
            refreshLibraryUI()
            Toast.makeText(this, "Saved to Widget Library! Tap + to place on Home Screen.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun makeCircleButton(symbol: String, bgHex: String, sizeDp: Int = 44): TextView {
        return TextView(this).apply {
            text = symbol
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(bgHex))
                setStroke(dp(2), Color.WHITE)
            }
            elevation = dp(6).toFloat()
            layoutParams = FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
    }

    private fun addPlusButtonOnPreview() {
        val parent = activeWidgetPreview.parent as? ViewGroup ?: return
        val index = parent.indexOfChild(activeWidgetPreview)
        val originalParams = activeWidgetPreview.layoutParams
        parent.removeViewAt(index)

        val wrapper = FrameLayout(this).apply {
            layoutParams = originalParams
        }
        activeWidgetPreview.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        wrapper.addView(activeWidgetPreview)

        val btnPlus = makeCircleButton("+", "#2563EB", 46).apply {
            val lp = FrameLayout.LayoutParams(dp(46), dp(46), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(12), dp(12))
            layoutParams = lp
            setOnClickListener {
                WidgetPrefs.addToLibrary(this@MainActivity, activeConfig)
                refreshLibraryUI()
                pinWidgetToHomeScreen(activeConfig)
            }
        }
        wrapper.addView(btnPlus)
        parent.addView(wrapper, index)
    }

    private fun setupWidgetLibrarySection() {
        val parent = galleryContainer.parent as? LinearLayout ?: return
        val insertIndex = parent.indexOfChild(galleryContainer) + 1

        tvLibraryLabel = TextView(this).apply {
            text = "📚 My Widget Library (Tap + to place multiple)"
            setTextColor(Color.WHITE)
            textSize = 16f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(8))
        }

        libraryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        parent.addView(tvLibraryLabel, insertIndex)
        parent.addView(libraryContainer, insertIndex + 1)
    }

    private fun refreshLibraryUI() {
        if (!::libraryContainer.isInitialized) return
        libraryContainer.removeAllViews()
        val library = WidgetPrefs.loadLibrary(this)

        if (library.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "No saved widgets yet. Tap Save or + on any widget to add it here."
                setTextColor(Color.LTGRAY)
                textSize = 13f
                setPadding(0, dp(4), 0, dp(16))
            }
            libraryContainer.addView(emptyTv)
            return
        }

        for (item in library) {
            val card = FrameLayout(this).apply {
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.setMargins(0, 0, 0, dp(14))
                layoutParams = lp
            }

            val img = ImageView(this).apply {
                setImageBitmap(WidgetRenderer.createFullPreviewBitmap(this@MainActivity, item))
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
                setOnClickListener {
                    activeConfig = item
                    updateActivePreview()
                    Toast.makeText(this@MainActivity, "Loaded into preview! Tap ✏️ to edit.", Toast.LENGTH_SHORT).show()
                }
            }
            card.addView(img)

            val btnPin = makeCircleButton("+", "#16A34A", 40).apply {
                val lp = FrameLayout.LayoutParams(dp(40), dp(40), Gravity.BOTTOM or Gravity.END)
                lp.setMargins(0, 0, dp(10), dp(10))
                layoutParams = lp
                setOnClickListener { pinWidgetToHomeScreen(item) }
            }
            card.addView(btnPin)

            val btnDelete = makeCircleButton("✕", "#DC2626", 34).apply {
                textSize = 14f
                val lp = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.TOP or Gravity.END)
                lp.setMargins(0, dp(10), dp(10), 0)
                layoutParams = lp
                setOnClickListener {
                    WidgetPrefs.removeFromLibrary(this@MainActivity, item.id)
                    refreshLibraryUI()
                }
            }
            card.addView(btnDelete)

            libraryContainer.addView(card)
        }
    }

    private fun pinWidgetToHomeScreen(config: WidgetConfig) {
        WidgetPrefs.save(this, config)
        WidgetPrefs.savePendingPin(this, config)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = AppWidgetManager.getInstance(this)
            val provider = ComponentName(this, CustomWidgetProvider::class.java)
            if (manager.isRequestPinAppWidgetSupported) {
                manager.requestPinAppWidget(provider, null, null)
                Toast.makeText(this, "Tap 'Add' to place this widget on your Home Screen!", Toast.LENGTH_SHORT).show()
                return
            }
        }
        Toast.makeText(this, "Long-press your Home Screen -> Widgets -> add this app's widget.", Toast.LENGTH_LONG).show()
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
            WidgetPrefs.addToLibrary(this, activeConfig)
            refreshLibraryUI()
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
                    Toast.makeText(this@MainActivity, "Selected! Tap + to place or ✏️ to edit.", Toast.LENGTH_SHORT).show()
                }
            }
            galleryContainer.addView(img)
        }
    }

    private fun uriToBase64AndSaveBg(uri: Uri): Pair<String, String> {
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
        val uniqueFile = WidgetPrefs.createUniquePhotoBgFile(this)
        uniqueFile.writeBytes(bytes)
        WidgetPrefs.getPhotoBgFile(this).writeBytes(bytes)
        return Pair(Base64.encodeToString(bytes, Base64.NO_WRAP), uniqueFile.absolutePath)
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
                val (base64Image, savedPhotoPath) = uriToBase64AndSaveBg(uri)
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }

                val instruction = """
                    You are a precision Android Canvas widget cloner. Analyze this widget photo and recreate its EXACT background, clock type, typography, heavy text styles, spacing, glow, overlap, and shapes.
                    Return ONLY a raw JSON object (no markdown, no code fences) with these exact keys:
                    "bgType": "solid" (for pure black/white/flat color), "gradient" (for multi-color), "transparent", or "photo" (ONLY for complex artwork/photographs),
                    "stylePreset": "minimal" (use this for clean solid/LED/LCD/StandBy/analog clocks!), "orb", "neon", or "glass",
                    "bgColor": exact primary background hex color (e.g. "#000000" or "#FFFFFF"),
                    "bgColor2": exact secondary gradient hex color (same as bgColor if solid),
                    "borderColor": exact border/glow hex color,
                    "alpha": integer 150-255,
                    "radius": integer 0-80,

                    CRITICAL CLOCK TYPE RULE:
                    - If the photo shows an ANALOG / NON-TEXT clock (hands, dial, ticks, no digital time digits), include:
                      "analogClock": {
                        "enabled": true, "cx": 0.5, "cy": 0.5, "radius": 0.42,
                        "dialColor": hex, "dialAlpha": 0-255, "ringColor": hex, "ringWidth": 0-20,
                        "tickStyle": "none"|"dots"|"lines"|"minimal4", "tickColor": hex,
                        "hourHandColor": hex, "minuteHandColor": hex, "centerDotColor": hex,
                        "handStyle": "rounded"|"sharp"
                      }
                      and leave "elements" as [] (or ONLY include visible date/battery text — NEVER add a digital time element if the clock is analog).
                    - If it is a digital/text clock, omit "analogClock" or set "enabled": false.

                    "shapes": optional JSON array of geometric accents (e.g. glowing colon dots, dividers) with keys:
                      "shape" ("circle", "rect", "line"), "x" (0.0-1.0), "y" (0.0-1.0), "w" (0.01-1.0), "h" (0.01-1.0),
                      "color" (hex), "alpha" (0-255), "radius" (0-40), "glowRadius" (0-35), "glowColor" (hex),
                    "elements": JSON array of visible text/clock/date/battery/AM-PM elements. Each element MUST have:
                      "type": "time", "date", "battery", or "text",
                      "text": SimpleDateFormat like "hh:mm", "HH:mm", "hh", "mm", "a" (AM/PM), "EEE, MMM d", "⚡%d%%", or exact text,
                      "x": exact horizontal position (0.02 to 0.98),
                      "y": exact VERTICAL CENTER of the text (0.50 = exact middle of widget),
                      "size": exact text height ratio (0.05 to 0.90 — use 0.70-0.88 for giant edge-to-edge clocks!),
                      "color": exact top/primary hex color,
                      "color2": secondary bottom hex color for vertical gradient text (or "" if solid),
                      "alpha": 0-255 (use 200-235 for translucent overlapping digits),
                      "align": "left", "center", or "right",
                      "fontName": ONLY use verified Google Fonts from this list:
                        Dot-matrix / LED: "DotGothic16", "Silkscreen", "VT323", "Press Start 2P"
                        7-segment / Digital: "Orbitron", "Chakra Petch", "Share Tech Mono", "Audiowide"
                        Chunky / Rounded / StandBy: "Fredoka", "Rubik", "Baloo 2", "Outfit"
                        Bold / Condensed: "Bebas Neue", "Anton", "Oswald", "Archivo Black"
                        Handwriting: "Caveat", "Pacifico", "Dancing Script", "Satisfy"
                        Luxury Serif: "Playfair Display", "Cinzel", "Bodoni Moda"
                        Clean Modern: "Montserrat", "Inter", "Poppins", "Space Grotesk",
                      "fontWeight": integer 400 to 900 (use 800-900 for thick chunky fonts),
                      "bold": true or false,
                      "letterSpacing": float (-0.15 to 0.40; use negative like -0.08 for overlapping chunky numbers),
                      "rotation": float (-45 to 45 degrees),
                      "glowRadius": float (0 to 35; use 15-28 for glowing LED/neon digits),
                      "glowColor": hex color,
                      "strokeWidth": float (0 to 25; use 6-18 for heavy thick text outlines),
                      "strokeColor": hex color,
                      "shadowDx": float (-20 to 20; use for 3D/offset drop shadows, else 0),
                      "shadowDy": float (-20 to 20; use for 3D/offset drop shadows, else 0),
                      "shadowColor": hex color,
                      "blendMode": "normal", "screen", or "add" (use "screen" for glowing overlapping digits).
                """.trimIndent()

                val parts = JSONArray()
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", base64Image)))
                    .put(JSONObject().put("text", instruction))

                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", 0.1)
                            .put("responseMimeType", "application/json")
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

                val cloned = WidgetPrefs.fromJson(JSONObject(rawText)).copy(
                    id = UUID.randomUUID().toString(),
                    photoPath = savedPhotoPath
                )
                FontDownloader.prefetchFonts(this, cloned)

                runOnUiThread {
                    activeConfig = cloned
                    updateActivePreview()
                    WidgetPrefs.save(this, activeConfig)
                    WidgetPrefs.addToLibrary(this, activeConfig)
                    refreshLibraryUI()
                    btnClonePhoto.isEnabled = true
                    btnClonePhoto.text = "📷 Clone Widget from Photo"
                    Toast.makeText(this, "Cloned & saved to Library! Tap + to place on Home Screen.", Toast.LENGTH_LONG).show()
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
                    You are an elite Android Canvas widget designer. Create 3 distinctly different, stunning widget designs for the user's request.
                    Return ONLY a raw JSON ARRAY of 3 objects (no markdown, no code fences).
                    Each object uses the Universal Canvas format:
                    "bgType" ("solid", "gradient", "transparent"),
                    "stylePreset" ("minimal", "orb", "neon", "glass"),
                    "bgColor", "bgColor2", "borderColor", "alpha" (180-255), "radius" (0-70),
                    "analogClock": optional {"enabled":true,"cx":0.5,"cy":0.5,"radius":0.42,"dialColor":hex,"dialAlpha":255,"ringColor":hex,"ringWidth":6,"tickStyle":"lines"|"dots"|"minimal4"|"none","tickColor":hex,"hourHandColor":hex,"minuteHandColor":hex,"centerDotColor":hex,"handStyle":"rounded"|"sharp"},
                    "shapes": optional array of {"shape":"circle"|"rect"|"line","x","y","w","h","color","alpha","radius","glowRadius","glowColor"},
                    "elements": array of {"type":"time"|"date"|"battery"|"text","text","x","y" (vertical center 0.5=middle),"size" (0.06-0.88),"color","color2" (optional gradient hex),"alpha" (180-255),"align","fontName" (real Google Font like "DotGothic16","Silkscreen","Orbitron","Fredoka","Rubik","Caveat","Playfair Display","Bebas Neue"),"fontWeight" (400-900),"bold","letterSpacing" (-0.12 to 0.3),"rotation","glowRadius" (0-30),"glowColor","strokeWidth" (0-20),"strokeColor","shadowDx" (-15 to 15),"shadowDy" (-15 to 15),"shadowColor","blendMode" ("normal"|"screen")}.
                    User request: $userPrompt
                """.trimIndent()

                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))))
                    .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))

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

package com.widgets.app

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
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
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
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

        requestBluetoothPermissionIfNeeded()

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

    private fun requestBluetoothPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.BLUETOOTH_CONNECT),
                    101
                )
            }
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
        btnClonePhoto.text = "📷 Cloning Exact Layout & Vector..."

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
                    You are an elite universal Android Canvas widget cloner. Recreate ANY widget photo (creative battery gauges, liquid-filled bolts, multi-device rings, earbuds, segmented bars, clocks, quick controls, weather, fitness, etc.) with precision.
                    Return ONLY raw JSON (no markdown) with these keys:
                    "aspectRatio": "square" (if widget is 1:1 square), "tall" (if portrait), or "wide" (if landscape rectangle),
                    "bgType": "solid"|"gradient"|"transparent"|"photo",
                    "stylePreset": "minimal"|"orb"|"neon"|"glass",
                    "bgColor": hex, "bgColor2": hex, "borderColor": hex, "alpha": 150-255, "radius": 0-100 (use 55-80 for iOS rounded squares),
                    "quickAction": "" or ("wifi"|"bluetooth"|"torch"|"sound"|"settings"),

                    1) "vectors": array of custom SVG vector shapes/icons (lightning bolts, earbuds, phone, watch, charging case, weather icons, liquid-filled shapes, etc.)!
                       Each vector uses a 0..100 SVG path coordinate box:
                       {"path": "M ... L ... C ... Z" (ONLY M,L,H,V,C,Q,Z commands in 0..100 coordinates),
                        "x": 0-1, "y": 0-1, "w": 0.04-1.0, "h": 0.04-1.0,
                        "fillColor": hex, "fillColor2": optional gradient hex,
                        "trackColor": unfilled silhouette hex (when dynamically filled, e.g. "#3A3A3C"),
                        "strokeColor": optional hex, "strokeWidth": 0-12, "alpha": 0-255,
                        "glowRadius": 0-35, "glowColor": hex,
                        "fillSource": "none"|"battery"|"bt_battery" (use "battery" for liquid-filled bolt/shape!),
                        "fillDir": "bottom"|"left", "wave": true/false (true for liquid wave crest)}.

                    2) "progressItems": array of rings, linear bars, or segmented pill blocks:
                       {"style": "ring"|"bar"|"segmented", "source": "battery"|"bt_battery"|"fixed", "fixedValue": 0-100,
                        "x": 0.05-0.95, "y": 0.05-0.95, "w": 0.1-0.9, "h": 0.04-0.45,
                        "strokeWidth": 10-35, "segments": 2-10 (for segmented bars),
                        "fillColor": hex, "fillColor2": optional gradient hex, "trackColor": hex,
                        "frameColor": optional outer border hex for segmented bar, "frameWidth": 0-12, "glowRadius": 0-25, "alpha": 255}.

                    3) "analogClock": optional {"enabled":true,"cx":0.5,"cy":0.5,"radius":0.42,"dialColor":hex,"dialAlpha":0-255,"ringColor":hex,"ringWidth":0-20,"tickStyle":"none"|"dots"|"lines"|"minimal4","tickColor":hex,"hourHandColor":hex,"minuteHandColor":hex,"centerDotColor":hex,"handStyle":"rounded"|"sharp"}.

                    4) "controls": optional interactive tiles [{"action":"wifi"|"bluetooth"|"torch"|"sound"|"settings","label":"Wi-Fi","icon":"📶","x":0.5,"y":0.5,"w":0.25,"h":0.4,"bgColor":hex,"activeColor":hex,"textColor":hex,"radius":24}].

                    5) "shapes": optional pills/dividers/circles [{"shape":"circle"|"rect"|"line","x":0-1,"y":0-1,"w":0.01-1,"h":0.01-1,"color":hex,"alpha":0-255,"radius":0-60,"glowRadius":0-35,"glowColor":hex}].

                    6) "elements": array of text items (use \n for multiline text!):
                       {"type": "time"|"date"|"battery"|"battery_status"|"charge_eta"|"bt_name"|"bt_battery"|"text",
                        "text": format like "hh:mm", "%d%%", "%s hours\nfor full charge", or exact label,
                        "x": 0.02-0.98, "y": 0.05-0.98, "size": 0.04-0.90,
                        "color": hex, "color2": optional gradient hex, "alpha": 0-255, "align": "left"|"center"|"right",
                        "fontName": Google Font ("Inter","Montserrat","Rubik","Fredoka","Orbitron","Bebas Neue","DotGothic16","Playfair Display"),
                        "fontWeight": 400-900, "bold": true/false, "letterSpacing": -0.15 to 0.4, "rotation": -45 to 45,
                        "glowRadius": 0-35, "glowColor": hex, "strokeWidth": 0-25, "strokeColor": hex,
                        "shadowDx": -20 to 20, "shadowDy": -20 to 20, "shadowColor": hex, "blendMode": "normal"|"screen"|"add"}.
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
                    You are an elite universal Android Canvas widget designer. Create 3 distinctly different, stunning widget designs for ANY user request (clocks, creative liquid battery widgets, segmented gauges, multi-device rings, earbuds, quick controls, minimal art, etc.).
                    Return ONLY a raw JSON ARRAY of 3 objects (no markdown).
                    Each object uses:
                    "aspectRatio" ("wide"|"square"|"tall"), "bgType" ("solid"|"gradient"|"transparent"), "stylePreset" ("minimal"|"orb"|"neon"|"glass"),
                    "bgColor", "bgColor2", "borderColor", "alpha" (180-255), "radius" (0-90),
                    "quickAction": "" or ("wifi"|"bluetooth"|"torch"|"sound"|"settings"),
                    "vectors": optional array of SVG paths in 0..100 space {"path":"M...Z","x","y","w","h","fillColor","fillColor2","trackColor","strokeColor","strokeWidth","alpha","glowRadius","glowColor","fillSource":"none"|"battery"|"bt_battery","fillDir":"bottom"|"left","wave":true/false},
                    "progressItems": optional array of {"style":"ring"|"bar"|"segmented","source":"battery"|"bt_battery"|"fixed","fixedValue":0-100,"x","y","w","h","strokeWidth","segments":5,"fillColor","fillColor2","trackColor","frameColor","frameWidth","glowRadius","alpha":255},
                    "analogClock": optional {"enabled":true,"cx":0.5,"cy":0.5,"radius":0.42,"dialColor":hex,"dialAlpha":255,"ringColor":hex,"ringWidth":6,"tickStyle":"lines"|"dots"|"minimal4"|"none","tickColor":hex,"hourHandColor":hex,"minuteHandColor":hex,"centerDotColor":hex,"handStyle":"rounded"|"sharp"},
                    "controls": optional array of {"action":"wifi"|"bluetooth"|"torch"|"sound"|"settings","label":"Flash","icon":"🔦","x","y","w","h","bgColor","activeColor","textColor","radius":24},
                    "shapes": optional array of {"shape":"circle"|"rect"|"line","x","y","w","h","color","alpha","radius","glowRadius","glowColor"},
                    "elements": array of {"type":"time"|"date"|"battery"|"battery_status"|"charge_eta"|"bt_name"|"bt_battery"|"text","text","x","y","size","color","color2","alpha","align","fontName","fontWeight","bold","letterSpacing","rotation","glowRadius","glowColor","strokeWidth","strokeColor","shadowDx","shadowDy","shadowColor","blendMode"}.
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

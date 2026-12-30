package com.widgets.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var activeWidgetPreview: ImageView
    private lateinit var btnEditPencil: TextView
    private lateinit var tvStatusBadge: TextView
    private lateinit var etPrompt: EditText
    private lateinit var btnGenerate: TextView
    private lateinit var btnClonePhoto: TextView
    private lateinit var btnSave: TextView
    private lateinit var btnVoicePrompt: FrameLayout
    private lateinit var btnEnhancePrompt: TextView
    private lateinit var promptChipsRow: LinearLayout
    private lateinit var variantStripContainer: LinearLayout

    private lateinit var sizeSelectorBar: LinearLayout
    private lateinit var btnSizeSmall: TextView
    private lateinit var btnSizeMedium: TextView
    private lateinit var btnSizeLarge: TextView
    private lateinit var previewCardContainer: LinearLayout
    private lateinit var aiCreatorCard: LinearLayout
    private lateinit var promptInputBox: LinearLayout

    private lateinit var homeTabView: View
    private lateinit var libraryTabView: ScrollView
    private lateinit var exploreTabView: ScrollView
    private lateinit var settingsTabView: ScrollView
    private lateinit var libraryContainer: LinearLayout
    private lateinit var exploreContainer: LinearLayout

    private lateinit var navStudioTab: LinearLayout
    private lateinit var navLibraryTab: LinearLayout
    private lateinit var navExploreTab: LinearLayout
    private lateinit var navSettingsTab: LinearLayout

    private var btnRegeneratePreview: View? = null
    private var btnAiEditPreview: TextView? = null
    private var btnUndoPreview: View? = null
    private var btnZonesBadge: TextView? = null

    private var previewLoadingOverlay: LinearLayout? = null
    private var tvLoadingBadge: ImageView? = null
    private var tvLoadingTitle: TextView? = null
    private var tvLoadingSubtitle: TextView? = null
    private var tvLoadingCountdown: TextView? = null
    private var libraryFilterRow: LinearLayout? = null
    private var selectedLibraryFilter: String = "all"

    // Bundled app fonts (already shipped for widget rendering; reused here so
    // API-24 devices get the same typography without @font resources).
    private val fontBold: Typeface by lazy {
        Typeface.createFromAsset(resources.assets, "fonts/PlusJakartaSans-Bold.ttf")
    }
    private val fontBody: Typeface by lazy {
        Typeface.createFromAsset(resources.assets, "fonts/Inter-SemiBold.ttf")
    }
    private var loadingTimer: CountDownTimer? = null
    private var loadingPulseAnimator: ObjectAnimator? = null

    private var activeConfig: WidgetConfig = WidgetConfig()
    private var currentVariants: List<WidgetConfig> = emptyList()
    private var selectedVariantIndex: Int = 0
    private val undoStack = ArrayDeque<WidgetConfig>()
    private var lastClonedUri: Uri? = null
    private var lastGeneratedPrompt: String = ""
    private var lastSourceType: String = ""

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) cloneWidgetFromPhoto(uri, isRegenerate = false)
    }

    private val pickBgPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) applyCustomBackgroundPhoto(uri)
    }

    private val voicePromptLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                etPrompt.setText(spoken)
                etPrompt.setSelection(spoken.length)
            }
        }
    }

        private val cloneStatusReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val step = intent?.getStringExtra(WidgetCloneService.EXTRA_STATUS_STEP) ?: return
            val msg = intent.getStringExtra(WidgetCloneService.EXTRA_STATUS_MSG) ?: ""
            when (step) {
                "pass1" -> updatePreviewLoading("Step 1 of 2: Building the base widget", msg, 35)
                "pass2" -> {
                    activeConfig = WidgetPrefs.load(this@MainActivity)
                    updateSizeSelectorUI()
                    updateActivePreview()
                    updatePreviewLoading("Step 2 of 2: Deep visual polish", msg, 25)
                }
                "done" -> {
                    hidePreviewLoading()
                    activeConfig = WidgetPrefs.load(this@MainActivity)
                    updateSizeSelectorUI()
                    updateActivePreview()
                    refreshLibraryUI()
                    btnClonePhoto.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnClonePhoto.text = "Clone from photo"
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                }
                "error" -> {
                    hidePreviewLoading()
                    btnClonePhoto.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnClonePhoto.text = "Clone from photo"
                    Toast.makeText(this@MainActivity, "Clone Error: $msg", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val filter = android.content.IntentFilter(WidgetCloneService.ACTION_CLONE_STATUS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(cloneStatusReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(cloneStatusReceiver, filter)
        }
    }

    override fun onStop() {
        super.onStop()
        try { unregisterReceiver(cloneStatusReceiver) } catch (_: Exception) {}
    }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)

        setupTabbedRootLayout()

        activeWidgetPreview = homeTabView.findViewById(R.id.activeWidgetPreview)
        btnEditPencil = homeTabView.findViewById(R.id.btnEditPencil)
        tvStatusBadge = homeTabView.findViewById(R.id.tvStatusBadge)
        etPrompt = homeTabView.findViewById(R.id.etPrompt)
        btnGenerate = homeTabView.findViewById(R.id.btnGenerate)
        btnClonePhoto = homeTabView.findViewById(R.id.btnClonePhoto)
        btnSave = homeTabView.findViewById(R.id.btnSave)
        btnVoicePrompt = homeTabView.findViewById(R.id.btnVoicePrompt)
        btnEnhancePrompt = homeTabView.findViewById(R.id.btnEnhancePrompt)
        promptChipsRow = homeTabView.findViewById(R.id.promptChipsRow)
        variantStripContainer = homeTabView.findViewById(R.id.variantStripContainer)

        sizeSelectorBar = homeTabView.findViewById(R.id.sizeSelectorBar)
        btnSizeSmall = homeTabView.findViewById(R.id.btnSizeSmall)
        btnSizeMedium = homeTabView.findViewById(R.id.btnSizeMedium)
        btnSizeLarge = homeTabView.findViewById(R.id.btnSizeLarge)
        previewCardContainer = homeTabView.findViewById(R.id.previewCardContainer)
        aiCreatorCard = homeTabView.findViewById(R.id.aiCreatorCard)
        promptInputBox = homeTabView.findViewById(R.id.promptInputBox)

        styleModernStudioUI()
        populateQuickPromptChips()
        requestBluetoothPermissionIfNeeded()

        activeConfig = WidgetPrefs.load(this)
        addPreviewActionButtons()
        updateSizeSelectorUI()

        updateActivePreview()
        refreshLibraryUI()
        populateExploreTemplates()
        selectTab(0)

        btnEditPencil.setOnClickListener {
            try {
                openEditorSheet()
            } catch (t: Throwable) {
                CrashLogger.save(this, t)
                showDiagnostics("Couldn't open the Style panel", t.stackTraceToString())
            }
        }
        tvStatusBadge.setOnClickListener { selectTab(1) }
        btnGenerate.setOnClickListener { generate3DesignsWithAI() }
        btnClonePhoto.setOnClickListener { pickImageLauncher.launch("image/*") }
        btnVoicePrompt.setOnClickListener { launchVoiceInput() }
        btnEnhancePrompt.setOnClickListener { enhancePromptWithAI() }

        btnSizeSmall.setOnClickListener { switchWidgetSize("square") }
        btnSizeMedium.setOnClickListener { switchWidgetSize("wide") }
        btnSizeLarge.setOnClickListener { switchWidgetSize("tall") }

        btnSave.setOnClickListener {
            WidgetPrefs.save(this, activeConfig)
            val updatedCount = syncMatchingHomeScreenWidgets(activeConfig)
            if (updatedCount > 0) {
                Toast.makeText(this, "Updated $updatedCount widget(s) on your Home Screen!", Toast.LENGTH_SHORT).show()
            } else {
                pinWidgetToHomeScreen(activeConfig)
            }
        }

        applyTypography(window.decorView)
        maybeShowLastCrash()
    }

    private fun maybeShowLastCrash() {
        val report = CrashLogger.takeLastCrash(this) ?: return
        window.decorView.post { showDiagnostics("Last session stopped unexpectedly", report) }
    }

    private fun showDiagnostics(title: String, details: String) {
        if (isFinishing || isDestroyed) return
        try {
            val message = if (details.length > 4000) details.take(4000) + "\n… (truncated)" else details
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Copy details") { _, _ ->
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Widgets Studio crash", details))
                    Toast.makeText(this, "Copied — paste it in the chat", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Dismiss", null)
                .show()
        } catch (_: Throwable) {
        }
    }

    private fun styleModernStudioUI() {
        // Surface shapes now live in activity_main.xml; only tint the leading
        // vector icons here so button/badge states stay easy to maintain.
        fun tintStartIcon(view: TextView, colorHex: String) {
            val drawable = view.compoundDrawablesRelative.firstOrNull { it != null } ?: return
            drawable.mutate().setTint(Color.parseColor(colorHex))
        }

        tintStartIcon(btnEditPencil, "#63D5C5")
        tintStartIcon(tvStatusBadge, "#63D5C5")
        tintStartIcon(btnEnhancePrompt, "#63D5C5")
        tintStartIcon(btnClonePhoto, "#A79BFF")
    }

    private fun switchWidgetSize(aspect: String) {
        if (activeConfig.aspectRatio == aspect) return
        pushUndoState()
        activeConfig = activeConfig.copy(aspectRatio = aspect)
        WidgetPrefs.save(this, activeConfig)
        updateSizeSelectorUI()
        updateActivePreview()
    }

    private fun updateSizeSelectorUI() {
        val activeBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(Color.parseColor("#2B2748"))
            setStroke(dp(1), Color.parseColor("#558B7CFF"))
        }
        val transparentBg = GradientDrawable().apply { setColor(Color.TRANSPARENT) }

        val isSmall = activeConfig.aspectRatio == "square"
        val isLarge = activeConfig.aspectRatio == "tall"
        val isMedium = !isSmall && !isLarge

        btnSizeSmall.text = if (isSmall) "Small (2×2) • Active" else "Small (2×2)"
        btnSizeMedium.text = if (isMedium) "Medium (4×2) • Active" else "Medium (4×2)"
        btnSizeLarge.text = if (isLarge) "Large (4×4) • Active" else "Large (4×4)"

        btnSizeSmall.background = if (isSmall) activeBg else transparentBg
        btnSizeMedium.background = if (isMedium) activeBg else transparentBg
        btnSizeLarge.background = if (isLarge) activeBg else transparentBg

        btnSizeSmall.setTextColor(if (isSmall) Color.parseColor("#F5F5F7") else Color.parseColor("#A1A1AA"))
        btnSizeMedium.setTextColor(if (isMedium) Color.parseColor("#F5F5F7") else Color.parseColor("#A1A1AA"))
        btnSizeLarge.setTextColor(if (isLarge) Color.parseColor("#F5F5F7") else Color.parseColor("#A1A1AA"))
    }

    private fun populateQuickPromptChips() {
        val chips = listOf(
            "Weather & clock" to "Sleek dark glass multi-tasker widget with large digital clock on the left, weather forecast on top right, and battery percentage on bottom right",
            "System info" to "Futuristic cyber dashboard widget showing battery %, RAM usage, storage free, and live time",
            "Music player" to "Minimal dark music player & clock multi-tasker widget with album art wave, time, and battery ring",
            "Calendar & tasks" to "Clean modern widget with today's date and day on top, live clock, next alarm, and battery status",
            "Minimalist" to "Ultra-clean Nothing OS inspired dot-matrix clock, date, and battery multi-tasker widget"
        )
        promptChipsRow.removeAllViews()
        for ((label, promptText) in chips) {
            val chip = TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#F5F5F7"))
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(13), dp(9), dp(13), dp(9))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18).toFloat()
                    setColor(Color.parseColor("#1C1C25"))
                    setStroke(dp(1), Color.parseColor("#2A2A35"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, dp(8), 0) }
                setOnClickListener {
                    etPrompt.setText(promptText)
                    etPrompt.setSelection(promptText.length)
                }
            }
            promptChipsRow.addView(chip)
        }
    }

    private fun launchVoiceInput() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe your widget...")
            }
            voicePromptLauncher.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Voice input not available on this device.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun enhancePromptWithAI() {
        val rawPrompt = etPrompt.text.toString().trim()
        if (rawPrompt.isEmpty()) {
            Toast.makeText(this, "Type a short idea first to enhance it.", Toast.LENGTH_SHORT).show()
            return
        }
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "API key missing in GitHub Secrets.", Toast.LENGTH_LONG).show()
            return
        }

        btnEnhancePrompt.isEnabled = false
        btnEnhancePrompt.text = "Enhancing..."
        thread {
            try {
                val instruction = """
                    Rewrite this short Android widget idea into a vivid, concise 1-sentence UI design prompt specifying colors, layout regions, typography, and multi-tasker features.
                    Return ONLY raw JSON: {"enhanced": "your improved prompt"}
                    Input: $rawPrompt
                """.trimIndent()
                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instruction)))))
                    .put("generationConfig", JSONObject().put("temperature", 0.5).put("responseMimeType", "application/json"))

                val raw = callGeminiWithRetry(apiKey, payload, expectArray = false, models = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash"))
                val improved = JSONObject(raw).optString("enhanced", rawPrompt).trim()
                runOnUiThread {
                    etPrompt.setText(improved)
                    etPrompt.setSelection(improved.length)
                    btnEnhancePrompt.isEnabled = true
                    btnEnhancePrompt.text = "Enhance prompt"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Enhance failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    btnEnhancePrompt.isEnabled = true
                    btnEnhancePrompt.text = "Enhance prompt"
                }
            }
        }
    }

    private fun showAutoZonesSummary() {
        val hotspots = activeConfig.hotspots
        val message = if (hotspots.isEmpty()) {
            "This widget uses automatic smart tap detection.\n\nGenerate or clone a multi-tasker widget and AI will automatically map each feature's exact area (Clock, Weather, Battery, Calendar, etc.)."
        } else {
            val lines = hotspots.joinToString("\n") { hs ->
                "• ${hs.action.uppercase()}  →  Area (${hs.x}%, ${hs.y}%) • ${hs.w}%×${hs.h}%"
            }
            "AI automatically mapped ${hotspots.size} interactive feature area(s) on this widget:\n\n$lines"
        }
        AlertDialog.Builder(this)
            .setTitle("AI tap zones")
            .setMessage(message)
            .setPositiveButton("Got it", null)
            .show()
    }

    private fun renderVariantStrip() {
        variantStripContainer.removeAllViews()
        if (currentVariants.isEmpty()) {
            variantStripContainer.visibility = View.GONE
            return
        }
        variantStripContainer.visibility = View.VISIBLE

        currentVariants.forEachIndexed { idx, config ->
            val isSelected = idx == selectedVariantIndex
            val itemCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(dp(4), 0, dp(4), 0)
                }
                setOnClickListener {
                    selectedVariantIndex = idx
                    pushUndoState()
                    activeConfig = config
                    updateSizeSelectorUI()
                    updateActivePreview()
                    renderVariantStrip()
                }
            }

            val thumbBox = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64))
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.parseColor("#1C1C25"))
                    setStroke(
                        dp(if (isSelected) 2 else 1),
                        Color.parseColor(if (isSelected) "#8B7CFF" else "#262633")
                    )
                }
            }

            val img = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            thumbBox.addView(img)
            HtmlWidgetRenderer.renderToBitmap(this, config) { bmp -> img.setImageBitmap(bmp) }

            val label = TextView(this).apply {
                text = if (isSelected) "Variant ${idx + 1} (Current)" else "Variant ${idx + 1}"
                setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#A1A1AA"))
                textSize = 10f
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            }

            itemCol.addView(thumbBox)
            itemCol.addView(label)
            variantStripContainer.addView(itemCol)
        }
        applyTypography(variantStripContainer)
    }

    override fun onDestroy() {
        super.onDestroy()
        loadingTimer?.cancel()
        loadingPulseAnimator?.cancel()
    }

    private fun showPreviewLoading(title: String, subtitle: String, estimatedSeconds: Int) {
        runOnUiThread {
            previewLoadingOverlay?.visibility = View.VISIBLE
            tvLoadingTitle?.text = title
            tvLoadingSubtitle?.text = subtitle

            loadingPulseAnimator?.cancel()
            tvLoadingBadge?.let { badge ->
                loadingPulseAnimator = ObjectAnimator.ofPropertyValuesHolder(
                    badge,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.16f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.16f, 1f),
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.75f, 1f, 0.75f)
                ).apply {
                    duration = 1200L
                    repeatCount = ValueAnimator.INFINITE
                    start()
                }
            }

            startCountdown(estimatedSeconds)
        }
    }

    private fun updatePreviewLoading(title: String, subtitle: String, estimatedSeconds: Int) {
        runOnUiThread {
            previewLoadingOverlay?.visibility = View.VISIBLE
            tvLoadingTitle?.text = title
            tvLoadingSubtitle?.text = subtitle
            startCountdown(estimatedSeconds)
        }
    }

    private fun startCountdown(seconds: Int) {
        loadingTimer?.cancel()
        tvLoadingCountdown?.text = "~${seconds}s remaining"
        loadingTimer = object : CountDownTimer(seconds * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secLeft = ((millisUntilFinished + 999L) / 1000L).toInt()
                tvLoadingCountdown?.text = "~${secLeft}s remaining"
            }

            override fun onFinish() {
                tvLoadingCountdown?.text = "Almost done..."
            }
        }.start()
    }

    private fun hidePreviewLoading() {
        runOnUiThread {
            loadingTimer?.cancel()
            loadingPulseAnimator?.cancel()
            previewLoadingOverlay?.visibility = View.GONE
        }
    }

    private fun extractCleanJson(raw: String, expectArray: Boolean = false): String {
        val cleaned = raw
            .replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val openChar = if (expectArray) '[' else '{'
        val closeChar = if (expectArray) ']' else '}'
        val start = cleaned.indexOf(openChar)
        val end = cleaned.lastIndexOf(closeChar)
        return if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
    }

    private fun callGeminiWithRetry(
        apiKey: String,
        payload: JSONObject,
        expectArray: Boolean = false,
        models: List<String> = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")
    ): String {
        var lastError = "Unknown error"

        for (model in models) {
            for (attempt in 1..2) {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    connectTimeout = 20000
                    readTimeout = 120000
                    doOutput = true
                }

                try {
                    OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val responseText = stream?.bufferedReader()?.readText() ?: ""

                    if (code in 200..299) {
                        val raw = JSONObject(responseText)
                            .getJSONArray("candidates").getJSONObject(0)
                            .getJSONObject("content").getJSONArray("parts")
                            .getJSONObject(0).getString("text")
                        return extractCleanJson(raw, expectArray)
                    }

                    lastError = "HTTP $code: $responseText"
                    if (code == 503 || code == 429) {
                        Thread.sleep(1500L * attempt)
                    } else {
                        break
                    }
                } catch (e: Exception) {
                    lastError = e.message ?: "Network timeout"
                    break
                } finally {
                    conn.disconnect()
                }
            }
        }
        throw Exception(lastError)
    }

    private fun pushUndoState() {
        undoStack.addLast(activeConfig)
        if (undoStack.size > 15) undoStack.removeFirst()
        updateUndoButtonVisibility()
    }

    private fun performUndo() {
        if (undoStack.isEmpty()) return
        activeConfig = undoStack.removeLast()
        WidgetPrefs.save(this, activeConfig)
        updateSizeSelectorUI()
        updateActivePreview()
        updateUndoButtonVisibility()
        Toast.makeText(this, "Undid last change", Toast.LENGTH_SHORT).show()
    }

    private fun updateUndoButtonVisibility() {
        btnUndoPreview?.visibility = if (undoStack.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun syncMatchingHomeScreenWidgets(config: WidgetConfig): Int {
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, CustomWidgetProvider::class.java))
        val matched = WidgetPrefs.updateMatchingHomeWidgets(this, config, ids)
        for (wid in matched) {
            CustomWidgetProvider.updateAppWidget(this, manager, wid)
        }
        return matched.size
    }

    private fun applyCustomBackgroundPhoto(uri: Uri) {
        thread {
            try {
                val input = contentResolver.openInputStream(uri) ?: throw Exception("Cannot read photo")
                val original = BitmapFactory.decodeStream(input)
                input.close()

                val maxDim = 900
                val scale = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
                val resized = Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).toInt().coerceAtLeast(1),
                    (original.height * scale).toInt().coerceAtLeast(1),
                    true
                )

                val outFile = File(filesDir, "bg_photo_${System.currentTimeMillis()}.jpg")
                outFile.outputStream().use { resized.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                resized.recycle()

                runOnUiThread {
                    pushUndoState()
                    // If the card background was fully opaque the new photo would be
                    // invisible, so drop it to a translucent default the first time.
                    val cardAlpha = if (activeConfig.bgAlpha >= 245) 115 else activeConfig.bgAlpha
                    activeConfig = activeConfig.copy(
                        bgPhotoPath = outFile.absolutePath,
                        bgAlpha = cardAlpha,
                        photoAlpha = 255
                    )
                    WidgetPrefs.save(this, activeConfig)
                    updateActivePreview()
                    syncMatchingHomeScreenWidgets(activeConfig)
                    Toast.makeText(this, "Background photo applied! Fine-tune it with the opacity & blur sliders in Style.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Photo Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun setupTabbedRootLayout() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0B0B0F"))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        homeTabView = layoutInflater.inflate(R.layout.activity_main, contentFrame, false)
        contentFrame.addView(homeTabView)

        // Library Tab
        libraryTabView = buildLibraryTabView()
        contentFrame.addView(libraryTabView)

        // Explore Tab
        exploreTabView = buildExploreTabView()
        contentFrame.addView(exploreTabView)

        // Settings Tab
        settingsTabView = buildSettingsTabView()
        contentFrame.addView(settingsTabView)

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#262633"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#111118"))
            setPadding(dp(12), dp(8), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        navStudioTab = makeBottomNavItem(R.drawable.ic_ws_home, "Studio") { selectTab(0) }
        navLibraryTab = makeBottomNavItem(R.drawable.ic_ws_library, "Library") { selectTab(1) }
        navExploreTab = makeBottomNavItem(R.drawable.ic_ws_explore, "Explore") { selectTab(2) }
        navSettingsTab = makeBottomNavItem(R.drawable.ic_ws_tune, "Settings") { selectTab(3) }

        bottomBar.addView(navStudioTab)
        bottomBar.addView(navLibraryTab)
        bottomBar.addView(navExploreTab)
        bottomBar.addView(navSettingsTab)

        root.addView(contentFrame)
        root.addView(divider)
        root.addView(bottomBar)

        // Keep the tab bar clear of the gesture/status bars without changing
        // any of the existing tab content or navigation behaviour.
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )
            view.setPadding(bars.left, bars.top, bars.right, 0)
            bottomBar.setPadding(dp(12), dp(8), dp(12), dp(10) + bars.bottom)
            insets
        }

        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun updateLibraryFilterChips() {
        val row = libraryFilterRow ?: return
        for (i in 0 until row.childCount) {
            val chip = row.getChildAt(i) as? TextView ?: continue
            val selected = chip.tag == selectedLibraryFilter
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(19).toFloat()
                setColor(Color.parseColor(if (selected) "#2B2748" else "#14141B"))
                setStroke(dp(1), Color.parseColor(if (selected) "#8B7CFF" else "#262633"))
            }
            chip.setTextColor(Color.parseColor(if (selected) "#F5F5F7" else "#A1A1AA"))
            chip.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            applyTypography(chip)
        }
    }

    private fun buildLibraryTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B0B0F"))
            visibility = View.GONE
        }

        val libInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val libTitle = TextView(this).apply {
            text = "Library"
            setTextColor(Color.parseColor("#F5F5F7"))
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnBackupLib = TextView(this).apply {
            text = "Backup"
            setTextColor(Color.WHITE)
            textSize = 12f
            includeFontPadding = false
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(19).toFloat()
                setColor(Color.parseColor("#1C1C25"))
                setStroke(dp(1), Color.parseColor("#34344A"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, dp(8), 0) }
            setOnClickListener { backupLibraryAsUid() }
            applyStartIcon(this, R.drawable.ic_ws_cloud)
        }

        val btnImportUid = TextView(this).apply {
            text = "Import"
            setTextColor(Color.WHITE)
            textSize = 12f
            includeFontPadding = false
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(19).toFloat()
                setColor(Color.parseColor("#7C6CFF"))
                setStroke(dp(1), Color.parseColor("#8B7CFF"))
            }
            setOnClickListener { openImportUidDialog() }
            applyStartIcon(this, R.drawable.ic_ws_download)
        }

        headerRow.addView(libTitle)
        headerRow.addView(btnBackupLib)
        headerRow.addView(btnImportUid)

        val libSub = TextView(this).apply {
            text = "Tap a widget to open it in Studio. Use + to place it, or share to send its code."
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 12f
            setPadding(0, dp(6), 0, dp(16))
        }

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(16)) }
        }
        libraryFilterRow = filterRow
        listOf("all" to "All", "wide" to "Medium", "square" to "Small", "tall" to "Large")
            .forEachIndexed { index, (value, label) ->
                val chip = TextView(this).apply {
                    text = label
                    tag = value
                    textSize = 12f
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setPadding(dp(8), dp(9), dp(8), dp(9))
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply {
                        setMargins(if (index == 0) 0 else dp(6), 0, 0, 0)
                    }
                    setOnClickListener {
                        selectedLibraryFilter = value
                        updateLibraryFilterChips()
                        refreshLibraryUI()
                    }
                }
                filterRow.addView(chip)
            }
        updateLibraryFilterChips()

        libraryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        libInner.addView(headerRow)
        libInner.addView(libSub)
        libInner.addView(filterRow)
        libInner.addView(libraryContainer)
        scroll.addView(libInner)
        return scroll
    }

    private fun buildExploreTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B0B0F"))
            visibility = View.GONE
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }

        val title = TextView(this).apply {
            text = "Explore templates"
            setTextColor(Color.parseColor("#F5F5F7"))
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
        }
        val sub = TextView(this).apply {
            text = "Tap any multi-tasker widget template to load it into Studio."
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 12f
            setPadding(0, dp(4), 0, dp(16))
        }

        exploreContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        inner.addView(title)
        inner.addView(sub)
        inner.addView(exploreContainer)
        scroll.addView(inner)
        return scroll
    }

        private fun populateExploreTemplates(forceRefresh: Boolean = false) {
        exploreContainer.removeAllViews()

        val loadingTv = TextView(this).apply {
            text = "Loading templates..."
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(40), dp(16), dp(24))
        }
        exploreContainer.addView(loadingTv)

        ExploreWidgets.fetchAll(this, forceRefresh) { templates ->
            runOnUiThread {
                exploreContainer.removeAllViews()

                if (templates.isEmpty()) {
                    val emptyTv = TextView(this).apply {
                        text = if (ExploreWidgets.lastError.isNotBlank()) {
    "Could not load Explore widgets:\n${ExploreWidgets.lastError}"
} else {
    "No Explore widgets found in explore.json."
}

                        setTextColor(Color.parseColor("#A1A1AA"))
                        textSize = 13f
                        gravity = Gravity.CENTER
                        setPadding(dp(16), dp(40), dp(16), dp(16))
                    }
                    val retryBtn = TextView(this).apply {
                        text = "Retry"
                        setTextColor(Color.WHITE)
                        textSize = 13f
                        includeFontPadding = false
                        setTypeface(null, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        setPadding(dp(18), dp(10), dp(18), dp(10))
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(19).toFloat()
                            setColor(Color.parseColor("#7C6CFF"))
                        }
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { gravity = Gravity.CENTER_HORIZONTAL }
                        setOnClickListener { populateExploreTemplates(forceRefresh = true) }
                        applyStartIcon(this, R.drawable.ic_ws_refresh)
                    }
                    exploreContainer.addView(emptyTv)
                    exploreContainer.addView(retryBtn)
                    applyTypography(exploreContainer)
                    return@runOnUiThread
                }

                for (tpl in templates) {
                    val card = FrameLayout(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(190)
                        ).apply { setMargins(0, 0, 0, dp(14)) }
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = dp(24).toFloat()
                            setColor(Color.parseColor("#14141B"))
                            setStroke(dp(1), Color.parseColor("#262633"))
                        }
                        elevation = dp(2).toFloat()
                        setPadding(dp(12), dp(12), dp(12), dp(12))
                        setOnClickListener {
                            pushUndoState()
                            activeConfig = tpl.copy(id = UUID.randomUUID().toString())
                            updateSizeSelectorUI()
                            updateActivePreview()
                            selectTab(0)
                            Toast.makeText(this@MainActivity, "Loaded into Studio!", Toast.LENGTH_SHORT).show()
                        }
                    }

                    val img = ImageView(this).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    }
                    card.addView(img)
                    HtmlWidgetRenderer.renderToBitmap(this, tpl) { bmp -> img.setImageBitmap(bmp) }

                    val btnPin = makeActionBadge(
                        symbol = "+",
                        bgColorHex = "#0F766E",
                        textColorHex = "#FFFFFF",
                        strokeColorHex = "#55FFFFFF",
                        sizeDp = 34,
                        textSp = 18f,
                        iconRes = R.drawable.ic_ws_plus
                    ).apply {
                        contentDescription = "Place template on home screen"
                        val lp = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.BOTTOM or Gravity.END)
                        lp.setMargins(0, 0, dp(6), dp(6))
                        layoutParams = lp
                        setOnClickListener {
                            pinWidgetToHomeScreen(tpl.copy(id = UUID.randomUUID().toString()))
                        }
                    }
                    card.addView(btnPin)

                    exploreContainer.addView(card)
                }
                applyTypography(exploreContainer)
            }
        }
    }


    private fun buildSettingsTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B0B0F"))
            visibility = View.GONE
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(28))
        }

        val title = TextView(this).apply {
            text = "Settings"
            setTextColor(Color.parseColor("#F5F5F7"))
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(16))
        }
        inner.addView(title)

        fun makeSettingCard(
            iconRes: Int,
            iconBubbleHex: String,
            iconTintHex: String,
            heading: String,
            detail: String,
            onClick: () -> Unit
        ): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor(Color.parseColor("#14141B"))
                    setStroke(dp(1), Color.parseColor("#262633"))
                }

                val iconBubble = FrameLayout(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(14).toFloat()
                        setColor(Color.parseColor(iconBubbleHex))
                    }
                }
                val settingIcon = ImageView(this@MainActivity).apply {
                    setImageResource(iconRes)
                    setColorFilter(Color.parseColor(iconTintHex))
                    layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
                }
                iconBubble.addView(settingIcon)

                val textColumn = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(14), 0, dp(10), 0)
                    }
                    addView(TextView(this@MainActivity).apply {
                        text = heading
                        setTextColor(Color.parseColor("#F5F5F7"))
                        textSize = 15f
                        setTypeface(null, Typeface.BOLD)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = detail
                        setTextColor(Color.parseColor("#A1A1AA"))
                        textSize = 12.5f
                        setPadding(0, dp(4), 0, 0)
                    })
                }

                val chevron = TextView(this@MainActivity).apply {
                    text = "›"
                    setTextColor(Color.parseColor("#71717A"))
                    textSize = 24f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(24), LinearLayout.LayoutParams.WRAP_CONTENT)
                }

                addView(iconBubble)
                addView(textColumn)
                addView(chevron)
                setOnClickListener { onClick() }
            }
        }

        inner.addView(makeSettingCard(R.drawable.ic_ws_cloud, "#2B2748", "#A79BFF", "Backup library", "Export all saved widgets as a single shareable LIB-ID") {
            backupLibraryAsUid()
        })
        inner.addView(makeSettingCard(R.drawable.ic_ws_download, "#173B38", "#63D5C5", "Import widget or backup", "Restore a widget or library using a WGT- or LIB- code") {
            openImportUidDialog()
        })
        inner.addView(makeSettingCard(R.drawable.ic_ws_target, "#3A2230", "#FB8A7A", "Multi-tasker tap zones", "AI automatically maps tap areas to each widget feature (clock, weather, battery, calendar, etc.)") {
            showAutoZonesSummary()
        })

        scroll.addView(inner)
        return scroll
    }

    private fun makeBottomNavItem(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener { onClick() }

            val topIndicator = View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(3)).apply {
                    setMargins(0, 0, 0, dp(5))
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(2).toFloat()
                    setColor(Color.parseColor("#8B7CFF"))
                }
                visibility = View.INVISIBLE
            }

            val iconBubble = FrameLayout(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(58), dp(32))
                background = GradientDrawable().apply { setColor(Color.TRANSPARENT) }
            }
            val iconView = ImageView(this@MainActivity).apply {
                setImageResource(iconRes)
                setColorFilter(Color.parseColor("#A1A1AA"))
                layoutParams = FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER)
            }
            iconBubble.addView(iconView)

            val labelTv = TextView(this@MainActivity).apply {
                text = label
                textSize = 11.5f
                setTextColor(Color.parseColor("#A1A1AA"))
                gravity = Gravity.CENTER
                setPadding(0, dp(3), 0, 0)
            }

            addView(topIndicator)
            addView(iconBubble)
            addView(labelTv)
        }
    }

    private fun selectTab(tabIndex: Int) {
        val tabViews = listOf(homeTabView, libraryTabView, exploreTabView, settingsTabView)
        tabViews.forEachIndexed { idx, tabView ->
            val active = idx == tabIndex
            tabView.visibility = if (active) View.VISIBLE else View.GONE
            tabView.animate().cancel()
            tabView.alpha = if (active) 0f else 1f
            tabView.translationY = if (active) dp(10).toFloat() else 0f
        }
        tabViews[tabIndex].animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180L)
            .start()

        if (tabIndex == 1) refreshLibraryUI()
        if (tabIndex == 2) populateExploreTemplates(forceRefresh = true)

        val tabs = listOf(navStudioTab, navLibraryTab, navExploreTab, navSettingsTab)
        tabs.forEachIndexed { idx, tab ->
            val active = idx == tabIndex
            tab.getChildAt(0).visibility = if (active) View.VISIBLE else View.INVISIBLE

            val iconBubble = tab.getChildAt(1)
            iconBubble.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                if (active) {
                    setColor(Color.parseColor("#2B2748"))
                    setStroke(dp(1), Color.parseColor("#558B7CFF"))
                } else {
                    setColor(Color.TRANSPARENT)
                }
            }
            (iconBubble as? FrameLayout)?.getChildAt(0)?.let { iconChild ->
                (iconChild as? ImageView)?.setColorFilter(
                    Color.parseColor(if (active) "#C4B5FD" else "#A1A1AA")
                )
            }

            (tab.getChildAt(2) as? TextView)?.apply {
                setTextColor(Color.parseColor(if (active) "#C4B5FD" else "#A1A1AA"))
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
            }
        }
    }


    private fun uploadJsonForShortKey(jsonPayload: String): String {
        val bytes = jsonPayload.toByteArray(Charsets.UTF_8)
        val url = URL("https://api.pastes.dev/post")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "WidgetsAI-Android/1.0")
            setFixedLengthStreamingMode(bytes.size)
            connectTimeout = 10000
            readTimeout = 10000
            doOutput = true
        }
        conn.outputStream.use { it.write(bytes) }

        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val resp = stream?.bufferedReader()?.readText()?.trim() ?: ""
        if (conn.responseCode !in 200..299 || resp.isBlank()) {
            throw Exception("Server error (${conn.responseCode})")
        }
        return JSONObject(resp).getString("key").trim()
    }

    private fun backupLibraryAsUid() {
        val library = WidgetPrefs.loadLibrary(this)
        if (library.isEmpty()) {
            Toast.makeText(this, "Your library is empty! Save some widgets first.", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Backing up ${library.size} widget(s)...", Toast.LENGTH_SHORT).show()

        val widgetsArr = JSONArray()
        for (item in library) {
            widgetsArr.put(WidgetPrefs.toJson(item.copy(bgPhotoPath = "")))
        }
        val bundleJson = JSONObject().apply {
            put("type", "library_backup")
            put("widgets", widgetsArr)
        }.toString()

        thread {
            try {
                val shortCode = uploadJsonForShortKey(bundleJson)
                val backupUid = "LIB-$shortCode"

                runOnUiThread {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Library Backup UID", backupUid))

                    AlertDialog.Builder(this)
                        .setTitle("Library backup ready")
                        .setMessage("Backed up ${library.size} widget(s)!\n\nYour Master Backup ID (copied to clipboard):\n\n$backupUid\n\nPaste this ID in Library → Import on any phone to restore all widgets.")
                        .setPositiveButton("Share") { _, _ ->
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "My Widgets Library Backup ID: $backupUid")
                            }
                            startActivity(Intent.createChooser(shareIntent, "Share Backup ID"))
                        }
                        .setNegativeButton("Done", null)
                        .show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Backup failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun shareWidgetAsUid(item: WidgetConfig) {
        Toast.makeText(this, "Generating Widget UID...", Toast.LENGTH_SHORT).show()
        val payloadJson = WidgetPrefs.toJson(item.copy(bgPhotoPath = "")).toString()

        thread {
            try {
                val shortCode = uploadJsonForShortKey(payloadJson)
                val widgetUid = "WGT-$shortCode"

                runOnUiThread {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Widget UID", widgetUid))

                    AlertDialog.Builder(this)
                        .setTitle("Widget UID Ready")
                        .setMessage("Your Widget ID has been copied to clipboard:\n\n$widgetUid\n\nAnyone can paste this ID in Library → Import.")
                        .setPositiveButton("Share") { _, _ ->
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "Import my custom widget using UID: $widgetUid")
                            }
                            startActivity(Intent.createChooser(shareIntent, "Share Widget UID"))
                        }
                        .setNegativeButton("Done", null)
                        .show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Share failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun openImportUidDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }

        val input = EditText(this).apply {
            hint = "Paste WGT-... or LIB-... ID"
            isSingleLine = true
            setTextColor(Color.parseColor("#F5F5F7"))
            setHintTextColor(Color.parseColor("#71717A"))
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#1C1C25"))
                setStroke(dp(1), Color.parseColor("#34344A"))
            }
        }
        container.addView(input)
        applyTypography(input)

        AlertDialog.Builder(this)
            .setTitle("Import widget or backup")
            .setView(container)
            .setPositiveButton("Import") { _, _ ->
                val rawUid = input.text.toString().trim()
                if (rawUid.isNotEmpty()) {
                    importWidgetOrBackupFromUid(rawUid)
                } else {
                    Toast.makeText(this, "Enter a Widget or Backup ID first.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun importWidgetOrBackupFromUid(rawUid: String) {
        val cleanId = rawUid
            .substringAfterLast("/")
            .replace("WGT-", "", ignoreCase = true)
            .replace("LIB-", "", ignoreCase = true)
            .trim()

        if (cleanId.isBlank()) {
            Toast.makeText(this, "Invalid ID.", Toast.LENGTH_SHORT).show()
            return
        }

        Toast.makeText(this, "Importing $rawUid...", Toast.LENGTH_SHORT).show()

        thread {
            try {
                val url = URL("https://api.pastes.dev/$cleanId")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "WidgetsAI-Android/1.0")
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                if (conn.responseCode !in 200..299) {
                    throw Exception("ID not found (${conn.responseCode})")
                }
                val body = conn.inputStream.bufferedReader().readText().trim()
                val obj = JSONObject(body)

                if (obj.optString("type") == "library_backup" || obj.has("widgets")) {
                    val arr = obj.getJSONArray("widgets")
                    val restored = mutableListOf<WidgetConfig>()
                    for (i in 0 until arr.length()) {
                        val cfg = WidgetPrefs.fromJson(arr.getJSONObject(i)).copy(
                            id = UUID.randomUUID().toString(),
                            bgPhotoPath = ""
                        )
                        restored.add(cfg)
                    }
                    runOnUiThread {
                        for (cfg in restored.reversed()) {
                            WidgetPrefs.addToLibrary(this, cfg)
                        }
                        if (restored.isNotEmpty()) {
                            pushUndoState()
                            activeConfig = restored[0]
                            WidgetPrefs.save(this, activeConfig)
                            updateSizeSelectorUI()
                            updateActivePreview()
                        }
                        refreshLibraryUI()
                        Toast.makeText(this, "Restored ${restored.size} widget(s) to Library!", Toast.LENGTH_LONG).show()
                    }
                } else {
                    val imported = WidgetPrefs.fromJson(obj).copy(
                        id = UUID.randomUUID().toString(),
                        bgPhotoPath = ""
                    )
                    runOnUiThread {
                        pushUndoState()
                        activeConfig = imported
                        WidgetPrefs.save(this, activeConfig)
                        WidgetPrefs.addToLibrary(this, activeConfig)
                        updateSizeSelectorUI()
                        updateActivePreview()
                        refreshLibraryUI()
                        Toast.makeText(this, "Widget imported to Library!", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Import Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun requestBluetoothPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 101)
            }
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun applyTypography(root: View) {
        if (root is TextView) {
            val style = root.typeface?.style ?: Typeface.NORMAL
            root.typeface = if (style == Typeface.BOLD || style == Typeface.BOLD_ITALIC) fontBold else fontBody
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyTypography(root.getChildAt(i))
            }
        }
    }

    private fun applyStartIcon(view: TextView, drawableRes: Int, tintColor: Int? = null) {
        val drawable = ContextCompat.getDrawable(this, drawableRes) ?: return
        drawable.mutate()
        if (tintColor != null) {
            drawable.setTint(tintColor)
        }
        view.setCompoundDrawablesWithIntrinsicBounds(drawable, null, null, null)
        view.compoundDrawablePadding = dp(7)
    }

    private fun makeActionBadge(
        symbol: String,
        bgColorHex: String,
        textColorHex: String = "#FFFFFF",
        strokeColorHex: String = "#44FFFFFF",
        sizeDp: Int = 38,
        textSp: Float = 18f,
        iconRes: Int = 0
    ): View {
        if (iconRes != 0) {
            return FrameLayout(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor(bgColorHex))
                    setStroke(dp(1), Color.parseColor(strokeColorHex))
                }
                elevation = dp(8).toFloat()
                layoutParams = FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp))

                val iconSizeDp = (sizeDp * 0.58f).toInt().coerceIn(14, 24)
                val icon = ImageView(this@MainActivity).apply {
                    setImageResource(iconRes)
                    setColorFilter(Color.parseColor(textColorHex))
                    layoutParams = FrameLayout.LayoutParams(
                        dp(iconSizeDp),
                        dp(iconSizeDp),
                        Gravity.CENTER
                    )
                }
                addView(icon)
            }
        }

        return TextView(this).apply {
            text = symbol
            setTextColor(Color.parseColor(textColorHex))
            textSize = textSp
            includeFontPadding = false
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(bgColorHex))
                setStroke(dp(1), Color.parseColor(strokeColorHex))
            }
            elevation = dp(8).toFloat()
            layoutParams = FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }
    }

    private fun addPreviewActionButtons() {
        val parent = activeWidgetPreview.parent as? ViewGroup ?: return
        val index = parent.indexOfChild(activeWidgetPreview)
        val originalParams = activeWidgetPreview.layoutParams
        parent.removeViewAt(index)

        val wrapper = FrameLayout(this).apply { layoutParams = originalParams }
        activeWidgetPreview.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        wrapper.addView(activeWidgetPreview)

        val btnUndo = makeActionBadge(
            symbol = "↶",
            bgColorHex = "#E61C1C25",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 36,
            textSp = 18f,
            iconRes = R.drawable.ic_ws_undo
        ).apply {
            contentDescription = "Undo last change"
            val lp = FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP or Gravity.START)
            lp.setMargins(dp(4), dp(4), 0, 0)
            layoutParams = lp
            visibility = View.GONE
            setOnClickListener { performUndo() }
        }
        btnUndoPreview = btnUndo
        wrapper.addView(btnUndo)

        // Read-only AI Auto-Zones Pill
        val btnZones = TextView(this).apply {
            text = "Tap zones"
            setTextColor(Color.parseColor("#F5F5F7"))
            textSize = 12f
            includeFontPadding = false
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#E61C1C25"))
                setStroke(dp(1), Color.parseColor("#55FFFFFF"))
            }
            elevation = dp(8).toFloat()
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(34),
                Gravity.TOP or Gravity.END
            )
            lp.setMargins(0, dp(4), dp(4), 0)
            layoutParams = lp
            applyStartIcon(this, R.drawable.ic_ws_target, Color.parseColor("#63D5C5"))
            setOnClickListener { showAutoZonesSummary() }
        }
        btnZonesBadge = btnZones
        wrapper.addView(btnZones)

        val btnAiEdit = TextView(this).apply {
            text = "AI Edit"
            setTextColor(Color.WHITE)
            textSize = 12f
            includeFontPadding = false
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#7C6CFF"), Color.parseColor("#6D5DF6"))
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#88C4B5FD"))
            }
            elevation = dp(8).toFloat()
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(36),
                Gravity.BOTTOM or Gravity.START
            )
            lp.setMargins(dp(4), 0, 0, dp(4))
            layoutParams = lp
            applyStartIcon(this, R.drawable.ic_ws_sparkles)
            setOnClickListener { openAiEditDialog() }
        }
        btnAiEditPreview = btnAiEdit
        wrapper.addView(btnAiEdit)

        val btnRegen = makeActionBadge(
            symbol = "↻",
            bgColorHex = "#CC1E2030",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 38,
            textSp = 19f,
            iconRes = R.drawable.ic_ws_refresh
        ).apply {
            contentDescription = "Regenerate widget"
            val lp = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(50), dp(4))
            layoutParams = lp
            setOnClickListener { regenerateLastWidget() }
        }
        btnRegeneratePreview = btnRegen
        wrapper.addView(btnRegen)

        val btnPlus = makeActionBadge(
            symbol = "+",
            bgColorHex = "#7C6CFF",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#88FFFFFF",
            sizeDp = 38,
            textSp = 22f,
            iconRes = R.drawable.ic_ws_plus
        ).apply {
            contentDescription = "Save widget to library"
            val lp = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(4), dp(4))
            layoutParams = lp
            setOnClickListener {
                WidgetPrefs.save(this@MainActivity, activeConfig)
                WidgetPrefs.addToLibrary(this@MainActivity, activeConfig)
                refreshLibraryUI()
                Toast.makeText(this@MainActivity, "Saved to Library!", Toast.LENGTH_SHORT).show()
            }
        }
        wrapper.addView(btnPlus)

        // Animated loading overlay directly on the widget preview section
        val loadingOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            elevation = dp(12).toFloat()
            setPadding(dp(20), dp(20), dp(20), dp(20))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.parseColor("#F20B0B14"))
                setStroke(dp(1), Color.parseColor("#338B7CFF"))
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }

        val spinnerBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(60), dp(60)).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }

        val progressBar = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(Color.parseColor("#8B7CFF"))
            layoutParams = FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER)
        }

        val badgeIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_ws_sparkles)
            setColorFilter(Color.parseColor("#C4B5FD"))
            layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER)
        }
        tvLoadingBadge = badgeIcon

        spinnerBox.addView(progressBar)
        spinnerBox.addView(badgeIcon)

        val titleTv = TextView(this).apply {
            text = "Cloning widget..."
            setTextColor(Color.parseColor("#F5F5F7"))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        tvLoadingTitle = titleTv

        val subtitleTv = TextView(this).apply {
            text = "Matching colors, layout & icons"
            setTextColor(Color.parseColor("#A1A1AA"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(10))
        }
        tvLoadingSubtitle = subtitleTv

        val countdownTv = TextView(this).apply {
            text = "~25s remaining"
            setTextColor(Color.parseColor("#C4B5FD"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#268B7CFF"))
                setStroke(dp(1), Color.parseColor("#558B7CFF"))
            }
        }
        tvLoadingCountdown = countdownTv

        loadingOverlay.addView(spinnerBox)
        loadingOverlay.addView(titleTv)
        loadingOverlay.addView(subtitleTv)
        loadingOverlay.addView(countdownTv)

        previewLoadingOverlay = loadingOverlay
        wrapper.addView(loadingOverlay)

        applyTypography(wrapper)
        parent.addView(wrapper, index)
    }

    private fun openAiEditDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }

        val input = EditText(this).apply {
            hint = "e.g. Make text neon green, add weather on top right..."
            minLines = 2
            maxLines = 4
            setTextColor(Color.parseColor("#F5F5F7"))
            setHintTextColor(Color.parseColor("#71717A"))
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#1C1C25"))
                setStroke(dp(1), Color.parseColor("#34344A"))
            }
        }
        container.addView(input)
        applyTypography(input)

        AlertDialog.Builder(this)
            .setTitle("Edit widget with AI")
            .setView(container)
            .setPositiveButton("Apply Edit") { _, _ ->
                val editRequest = input.text.toString().trim()
                if (editRequest.isNotEmpty()) {
                    editActiveWidgetWithAI(editRequest)
                } else {
                    Toast.makeText(this, "Describe what you want to change.", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun editActiveWidgetWithAI(editPrompt: String) {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "API key missing in GitHub Secrets.", Toast.LENGTH_LONG).show()
            return
        }

        btnAiEditPreview?.isEnabled = false
        btnAiEditPreview?.text = "Editing..."
        btnGenerate.isEnabled = false
        btnClonePhoto.isEnabled = false
        showPreviewLoading("Applying AI edit", "Updating layout & feature tap areas...", 18)

        val currentSnapshot = activeConfig

        thread {
            try {
                val instruction = """
                    You are an elite UI/SVG widget editor. Modify the EXISTING Android widget below according to the user's edit request.
                    Keep all parts of the existing design that the user did NOT ask to change!

                    CURRENT WIDGET:
                    aspectRatio: "${currentSnapshot.aspectRatio}"
                    radius: ${currentSnapshot.radius}
                    quickAction: "${currentSnapshot.quickAction}"
                    hotspots: ${WidgetPrefs.toJson(currentSnapshot).optJSONArray("hotspots")}
                    html:
                    ${currentSnapshot.html}

                    USER EDIT REQUEST:
                    $editPrompt

                    Return ONLY a raw JSON object (no markdown) with these exact keys:
                    "aspectRatio": "wide" (800px x 440px), "square" (600px x 600px), or "tall" (500px x 700px),
                    "radius": integer 0-90,
                    "quickAction": default fallback action ("clock"|"weather"|"battery"|"bluetooth"|"calendar"|"music"|"wifi"|"torch"|"sound"|"settings"|""),
                    "hotspots": array of {"action": string, "x": 0-100, "y": 0-100, "w": 1-100, "h": 1-100} giving the exact percentage bounding box of each interactive feature area in the widget,
                    "html": the updated single root <div style="width:100%;height:100%;..."> (no <html>/<head>/<body> tags).

                    RULES:
                    - Keep live placeholders intact: {{TIME}}, {{TIME_24}}, {{HOUR}}, {{MINUTE}}, {{AMPM}}, {{DATE}}, {{DAY}}, {{BATTERY}}, {{BATTERY_STATUS}}, {{CHARGE_ETA}}, {{BT_NAME}}, {{BT_BATTERY}}, {{HOUR_DEG}}, {{MIN_DEG}}, {{RAM_USED}}, {{RAM_TOTAL}}, {{RAM_PCT}}, {{STORAGE_FREE}}, {{STORAGE_TOTAL}}, {{STORAGE_PCT}}, {{NEXT_ALARM}}.
                    - No external images or fonts. Keep comfortable padding so nothing clips or overlaps.
                """.trimIndent()

                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instruction)))))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", 0.2)
                            .put("responseMimeType", "application/json")
                    )

                val rawText = callGeminiWithRetry(apiKey, payload, expectArray = false)
                val edited = WidgetPrefs.fromJson(JSONObject(rawText)).copy(
                    id = currentSnapshot.id,
                    stylePreset = currentSnapshot.stylePreset,
                    bgAlpha = currentSnapshot.bgAlpha,
                    widgetAlpha = currentSnapshot.widgetAlpha,
                    photoAlpha = currentSnapshot.photoAlpha,
                    bgBlur = currentSnapshot.bgBlur,
                    frameGlow = currentSnapshot.frameGlow,
                    fontPreset = currentSnapshot.fontPreset,
                    radius = currentSnapshot.radius,
                    bgPhotoPath = currentSnapshot.bgPhotoPath
                )

                runOnUiThread {
                    hidePreviewLoading()
                    pushUndoState()
                    activeConfig = edited
                    updateSizeSelectorUI()
                    updateActivePreview()
                    WidgetPrefs.save(this, activeConfig)
                    syncMatchingHomeScreenWidgets(activeConfig)
                    btnAiEditPreview?.isEnabled = true
                    btnAiEditPreview?.text = "AI Edit"
                    btnGenerate.isEnabled = true
                    btnClonePhoto.isEnabled = true
                    Toast.makeText(this, "Widget updated! Tap ↶ to undo.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    hidePreviewLoading()
                    Toast.makeText(this, "AI Edit Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnAiEditPreview?.isEnabled = true
                    btnAiEditPreview?.text = "AI Edit"
                    btnGenerate.isEnabled = true
                    btnClonePhoto.isEnabled = true
                }
            }
        }
    }

    private fun regenerateLastWidget() {
        when (lastSourceType) {
            "clone" -> {
                val uri = lastClonedUri
                if (uri != null) {
                    Toast.makeText(this, "Regenerating cloned widget...", Toast.LENGTH_SHORT).show()
                    cloneWidgetFromPhoto(uri, isRegenerate = true)
                } else {
                    Toast.makeText(this, "Pick a photo to clone first.", Toast.LENGTH_SHORT).show()
                }
            }
            "prompt" -> {
                if (lastGeneratedPrompt.isNotBlank()) {
                    if (currentVariants.isNotEmpty()) {
                        regenerateSelectedDesign()
                    } else {
                        etPrompt.setText(lastGeneratedPrompt)
                        generate3DesignsWithAI()
                    }
                } else {
                    Toast.makeText(this, "Enter a prompt and generate first.", Toast.LENGTH_SHORT).show()
                }
            }
            else -> {
                if (etPrompt.text.toString().trim().isNotEmpty()) {
                    generate3DesignsWithAI()
                } else {
                    Toast.makeText(this, "Generate or clone a widget first to regenerate it.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun regenerateSelectedDesign() {
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "API key missing in GitHub Secrets.", Toast.LENGTH_LONG).show()
            return
        }
        val index = selectedVariantIndex
        val current = activeConfig
        val request = lastGeneratedPrompt

        fun setBusy(busy: Boolean) {
            btnGenerate.isEnabled = !busy
            btnRegeneratePreview?.isEnabled = !busy
            btnAiEditPreview?.isEnabled = !busy
        }
        setBusy(true)
        showPreviewLoading("Redesigning this widget", "Only the selected design changes", 25)

        thread {
            try {
                val fresh = WidgetDesigner.redesign(this, request, current.aspectRatio, current) { payload ->
                    callGeminiWithRetry(apiKey, payload)
                }.copy(
                    bgPhotoPath = current.bgPhotoPath,
                    stylePreset = current.stylePreset,
                    bgAlpha = current.bgAlpha,
                    widgetAlpha = current.widgetAlpha,
                    photoAlpha = current.photoAlpha,
                    bgBlur = current.bgBlur,
                    frameGlow = current.frameGlow,
                    fontPreset = current.fontPreset,
                    radius = current.radius
                )

                runOnUiThread {
                    hidePreviewLoading()
                    pushUndoState()
                    currentVariants = currentVariants.mapIndexed { i, c -> if (i == index) fresh else c }
                    selectedVariantIndex = index
                    activeConfig = fresh
                    updateSizeSelectorUI()
                    updateActivePreview()
                    renderVariantStrip()
                    setBusy(false)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    hidePreviewLoading()
                    Toast.makeText(this, "AI Error: ${e.message}", Toast.LENGTH_LONG).show()
                    setBusy(false)
                }
            }
        }
    }

    private fun refreshLibraryUI() {
        if (!::libraryContainer.isInitialized) return
        libraryContainer.removeAllViews()
        val library = WidgetPrefs.loadLibrary(this)
        if (::tvStatusBadge.isInitialized) {
            tvStatusBadge.text = "${library.size} saved"
        }

        val filteredLibrary = if (selectedLibraryFilter == "all") {
            library
        } else {
            library.filter { it.aspectRatio == selectedLibraryFilter }
        }

        if (library.isEmpty()) {
            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(24), dp(30), dp(24), dp(30))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(24).toFloat()
                    setColor(Color.parseColor("#14141B"))
                    setStroke(dp(1), Color.parseColor("#262633"))
                }
            }
            val iconBubble = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(18).toFloat()
                    setColor(Color.parseColor("#2B2748"))
                }
            }
            val emptyIcon = ImageView(this).apply {
                setImageResource(R.drawable.ic_ws_library)
                setColorFilter(Color.parseColor("#A79BFF"))
                layoutParams = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER)
            }
            iconBubble.addView(emptyIcon)
            val emptyTitle = TextView(this).apply {
                text = "No saved widgets yet"
                setTextColor(Color.parseColor("#F5F5F7"))
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, 0)
            }
            val emptyBody = TextView(this).apply {
                text = "Go to Studio and tap + on any widget preview, or import a widget code above."
                setTextColor(Color.parseColor("#A1A1AA"))
                textSize = 13f
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            }
            emptyCard.addView(iconBubble)
            emptyCard.addView(emptyTitle)
            emptyCard.addView(emptyBody)
            libraryContainer.addView(emptyCard)
            applyTypography(libraryContainer)
            return
        }

        if (filteredLibrary.isEmpty()) {
            val filterLabel = when (selectedLibraryFilter) {
                "wide" -> "Medium"
                "square" -> "Small"
                "tall" -> "Large"
                else -> "All"
            }
            val emptyTv = TextView(this).apply {
                text = "No $filterLabel widgets yet.\nTry another size or save one from Studio."
                setTextColor(Color.parseColor("#A1A1AA"))
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(48), dp(16), dp(24))
            }
            libraryContainer.addView(emptyTv)
            applyTypography(libraryContainer)
            return
        }

        for (i in filteredLibrary.indices step 2) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }
            }

            row.addView(buildLibraryCard(filteredLibrary[i], isLeft = true))

            if (i + 1 < filteredLibrary.size) {
                row.addView(buildLibraryCard(filteredLibrary[i + 1], isLeft = false))
            } else {
                val spacer = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                        setMargins(dp(6), 0, 0, 0)
                    }
                }
                row.addView(spacer)
            }
            libraryContainer.addView(row)
        }
        applyTypography(libraryContainer)
    }

    private fun buildLibraryCard(item: WidgetConfig, isLeft: Boolean): FrameLayout {
        val card = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(170), 1f).apply {
                if (isLeft) setMargins(0, 0, dp(6), 0) else setMargins(dp(6), 0, 0, 0)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(Color.parseColor("#14141B"))
                setStroke(dp(1), Color.parseColor("#262633"))
            }
            elevation = dp(2).toFloat()
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        val img = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setOnClickListener {
                pushUndoState()
                activeConfig = item
                updateSizeSelectorUI()
                updateActivePreview()
                selectTab(0)
                Toast.makeText(this@MainActivity, "Loaded into Studio!", Toast.LENGTH_SHORT).show()
            }
        }
        card.addView(img)
        HtmlWidgetRenderer.renderToBitmap(this, item) { bmp -> img.setImageBitmap(bmp) }

        val btnShare = makeActionBadge(
            symbol = "⤴",
            bgColorHex = "#CC7C6CFF",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 30,
            textSp = 15f,
            iconRes = R.drawable.ic_ws_share
        ).apply {
            contentDescription = "Share widget code"
            val lp = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.START)
            lp.setMargins(dp(4), 0, 0, dp(4))
            layoutParams = lp
            setOnClickListener { shareWidgetAsUid(item) }
        }
        card.addView(btnShare)

        val btnPin = makeActionBadge(
            symbol = "+",
            bgColorHex = "#0F766E",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 32,
            textSp = 18f,
            iconRes = R.drawable.ic_ws_plus
        ).apply {
            contentDescription = "Place widget on home screen"
            val lp = FrameLayout.LayoutParams(dp(32), dp(32), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(4), dp(4))
            layoutParams = lp
            setOnClickListener { pinWidgetToHomeScreen(item) }
        }
        card.addView(btnPin)

        val btnDelete = makeActionBadge(
            symbol = "✕",
            bgColorHex = "#E61C1C25",
            textColorHex = "#FB8A7A",
            strokeColorHex = "#44FFFFFF",
            sizeDp = 28,
            textSp = 11f,
            iconRes = R.drawable.ic_ws_close
        ).apply {
            contentDescription = "Delete widget"
            val lp = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END)
            lp.setMargins(0, dp(4), dp(4), 0)
            layoutParams = lp
            setOnClickListener {
                WidgetPrefs.removeFromLibrary(this@MainActivity, item.id)
                refreshLibraryUI()
            }
        }
        card.addView(btnDelete)

        return card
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
        HtmlWidgetRenderer.renderToBitmap(this, activeConfig) { bmp ->
            activeWidgetPreview.setImageBitmap(bmp)
        }
    }

    private fun openEditorSheet() {
        val dialog = BottomSheetDialog(this, R.style.Theme_WidgetsStudio_BottomSheet)
        val view = layoutInflater.inflate(R.layout.dialog_edit_widget, null)
        dialog.setContentView(view)

        val rgFont = view.findViewById<RadioGroup>(R.id.editRgFont)
        val rgStyle = view.findViewById<RadioGroup>(R.id.editRgStyle)
        val seekBgAlpha = view.findViewById<SeekBar>(R.id.editSeekBgAlpha)
        val seekWidgetAlpha = view.findViewById<SeekBar>(R.id.editSeekWidgetAlpha)
        val seekPhotoAlpha = view.findViewById<SeekBar>(R.id.editSeekPhotoAlpha)
        val seekBlur = view.findViewById<SeekBar>(R.id.editSeekBlur)
        val seekGlow = view.findViewById<SeekBar>(R.id.editSeekGlow)
        val seekRadius = view.findViewById<SeekBar>(R.id.editSeekRadius)
        val tvBgAlpha = view.findViewById<TextView>(R.id.editValueBgAlpha)
        val tvWidgetAlpha = view.findViewById<TextView>(R.id.editValueWidgetAlpha)
        val tvPhotoAlpha = view.findViewById<TextView>(R.id.editValuePhotoAlpha)
        val tvBlur = view.findViewById<TextView>(R.id.editValueBlur)
        val tvGlow = view.findViewById<TextView>(R.id.editValueGlow)
        val btnDone = view.findViewById<Button>(R.id.btnEditDone)

        // Live preview with a small debounce so dragging a slider stays smooth.
        val previewHandler = Handler(Looper.getMainLooper())
        var previewToken = 0
        var pendingPreview: Runnable? = null
        fun schedulePreview(delayMs: Long = 150L) {
            pendingPreview?.let { previewHandler.removeCallbacks(it) }
            previewToken += 1
            val token = previewToken
            val runnable = Runnable {
                if (token == previewToken) updateActivePreview()
            }
            pendingPreview = runnable
            previewHandler.postDelayed(runnable, delayMs)
        }

        // Photo picker lives inside the "BACKGROUND PHOTO" card, right under its blur slider.
        val photoSection = view.findViewById<LinearLayout>(R.id.editPhotoSection)
        val photoRowHost = photoSection ?: (btnDone.parent as? LinearLayout)
        if (photoRowHost != null) {
            val photoRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(6), 0, dp(6)) }
            }

            val btnPickPhoto = Button(this).apply {
                text = "Background photo"
                textSize = 13f
                includeFontPadding = false
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.parseColor("#7C6CFF"))
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                    setMargins(0, 0, dp(8), 0)
                }
                setOnClickListener {
                    previewHandler.removeCallbacksAndMessages(null)
                    dialog.dismiss()
                    pickBgPhotoLauncher.launch("image/*")
                }
                applyStartIcon(this, R.drawable.ic_ws_image)
            }

            val btnClearPhoto = Button(this).apply {
                text = "Clear photo"
                textSize = 13f
                includeFontPadding = false
                setTextColor(Color.parseColor("#FB8A7A"))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.parseColor("#1C1C25"))
                    setStroke(dp(1), Color.parseColor("#34344A"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(112), dp(46))
                setOnClickListener {
                    pushUndoState()
                    activeConfig = activeConfig.copy(bgPhotoPath = "")
                    WidgetPrefs.save(this@MainActivity, activeConfig)
                    updateActivePreview()
                    syncMatchingHomeScreenWidgets(activeConfig)
                    Toast.makeText(this@MainActivity, "Background photo removed", Toast.LENGTH_SHORT).show()
                }
            }

            photoRow.addView(btnPickPhoto)
            photoRow.addView(btnClearPhoto)
            photoRowHost.addView(photoRow)
        }

        fun percentOf(value: Int): Int =
            ((value.coerceIn(0, 255) / 255f) * 100f).toInt().coerceIn(0, 100)

        fun renderLabels() {
            tvBgAlpha.text = "${percentOf(seekBgAlpha.progress)}%"
            tvWidgetAlpha.text = "${percentOf(seekWidgetAlpha.progress)}%"
            tvPhotoAlpha.text = "${percentOf(seekPhotoAlpha.progress)}%"
            tvBlur.text = if (seekBlur.progress == 0) "OFF" else "BLUR ${seekBlur.progress}"
            tvGlow.text = if (seekGlow.progress == 0) "OFF" else "${seekGlow.progress}%"
        }

        fun checkedFontPreset(): String = when (rgFont.checkedRadioButtonId) {
            R.id.editFontModern -> "modern"
            R.id.editFontHand -> "hand"
            R.id.editFontDigital -> "digital"
            R.id.editFontSerif -> "serif"
            else -> "auto"
        }

        fun checkedStylePreset(): String = when (rgStyle.checkedRadioButtonId) {
            R.id.editStyleNeon -> "neon"
            R.id.editStyleGlass -> "glass"
            R.id.editStyleMinimal -> "minimal"
            else -> "orb"
        }

        fun applyLiveValues() {
            activeConfig = activeConfig.copy(
                fontPreset = checkedFontPreset(),
                stylePreset = checkedStylePreset(),
                bgAlpha = seekBgAlpha.progress,
                widgetAlpha = seekWidgetAlpha.progress,
                photoAlpha = seekPhotoAlpha.progress,
                bgBlur = seekBlur.progress,
                frameGlow = seekGlow.progress,
                radius = seekRadius.progress
            )
        }

        rgFont.check(
            when (activeConfig.fontPreset) {
                "modern" -> R.id.editFontModern
                "hand" -> R.id.editFontHand
                "digital" -> R.id.editFontDigital
                "serif" -> R.id.editFontSerif
                else -> R.id.editFontAuto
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

        seekBgAlpha.progress = activeConfig.bgAlpha.coerceIn(0, 255)
        seekWidgetAlpha.progress = activeConfig.widgetAlpha.coerceIn(0, 255)
        seekPhotoAlpha.progress = activeConfig.photoAlpha.coerceIn(0, 255)
        seekBlur.progress = activeConfig.bgBlur.coerceIn(0, 24)
        seekGlow.progress = activeConfig.frameGlow.coerceIn(0, 100)
        seekRadius.progress = activeConfig.radius.coerceIn(0, 80)
        renderLabels()

        val styleListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                renderLabels()
                applyLiveValues()
                schedulePreview()
            }

            override fun onStartTrackingTouch(sb: SeekBar?) {
                pushUndoState()
            }

            override fun onStopTrackingTouch(sb: SeekBar?) {
                renderLabels()
                applyLiveValues()
                schedulePreview(40L)
            }
        }

        rgFont.setOnCheckedChangeListener { _, _ ->
            applyLiveValues()
            schedulePreview()
        }
        rgStyle.setOnCheckedChangeListener { _, _ ->
            applyLiveValues()
            schedulePreview()
        }

        seekBgAlpha.setOnSeekBarChangeListener(styleListener)
        seekWidgetAlpha.setOnSeekBarChangeListener(styleListener)
        seekPhotoAlpha.setOnSeekBarChangeListener(styleListener)
        seekBlur.setOnSeekBarChangeListener(styleListener)
        seekGlow.setOnSeekBarChangeListener(styleListener)
        seekRadius.setOnSeekBarChangeListener(styleListener)

        btnDone.setOnClickListener {
            previewHandler.removeCallbacksAndMessages(null)
            applyLiveValues()
            WidgetPrefs.save(this, activeConfig)
            updateActivePreview()
            val updated = syncMatchingHomeScreenWidgets(activeConfig)
            if (updated > 0) {
                Toast.makeText(this, "Synced changes to $updated Home Screen widget(s)!", Toast.LENGTH_SHORT).show()
            }
            dialog.dismiss()
        }

        dialog.setOnDismissListener {
            previewHandler.removeCallbacksAndMessages(null)
        }

        runCatching { applyTypography(view) }

        try {
            dialog.show()
        } catch (t: Throwable) {
            CrashLogger.save(this, t)
            showDiagnostics("Couldn't open the Style panel", t.stackTraceToString())
            return
        }

        // Expand after the first layout pass so the sheet never starts collapsed.
        view.post {
            runCatching {
                dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
                dialog.behavior.skipCollapsed = true
            }
        }
    }

    private fun bitmapToBase64(bitmap: Bitmap, maxDim: Int = 1024, quality: Int = 92): String {
        val scale = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height, 1f)
        val resized = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        val out = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, quality, out)
        if (resized !== bitmap) resized.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    private fun uriToBase64(uri: Uri): String {
        val input = contentResolver.openInputStream(uri) ?: throw Exception("Cannot read image")
        val original = BitmapFactory.decodeStream(input) ?: throw Exception("Invalid image")
        input.close()
        val encoded = bitmapToBase64(original, maxDim = 1024, quality = 92)
        original.recycle()
        return encoded
    }

    private fun renderConfigSync(config: WidgetConfig): Bitmap? {
        val latch = CountDownLatch(1)
        var result: Bitmap? = null
        HtmlWidgetRenderer.renderToBitmap(this, config) { bmp ->
            result = bmp
            latch.countDown()
        }
        latch.await(6, TimeUnit.SECONDS)
        return result
    }

    
                        private fun cloneWidgetFromPhoto(uri: Uri, isRegenerate: Boolean = false) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 102)
            }
        }

        lastClonedUri = uri
        lastSourceType = "clone"

        btnClonePhoto.isEnabled = false
        btnRegeneratePreview?.isEnabled = false
        btnAiEditPreview?.isEnabled = false
        btnClonePhoto.text = "Cloning in background..."
        showPreviewLoading(
            title = if (isRegenerate) "Re-cloning in background" else "Cloning from photo",
            subtitle = "You can leave the app — we'll notify you when ready!",
            estimatedSeconds = 45
        )

        WidgetCloneService.startClone(this, uri, isRegenerate)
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

        lastGeneratedPrompt = userPrompt
        lastSourceType = "prompt"

        btnGenerate.isEnabled = false
        btnRegeneratePreview?.isEnabled = false
        btnAiEditPreview?.isEnabled = false
        btnGenerate.text = "Designing 3 options..."
        showPreviewLoading(
            title = "Designing 3 widgets",
            subtitle = "Crafting layouts & auto-mapping feature tap areas...",
            estimatedSeconds = 60
        )

        thread {
            try {
                val designs = WidgetDesigner.design(this, userPrompt, activeConfig.aspectRatio) { payload ->
                    callGeminiWithRetry(apiKey, payload, expectArray = payload.toString().contains("JSON array"))
                }

                runOnUiThread {
                    hidePreviewLoading()
                    if (designs.isNotEmpty()) {
                        pushUndoState()
                        currentVariants = designs
                        selectedVariantIndex = 0
                        activeConfig = designs[0]
                        updateSizeSelectorUI()
                        updateActivePreview()
                        renderVariantStrip()
                    }
                    btnGenerate.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnGenerate.text = "Generate 3 designs"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    hidePreviewLoading()
                    Toast.makeText(this, "AI Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnGenerate.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnGenerate.text = "Generate 3 designs"
                }
            }
        }
    }
}

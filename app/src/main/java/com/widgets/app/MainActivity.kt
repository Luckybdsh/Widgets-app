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
    private lateinit var btnVoicePrompt: TextView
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

    private var btnRegeneratePreview: TextView? = null
    private var btnAiEditPreview: TextView? = null
    private var btnUndoPreview: TextView? = null
    private var btnZonesBadge: TextView? = null

    private var previewLoadingOverlay: LinearLayout? = null
    private var tvLoadingBadge: TextView? = null
    private var tvLoadingTitle: TextView? = null
    private var tvLoadingSubtitle: TextView? = null
    private var tvLoadingCountdown: TextView? = null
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

        btnEditPencil.setOnClickListener { openEditorSheet() }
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
    }

    private fun styleModernStudioUI() {
        btnEditPencil.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(17).toFloat()
            setColor(Color.parseColor("#1A1B29"))
            setStroke(dp(1), Color.parseColor("#2E3148"))
        }

        tvStatusBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(17).toFloat()
            setColor(Color.parseColor("#25231F"))
            setStroke(dp(1), Color.parseColor("#66F59E0B"))
        }

        sizeSelectorBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(21).toFloat()
            setColor(Color.parseColor("#131420"))
            setStroke(dp(1), Color.parseColor("#26283D"))
        }

        previewCardContainer.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(Color.parseColor("#131421"))
            setStroke(dp(1), Color.parseColor("#282A40"))
        }

        btnSave.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#34D399"))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
        }

        aiCreatorCard.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(22).toFloat()
            setColor(Color.parseColor("#131421"))
            setStroke(dp(1), Color.parseColor("#26283D"))
        }

        promptInputBox.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(Color.parseColor("#1A1C2C"))
            setStroke(dp(1), Color.parseColor("#393D5E"))
        }

        btnEnhancePrompt.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor("#262942"))
            setStroke(dp(1), Color.parseColor("#474D75"))
        }

        btnGenerate.background = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor("#3B82F6"), Color.parseColor("#8B5CF6"))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
        }

        btnClonePhoto.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(Color.parseColor("#261F3D"))
            setStroke(dp(1), Color.parseColor("#6D4AFF"))
        }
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
            cornerRadius = dp(18).toFloat()
            setColor(Color.parseColor("#2A2E47"))
            setStroke(dp(1), Color.parseColor("#55818CF8"))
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

        btnSizeSmall.setTextColor(if (isSmall) Color.WHITE else Color.parseColor("#9CA3AF"))
        btnSizeMedium.setTextColor(if (isMedium) Color.WHITE else Color.parseColor("#9CA3AF"))
        btnSizeLarge.setTextColor(if (isLarge) Color.WHITE else Color.parseColor("#9CA3AF"))
    }

    private fun populateQuickPromptChips() {
        val chips = listOf(
            "🌤 Weather & Clock" to "Sleek dark glass multi-tasker widget with large digital clock on the left, weather forecast on top right, and battery percentage on bottom right",
            "🔋 System Info" to "Futuristic cyber dashboard widget showing battery %, RAM usage, storage free, and live time",
            "🎵 Music Player" to "Minimal dark music player & clock multi-tasker widget with album art wave, time, and battery ring",
            "📅 Calendar & Tasks" to "Clean modern widget with today's date and day on top, live clock, next alarm, and battery status",
            "⚡ Minimalist" to "Ultra-clean Nothing OS inspired dot-matrix clock, date, and battery multi-tasker widget"
        )
        promptChipsRow.removeAllViews()
        for ((label, promptText) in chips) {
            val chip = TextView(this).apply {
                text = label
                setTextColor(Color.parseColor("#D4D4D8"))
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(12), dp(7), dp(12), dp(7))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.parseColor("#1B1D2E"))
                    setStroke(dp(1), Color.parseColor("#313552"))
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
        btnEnhancePrompt.text = "✨ Enhancing..."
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
                    btnEnhancePrompt.text = "✨ Enhance Prompt"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Enhance failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    btnEnhancePrompt.isEnabled = true
                    btnEnhancePrompt.text = "✨ Enhance Prompt"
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
            .setTitle("🎯 AI Auto-Mapped Zones")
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
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor("#1A1C2C"))
                    setStroke(
                        dp(if (isSelected) 2 else 1),
                        Color.parseColor(if (isSelected) "#8B5CF6" else "#2E3148")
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
                setTextColor(if (isSelected) Color.WHITE else Color.parseColor("#8E90A6"))
                textSize = 10f
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, 0)
            }

            itemCol.addView(thumbBox)
            itemCol.addView(label)
            variantStripContainer.addView(itemCol)
        }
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
        tvLoadingCountdown?.text = "⏱ ~${seconds}s remaining"
        loadingTimer = object : CountDownTimer(seconds * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val secLeft = ((millisUntilFinished + 999L) / 1000L).toInt()
                tvLoadingCountdown?.text = "⏱ ~${secLeft}s remaining"
            }

            override fun onFinish() {
                tvLoadingCountdown?.text = "⏱ Almost done..."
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
                    readTimeout = 60000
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
                    activeConfig = activeConfig.copy(bgPhotoPath = outFile.absolutePath)
                    WidgetPrefs.save(this, activeConfig)
                    updateActivePreview()
                    syncMatchingHomeScreenWidgets(activeConfig)
                    Toast.makeText(this, "Background photo applied!", Toast.LENGTH_SHORT).show()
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
            setBackgroundColor(Color.parseColor("#090910"))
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
            setBackgroundColor(Color.parseColor("#1E2030"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0D0E17"))
            setPadding(dp(8), dp(4), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(62)
            )
        }

        navStudioTab = makeBottomNavItem("🏠", "Studio") { selectTab(0) }
        navLibraryTab = makeBottomNavItem("📚", "Library") { selectTab(1) }
        navExploreTab = makeBottomNavItem("🧭", "Explore") { selectTab(2) }
        navSettingsTab = makeBottomNavItem("⚙️", "Settings") { selectTab(3) }

        bottomBar.addView(navStudioTab)
        bottomBar.addView(navLibraryTab)
        bottomBar.addView(navExploreTab)
        bottomBar.addView(navSettingsTab)

        root.addView(contentFrame)
        root.addView(divider)
        root.addView(bottomBar)

        setContentView(root)
    }

    private fun buildLibraryTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#090910"))
            visibility = View.GONE
        }

        val libInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(24))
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
            text = "📚 Library"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnBackupLib = TextView(this).apply {
            text = "☁️ Backup"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#1A1B29"))
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, dp(8), 0) }
            setOnClickListener { backupLibraryAsUid() }
        }

        val btnImportUid = TextView(this).apply {
            text = "📥 Import"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#2563EB"))
            }
            setOnClickListener { openImportUidDialog() }
        }

        headerRow.addView(libTitle)
        headerRow.addView(btnBackupLib)
        headerRow.addView(btnImportUid)

        val libSub = TextView(this).apply {
            text = "Tap to load in Studio, + to place on Home Screen, or ⤴ to share UID."
            setTextColor(Color.parseColor("#8E90A6"))
            textSize = 12f
            setPadding(0, dp(6), 0, dp(16))
        }

        libraryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        libInner.addView(headerRow)
        libInner.addView(libSub)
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
            setBackgroundColor(Color.parseColor("#090910"))
            visibility = View.GONE
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(24))
        }

        val title = TextView(this).apply {
            text = "🧭 Explore Templates"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
        }
        val sub = TextView(this).apply {
            text = "Tap any multi-tasker widget template to load it into Studio."
            setTextColor(Color.parseColor("#8E90A6"))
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

    private fun populateExploreTemplates() {
        exploreContainer.removeAllViews()
        val templates = listOf(
            WidgetConfig(
                aspectRatio = "wide",
                radius = 48,
                quickAction = "clock",
                hotspots = listOf(
                    Hotspot("clock", 0, 0, 62, 100),
                    Hotspot("weather", 62, 0, 38, 50),
                    Hotspot("battery", 62, 50, 38, 50)
                ),
                html = """
                    <div style="width:100%;height:100%;background:linear-gradient(135deg,#0f172a,#1e1b4b);padding:34px;display:flex;align-items:center;justify-content:space-between;color:#fff;font-family:sans-serif;">
                      <div style="display:flex;flex-direction:column;justify-content:center;">
                        <div style="font-size:112px;font-weight:800;letter-spacing:-4px;line-height:1;">{{TIME}}</div>
                        <div style="margin-top:12px;font-size:26px;color:#94a3b8;font-weight:600;">{{DAY}}, {{DATE}}</div>
                      </div>
                      <div style="display:flex;flex-direction:column;gap:16px;width:250px;">
                        <div style="background:rgba(255,255,255,0.08);border-radius:24px;padding:18px 22px;display:flex;align-items:center;justify-content:space-between;">
                          <span style="font-size:32px;">🌤</span>
                          <div style="text-align:right;"><div style="font-size:30px;font-weight:700;">24°C</div><div style="font-size:18px;color:#94a3b8;">Weather</div></div>
                        </div>
                        <div style="background:rgba(16,185,129,0.16);border-radius:24px;padding:18px 22px;display:flex;align-items:center;justify-content:space-between;">
                          <span style="font-size:28px;">⚡</span>
                          <div style="text-align:right;"><div style="font-size:30px;font-weight:700;color:#34d399;">{{BATTERY}}%</div><div style="font-size:18px;color:#a7f3d0;">{{BATTERY_STATUS}}</div></div>
                        </div>
                      </div>
                    </div>
                """.trimIndent()
            ),
            WidgetConfig(
                aspectRatio = "square",
                radius = 60,
                quickAction = "clock",
                hotspots = listOf(
                    Hotspot("battery", 0, 0, 50, 28),
                    Hotspot("settings", 50, 0, 50, 28),
                    Hotspot("clock", 0, 28, 100, 44),
                    Hotspot("calendar", 0, 72, 100, 28)
                ),
                html = """
                    <div style="width:100%;height:100%;background:radial-gradient(circle at 50% 85%,#7c2d12 0%,#141218 65%);padding:36px;display:flex;flex-direction:column;justify-content:space-between;color:#fff;font-family:sans-serif;">
                      <div style="display:flex;justify-content:space-between;align-items:center;">
                        <div style="background:rgba(34,197,94,0.18);border:2px solid #22c55e;border-radius:99px;padding:10px 20px;font-size:24px;font-weight:700;color:#4ade80;">⚡ {{BATTERY}}%</div>
                        <div style="background:rgba(56,189,248,0.18);border:2px solid #38bdf8;border-radius:99px;padding:10px 20px;font-size:24px;font-weight:700;color:#7dd3fc;">RAM {{RAM_PCT}}%</div>
                      </div>
                      <div style="text-align:center;">
                        <div style="font-size:138px;font-weight:800;letter-spacing:-5px;line-height:1;">{{TIME}}</div>
                      </div>
                      <div style="display:flex;justify-content:space-between;align-items:center;background:rgba(255,255,255,0.08);border-radius:24px;padding:18px 24px;">
                        <div style="font-size:24px;font-weight:700;">📅 {{DATE}}</div>
                        <div style="font-size:22px;color:#fdba74;font-weight:600;">⏰ {{NEXT_ALARM}}</div>
                      </div>
                    </div>
                """.trimIndent()
            )
        )

        for (tpl in templates) {
            val card = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(190)
                ).apply { setMargins(0, 0, 0, dp(14)) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor(Color.parseColor("#131421"))
                    setStroke(dp(1), Color.parseColor("#26283D"))
                }
                setPadding(dp(10), dp(10), dp(10), dp(10))
                setOnClickListener {
                    pushUndoState()
                    activeConfig = tpl.copy(id = UUID.randomUUID().toString())
                    updateSizeSelectorUI()
                    updateActivePreview()
                    selectTab(0)
                    Toast.makeText(this@MainActivity, "Template loaded into Studio!", Toast.LENGTH_SHORT).show()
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
            exploreContainer.addView(card)
        }
    }

    private fun buildSettingsTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#090910"))
            visibility = View.GONE
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(22), dp(16), dp(24))
        }

        val title = TextView(this).apply {
            text = "⚙️ Settings"
            setTextColor(Color.WHITE)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dp(16))
        }
        inner.addView(title)

        fun makeSettingCard(heading: String, detail: String, onClick: () -> Unit): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.parseColor("#131421"))
                    setStroke(dp(1), Color.parseColor("#26283D"))
                }
                addView(TextView(this@MainActivity).apply {
                    text = heading
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    setTypeface(null, Typeface.BOLD)
                })
                addView(TextView(this@MainActivity).apply {
                    text = detail
                    setTextColor(Color.parseColor("#8E90A6"))
                    textSize = 12f
                    setPadding(0, dp(4), 0, 0)
                })
                setOnClickListener { onClick() }
            }
        }

        inner.addView(makeSettingCard("☁️ Backup Library", "Export all saved widgets as a single shareable LIB-ID") {
            backupLibraryAsUid()
        })
        inner.addView(makeSettingCard("📥 Import Widget / Backup", "Restore a widget or library using a WGT- or LIB- code") {
            openImportUidDialog()
        })
        inner.addView(makeSettingCard("🎯 Multi-Tasker Auto Zones", "AI automatically maps tap areas to each widget feature (Clock, Weather, Battery, Calendar, etc.)") {
            showAutoZonesSummary()
        })

        scroll.addView(inner)
        return scroll
    }

    private fun makeBottomNavItem(icon: String, label: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener { onClick() }

            val topIndicator = View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(3)).apply {
                    setMargins(0, 0, 0, dp(4))
                }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(2).toFloat()
                    setColor(Color.parseColor("#3B82F6"))
                }
                visibility = View.INVISIBLE
            }
            val iconTv = TextView(this@MainActivity).apply {
                text = icon
                textSize = 16f
                gravity = Gravity.CENTER
            }
            val labelTv = TextView(this@MainActivity).apply {
                text = label
                textSize = 11f
                setTextColor(Color.parseColor("#8E90A6"))
                gravity = Gravity.CENTER
            }

            addView(topIndicator)
            addView(iconTv)
            addView(labelTv)
        }
    }

    private fun selectTab(tabIndex: Int) {
        homeTabView.visibility = if (tabIndex == 0) View.VISIBLE else View.GONE
        libraryTabView.visibility = if (tabIndex == 1) View.VISIBLE else View.GONE
        exploreTabView.visibility = if (tabIndex == 2) View.VISIBLE else View.GONE
        settingsTabView.visibility = if (tabIndex == 3) View.VISIBLE else View.GONE

        if (tabIndex == 1) refreshLibraryUI()

        val tabs = listOf(navStudioTab, navLibraryTab, navExploreTab, navSettingsTab)
        tabs.forEachIndexed { idx, tab ->
            val active = idx == tabIndex
            tab.getChildAt(0).visibility = if (active) View.VISIBLE else View.INVISIBLE
            (tab.getChildAt(2) as? TextView)?.apply {
                setTextColor(if (active) Color.parseColor("#38BDF8") else Color.parseColor("#8E90A6"))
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
                        .setTitle("☁️ Library Backup Ready")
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
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9CA3AF"))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#18181B"))
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
        }
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("📥 Import Widget or Backup")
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

    private fun makeActionBadge(
        symbol: String,
        bgColorHex: String,
        textColorHex: String = "#FFFFFF",
        strokeColorHex: String = "#44FFFFFF",
        sizeDp: Int = 38,
        textSp: Float = 18f
    ): TextView {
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
            bgColorHex = "#D918181B",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 36,
            textSp = 18f
        ).apply {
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
            text = "🎯 Zones"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#CC3B1D2A"))
                setStroke(dp(1), Color.parseColor("#88F43F5E"))
            }
            elevation = dp(8).toFloat()
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(34),
                Gravity.TOP or Gravity.END
            )
            lp.setMargins(0, dp(4), dp(4), 0)
            layoutParams = lp
            setOnClickListener { showAutoZonesSummary() }
        }
        btnZonesBadge = btnZones
        wrapper.addView(btnZones)

        val btnAiEdit = TextView(this).apply {
            text = "✨ AI Edit"
            setTextColor(Color.WHITE)
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#6D28D9"), Color.parseColor("#9333EA"))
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
            textSp = 19f
        ).apply {
            val lp = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(50), dp(4))
            layoutParams = lp
            setOnClickListener { regenerateLastWidget() }
        }
        btnRegeneratePreview = btnRegen
        wrapper.addView(btnRegen)

        val btnPlus = makeActionBadge(
            symbol = "+",
            bgColorHex = "#CC1E2030",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#6638BDF8",
            sizeDp = 38,
            textSp = 22f
        ).apply {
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
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#E60B0B14"))
                setStroke(dp(1), Color.parseColor("#4438BDF8"))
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
            indeterminateTintList = ColorStateList.valueOf(Color.parseColor("#38BDF8"))
            layoutParams = FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER)
        }

        val badgeIcon = TextView(this).apply {
            text = "✨"
            textSize = 20f
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER)
        }
        tvLoadingBadge = badgeIcon

        spinnerBox.addView(progressBar)
        spinnerBox.addView(badgeIcon)

        val titleTv = TextView(this).apply {
            text = "Cloning Widget..."
            setTextColor(Color.WHITE)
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
            text = "⏱ ~25s remaining"
            setTextColor(Color.parseColor("#38BDF8"))
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#2638BDF8"))
                setStroke(dp(1), Color.parseColor("#5538BDF8"))
            }
        }
        tvLoadingCountdown = countdownTv

        loadingOverlay.addView(spinnerBox)
        loadingOverlay.addView(titleTv)
        loadingOverlay.addView(subtitleTv)
        loadingOverlay.addView(countdownTv)

        previewLoadingOverlay = loadingOverlay
        wrapper.addView(loadingOverlay)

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
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#9CA3AF"))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#18181B"))
                setStroke(dp(1), Color.parseColor("#3F3F46"))
            }
        }
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("✨ Edit Widget with AI")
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
        btnAiEditPreview?.text = "✨ Editing..."
        btnGenerate.isEnabled = false
        btnClonePhoto.isEnabled = false
        showPreviewLoading("✨ Applying AI Edit", "Updating layout & feature tap areas...", 18)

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
                    alpha = currentSnapshot.alpha,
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
                    btnAiEditPreview?.text = "✨ AI Edit"
                    btnGenerate.isEnabled = true
                    btnClonePhoto.isEnabled = true
                    Toast.makeText(this, "Widget updated! Tap ↶ to undo.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    hidePreviewLoading()
                    Toast.makeText(this, "AI Edit Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnAiEditPreview?.isEnabled = true
                    btnAiEditPreview?.text = "✨ AI Edit"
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
                    etPrompt.setText(lastGeneratedPrompt)
                    Toast.makeText(this, "Regenerating 3 fresh designs...", Toast.LENGTH_SHORT).show()
                    generate3DesignsWithAI()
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

    private fun refreshLibraryUI() {
        if (!::libraryContainer.isInitialized) return
        libraryContainer.removeAllViews()
        val library = WidgetPrefs.loadLibrary(this)
        if (::tvStatusBadge.isInitialized) {
            tvStatusBadge.text = "✨ ${library.size} Saved"
        }

        if (library.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Your library is empty.\nGo to Studio and tap + on any widget preview, or tap Import above."
                setTextColor(Color.parseColor("#9CA3AF"))
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(60), dp(16), dp(24))
            }
            libraryContainer.addView(emptyTv)
            return
        }

        for (i in library.indices step 2) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }
            }

            row.addView(buildLibraryCard(library[i], isLeft = true))

            if (i + 1 < library.size) {
                row.addView(buildLibraryCard(library[i + 1], isLeft = false))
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
    }

    private fun buildLibraryCard(item: WidgetConfig, isLeft: Boolean): FrameLayout {
        val card = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(170), 1f).apply {
                if (isLeft) setMargins(0, 0, dp(6), 0) else setMargins(dp(6), 0, 0, 0)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#131421"))
                setStroke(dp(1), Color.parseColor("#26283D"))
            }
            setPadding(dp(8), dp(8), dp(8), dp(8))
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
            bgColorHex = "#CC2563EB",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 30,
            textSp = 15f
        ).apply {
            val lp = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.START)
            lp.setMargins(dp(4), 0, 0, dp(4))
            layoutParams = lp
            setOnClickListener { shareWidgetAsUid(item) }
        }
        card.addView(btnShare)

        val btnPin = makeActionBadge(
            symbol = "+",
            bgColorHex = "#10B981",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 32,
            textSp = 18f
        ).apply {
            val lp = FrameLayout.LayoutParams(dp(32), dp(32), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(4), dp(4))
            layoutParams = lp
            setOnClickListener { pinWidgetToHomeScreen(item) }
        }
        card.addView(btnPin)

        val btnDelete = makeActionBadge(
            symbol = "✕",
            bgColorHex = "#CC18181B",
            textColorHex = "#F87171",
            strokeColorHex = "#44FFFFFF",
            sizeDp = 28,
            textSp = 11f
        ).apply {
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
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.dialog_edit_widget, null)
        dialog.setContentView(view)

        val rgStyle = view.findViewById<RadioGroup>(R.id.editRgStyle)
        val seekAlpha = view.findViewById<SeekBar>(R.id.editSeekAlpha)
        val seekRadius = view.findViewById<SeekBar>(R.id.editSeekRadius)
        val btnDone = view.findViewById<Button>(R.id.btnEditDone)

        val sheetContainer = (btnDone.parent as? LinearLayout)
        if (sheetContainer != null) {
            val doneIdx = sheetContainer.indexOfChild(btnDone)
            val photoRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(12), 0, dp(12)) }
            }

            val btnPickPhoto = Button(this).apply {
                text = "🖼️ Background Photo"
                textSize = 13f
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor("#2563EB"))
                }
                layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                    setMargins(0, 0, dp(6), 0)
                }
                setOnClickListener {
                    dialog.dismiss()
                    pickBgPhotoLauncher.launch("image/*")
                }
            }

            val btnClearPhoto = Button(this).apply {
                text = "Clear Photo"
                textSize = 13f
                setTextColor(Color.parseColor("#F87171"))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.parseColor("#27272A"))
                }
                layoutParams = LinearLayout.LayoutParams(dp(110), dp(42))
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
            sheetContainer.addView(photoRow, doneIdx)
        }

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
            val style = when (rgStyle.checkedRadioButtonId) {
                R.id.editStyleNeon -> "neon"
                R.id.editStyleGlass -> "glass"
                R.id.editStyleMinimal -> "minimal"
                else -> "orb"
            }
            activeConfig = activeConfig.copy(
                stylePreset = style,
                alpha = seekAlpha.progress,
                radius = seekRadius.progress
            )
            updateActivePreview()
        }

        rgStyle.setOnCheckedChangeListener { _, _ -> applyLiveEdits() }

        val seekListener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {}
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) { applyLiveEdits() }
        }
        seekAlpha.setOnSeekBarChangeListener(seekListener)
        seekRadius.setOnSeekBarChangeListener(seekListener)

        btnDone.setOnClickListener {
            WidgetPrefs.save(this, activeConfig)
            val updated = syncMatchingHomeScreenWidgets(activeConfig)
            if (updated > 0) {
                Toast.makeText(this, "Synced changes to $updated Home Screen widget(s)!", Toast.LENGTH_SHORT).show()
            }
            dialog.dismiss()
        }

        dialog.show()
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
        val apiKey = BuildConfig.GEMINI_API_KEY.trim()
        if (apiKey.isEmpty()) {
            Toast.makeText(this, "API key missing in GitHub Secrets.", Toast.LENGTH_LONG).show()
            return
        }

        lastClonedUri = uri
        lastSourceType = "clone"

        btnClonePhoto.isEnabled = false
        btnRegeneratePreview?.isEnabled = false
        btnAiEditPreview?.isEnabled = false
        btnClonePhoto.text = "⏳ Cloning (Step 1/2)..."
        showPreviewLoading(
            title = if (isRegenerate) "↻ Step 1/2: Re-analyzing Photo" else "📷 Step 1/2: Building Base Widget",
            subtitle = "Reading colors, layout & feature areas...",
            estimatedSeconds = 25
        )

        thread {
            try {
                val refBase64 = uriToBase64(uri)
                val retryNote = if (isRegenerate) {
                    "\nRETRY: Pay extra attention to exact proportions, font sizes, background gradients, and icon geometry."
                } else ""

                val pass1Instruction = """
                    You are a pixel-accurate UI/SVG reverse-engineer. Recreate the attached widget photo as faithfully as possible using self-contained HTML + CSS + inline SVG.
                    Return ONLY raw JSON (no markdown) with these exact keys:
                    "aspectRatio": "square" (600x600) if ~1:1, "tall" (500x700) if portrait, or "wide" (800x440) if landscape,
                    "radius": integer 0-90 matching the widget corner roundness,
                    "quickAction": default fallback action ("clock"|"weather"|"battery"|"bluetooth"|"calendar"|"music"|"wifi"|"torch"|"sound"|"settings"|""),
                    "hotspots": array of {"action": string, "x": 0-100, "y": 0-100, "w": 1-100, "h": 1-100} giving the exact percentage bounding box of each distinct feature area in the widget,
                    "html": a single root <div style="width:100%;height:100%;..."> (no <html>, <head>, or <body> tags).

                    STRICT ACCURACY RULES:
                    1. Match exact background colors, gradients, borders, shadows, alignment, and relative proportions from the photo.
                    2. Scale everything cleanly to the exact pixel canvas (600x600 square, 800x440 wide, 500x700 tall) so nothing clips or overlaps.
                    3. Use live placeholders instead of hardcoded values:
                       - Time & Alarm: {{TIME}}, {{TIME_24}}, {{HOUR}}, {{MINUTE}}, {{AMPM}}, {{NEXT_ALARM}}
                       - Date: {{DATE}}, {{DAY}}
                       - Battery: {{BATTERY}}, {{BATTERY_STATUS}}, {{CHARGE_ETA}}
                       - Bluetooth: {{BT_NAME}}, {{BT_BATTERY}}
                       - System: {{RAM_USED}}, {{RAM_TOTAL}}, {{RAM_PCT}}, {{STORAGE_FREE}}, {{STORAGE_TOTAL}}, {{STORAGE_PCT}}
                       - Analog clock hands: rotate({{HOUR_DEG}}deg) and rotate({{MIN_DEG}}deg)
                    4. Use crisp inline <svg> for icons, dials, gauges, and shapes. No external URLs or external fonts.$retryNote
                """.trimIndent()

                val pass1Parts = JSONArray()
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", refBase64)))
                    .put(JSONObject().put("text", pass1Instruction))

                val pass1Payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", pass1Parts)))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", if (isRegenerate) 0.25 else 0.1)
                            .put("responseMimeType", "application/json")
                    )

                val pass1Raw = callGeminiWithRetry(
                    apiKey,
                    pass1Payload,
                    expectArray = false,
                    models = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")
                )
                val pass1Config = WidgetPrefs.fromJson(JSONObject(pass1Raw)).copy(id = UUID.randomUUID().toString())

                runOnUiThread {
                    pushUndoState()
                    activeConfig = pass1Config
                    updateSizeSelectorUI()
                    updateActivePreview()
                    WidgetPrefs.save(this, activeConfig)
                    btnClonePhoto.text = "🔍 Deep Polishing (Step 2/2)..."
                    updatePreviewLoading(
                        title = "🔍 Step 2/2: Deep Visual Polish",
                        subtitle = "Comparing preview vs reference photo & refining feature areas...",
                        estimatedSeconds = 25
                    )
                }

                var finalConfig = pass1Config
                try {
                    val renderedBmp = renderConfigSync(pass1Config)
                    if (renderedBmp != null) {
                        val renderedBase64 = bitmapToBase64(renderedBmp, maxDim = 800, quality = 92)
                        renderedBmp.recycle()

                        val pass2Instruction = """
                            You are performing a strict pixel-level visual QA audit.
                            IMAGE 1 is the target reference widget photo.
                            IMAGE 2 is the current rendered preview of the HTML/SVG below.

                            CURRENT CONFIG:
                            aspectRatio: "${pass1Config.aspectRatio}"
                            radius: ${pass1Config.radius}
                            quickAction: "${pass1Config.quickAction}"
                            hotspots: ${WidgetPrefs.toJson(pass1Config).optJSONArray("hotspots")}
                            html:
                            ${pass1Config.html}

                            Return ONLY raw JSON (no markdown) with these exact keys IN THIS ORDER:
                            1. "visualDiff": an array of 4 to 6 specific visual differences where IMAGE 2 fails to match IMAGE 1.
                            2. "aspectRatio": corrected "square" | "tall" | "wide"
                            3. "radius": corrected integer 0-90
                            4. "quickAction": corrected fallback action string
                            5. "hotspots": array of {"action": string, "x": 0-100, "y": 0-100, "w": 1-100, "h": 1-100} matching the exact percentage area of every feature in the fixed widget
                            6. "html": completely rewritten/fixed single root <div style="width:100%;height:100%;..."> that resolves EVERY SINGLE item listed in "visualDiff".

                            Do NOT return the same HTML unchanged. Keep all live placeholders intact. No external URLs or fonts.
                        """.trimIndent()

                        val pass2Parts = JSONArray()
                            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", refBase64)))
                            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", renderedBase64)))
                            .put(JSONObject().put("text", pass2Instruction))

                        val pass2Payload = JSONObject()
                            .put("contents", JSONArray().put(JSONObject().put("parts", pass2Parts)))
                            .put(
                                "generationConfig",
                                JSONObject()
                                    .put("temperature", 0.1)
                                    .put("responseMimeType", "application/json")
                            )

                        val pass2Raw = callGeminiWithRetry(
                            apiKey,
                            pass2Payload,
                            expectArray = false,
                            models = listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")
                        )
                        finalConfig = WidgetPrefs.fromJson(JSONObject(pass2Raw)).copy(id = pass1Config.id)
                    }
                } catch (_: Exception) {
                    finalConfig = pass1Config
                }

                runOnUiThread {
                    hidePreviewLoading()
                    if (finalConfig != pass1Config) {
                        activeConfig = finalConfig
                        updateSizeSelectorUI()
                        updateActivePreview()
                        WidgetPrefs.save(this, activeConfig)
                    }
                    btnClonePhoto.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnClonePhoto.text = "📷  Clone Widget from Photo"
                    Toast.makeText(this, "Cloned & polished! Feature tap areas auto-mapped.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    hidePreviewLoading()
                    Toast.makeText(this, "Clone Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnClonePhoto.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnClonePhoto.text = "📷  Clone Widget from Photo"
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

        lastGeneratedPrompt = userPrompt
        lastSourceType = "prompt"

        btnGenerate.isEnabled = false
        btnRegeneratePreview?.isEnabled = false
        btnAiEditPreview?.isEnabled = false
        btnGenerate.text = "✨  Designing 3 Options..."
        showPreviewLoading(
            title = "✨ Designing 3 Widgets",
            subtitle = "Crafting layouts & auto-mapping feature tap areas...",
            estimatedSeconds = 20
        )

        thread {
            try {
                val systemInstruction = """
                    You are an elite UI/SVG widget designer. Create 3 distinctly different, stunning Android widgets for the user's request using pure HTML + CSS + inline SVG.
                    Target aspectRatio preferred by user: "${activeConfig.aspectRatio}".
                    Return ONLY a raw JSON ARRAY of 3 objects (no markdown). Each object must have:
                    "aspectRatio": "wide" (800px x 440px), "square" (600px x 600px), or "tall" (500px x 700px),
                    "radius": integer 30-75,
                    "quickAction": default fallback action ("clock"|"weather"|"battery"|"bluetooth"|"calendar"|"music"|"wifi"|"torch"|"sound"|"settings"|""),
                    "hotspots": array of {"action": string, "x": 0-100, "y": 0-100, "w": 1-100, "h": 1-100} giving the exact percentage bounding box of every interactive feature area in your layout,
                    "html": a single root <div style="width:100%;height:100%;..."> (no <html>/<head>/<body> tags) using live placeholders:
                      {{TIME}}, {{TIME_24}}, {{DATE}}, {{DAY}}, {{NEXT_ALARM}}, {{BATTERY}}, {{BATTERY_STATUS}}, {{CHARGE_ETA}}, {{BT_NAME}}, {{BT_BATTERY}}, {{RAM_USED}}, {{RAM_TOTAL}}, {{RAM_PCT}}, {{STORAGE_FREE}}, {{STORAGE_TOTAL}}, {{STORAGE_PCT}}, {{HOUR_DEG}}, {{MIN_DEG}}.
                    No external images or fonts. Keep comfortable padding so nothing clips or overlaps.
                    User request: $userPrompt
                """.trimIndent()

                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", 0.4)
                            .put("responseMimeType", "application/json")
                    )

                val rawText = callGeminiWithRetry(apiKey, payload, expectArray = true)
                val jsonArray = JSONArray(rawText)
                val designs = mutableListOf<WidgetConfig>()
                for (i in 0 until jsonArray.length()) {
                    designs.add(WidgetPrefs.fromJson(jsonArray.getJSONObject(i)))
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
                    btnGenerate.text = "✨  Generate 3 Designs"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    hidePreviewLoading()
                    Toast.makeText(this, "AI Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnGenerate.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnGenerate.text = "✨  Generate 3 Designs"
                }
            }
        }
    }
}

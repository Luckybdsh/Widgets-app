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
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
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
import com.google.android.material.button.MaterialButton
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

    // --- 60-30-10 Design Tokens ---
    private val colCanvas = Color.parseColor("#F5F7FB")
    private val colWhite = Color.parseColor("#FFFFFF")
    private val colNavy = Color.parseColor("#0F172A")
    private val colMuted = Color.parseColor("#64748B")
    private val colDivider = Color.parseColor("#E2E8F0")
    private val colStrokeStrong = Color.parseColor("#CBD5E1")
    private val colSoftSurface = Color.parseColor("#F1F5F9")

    private val colRoyalBlue = Color.parseColor("#1D4ED8")
    private val colRoyalTop = Color.parseColor("#1E52E0")
    private val colRoyalBottom = Color.parseColor("#173EB5")
    private val colBlueTint = Color.parseColor("#EFF6FF")
    private val colWhiteMuted = Color.parseColor("#CCFFFFFF")

    private val colYellow = Color.parseColor("#FACC15")
    private val colYellowPressed = Color.parseColor("#EAB308")
    private val colDanger = Color.parseColor("#DC2626")

    private lateinit var activeWidgetPreview: ImageView
    private var interactivePreviewHost: FrameLayout? = null
    private var activeSandboxedView: SandboxedWidgetView? = null
    private lateinit var btnEditPencil: FrameLayout
    private lateinit var tvStatusBadge: TextView
    private lateinit var etPrompt: EditText
    private lateinit var btnGenerate: MaterialButton
    private lateinit var btnClonePhoto: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var btnVoicePrompt: FrameLayout
    private lateinit var btnEnhancePrompt: MaterialButton
    private lateinit var promptChipsRow: LinearLayout
    private lateinit var variantStripContainer: LinearLayout

    private lateinit var sizeSelectorBar: LinearLayout
    private lateinit var btnSizeSmall: TextView
    private lateinit var btnSizeMedium: TextView
    private lateinit var btnSizeLarge: TextView
    private lateinit var previewCardContainer: LinearLayout
    private lateinit var previewStageFrame: FrameLayout
    private lateinit var previewActionToolbar: LinearLayout
    private lateinit var previewHeaderRow: LinearLayout
    private lateinit var heroHandwrittenHintRow: LinearLayout
    private lateinit var floatingTopBar: LinearLayout
    private lateinit var studioLogoBadge: FrameLayout
    private lateinit var aiIconBadge: FrameLayout
    private lateinit var aiCreatorCard: LinearLayout
    private lateinit var promptInputBox: LinearLayout

    private lateinit var homeTabView: View
    private lateinit var libraryTabView: ScrollView
    private lateinit var exploreTabView: ScrollView
    private lateinit var settingsTabView: ScrollView
    private lateinit var libraryContainer: LinearLayout
    private lateinit var exploreContainer: LinearLayout

    // --- Floating Glass Pill Navigation Views (Option 1) ---
    private lateinit var glassNavPill: FrameLayout
    private lateinit var navSlidingCapsule: View
    private lateinit var navActiveDot: View
    private lateinit var navStudioTab: LinearLayout
    private lateinit var navLibraryTab: LinearLayout
    private lateinit var navExploreTab: LinearLayout
    private lateinit var navSettingsTab: LinearLayout
    private var currentTabIndex: Int = 0
    private var hasInitializedNavCapsule: Boolean = false

    private var btnRegeneratePreview: View? = null
    private var btnAiEditPreview: View? = null
    private var btnUndoPreview: View? = null
    private var btnZonesBadge: View? = null

    private var previewLoadingOverlay: LinearLayout? = null
    private var tvLoadingBadge: ImageView? = null
    private var tvLoadingTitle: TextView? = null
    private var tvLoadingSubtitle: TextView? = null
    private var tvLoadingCountdown: TextView? = null
    private var libraryFilterRow: LinearLayout? = null
    private var selectedLibraryFilter: String = "all"

    private var exploreFilterRow: LinearLayout? = null
    private var selectedExploreCategory: String = "All"
    private var loadedExploreTemplates: List<WidgetConfig> = emptyList()

    // Multi-font hierarchy: Display (Plus Jakarta Sans), Body (Inter), Handwritten Accent (Caveat/Kalam)
    private val fontBold: Typeface by lazy {
        runCatching { Typeface.createFromAsset(resources.assets, "fonts/PlusJakartaSans-Bold.ttf") }
            .getOrElse { Typeface.create("sans-serif", Typeface.BOLD) }
    }
    private val fontBody: Typeface by lazy {
        runCatching { Typeface.createFromAsset(resources.assets, "fonts/Inter-SemiBold.ttf") }
            .getOrElse { Typeface.create("sans-serif", Typeface.NORMAL) }
    }
    private val fontHandwritten: Typeface by lazy {
        val candidates = listOf(
            "fonts/Caveat-Medium.ttf",
            "fonts/Caveat-Regular.ttf",
            "fonts/Caveat-SemiBold.ttf",
            "fonts/Caveat-VariableFont_wght.ttf",
            "fonts/Kalam-Regular.ttf",
            "fonts/Kalam-Bold.ttf"
        )
        candidates.firstNotNullOfOrNull { path ->
            runCatching { Typeface.createFromAsset(resources.assets, path) }.getOrNull()
        } ?: Typeface.create("cursive", Typeface.ITALIC)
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
                "pass1" -> updatePreviewLoading("Step 1 of 2: Building base widget", msg, 35)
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
                    btnClonePhoto.text = "Clone photo"
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                }
                "error" -> {
                    hidePreviewLoading()
                    btnClonePhoto.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnClonePhoto.text = "Clone photo"
                    Toast.makeText(this@MainActivity, "Clone Error: $msg", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private val generateStatusReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val step = intent?.getStringExtra(WidgetGenerateService.EXTRA_STATUS_STEP) ?: return
            val msg = intent.getStringExtra(WidgetGenerateService.EXTRA_STATUS_MSG) ?: ""
            when (step) {
                "progress" -> updatePreviewLoading("Designing 3 widgets", msg, 50)
                "done" -> applyCompletedBackgroundGeneration()
                "error" -> {
                    hidePreviewLoading()
                    btnGenerate.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnGenerate.text = "Generate 3 designs"
                    Toast.makeText(this@MainActivity, "AI Error: $msg", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun applyCompletedBackgroundGeneration() {
        val designs = WidgetGenerateService.consumePendingDesigns(this) ?: return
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

    override fun onStart() {
        super.onStart()
        val cloneFilter = android.content.IntentFilter(WidgetCloneService.ACTION_CLONE_STATUS)
        val genFilter = android.content.IntentFilter(WidgetGenerateService.ACTION_GENERATE_STATUS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(cloneStatusReceiver, cloneFilter, Context.RECEIVER_NOT_EXPORTED)
            registerReceiver(generateStatusReceiver, genFilter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(cloneStatusReceiver, cloneFilter)
            registerReceiver(generateStatusReceiver, genFilter)
        }
    }

    override fun onResume() {
        super.onResume()
        // If background generation finished while you were away, load the 3 widgets immediately
        applyCompletedBackgroundGeneration()
    }

    override fun onStop() {
        super.onStop()
        try { unregisterReceiver(cloneStatusReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(generateStatusReceiver) } catch (_: Exception) {}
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
        previewStageFrame = homeTabView.findViewById(R.id.previewStageFrame)
        previewActionToolbar = homeTabView.findViewById(R.id.previewActionToolbar)
        previewHeaderRow = homeTabView.findViewById(R.id.previewHeaderRow)
        heroHandwrittenHintRow = homeTabView.findViewById(R.id.heroHandwrittenHintRow)
        floatingTopBar = homeTabView.findViewById(R.id.floatingTopBar)
        studioLogoBadge = homeTabView.findViewById(R.id.studioLogoBadge)
        aiIconBadge = homeTabView.findViewById(R.id.aiIconBadge)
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
        selectTab(0, animatePill = false)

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

    private fun applySoftShadow(view: View, elevationDp: Int, blueTint: Boolean = false) {
        view.elevation = dp(elevationDp).toFloat()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val shadowCol = if (blueTint) Color.argb(42, 29, 78, 216) else Color.argb(26, 15, 23, 42)
            view.outlineAmbientShadowColor = shadowCol
            view.outlineSpotShadowColor = shadowCol
        }
    }

    private fun styleModernStudioUI() {
        // Ensure Studio scroll content clears the floating glass pill at the bottom
        (homeTabView as? ViewGroup)?.getChildAt(0)?.let { inner ->
            inner.setPadding(inner.paddingLeft, inner.paddingTop, inner.paddingRight, dp(112))
        }

        // Floating white pill header (26dp radius, soft shadow)
        floatingTopBar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(26).toFloat()
            setColor(colWhite)
        }
        applySoftShadow(floatingTopBar, 4)

        // App logo mark (Royal Blue rounded square)
        studioLogoBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(colRoyalBlue)
        }

        // Top-right dark navy rounded-square action button (40dp, 12dp radius)
        btnEditPencil.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(colNavy)
        }

        // Royal Blue Hero Card (28dp corner radius + subtle architectural grid)
        previewCardContainer.background = RoyalBlueGridDrawable(
            cornerRadiusPx = dp(28).toFloat(),
            cellSizePx = dp(30).toFloat(),
            strokeWidthPx = dp(1).toFloat()
        )
        applySoftShadow(previewCardContainer, 6)

        // Tiny curved yellow arrow next to the handwritten hint
        heroHandwrittenHintRow.addView(
            CurvedArrowView(this, colYellow).apply {
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(16)).apply {
                    setMargins(dp(4), dp(2), 0, 0)
                }
            }
        )

        // AI Creator card icon badge & voice mic button
        aiIconBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(colBlueTint)
        }
        btnVoicePrompt.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(colWhite)
            setStroke(dp(1), colStrokeStrong)
        }
        applySoftShadow(aiCreatorCard, 3)
        applySoftShadow(sizeSelectorBar, 2)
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
        fun makeActivePill() = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(999).toFloat()
            setColor(colRoyalBlue)
        }
        val transparentBg = GradientDrawable().apply { setColor(Color.TRANSPARENT) }

        val isSmall = activeConfig.aspectRatio == "square"
        val isLarge = activeConfig.aspectRatio == "tall"
        val isMedium = !isSmall && !isLarge

        btnSizeSmall.text = "Small 2×2"
        btnSizeMedium.text = "Medium 4×2"
        btnSizeLarge.text = "Large 4×4"

        btnSizeSmall.background = if (isSmall) makeActivePill() else transparentBg
        btnSizeMedium.background = if (isMedium) makeActivePill() else transparentBg
        btnSizeLarge.background = if (isLarge) makeActivePill() else transparentBg

        btnSizeSmall.setTextColor(if (isSmall) colWhite else colMuted)
        btnSizeMedium.setTextColor(if (isMedium) colWhite else colMuted)
        btnSizeLarge.setTextColor(if (isLarge) colWhite else colMuted)
    }

    private fun populateQuickPromptChips() {
        val chips = listOf(
            "Daily checklist" to "Interactive morning routine checklist with 5 daily tasks",
            "Pomodoro timer" to "Interactive 25-minute Pomodoro focus timer with start, pause, and reset buttons",
            "Mini game" to "Interactive Tic-Tac-Toe mini-game with score counter and restart button",
            "Weather & clock" to "Sleek glass multi-tasker widget with large digital clock on the left, weather forecast on top right, and battery percentage on bottom right",
            "System info" to "Modern dashboard widget showing battery %, RAM usage, storage free, and live time",
            "Music player" to "Minimal music player & clock multi-tasker widget with album art wave, time, and battery ring",
            "Calendar & tasks" to "Clean modern widget with today's date and day on top, live clock, next alarm, and battery status",
            "Minimalist" to "Ultra-clean dot-matrix clock, date, and battery multi-tasker widget"
        )
        promptChipsRow.removeAllViews()
        for ((label, promptText) in chips) {
            val chip = TextView(this).apply {
                text = label
                setTextColor(colNavy)
                textSize = 13f
                includeFontPadding = false
                gravity = Gravity.CENTER
                setPadding(dp(14), 0, dp(14), 0)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(999).toFloat()
                    setColor(colSoftSurface)
                    setStroke(dp(1), colDivider)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(34)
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
        btnEnhancePrompt.text = "Enhancing…"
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
                    btnEnhancePrompt.text = "Enhance"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Enhance failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    btnEnhancePrompt.isEnabled = true
                    btnEnhancePrompt.text = "Enhance"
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
            .setTitle("AI Tap Zones")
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
                    cornerRadius = dp(14).toFloat()
                    setColor(Color.parseColor("#1FFFFFFF"))
                    setStroke(
                        dp(if (isSelected) 2 else 1),
                        if (isSelected) colYellow else Color.parseColor("#4DFFFFFF")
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
                text = if (isSelected) "Option ${idx + 1} • Active" else "Option ${idx + 1}"
                setTextColor(if (isSelected) colYellow else colWhiteMuted)
                textSize = 11f
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                gravity = Gravity.CENTER
                setPadding(0, dp(5), 0, 0)
            }

            itemCol.addView(thumbBox)
            itemCol.addView(label)
            variantStripContainer.addView(itemCol)
        }
        applyTypography(variantStripContainer)
    }

    override fun onDestroy() {
        activeSandboxedView?.destroyWebView()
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
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.15f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.15f, 1f),
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.78f, 1f, 0.78f)
                ).apply {
                    duration = 1100L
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
                tvLoadingCountdown?.text = "Almost done…"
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
                    val cardAlpha = if (activeConfig.bgAlpha >= 245) 115 else activeConfig.bgAlpha
                    activeConfig = activeConfig.copy(
                        bgPhotoPath = outFile.absolutePath,
                        bgAlpha = cardAlpha,
                        photoAlpha = 255
                    )
                    WidgetPrefs.save(this, activeConfig)
                    updateActivePreview()
                    syncMatchingHomeScreenWidgets(activeConfig)
                    Toast.makeText(this, "Background photo applied! Fine-tune it in Style.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Photo Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // --- Root Layout & Option 1: Minimal Frosted Glass Floating Pill Navigation ---
    private fun setupTabbedRootLayout() {
        val root = FrameLayout(this).apply {
            setBackgroundColor(colCanvas)
            clipChildren = false
            clipToPadding = false
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val contentFrame = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        homeTabView = layoutInflater.inflate(R.layout.activity_main, contentFrame, false)
        contentFrame.addView(homeTabView)

        libraryTabView = buildLibraryTabView()
        contentFrame.addView(libraryTabView)

        exploreTabView = buildExploreTabView()
        contentFrame.addView(exploreTabView)

        settingsTabView = buildSettingsTabView()
        contentFrame.addView(settingsTabView)

        // Outer floating dock wrapper (leaves room for soft shadow + luminous bottom micro-dot)
        val navDockWrapper = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                setMargins(dp(18), 0, dp(18), dp(14))
            }
        }

        // Frosted Glass Pill Container
        glassNavPill = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(66),
                Gravity.TOP
            ).apply {
                bottomMargin = dp(4)
            }
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#EBFFFFFF"), // Frosted bright glass top highlight
                    Color.parseColor("#D9F1F5F9")  // Soft translucent ice-glass bottom
                )
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setStroke(dp(1), Color.parseColor("#E6FFFFFF"))
            }
            applySoftShadow(this, 12, blueTint = true)
        }

        // Sliding Frosted Blue-Glass Active Capsule
        navSlidingCapsule = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL)
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#331D4ED8"), // Soft frosted royal-blue glass tint
                    Color.parseColor("#1A1D4ED8")
                )
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setStroke(dp(1), Color.parseColor("#80FFFFFF"))
            }
            applySoftShadow(this, 2, blueTint = true)
        }

        // Foreground row of 4 tab items
        val tabsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        navStudioTab = makeBottomNavItem(R.drawable.ic_ws_home, "Studio") { selectTab(0) }
        navLibraryTab = makeBottomNavItem(R.drawable.ic_ws_library, "Library") { selectTab(1) }
        navExploreTab = makeBottomNavItem(R.drawable.ic_ws_explore, "Explore") { selectTab(2) }
        navSettingsTab = makeBottomNavItem(R.drawable.ic_ws_tune, "Settings") { selectTab(3) }

        tabsRow.addView(navStudioTab)
        tabsRow.addView(navLibraryTab)
        tabsRow.addView(navExploreTab)
        tabsRow.addView(navSettingsTab)

        glassNavPill.addView(navSlidingCapsule)
        glassNavPill.addView(tabsRow)

        // Luminous micro-dot anchored on the bottom edge of the active capsule
        navActiveDot = View(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(7), dp(7), Gravity.BOTTOM or Gravity.START).apply {
                bottomMargin = dp(1)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colRoyalBlue)
                setStroke(dp(1), colWhite)
            }
            elevation = dp(14).toFloat()
        }

        navDockWrapper.addView(glassNavPill)
        navDockWrapper.addView(navActiveDot)

        // Keep capsule & dot aligned on initial measure and any width change
        glassNavPill.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if ((right - left) != (oldRight - oldLeft) || !hasInitializedNavCapsule) {
                hasInitializedNavCapsule = true
                updateNavCapsulePosition(currentTabIndex, animate = false)
            }
        }

        root.addView(contentFrame)
        root.addView(navDockWrapper)

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
            )
            view.setPadding(bars.left, bars.top, bars.right, 0)
            (navDockWrapper.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                lp.setMargins(dp(18), 0, dp(18), dp(14) + bars.bottom)
                navDockWrapper.layoutParams = lp
            }
            insets
        }

        setContentView(root)
        ViewCompat.requestApplyInsets(root)
    }

    private fun updateNavCapsulePosition(tabIndex: Int, animate: Boolean) {
        val innerWidth = glassNavPill.width - glassNavPill.paddingLeft - glassNavPill.paddingRight
        if (innerWidth <= 0) return

        val tabWidth = innerWidth / 4f
        val capsuleLp = navSlidingCapsule.layoutParams
        if (capsuleLp.width != tabWidth.toInt()) {
            capsuleLp.width = tabWidth.toInt()
            navSlidingCapsule.layoutParams = capsuleLp
        }

        val targetCapsuleX = tabWidth * tabIndex
        val targetDotX = glassNavPill.paddingLeft + targetCapsuleX + (tabWidth / 2f) - (dp(7) / 2f)

        navSlidingCapsule.animate().cancel()
        navActiveDot.animate().cancel()

        if (animate) {
            val interp = OvershootInterpolator(0.85f)
            navSlidingCapsule.animate()
                .translationX(targetCapsuleX)
                .setDuration(280L)
                .setInterpolator(interp)
                .start()
            navActiveDot.animate()
                .translationX(targetDotX)
                .setDuration(280L)
                .setInterpolator(interp)
                .start()
        } else {
            navSlidingCapsule.translationX = targetCapsuleX
            navActiveDot.translationX = targetDotX
        }
    }

    private fun makeFloatingHeaderBar(
        titleText: String,
        subtitleText: String? = null,
        rightActions: List<View> = emptyList()
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(64)
            ).apply { setMargins(0, 0, 0, dp(16)) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26).toFloat()
                setColor(colWhite)
            }
            applySoftShadow(this, 4)

            val titleCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            titleCol.addView(TextView(this@MainActivity).apply {
                text = titleText
                setTextColor(colNavy)
                textSize = 20f
                letterSpacing = -0.025f
                includeFontPadding = false
                setTypeface(null, Typeface.BOLD)
            })
            if (!subtitleText.isNullOrBlank()) {
                titleCol.addView(TextView(this@MainActivity).apply {
                    text = subtitleText
                    setTextColor(colMuted)
                    textSize = 12f
                    includeFontPadding = false
                    setPadding(0, dp(2), 0, 0)
                })
            }
            addView(titleCol)

            rightActions.forEach { addView(it) }
        }
    }

    private fun makeHeaderIconAction(
        iconRes: Int,
        desc: String,
        darkNavy: Boolean = false,
        onClick: () -> Unit
    ): FrameLayout {
        return FrameLayout(this).apply {
            contentDescription = desc
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                setMargins(dp(8), 0, 0, 0)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(if (darkNavy) colNavy else colSoftSurface)
            }
            val iv = ImageView(this@MainActivity).apply {
                setImageResource(iconRes)
                setColorFilter(if (darkNavy) colWhite else colNavy)
                layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            }
            addView(iv)
            setOnClickListener { onClick() }
        }
    }

    // --- LIBRARY SCREEN ---
    private fun updateLibraryFilterChips() {
        val row = libraryFilterRow ?: return
        for (i in 0 until row.childCount) {
            val chip = row.getChildAt(i) as? TextView ?: continue
            val selected = chip.tag == selectedLibraryFilter
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(if (selected) colRoyalBlue else colWhite)
                if (!selected) setStroke(dp(1), colDivider)
            }
            chip.setTextColor(if (selected) colWhite else colMuted)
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
            setBackgroundColor(colCanvas)
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
        }

        val libInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(16), dp(12), dp(16), dp(112))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val btnBackupIcon = makeHeaderIconAction(R.drawable.ic_ws_cloud, "Backup library") {
            backupLibraryAsUid()
        }
        val btnImportIcon = makeHeaderIconAction(R.drawable.ic_ws_download, "Import widget or backup", darkNavy = true) {
            openImportUidDialog()
        }

        libInner.addView(
            makeFloatingHeaderBar(
                titleText = "Library",
                subtitleText = "Your saved widgets",
                rightActions = listOf(btnBackupIcon, btnImportIcon)
            )
        )

        val filterScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(16)) }
        }
        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        libraryFilterRow = filterRow
        listOf("all" to "All", "square" to "Small", "wide" to "Medium", "tall" to "Large")
            .forEachIndexed { index, (value, label) ->
                val chip = TextView(this).apply {
                    text = label
                    tag = value
                    textSize = 13f
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                    setPadding(dp(18), 0, dp(18), 0)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        dp(36)
                    ).apply { setMargins(if (index == 0) 0 else dp(8), 0, 0, 0) }
                    setOnClickListener {
                        selectedLibraryFilter = value
                        updateLibraryFilterChips()
                        refreshLibraryUI()
                    }
                }
                filterRow.addView(chip)
            }
        filterScroll.addView(filterRow)
        updateLibraryFilterChips()

        libraryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        libInner.addView(filterScroll)
        libInner.addView(libraryContainer)
        scroll.addView(libInner)
        return scroll
    }

    // --- EXPLORE SCREEN ---
    private fun updateExploreCategoryChips() {
        val row = exploreFilterRow ?: return
        for (i in 0 until row.childCount) {
            val chip = row.getChildAt(i) as? TextView ?: continue
            val selected = chip.tag == selectedExploreCategory
            chip.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(if (selected) colRoyalBlue else colWhite)
                if (!selected) setStroke(dp(1), colDivider)
            }
            chip.setTextColor(if (selected) colWhite else colMuted)
            chip.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            applyTypography(chip)
        }
    }

    private fun buildExploreTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(colCanvas)
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(16), dp(12), dp(16), dp(112))
        }

        val btnRefreshExplore = makeHeaderIconAction(R.drawable.ic_ws_refresh, "Refresh templates") {
            populateExploreTemplates(forceRefresh = true)
        }
        inner.addView(
            makeFloatingHeaderBar(
                titleText = "Explore",
                subtitleText = "Ready-made widget templates",
                rightActions = listOf(btnRefreshExplore)
            )
        )

        val catScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(16)) }
        }
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        exploreFilterRow = catRow
        listOf("All", "Minimal", "Clock", "Calendar", "Productivity").forEachIndexed { idx, cat ->
            val chip = TextView(this).apply {
                text = cat
                tag = cat
                textSize = 13f
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(dp(16), 0, dp(16), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(36)
                ).apply { setMargins(if (idx == 0) 0 else dp(8), 0, 0, 0) }
                setOnClickListener {
                    selectedExploreCategory = cat
                    updateExploreCategoryChips()
                    renderExploreList()
                }
            }
            catRow.addView(chip)
        }
        catScroll.addView(catRow)
        updateExploreCategoryChips()

        exploreContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }

        inner.addView(catScroll)
        inner.addView(exploreContainer)
        scroll.addView(inner)
        return scroll
    }

    private fun inferTemplateTitle(tpl: WidgetConfig, index: Int): String {
        val h = tpl.html.lowercase(Locale.US)
        return when {
            tpl.isChecklist -> tpl.checklistTitle.ifBlank { "Task Checklist" }
            tpl.isInteractive -> "Interactive Widget"
            h.contains("weather") && (h.contains("time") || h.contains("clock")) -> "Weather & Clock"
            h.contains("calendar") || h.contains("{{date}}") && h.contains("{{day}}") && !h.contains("{{battery}}") -> "Daily Calendar"
            h.contains("music") || h.contains("spotify") || h.contains("track") -> "Now Playing"
            h.contains("ram") || h.contains("storage") -> "System Monitor"
            h.contains("battery") && h.contains("time") -> "Smart Dashboard"
            h.contains("clock") || h.contains("{{time") || h.contains("{{hour") -> "Minimal Clock"
            else -> "Studio Template ${index + 1}"
        }
    }

    private fun sizeTagFor(aspectRatio: String): String = when (aspectRatio) {
        "square" -> "2×2"
        "tall" -> "4×4"
        else -> "4×2"
    }

    private fun matchesExploreCategory(tpl: WidgetConfig, category: String): Boolean {
        if (category == "All") return true
        val h = (tpl.html + " " + tpl.quickAction + " " + tpl.stylePreset).lowercase(Locale.US)
        return when (category) {
            "Minimal" -> h.contains("minimal") || h.contains("clean") || h.contains("dot") || h.contains("mono")
            "Clock" -> h.contains("clock") || h.contains("{{time") || h.contains("{{hour")
            "Calendar" -> h.contains("calendar") || h.contains("{{date}}") || h.contains("{{day}}")
            "Productivity" -> h.contains("battery") || h.contains("alarm") || h.contains("ram") || h.contains("storage") || h.contains("task")
            else -> true
        }
    }

    private fun populateExploreTemplates(forceRefresh: Boolean = false) {
        exploreContainer.removeAllViews()

        val loadingTv = TextView(this).apply {
            text = "Loading templates…"
            setTextColor(colMuted)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(48), dp(16), dp(24))
        }
        exploreContainer.addView(loadingTv)

        ExploreWidgets.fetchAll(this, forceRefresh) { templates ->
            runOnUiThread {
                loadedExploreTemplates = templates
                renderExploreList()
            }
        }
    }

    private fun renderExploreList() {
        exploreContainer.removeAllViews()

        if (loadedExploreTemplates.isEmpty()) {
            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(24), dp(32), dp(24), dp(32))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor(colWhite)
                }
                applySoftShadow(this, 3)
            }
            emptyCard.addView(TextView(this).apply {
                text = if (ExploreWidgets.lastError.isNotBlank()) {
                    "Could not load Explore widgets:\n${ExploreWidgets.lastError}"
                } else {
                    "No Explore widgets found in explore.json."
                }
                setTextColor(colMuted)
                textSize = 13.5f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(16))
            })
            emptyCard.addView(MaterialButton(this).apply {
                text = "Retry"
                isAllCaps = false
                setTextColor(colNavy)
                backgroundTintList = ColorStateList.valueOf(colYellow)
                cornerRadius = dp(999)
                setIconResource(R.drawable.ic_ws_refresh)
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                iconPadding = dp(8)
                iconTint = ColorStateList.valueOf(colNavy)
                setOnClickListener { populateExploreTemplates(forceRefresh = true) }
            })
            exploreContainer.addView(emptyCard)
            applyTypography(exploreContainer)
            return
        }

        val filtered = loadedExploreTemplates.filter { matchesExploreCategory(it, selectedExploreCategory) }
        val displayList = if (filtered.isEmpty()) loadedExploreTemplates else filtered

        // Featured Royal Blue Hero Card at top of Explore
        val featured = displayList.first()
        val heroCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(20)) }
            background = RoyalBlueGridDrawable(
                cornerRadiusPx = dp(28).toFloat(),
                cellSizePx = dp(30).toFloat(),
                strokeWidthPx = dp(1).toFloat()
            )
            applySoftShadow(this, 6)
        }

        val heroHeading = TextView(this).apply {
            val full = "Curated premium widgets"
            val span = SpannableString(full)
            val start = full.indexOf("premium")
            span.setSpan(ForegroundColorSpan(colYellow), start, start + "premium".length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text = span
            setTextColor(colWhite)
            textSize = 24f
            letterSpacing = -0.025f
            includeFontPadding = false
            setTypeface(null, Typeface.BOLD)
        }
        val heroSub = TextView(this).apply {
            text = "Hand-picked layouts ready for your home screen."
            setTextColor(colWhiteMuted)
            textSize = 13.5f
            setPadding(0, dp(6), 0, dp(10))
        }

        val hintRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(12))
            addView(TextView(this@MainActivity).apply {
                text = "tap to open in studio"
                tag = "handwritten"
                setTextColor(colYellow)
                textSize = 16.5f
                includeFontPadding = false
            })
            addView(CurvedArrowView(this@MainActivity, colYellow).apply {
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(16)).apply {
                    setMargins(dp(4), dp(2), 0, 0)
                }
            })
        }

        val featuredImgBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(168)
            )
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnClickListener {
                pushUndoState()
                activeConfig = featured.copy(id = UUID.randomUUID().toString())
                updateSizeSelectorUI()
                updateActivePreview()
                selectTab(0)
                Toast.makeText(this@MainActivity, "Loaded into Studio!", Toast.LENGTH_SHORT).show()
            }
        }
        val featuredImg = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        featuredImgBox.addView(featuredImg)
        HtmlWidgetRenderer.renderToBitmap(this, featured) { bmp -> featuredImg.setImageBitmap(bmp) }

        val btnTryFeatured = MaterialButton(this).apply {
            text = "Place featured widget"
            isAllCaps = false
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(colNavy)
            backgroundTintList = ColorStateList.valueOf(colYellow)
            cornerRadius = dp(999)
            insetTop = 0
            insetBottom = 0
            setIconResource(R.drawable.ic_ws_plus)
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconPadding = dp(8)
            iconSize = dp(18)
            iconTint = ColorStateList.valueOf(colNavy)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(50)
            ).apply { setMargins(0, dp(14), 0, 0) }
            setOnClickListener {
                pinWidgetToHomeScreen(featured.copy(id = UUID.randomUUID().toString()))
            }
        }

        heroCard.addView(heroHeading)
        heroCard.addView(heroSub)
        heroCard.addView(hintRow)
        heroCard.addView(featuredImgBox)
        heroCard.addView(btnTryFeatured)
        exploreContainer.addView(heroCard)

        // Clean White Template Cards
        displayList.forEachIndexed { idx, tpl ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(14)) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor(colWhite)
                }
                applySoftShadow(this, 3)
                setOnClickListener {
                    pushUndoState()
                    activeConfig = tpl.copy(id = UUID.randomUUID().toString())
                    updateSizeSelectorUI()
                    updateActivePreview()
                    selectTab(0)
                    Toast.makeText(this@MainActivity, "Loaded into Studio!", Toast.LENGTH_SHORT).show()
                }
            }

            // Unobstructed Preview Stage
            val stage = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(176)
                )
                setPadding(dp(16), dp(16), dp(16), dp(12))
            }
            val img = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            stage.addView(img)
            HtmlWidgetRenderer.renderToBitmap(this, tpl) { bmp -> img.setImageBitmap(bmp) }

            val divider = View(this).apply {
                setBackgroundColor(colDivider)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
            }

            val footer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(12), dp(14), dp(12))
            }

            val titleTv = TextView(this).apply {
                text = inferTemplateTitle(tpl, idx)
                setTextColor(colNavy)
                textSize = 15.5f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val sizePill = TextView(this).apply {
                text = sizeTagFor(tpl.aspectRatio)
                setTextColor(colRoyalBlue)
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                includeFontPadding = false
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(4), dp(10), dp(4))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(999).toFloat()
                    setColor(colBlueTint)
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(28)
                ).apply { setMargins(dp(8), 0, dp(8), 0) }
            }

            val addPill = FrameLayout(this).apply {
                contentDescription = "Place template on home screen"
                layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(colRoyalBlue)
                }
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_ws_plus)
                    setColorFilter(colWhite)
                    layoutParams = FrameLayout.LayoutParams(dp(18), dp(18), Gravity.CENTER)
                })
                setOnClickListener {
                    pinWidgetToHomeScreen(tpl.copy(id = UUID.randomUUID().toString()))
                }
            }

            footer.addView(titleTv)
            footer.addView(sizePill)
            footer.addView(addPill)

            card.addView(stage)
            card.addView(divider)
            card.addView(footer)
            exploreContainer.addView(card)
        }
        applyTypography(exploreContainer)
    }

    // --- SETTINGS SCREEN ---
    private fun buildSettingsTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(colCanvas)
            isVerticalScrollBarEnabled = false
            visibility = View.GONE
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(16), dp(12), dp(16), dp(112))
        }

        inner.addView(makeFloatingHeaderBar("Settings", "Preferences & backup"))

        fun addSectionLabel(label: String) {
            inner.addView(TextView(this).apply {
                text = label
                setTextColor(colMuted)
                textSize = 11.5f
                letterSpacing = 0.08f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(6), dp(12), dp(6), dp(8))
            })
        }

        fun makeGroupedCard(rows: List<View>): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor(colWhite)
                }
                applySoftShadow(this, 3)

                rows.forEachIndexed { idx, row ->
                    addView(row)
                    if (idx < rows.lastIndex) {
                        addView(View(this@MainActivity).apply {
                            setBackgroundColor(colDivider)
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                dp(1)
                            ).apply { setMargins(dp(68), 0, dp(16), 0) }
                        })
                    }
                }
            }
        }

        fun makeSettingRow(
            iconRes: Int,
            heading: String,
            detail: String,
            onClick: () -> Unit
        ): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )

                val iconBadge = FrameLayout(this@MainActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = dp(12).toFloat()
                        setColor(colBlueTint)
                    }
                    addView(ImageView(this@MainActivity).apply {
                        setImageResource(iconRes)
                        setColorFilter(colRoyalBlue)
                        layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
                    })
                }

                val textCol = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        setMargins(dp(14), 0, dp(8), 0)
                    }
                    addView(TextView(this@MainActivity).apply {
                        text = heading
                        setTextColor(colNavy)
                        textSize = 15f
                        setTypeface(null, Typeface.BOLD)
                    })
                    addView(TextView(this@MainActivity).apply {
                        text = detail
                        setTextColor(colMuted)
                        textSize = 12.5f
                        setPadding(0, dp(2), 0, 0)
                    })
                }

                val chevron = TextView(this@MainActivity).apply {
                    text = "›"
                    setTextColor(colMuted)
                    textSize = 22f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(20), LinearLayout.LayoutParams.WRAP_CONTENT)
                }

                addView(iconBadge)
                addView(textCol)
                addView(chevron)
                setOnClickListener { onClick() }
            }
        }

        addSectionLabel("LIBRARY BACKUP & IMPORT")
        inner.addView(
            makeGroupedCard(
                listOf(
                    makeSettingRow(
                        R.drawable.ic_ws_cloud,
                        "Backup library",
                        "Export all saved widgets as a shareable LIB-ID"
                    ) { backupLibraryAsUid() },
                    makeSettingRow(
                        R.drawable.ic_ws_download,
                        "Import widget or backup",
                        "Restore using a WGT- or LIB- code"
                    ) { openImportUidDialog() }
                )
            )
        )

        addSectionLabel("WIDGETS & APPEARANCE")
        inner.addView(
            makeGroupedCard(
                listOf(
                    makeSettingRow(
                        R.drawable.ic_ws_target,
                        "Tap Zones",
                        "Inspect AI-mapped interactive areas on your active widget"
                    ) { showAutoZonesSummary() },
                    makeSettingRow(
                        R.drawable.ic_ws_refresh,
                        "Refresh Rate",
                        "Home-screen widget sync cadence (Standard)"
                    ) {
                        Toast.makeText(this, "Widgets auto-sync with Android's battery-friendly schedule.", Toast.LENGTH_SHORT).show()
                    },
                    makeSettingRow(
                        R.drawable.ic_ws_palette,
                        "Appearance",
                        "Widgets Studio Light • Royal Blue"
                    ) { openEditorSheet() }
                )
            )
        )

        addSectionLabel("ABOUT")
        inner.addView(
            makeGroupedCard(
                listOf(
                    makeSettingRow(
                        R.drawable.ic_ws_widgets,
                        "Widgets Studio",
                        "Version ${BuildConfig.VERSION_NAME} • AI Home-Screen Widgets"
                    ) {
                        Toast.makeText(this, "Widgets Studio v${BuildConfig.VERSION_NAME}", Toast.LENGTH_SHORT).show()
                    }
                )
            )
        )

        scroll.addView(inner)
        return scroll
    }

    private fun makeBottomNavItem(iconRes: Int, label: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener { onClick() }

            val iconView = ImageView(this@MainActivity).apply {
                setImageResource(iconRes)
                setColorFilter(colMuted)
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            }

            val labelTv = TextView(this@MainActivity).apply {
                text = label
                textSize = 11f
                setTextColor(colMuted)
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(0, dp(3), 0, 0)
            }

            addView(iconView)
            addView(labelTv)
        }
    }

    private fun selectTab(tabIndex: Int, animatePill: Boolean = true) {
        currentTabIndex = tabIndex
        val tabViews = listOf(homeTabView, libraryTabView, exploreTabView, settingsTabView)
        tabViews.forEachIndexed { idx, tabView ->
            val active = idx == tabIndex
            tabView.visibility = if (active) View.VISIBLE else View.GONE
            tabView.animate().cancel()
            tabView.alpha = if (active) 0f else 1f
            tabView.translationY = if (active) dp(8).toFloat() else 0f
        }
        tabViews[tabIndex].animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(180L)
            .start()

        if (tabIndex == 1) refreshLibraryUI()
        if (tabIndex == 2 && loadedExploreTemplates.isEmpty()) populateExploreTemplates(forceRefresh = true)

        updateNavCapsulePosition(tabIndex, animate = animatePill)

        val tabs = listOf(navStudioTab, navLibraryTab, navExploreTab, navSettingsTab)
        tabs.forEachIndexed { idx, tab ->
            val active = idx == tabIndex
            val iconView = tab.getChildAt(0) as? ImageView
            val labelTv = tab.getChildAt(1) as? TextView

            iconView?.setColorFilter(if (active) colRoyalBlue else colMuted)
            labelTv?.apply {
                setTextColor(if (active) colRoyalBlue else colMuted)
                setTypeface(null, if (active) Typeface.BOLD else Typeface.NORMAL)
                applyTypography(this)
            }

            tab.animate().cancel()
            if (active && animatePill) {
                tab.scaleX = 0.92f
                tab.scaleY = 0.92f
                tab.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(OvershootInterpolator(1.2f))
                    .start()
            } else {
                tab.scaleX = 1f
                tab.scaleY = 1f
            }
        }
    }

    // --- Backup / Share / Import ---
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

        Toast.makeText(this, "Backing up ${library.size} widget(s)…", Toast.LENGTH_SHORT).show()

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
        Toast.makeText(this, "Generating Widget UID…", Toast.LENGTH_SHORT).show()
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
            hint = "Paste WGT-… or LIB-… ID"
            isSingleLine = true
            setTextColor(colNavy)
            setHintTextColor(colMuted)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(colCanvas)
                setStroke(dp(1), colStrokeStrong)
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

        Toast.makeText(this, "Importing $rawUid…", Toast.LENGTH_SHORT).show()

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
            if (root.tag == "handwritten") {
                root.typeface = fontHandwritten
            } else {
                val style = root.typeface?.style ?: Typeface.NORMAL
                root.typeface = if (style == Typeface.BOLD || style == Typeface.BOLD_ITALIC) fontBold else fontBody
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyTypography(root.getChildAt(i))
            }
        }
    }

    // --- Unobstructed Hero Preview Toolbar (Placed BELOW the widget preview) ---
    private fun makeHeroToolbarButton(
        iconRes: Int,
        label: String,
        onClick: () -> Unit
    ): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setPadding(dp(8), 0, dp(8), 0)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(Color.parseColor("#1FFFFFFF")) // rgba(255,255,255,0.12)
                setStroke(dp(1), Color.parseColor("#59FFFFFF")) // rgba(255,255,255,0.35)
            }

            addView(ImageView(this@MainActivity).apply {
                setImageResource(iconRes)
                setColorFilter(colWhite)
                layoutParams = LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                    setMargins(0, 0, dp(6), 0)
                }
            })
            addView(TextView(this@MainActivity).apply {
                text = label
                setTextColor(colWhite)
                textSize = 12f
                includeFontPadding = false
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTypeface(null, Typeface.BOLD)
            })
            setOnClickListener { onClick() }
        }
    }

    private fun addPreviewActionButtons() {
        // 1. Optional Undo icon pill in the hero header row (never overlapping the widget)
        val btnUndo = FrameLayout(this).apply {
            contentDescription = "Undo last change"
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                setMargins(dp(8), 0, 0, 0)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#26FFFFFF"))
                setStroke(dp(1), Color.parseColor("#59FFFFFF"))
            }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_ws_undo)
                setColorFilter(colWhite)
                layoutParams = FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER)
            })
            setOnClickListener { performUndo() }
        }
        btnUndoPreview = btnUndo
        previewHeaderRow.addView(btnUndo)

        // 2. Clean Horizontal Action Toolbar directly BELOW the unobstructed preview
        previewActionToolbar.removeAllViews()

        val btnAiEdit = makeHeroToolbarButton(R.drawable.ic_ws_sparkles, "AI Edit") {
            openAiEditDialog()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(0, 0, dp(6), 0) }
        }
        btnAiEditPreview = btnAiEdit

        val btnZones = makeHeroToolbarButton(R.drawable.ic_ws_target, "Zones") {
            showAutoZonesSummary()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(0, 0, dp(6), 0) }
        }
        btnZonesBadge = btnZones

        val btnRegen = makeHeroToolbarButton(R.drawable.ic_ws_refresh, "Refresh") {
            regenerateLastWidget()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(0, 0, dp(6), 0) }
        }
        btnRegeneratePreview = btnRegen

        val btnSaveLib = makeHeroToolbarButton(R.drawable.ic_ws_plus, "Save") {
            WidgetPrefs.save(this@MainActivity, activeConfig)
            WidgetPrefs.addToLibrary(this@MainActivity, activeConfig)
            refreshLibraryUI()
            Toast.makeText(this@MainActivity, "Saved to Library!", Toast.LENGTH_SHORT).show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f)
        }

        previewActionToolbar.addView(btnAiEdit)
        previewActionToolbar.addView(btnZones)
        previewActionToolbar.addView(btnRegen)
        previewActionToolbar.addView(btnSaveLib)
        applyTypography(previewActionToolbar)

        // Live container for interactive checklists & sandboxed mini-utilities
        val liveHost = FrameLayout(this).apply {
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        interactivePreviewHost = liveHost
        previewStageFrame.addView(liveHost)

        // 3. Loading overlay (only visible while generating or cloning)
        val loadingOverlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            elevation = dp(10).toFloat()
            setPadding(dp(20), dp(20), dp(20), dp(20))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#EB173EB5"))
                setStroke(dp(1), Color.parseColor("#4DFFFFFF"))
            }
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }

        val spinnerBox = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }
        val progressBar = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(colYellow)
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
        }
        val badgeIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_ws_sparkles)
            setColorFilter(colWhite)
            layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
        }
        tvLoadingBadge = badgeIcon
        spinnerBox.addView(progressBar)
        spinnerBox.addView(badgeIcon)

        val titleTv = TextView(this).apply {
            text = "Designing widget…"
            setTextColor(colWhite)
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        tvLoadingTitle = titleTv

        val subtitleTv = TextView(this).apply {
            text = "Matching layout, typography & tap zones"
            setTextColor(colWhiteMuted)
            textSize = 12.5f
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(10))
        }
        tvLoadingSubtitle = subtitleTv

        val countdownTv = TextView(this).apply {
            text = "~25s remaining"
            setTextColor(colNavy)
            textSize = 12.5f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(5), dp(14), dp(5))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(999).toFloat()
                setColor(colYellow)
            }
        }
        tvLoadingCountdown = countdownTv

        loadingOverlay.addView(spinnerBox)
        loadingOverlay.addView(titleTv)
        loadingOverlay.addView(subtitleTv)
        loadingOverlay.addView(countdownTv)

        previewLoadingOverlay = loadingOverlay
        previewStageFrame.addView(loadingOverlay)
        applyTypography(loadingOverlay)
    }

    // --- AI Edit / Regenerate ---
    private fun openAiEditDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }

        val input = EditText(this).apply {
            hint = "e.g. Make clock larger, add weather on top right…"
            minLines = 2
            maxLines = 4
            setTextColor(colNavy)
            setHintTextColor(colMuted)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14).toFloat()
                setColor(colCanvas)
                setStroke(dp(1), colStrokeStrong)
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
        btnGenerate.isEnabled = false
        btnClonePhoto.isEnabled = false
        showPreviewLoading("Applying AI edit", "Updating layout & feature tap areas…", 18)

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
                    btnGenerate.isEnabled = true
                    btnClonePhoto.isEnabled = true
                    Toast.makeText(this, "Widget updated! Tap Undo to revert.", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    hidePreviewLoading()
                    Toast.makeText(this, "AI Edit Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnAiEditPreview?.isEnabled = true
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
                    Toast.makeText(this, "Regenerating cloned widget…", Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(this, "Generate or clone a widget first to refresh it.", Toast.LENGTH_SHORT).show()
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

    // --- LIBRARY GRID (Clean Thumbnails + Tidy Footer with Name, +, and ⋮ Menu) ---
    private fun refreshLibraryUI() {
        if (!::libraryContainer.isInitialized) return
        libraryContainer.removeAllViews()
        val library = WidgetPrefs.loadLibrary(this)
        if (::tvStatusBadge.isInitialized) {
            tvStatusBadge.text = if (library.size == 1) "1 saved widget" else "${library.size} saved widgets"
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
                setPadding(dp(24), dp(34), dp(24), dp(34))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(20).toFloat()
                    setColor(colWhite)
                }
                applySoftShadow(this, 3)
            }
            val iconBubble = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(colBlueTint)
                }
                addView(ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_ws_library)
                    setColorFilter(colRoyalBlue)
                    layoutParams = FrameLayout.LayoutParams(dp(26), dp(26), Gravity.CENTER)
                })
            }
            emptyCard.addView(iconBubble)
            emptyCard.addView(TextView(this).apply {
                text = "No saved widgets yet"
                setTextColor(colNavy)
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, 0)
            })
            emptyCard.addView(TextView(this).apply {
                text = "Save a widget from Studio or import a code from the top bar."
                setTextColor(colMuted)
                textSize = 13.5f
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, dp(18))
            })
            emptyCard.addView(MaterialButton(this).apply {
                text = "Create in Studio"
                isAllCaps = false
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(colNavy)
                backgroundTintList = ColorStateList.valueOf(colYellow)
                cornerRadius = dp(999)
                setOnClickListener { selectTab(0) }
            })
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
            libraryContainer.addView(TextView(this).apply {
                text = "No $filterLabel widgets saved yet."
                setTextColor(colMuted)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(48), dp(16), dp(24))
            })
            applyTypography(libraryContainer)
            return
        }

        for (i in filteredLibrary.indices step 2) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                clipChildren = false
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(14)) }
            }

            row.addView(buildLibraryCard(filteredLibrary[i], index = i, isLeft = true))

            if (i + 1 < filteredLibrary.size) {
                row.addView(buildLibraryCard(filteredLibrary[i + 1], index = i + 1, isLeft = false))
            } else {
                row.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                        setMargins(dp(7), 0, 0, 0)
                    }
                })
            }
            libraryContainer.addView(row)
        }
        applyTypography(libraryContainer)
    }

    private fun buildLibraryCard(item: WidgetConfig, index: Int, isLeft: Boolean): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (isLeft) setMargins(0, 0, dp(7), 0) else setMargins(dp(7), 0, 0, 0)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(colWhite)
            }
            applySoftShadow(this, 3)
        }

        // Completely clean, unobstructed widget thumbnail
        val thumbStage = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(136)
            )
            setPadding(dp(12), dp(12), dp(12), dp(10))
            setOnClickListener {
                pushUndoState()
                activeConfig = item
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
        thumbStage.addView(img)
        HtmlWidgetRenderer.renderToBitmap(this, item) { bmp -> img.setImageBitmap(bmp) }

        val divider = View(this).apply {
            setBackgroundColor(colDivider)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }

        // Tidy footer strip: widget name + '+' button + '⋮' overflow menu
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(6), dp(10))
        }

        val nameCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(this@MainActivity).apply {
                text = inferTemplateTitle(item, index)
                setTextColor(colNavy)
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            addView(TextView(this@MainActivity).apply {
                text = sizeTagFor(item.aspectRatio)
                setTextColor(colMuted)
                textSize = 11f
            })
        }

        val btnPin = FrameLayout(this).apply {
            contentDescription = "Place widget on home screen"
            layoutParams = LinearLayout.LayoutParams(dp(30), dp(30)).apply {
                setMargins(dp(4), 0, dp(2), 0)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colRoyalBlue)
            }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_ws_plus)
                setColorFilter(colWhite)
                layoutParams = FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER)
            })
            setOnClickListener { pinWidgetToHomeScreen(item) }
        }

        val btnMore = TextView(this).apply {
            text = "⋮"
            contentDescription = "More options"
            setTextColor(colMuted)
            textSize = 18f
            gravity = Gravity.CENTER
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(30))
            setOnClickListener { anchor ->
                val menu = PopupMenu(this@MainActivity, anchor)
                menu.menu.add(0, 1, 0, "Share code")
                menu.menu.add(0, 2, 1, "Delete")
                menu.setOnMenuItemClickListener { menuItem ->
                    when (menuItem.itemId) {
                        1 -> { shareWidgetAsUid(item); true }
                        2 -> {
                            WidgetPrefs.removeFromLibrary(this@MainActivity, item.id)
                            refreshLibraryUI()
                            true
                        }
                        else -> false
                    }
                }
                menu.show()
            }
        }

        footer.addView(nameCol)
        footer.addView(btnPin)
        footer.addView(btnMore)

        card.addView(thumbStage)
        card.addView(divider)
        card.addView(footer)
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
        val host = interactivePreviewHost
        activeSandboxedView?.destroyWebView()
        activeSandboxedView = null

        when {
            activeConfig.isChecklist && host != null -> {
                activeWidgetPreview.visibility = View.GONE
                host.visibility = View.VISIBLE
                host.removeAllViews()
                val checklistView = InteractiveChecklistView(this) { updated ->
                    activeConfig = updated
                    syncMatchingHomeScreenWidgets(updated)
                }
                checklistView.bind(activeConfig)
                host.addView(
                    checklistView,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
            }
            activeConfig.isInteractive && host != null -> {
                activeWidgetPreview.visibility = View.GONE
                host.visibility = View.VISIBLE
                host.removeAllViews()
                val sbv = SandboxedWidgetView(this) { updated ->
                    activeConfig = updated
                    syncMatchingHomeScreenWidgets(updated)
                }
                sbv.loadConfig(activeConfig)
                activeSandboxedView = sbv
                host.addView(
                    sbv,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
            }
            else -> {
                host?.removeAllViews()
                host?.visibility = View.GONE
                activeWidgetPreview.visibility = View.VISIBLE
                HtmlWidgetRenderer.renderToBitmap(this, activeConfig) { bmp ->
                    activeWidgetPreview.setImageBitmap(bmp)
                }
            }
        }
    }

    // --- Style Editor Bottom Sheet ---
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

        val photoSection = view.findViewById<LinearLayout>(R.id.editPhotoSection)
        val photoRowHost = photoSection ?: (btnDone.parent as? LinearLayout)
        if (photoRowHost != null) {
            val photoRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(8), 0, dp(4)) }
            }

            val btnPickPhoto = MaterialButton(this).apply {
                text = "Choose photo"
                isAllCaps = false
                textSize = 13f
                insetTop = 0
                insetBottom = 0
                setTextColor(colWhite)
                backgroundTintList = ColorStateList.valueOf(colRoyalBlue)
                cornerRadius = dp(999)
                setIconResource(R.drawable.ic_ws_image)
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
                iconPadding = dp(8)
                iconSize = dp(16)
                iconTint = ColorStateList.valueOf(colWhite)
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                    setMargins(0, 0, dp(8), 0)
                }
                setOnClickListener {
                    previewHandler.removeCallbacksAndMessages(null)
                    dialog.dismiss()
                    pickBgPhotoLauncher.launch("image/*")
                }
            }

            val btnClearPhoto = MaterialButton(this).apply {
                text = "Clear"
                isAllCaps = false
                textSize = 13f
                insetTop = 0
                insetBottom = 0
                setTextColor(colDanger)
                backgroundTintList = ColorStateList.valueOf(colWhite)
                strokeColor = ColorStateList.valueOf(colStrokeStrong)
                strokeWidth = dp(1)
                cornerRadius = dp(999)
                layoutParams = LinearLayout.LayoutParams(dp(96), dp(44))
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

        rgFont.setOnCheckedChangeListener { _, _ -> applyLiveValues(); schedulePreview() }
        rgStyle.setOnCheckedChangeListener { _, _ -> applyLiveValues(); schedulePreview() }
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

        dialog.setOnDismissListener { previewHandler.removeCallbacksAndMessages(null) }
        runCatching { applyTypography(view) }

        try {
            dialog.show()
        } catch (t: Throwable) {
            CrashLogger.save(this, t)
            showDiagnostics("Couldn't open the Style panel", t.stackTraceToString())
            return
        }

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
        btnClonePhoto.text = "Cloning…"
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 103)
            }
        }

        lastGeneratedPrompt = userPrompt
        lastSourceType = "prompt"

        btnGenerate.isEnabled = false
        btnRegeneratePreview?.isEnabled = false
        btnAiEditPreview?.isEnabled = false
        btnGenerate.text = "Designing 3 options…"
        showPreviewLoading(
            title = "Designing 3 widgets",
            subtitle = "You can leave the app — we'll notify you when ready!",
            estimatedSeconds = 60
        )

        WidgetGenerateService.startGenerate(this, userPrompt, activeConfig.aspectRatio)
    }

    // --- Royal Blue Hero Surface with Subtle Architectural Square Grid ---
    private class RoyalBlueGridDrawable(
        private val cornerRadiusPx: Float,
        private val cellSizePx: Float,
        strokeWidthPx: Float
    ) : Drawable() {

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(15, 255, 255, 255) // rgba(255, 255, 255, 0.06)
            style = Paint.Style.STROKE
            strokeWidth = strokeWidthPx
        }
        private val rectF = RectF()
        private val clipPath = Path()

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            rectF.set(b)

            bgPaint.shader = LinearGradient(
                0f, rectF.top, 0f, rectF.bottom,
                Color.parseColor("#1E52E0"),
                Color.parseColor("#173EB5"),
                Shader.TileMode.CLAMP
            )

            clipPath.reset()
            clipPath.addRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, Path.Direction.CW)

            val saveCount = canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawRect(rectF, bgPaint)

            var x = rectF.left + cellSizePx
            while (x < rectF.right) {
                canvas.drawLine(x, rectF.top, x, rectF.bottom, gridPaint)
                x += cellSizePx
            }
            var y = rectF.top + cellSizePx
            while (y < rectF.bottom) {
                canvas.drawLine(rectF.left, y, rectF.right, y, gridPaint)
                y += cellSizePx
            }
            canvas.restoreToCount(saveCount)
        }

        override fun setAlpha(alpha: Int) {
            bgPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bgPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    // --- Tiny Curved Directional Arrow paired with Handwritten Yellow Hints ---
    private class CurvedArrowView(context: Context, color: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * context.resources.displayMetrics.density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            path.reset()
            path.moveTo(w * 0.15f, h * 0.25f)
            path.quadTo(w * 0.72f, h * 0.22f, w * 0.65f, h * 0.82f)
            // Arrowhead
            path.moveTo(w * 0.46f, h * 0.64f)
            path.lineTo(w * 0.65f, h * 0.84f)
            path.lineTo(w * 0.84f, h * 0.62f)
            canvas.drawPath(path, paint)
        }
    }
}

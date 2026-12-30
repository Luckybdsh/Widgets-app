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
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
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
import android.view.animation.OvershootInterpolator
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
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

    private var exploreLoading = false
    private var exploreLoaded = false
    private var lastLibrarySnapshot: List<WidgetConfig>? = null
    private var libraryNeedsRefresh = true
    private var libraryLoadInFlight = false
    private var btnRegeneratePreview: View? = null
    private var btnAiEditPreview: TextView? = null
    private var btnUndoPreview: View? = null
    private var btnZonesBadge: View? = null

    private var previewLoadingOverlay: LinearLayout? = null
    private var tvLoadingBadge: View? = null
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

        private val cloneStatusReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val step = intent?.getStringExtra(WidgetCloneService.EXTRA_STATUS_STEP) ?: return
            val msg = intent.getStringExtra(WidgetCloneService.EXTRA_STATUS_MSG) ?: ""
            when (step) {
                "pass1" -> updatePreviewLoading("Step 1/2: Building Base", msg, 35)
                "pass2" -> {
                    activeConfig = WidgetPrefs.load(this@MainActivity)
                    updateSizeSelectorUI()
                    updateActivePreview()
                    updatePreviewLoading("Step 2/2: Deep Polish", msg, 25)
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
                    btnClonePhoto.text = "Clone Widget from Photo"
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                }
                "error" -> {
                    hidePreviewLoading()
                    btnClonePhoto.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnClonePhoto.text = "Clone Widget from Photo"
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
        // Library and Explore are built lazily when their tabs are first shown.
        // Rendering both hidden grids during startup was a major ANR source.
        // Even the saved-count badge is loaded off the main thread so startup
        // never waits on parsing the persisted library JSON.
        thread {
            val savedCount = WidgetPrefs.loadLibrary(this@MainActivity).size
            runOnUiThread {
                if (::tvStatusBadge.isInitialized) {
                    tvStatusBadge.text = "$savedCount Saved"
                }
            }
        }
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
        applyTypography(homeTabView)

        btnEditPencil.background = UiKit.pressable(this, UiKit.drawable(this, R.drawable.bg_icon_button), 15f)
        UiKit.bindPress(btnEditPencil)
        tvStatusBadge.background = UiKit.pressable(this, UiKit.drawable(this, R.drawable.bg_chip_amber), 999f)
        UiKit.bindPress(tvStatusBadge)

        sizeSelectorBar.background = UiKit.drawable(this, R.drawable.bg_segment_track)
        previewCardContainer.background = UiKit.drawable(this, R.drawable.bg_glass_card)
        aiCreatorCard.background = UiKit.drawable(this, R.drawable.bg_glass_card)
        promptInputBox.background = UiKit.drawable(this, R.drawable.bg_input)

        btnSave.background = UiKit.pressable(this, UiKit.drawable(this, R.drawable.bg_mint_gradient), 18f)
        UiKit.bindPress(btnSave)
        btnGenerate.background = UiKit.pressable(this, UiKit.drawable(this, R.drawable.bg_primary_gradient), 18f)
        UiKit.bindPress(btnGenerate)
        btnClonePhoto.background = UiKit.pressable(this, UiKit.drawable(this, R.drawable.bg_outline_button), 18f)
        UiKit.bindPress(btnClonePhoto)
        btnEnhancePrompt.background = UiKit.pressable(this, UiKit.drawable(this, R.drawable.bg_chip), 999f)
        UiKit.bindPress(btnEnhancePrompt)

        btnVoicePrompt.text = ""
        btnVoicePrompt.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_mic, 0, 0, 0)
        btnVoicePrompt.compoundDrawableTintList = ColorStateList.valueOf(UiKit.color("#DDD6FE"))
        btnVoicePrompt.background = UiKit.pressable(
            this,
            UiKit.solid(this, UiKit.color("#D41B2138"), 18f, 1f, UiKit.color("#3A4368")),
            18f
        )
        UiKit.bindPress(btnVoicePrompt)

        val header = homeTabView.findViewById<View>(R.id.studioHeader)
        UiKit.staggerIn(listOfNotNull<View>(header, sizeSelectorBar, previewCardContainer, btnSave, aiCreatorCard), 65L)
    }

    private fun applyTypography(root: View) {
        val labelIds = setOf(
            R.id.btnSave, R.id.btnGenerate, R.id.btnClonePhoto, R.id.btnEnhancePrompt,
            R.id.btnEditPencil, R.id.tvStatusBadge,
            R.id.btnSizeSmall, R.id.btnSizeMedium, R.id.btnSizeLarge
        )
        fun walk(view: View) {
            when (view) {
                is EditText -> view.typeface = UiKit.font(this, UiKit.Font.BODY)
                is TextView -> {
                    val display = view.textSize >= 16f * resources.displayMetrics.density
                    view.typeface = UiKit.font(
                        this,
                        when {
                            view.id in labelIds -> UiKit.Font.LABEL
                            display -> UiKit.Font.DISPLAY
                            else -> UiKit.Font.BODY
                        }
                    )
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(root)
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
        fun activeBg() = UiKit.pressable(this, UiKit.drawable(this, R.drawable.bg_segment_active), 17f, "#30FFFFFF")
        fun inactiveBg() = UiKit.pressable(this, UiKit.solid(this, Color.TRANSPARENT, 17f), 17f, "#1F6366F1")

        val isSmall = activeConfig.aspectRatio == "square"
        val isLarge = activeConfig.aspectRatio == "tall"
        val isMedium = !isSmall && !isLarge

        val buttons = listOf(
            Triple(btnSizeSmall, isSmall, "Small · 2×2"),
            Triple(btnSizeMedium, isMedium, "Medium · 4×2"),
            Triple(btnSizeLarge, isLarge, "Large · 4×4")
        )
        for ((button, selected, label) in buttons) {
            button.text = label
            button.setTextColor(if (selected) Color.WHITE else UiKit.color(UiKit.TEXT_SUB))
            button.typeface = UiKit.font(this, UiKit.Font.LABEL)
            if (button.background == null || selected != (button.tag as? Boolean ?: false)) {
                button.background = if (selected) activeBg() else inactiveBg()
                if (selected) {
                    button.animate().scaleX(1.02f).scaleY(1.02f)
                        .setDuration(220).setInterpolator(OvershootInterpolator(1.4f))
                        .withEndAction { button.animate().scaleX(1f).scaleY(1f).setDuration(160).start() }
                        .start()
                }
            }
            button.tag = selected
            UiKit.bindPress(button, 0.97f)
        }
    }

    private fun populateQuickPromptChips() {
        val chips = listOf(
            Triple("Weather & Clock", R.drawable.ic_sparkles,
                "Sleek dark glass multi-tasker widget with large digital clock on the left, weather forecast on top right, and battery percentage on bottom right"),
            Triple("System Info", R.drawable.ic_target,
                "Futuristic cyber dashboard widget showing battery %, RAM usage, storage free, and live time"),
            Triple("Music Player", R.drawable.ic_palette,
                "Minimal dark music player & clock multi-tasker widget with album art wave, time, and battery ring"),
            Triple("Calendar & Tasks", R.drawable.ic_pin,
                "Clean modern widget with today's date and day on top, live clock, next alarm, and battery status"),
            Triple("Minimalist", R.drawable.ic_wand,
                "Ultra-clean Nothing OS inspired dot-matrix clock, date, and battery multi-tasker widget")
        )
        promptChipsRow.removeAllViews()
        for ((label, iconRes, promptText) in chips) {
            val chip = TextView(this).apply {
                text = label
                setTextColor(UiKit.color("#DDE2F5"))
                textSize = 11.5f
                typeface = UiKit.font(this@MainActivity, UiKit.Font.LABEL)
                setCompoundDrawablesRelativeWithIntrinsicBounds(iconRes, 0, 0, 0)
                compoundDrawablePadding = dp(7)
                compoundDrawableTintList = ColorStateList.valueOf(UiKit.color(UiKit.VIOLET))
                setPadding(dp(13), dp(9), dp(13), dp(9))
                background = UiKit.pressable(
                    this@MainActivity,
                    UiKit.solid(
                        this@MainActivity,
                        UiKit.color("#CC1C233C"),
                        dp(999).toFloat(),
                        1f,
                        UiKit.color("#3D476E")
                    ),
                    dp(999).toFloat(),
                    "#3DA78BFA"
                )
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, dp(8), 0) }
                setOnClickListener {
                    etPrompt.setText(promptText)
                    etPrompt.setSelection(promptText.length)
                    animate().scaleX(1.04f).scaleY(1.04f).setDuration(120)
                        .withEndAction { animate().scaleX(1f).scaleY(1f).setDuration(200).start() }
                        .start()
                }
            }
            UiKit.bindPress(chip, 0.96f)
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
            .setTitle("AI Auto-Mapped Zones")
            .setMessage(message)
            .setPositiveButton("Got it", null)
            .show()
    }

    private fun renderVariantStrip() {
        HtmlWidgetRenderer.cancelPendingLowPriority("variants")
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
                background = UiKit.pressable(
                    this@MainActivity,
                    UiKit.solid(
                        this@MainActivity,
                        Color.TRANSPARENT,
                        16f,
                        if (isSelected) 1f else 0f,
                        UiKit.color("#66A78BFA")
                    ),
                    16f
                )
                setPadding(dp(4), dp(4), dp(4), dp(6))
                setOnClickListener {
                    selectedVariantIndex = idx
                    pushUndoState()
                    activeConfig = config
                    updateSizeSelectorUI()
                    updateActivePreview()
                    renderVariantStrip()
                }
            }
            UiKit.bindPress(itemCol, 0.97f)

            val thumbBox = FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(66))
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = UiKit.solid(
                    this@MainActivity,
                    UiKit.color(if (isSelected) "#CC241E48" else "#CC13182B"),
                    14f,
                    if (isSelected) 2f else 1f,
                    UiKit.color(if (isSelected) "#A78BFA" else "#343E63")
                )
            }

            val img = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            thumbBox.addView(img)
            HtmlWidgetRenderer.renderToBitmap(this, config, thumbWidth(config), thumbHeight(config), priority = HtmlWidgetRenderer.PRIORITY_LOW, tag = "variants") { bmp -> img.setImageBitmap(bmp) }

            val label = UiKit.text(
                this,
                if (isSelected) "Variant ${idx + 1} • Active" else "Variant ${idx + 1}",
                10f,
                UiKit.color(if (isSelected) UiKit.TEXT else UiKit.TEXT_SUB),
                UiKit.Font.LABEL,
                Gravity.CENTER
            ).apply { setPadding(0, dp(5), 0, 0) }

            itemCol.addView(thumbBox)
            itemCol.addView(label)
            variantStripContainer.addView(itemCol)
        }
        UiKit.staggerIn((0 until variantStripContainer.childCount).map { variantStripContainer.getChildAt(it) }, 40L)
    }

    override fun onDestroy() {
        super.onDestroy()
        loadingTimer?.cancel()
        loadingPulseAnimator?.cancel()
    }

    private fun showPreviewLoading(title: String, subtitle: String, estimatedSeconds: Int) {
        runOnUiThread {
            previewLoadingOverlay?.let { overlay ->
                overlay.animate().cancel()
                overlay.alpha = 0f
                overlay.scaleX = 0.96f
                overlay.scaleY = 0.96f
                overlay.visibility = View.VISIBLE
                overlay.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(260).setInterpolator(OvershootInterpolator(1.1f)).start()
            }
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
            previewLoadingOverlay?.let { overlay ->
                overlay.animate().cancel()
                overlay.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f)
                    .setDuration(180).withEndAction { overlay.visibility = View.GONE }.start()
            }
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
            // The aurora is painted once by the window background (see Theme.Widgets);
            // keeping this layer transparent avoids a full-screen overdraw.
            background = ColorDrawable(Color.TRANSPARENT)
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

        // Floating Material 3 Expressive navigation bar
        val navHost = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(92)
            )
        }

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = UiKit.drawable(this@MainActivity, R.drawable.bg_nav_bar)
            elevation = dp(14).toFloat()
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                dp(72)
            ).apply { setMargins(dp(14), dp(6), dp(14), dp(12)) }
        }

        navStudioTab = makeBottomNavItem(R.drawable.ic_home, "Studio") { selectTab(0) }
        navLibraryTab = makeBottomNavItem(R.drawable.ic_library, "Library") { selectTab(1) }
        navExploreTab = makeBottomNavItem(R.drawable.ic_explore, "Explore") { selectTab(2) }
        navSettingsTab = makeBottomNavItem(R.drawable.ic_settings, "Settings") { selectTab(3) }

        bottomBar.addView(navStudioTab)
        bottomBar.addView(navLibraryTab)
        bottomBar.addView(navExploreTab)
        bottomBar.addView(navSettingsTab)
        navHost.addView(bottomBar)

        root.addView(contentFrame)
        root.addView(navHost)

        setContentView(root)
    }

    private fun buildLibraryTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            isFillViewport = true
            setVerticalScrollBarEnabled(false)
            setHorizontalScrollBarEnabled(false)
            visibility = View.GONE
        }

        val libInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(36))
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

        val iconTile = FrameLayout(this).apply {
            background = UiKit.drawable(this@MainActivity, R.drawable.bg_brand_mark)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        }
        iconTile.addView(UiKit.icon(this, R.drawable.ic_library, 23f, UiKit.color(UiKit.TEXT)).apply {
            layoutParams = FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER)
        })

        val titleColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(12), 0, dp(8), 0) }
        }
        titleColumn.addView(UiKit.text(this, "Your Library", 21f, UiKit.color(UiKit.TEXT), UiKit.Font.DISPLAY))
        titleColumn.addView(UiKit.text(this, "Saved designs, ready to go", 11.5f, UiKit.color(UiKit.TEXT_SUB)).apply {
            setPadding(0, dp(3), 0, 0)
        })

        headerRow.addView(iconTile)
        headerRow.addView(titleColumn)

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(18), 0, dp(14)) }
        }

        val btnBackupLib = UiKit.pillButton(
            this, "Backup", R.drawable.ic_cloud,
            UiKit.solid(this, UiKit.color("#CC1B2138"), 999f, 1f, UiKit.color("#3B4569")),
            UiKit.color("#E2E8FF"), 11.5f, 40f, 999f
        ) { backupLibraryAsUid() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
        }

        val btnImportUid = UiKit.pillButton(
            this, "Import", R.drawable.ic_import,
            UiKit.drawable(this, R.drawable.bg_primary_gradient)!!,
            Color.WHITE, 11.5f, 40f, 999f
        ) { openImportUidDialog() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(10), 0, 0, 0) }
        }

        actionsRow.addView(btnBackupLib)
        actionsRow.addView(btnImportUid)

        libraryContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        libInner.addView(headerRow)
        libInner.addView(actionsRow)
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
            isFillViewport = true
            setVerticalScrollBarEnabled(false)
            setHorizontalScrollBarEnabled(false)
            visibility = View.GONE
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(36))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val iconTile = FrameLayout(this).apply {
            background = UiKit.drawable(this@MainActivity, R.drawable.bg_brand_mark)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        }
        iconTile.addView(UiKit.icon(this, R.drawable.ic_explore, 23f, UiKit.color(UiKit.TEXT)).apply {
            layoutParams = FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER)
        })

        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(12), 0, dp(8), 0) }
        }
        titles.addView(UiKit.text(this, "Explore", 21f, UiKit.color(UiKit.TEXT), UiKit.Font.DISPLAY))
        titles.addView(UiKit.text(this, "Curated designs for your screen", 11.5f, UiKit.color(UiKit.TEXT_SUB)).apply {
            setPadding(0, dp(3), 0, 0)
        })

        val btnRefresh = UiKit.iconButton(this, R.drawable.ic_refresh, 42f, UiKit.color("#DDD6FE")) {
            populateExploreTemplates(forceRefresh = true)
        }.apply {
            layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
        }

        headerRow.addView(iconTile)
        headerRow.addView(titles)
        headerRow.addView(btnRefresh)

        // Featured expressive banner
        val banner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiKit.gradient(
                this@MainActivity,
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(UiKit.color("#332372"), UiKit.color("#1E2C63"), UiKit.color("#10394D")),
                24f,
                1f,
                UiKit.color("#665E7BF5")
            )
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(18), 0, dp(20)) }
        }
        banner.addView(UiKit.text(this, "FEATURED COLLECTION", 10f, UiKit.color("#C4B5FD"), UiKit.Font.LABEL).apply {
            letterSpacing = 0.14f
        })
        banner.addView(UiKit.text(this, "Ready-made multi-taskers", 16f, UiKit.color(UiKit.TEXT), UiKit.Font.DISPLAY).apply {
            setPadding(0, dp(6), 0, 0)
        })
        banner.addView(UiKit.text(
            this,
            "Tap any design to open it in Studio or pin it straight to your Home Screen.",
            11.5f,
            UiKit.color("#C7D0EA")
        ).apply { setPadding(0, dp(5), 0, 0) })

        exploreContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        inner.addView(headerRow)
        inner.addView(banner)
        inner.addView(exploreContainer)
        scroll.addView(inner)
        return scroll
    }

    private fun populateExploreTemplates(forceRefresh: Boolean = false) {
        // Re-entering the Explore tab must not tear the grid down and re-render
        // every template (each render is a full WebView rasterisation).
        if (!forceRefresh) {
            if (exploreLoading) return   // a fetch is already in flight
            if (exploreLoaded) return    // the grid is already on screen
        }

        exploreLoading = true
        HtmlWidgetRenderer.cancelPendingLowPriority("explore")
        exploreContainer.removeAllViews()

        val loader = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(44), dp(16), dp(28))
        }
        val spinner = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(UiKit.color(UiKit.VIOLET))
        }
        loader.addView(spinner)
        loader.addView(UiKit.text(this, "Loading curated designs...", 12.5f, UiKit.color(UiKit.TEXT_SUB)).apply {
            setPadding(0, dp(14), 0, 0)
        })
        exploreContainer.addView(loader)

        ExploreWidgets.fetchAll(forceRefresh) { templates ->
            runOnUiThread {
                exploreLoading = false
                exploreLoaded = templates.isNotEmpty()
                exploreContainer.removeAllViews()

                if (templates.isEmpty()) {
                    val stateCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        background = UiKit.drawable(this@MainActivity, R.drawable.bg_glass_card)
                        setPadding(dp(20), dp(30), dp(20), dp(26))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                    }
                    stateCard.addView(UiKit.icon(this, R.drawable.ic_explore, 28f, UiKit.color(UiKit.VIOLET)))
                    stateCard.addView(
                        UiKit.text(
                            this,
                            if (ExploreWidgets.lastError.isNotBlank()) "Couldn't load templates" else "No templates yet",
                            15f, UiKit.color(UiKit.TEXT), UiKit.Font.DISPLAY, Gravity.CENTER
                        ).apply { setPadding(0, dp(12), 0, 0) }
                    )
                    stateCard.addView(
                        UiKit.text(
                            this,
                            if (ExploreWidgets.lastError.isNotBlank()) ExploreWidgets.lastError else "Check back soon for fresh designs.",
                            11.5f, UiKit.color(UiKit.TEXT_SUB), UiKit.Font.BODY, Gravity.CENTER
                        ).apply { setPadding(0, dp(6), 0, dp(18)) }
                    )
                    stateCard.addView(
                        UiKit.pillButton(
                            this, "Retry", R.drawable.ic_refresh,
                            UiKit.drawable(this, R.drawable.bg_primary_gradient)!!,
                            Color.WHITE, 12f, 40f, 999f
                        ) { populateExploreTemplates(forceRefresh = true) }
                    )
                    exploreContainer.addView(stateCard)
                    return@runOnUiThread
                }

                val cards = mutableListOf<View>()
                templates.forEachIndexed { index, tpl ->
                    val card = FrameLayout(this).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            dp(196)
                        ).apply { setMargins(0, 0, 0, dp(14)) }
                        background = UiKit.glass(this@MainActivity, 24f)
                        elevation = dp(4).toFloat()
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
                    UiKit.bindPress(card, 0.98f)

                    val img = ImageView(this).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    }
                    card.addView(img)
                    HtmlWidgetRenderer.renderToBitmap(this, tpl, thumbWidth(tpl), thumbHeight(tpl), priority = HtmlWidgetRenderer.PRIORITY_LOW, tag = "explore") { bmp -> img.setImageBitmap(bmp) }

                    val indexChip = UiKit.text(
                        this,
                        "DESIGN ${String.format(Locale.US, "%02d", index + 1)}",
                        9.5f, UiKit.color("#DDD6FE"), UiKit.Font.LABEL
                    ).apply {
                        background = UiKit.solid(this@MainActivity, UiKit.color("#CC161B33"), 999f, 1f, UiKit.color("#5C6366F1"))
                        setPadding(dp(10), dp(5), dp(10), dp(5))
                        val lp = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.TOP or Gravity.START
                        )
                        lp.setMargins(0, 0, 0, 0)
                        layoutParams = lp
                    }
                    card.addView(indexChip)

                    val btnPin = UiKit.iconButton(
                        this, R.drawable.ic_plus, 38f, Color.WHITE,
                        UiKit.gradient(
                            this,
                            GradientDrawable.Orientation.TL_BR,
                            intArrayOf(UiKit.color("#10B981"), UiKit.color("#22D3EE")),
                            999f,
                            1f,
                            UiKit.color("#66FFFFFF")
                        )
                    ) {
                        pinWidgetToHomeScreen(tpl.copy(id = UUID.randomUUID().toString()))
                    }.apply {
                        val lp = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END)
                        lp.setMargins(0, 0, 0, 0)
                        layoutParams = lp
                    }
                    card.addView(btnPin)

                    exploreContainer.addView(card)
                    cards.add(card)
                }
                UiKit.staggerIn(cards, 45L)
            }
        }
    }


    private fun buildSettingsTabView(): ScrollView {
        val scroll = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            isFillViewport = true
            setVerticalScrollBarEnabled(false)
            setHorizontalScrollBarEnabled(false)
            visibility = View.GONE
        }

        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(36))
        }

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(20))
        }
        val iconTile = FrameLayout(this).apply {
            background = UiKit.drawable(this@MainActivity, R.drawable.bg_brand_mark)
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        }
        iconTile.addView(UiKit.icon(this, R.drawable.ic_settings, 23f, UiKit.color(UiKit.TEXT)).apply {
            layoutParams = FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER)
        })
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(12), 0, 0, 0) }
        }
        titles.addView(UiKit.text(this, "Settings", 21f, UiKit.color(UiKit.TEXT), UiKit.Font.DISPLAY))
        titles.addView(UiKit.text(this, "Sync, sharing & smart zones", 11.5f, UiKit.color(UiKit.TEXT_SUB)).apply {
            setPadding(0, dp(3), 0, 0)
        })
        headerRow.addView(iconTile)
        headerRow.addView(titles)

        inner.addView(UiKit.text(this, "CLOUD & SHARING", 10f, UiKit.color("#8B95B5"), UiKit.Font.LABEL).apply {
            letterSpacing = 0.12f
            setPadding(dp(4), 0, 0, dp(10))
        })

        fun makeSettingCard(
            @DrawableRes iconRes: Int,
            accentHex: String,
            heading: String,
            detail: String,
            onClick: () -> Unit
        ): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(14), dp(14), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(10)) }
                background = UiKit.pressable(this@MainActivity, UiKit.glass(this@MainActivity, 22f), 22f)

                val tile = FrameLayout(this@MainActivity).apply {
                    background = UiKit.gradient(
                        this@MainActivity,
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(UiKit.color(accentHex), UiKit.blend(accentHex, "#000000", 0.35f)),
                        15f,
                        1f,
                        UiKit.color("#55FFFFFF")
                    )
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                }
                tile.addView(UiKit.icon(this@MainActivity, iconRes, 20f, Color.WHITE).apply {
                    layoutParams = FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER)
                })
                addView(tile)

                val copy = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { setMargins(dp(13), 0, dp(8), 0) }
                }
                copy.addView(UiKit.text(this@MainActivity, heading, 13.5f, UiKit.color(UiKit.TEXT), UiKit.Font.LABEL))
                copy.addView(UiKit.text(this@MainActivity, detail, 11f, UiKit.color(UiKit.TEXT_SUB)).apply {
                    setPadding(0, dp(4), 0, 0)
                })
                addView(copy)
                addView(UiKit.icon(this@MainActivity, R.drawable.ic_chevron_right, 18f, UiKit.color("#7C87AB")))
                UiKit.bindPress(this, 0.98f)
                setOnClickListener { onClick() }
            }
        }

        inner.addView(headerRow)
        inner.addView(makeSettingCard(R.drawable.ic_cloud, "#5B5BF6", "Backup Library",
            "Export all saved widgets as a single shareable LIB-ID") {
            backupLibraryAsUid()
        })
        inner.addView(makeSettingCard(R.drawable.ic_import, "#0E7490", "Import Widget / Backup",
            "Restore a widget or library using a WGT- or LIB- code") {
            openImportUidDialog()
        })

        inner.addView(UiKit.text(this, "WIDGET INTELLIGENCE", 10f, UiKit.color("#8B95B5"), UiKit.Font.LABEL).apply {
            letterSpacing = 0.12f
            setPadding(dp(4), dp(12), 0, dp(10))
        })
        inner.addView(makeSettingCard(R.drawable.ic_target, "#7C3AED", "Multi-Tasker Auto Zones",
            "AI maps tap areas to Clock, Weather, Battery, Calendar & more") {
            showAutoZonesSummary()
        })

        val aboutCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiKit.glass(this@MainActivity, 22f, "#B8141930", "#2F3858")
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(14), 0, 0) }
        }
        aboutCard.addView(UiKit.icon(this, R.drawable.ic_sparkles, 20f, UiKit.color(UiKit.AMBER)))
        aboutCard.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(12), 0, 0, 0) }
            addView(UiKit.text(this@MainActivity, "Widgets Studio", 13f, UiKit.color(UiKit.TEXT), UiKit.Font.LABEL))
            addView(UiKit.text(this@MainActivity, "Version 1.0 · AI-powered home screen design", 10.5f, UiKit.color(UiKit.TEXT_MUTED)).apply {
                setPadding(0, dp(3), 0, 0)
            })
        })

        inner.addView(aboutCard)
        scroll.addView(inner)
        return scroll
    }

    private fun makeBottomNavItem(@DrawableRes iconRes: Int, label: String, onClick: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setPadding(0, dp(4), 0, dp(4))

            val topIndicator = View(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(3)).apply {
                    setMargins(0, 0, 0, dp(4))
                }
                background = UiKit.gradient(
                    this@MainActivity,
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(UiKit.color(UiKit.VIOLET), UiKit.color(UiKit.CYAN)),
                    999f
                )
                visibility = View.INVISIBLE
            }
            val iconIv = UiKit.icon(this@MainActivity, iconRes, 22f, UiKit.color(UiKit.TEXT_SUB)).apply {
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
            }
            val labelTv = UiKit.text(
                this@MainActivity, label, 10.5f,
                UiKit.color(UiKit.TEXT_SUB), UiKit.Font.LABEL, Gravity.CENTER
            ).apply {
                setPadding(0, dp(3), 0, 0)
            }

            addView(topIndicator)
            addView(iconIv)
            addView(labelTv)
            setOnClickListener { onClick() }
        }
    }

    private fun selectTab(tabIndex: Int) {
        val views = listOf(homeTabView, libraryTabView, exploreTabView, settingsTabView)
        views.forEachIndexed { idx, view -> view.visibility = if (idx == tabIndex) View.VISIBLE else View.GONE }

        if (tabIndex == 1) refreshLibraryUI()
        if (tabIndex == 2) populateExploreTemplates(forceRefresh = false)

        val tabs = listOf(navStudioTab, navLibraryTab, navExploreTab, navSettingsTab)
        fun tabBg(active: Boolean) = UiKit.pressable(
            this,
            if (active) UiKit.drawable(this, R.drawable.bg_nav_active) else UiKit.solid(this, Color.TRANSPARENT, 20f),
            20f, "#30A78BFA"
        )
        tabs.forEachIndexed { idx, tab ->
            val active = idx == tabIndex
            tab.background = tabBg(active)
            tab.getChildAt(0).visibility = if (active) View.VISIBLE else View.INVISIBLE
            (tab.getChildAt(1) as? ImageView)?.let { iv ->
                ImageViewCompat.setImageTintList(
                    iv,
                    ColorStateList.valueOf(UiKit.color(if (active) "#DDD6FE" else UiKit.TEXT_SUB))
                )
            }
            (tab.getChildAt(2) as? TextView)?.apply {
                setTextColor(UiKit.color(if (active) UiKit.TEXT else UiKit.TEXT_SUB))
                typeface = UiKit.font(this@MainActivity, UiKit.Font.LABEL)
            }
            if (active) {
                tab.animate().scaleX(1.03f).scaleY(1.03f)
                    .setDuration(220).setInterpolator(OvershootInterpolator(1.6f))
                    .withEndAction { tab.animate().scaleX(1f).scaleY(1f).setDuration(160).start() }
                    .start()
            }
        }

        // Gentle crossfade / rise for the incoming screen
        when (tabIndex) {
            0 -> {
                val header = homeTabView.findViewById<View>(R.id.studioHeader)
                UiKit.staggerIn(listOfNotNull<View>(header, sizeSelectorBar, previewCardContainer, btnSave, aiCreatorCard), 45L)
            }
            1 -> UiKit.fadeIn(libraryTabView.getChildAt(0))
            2 -> UiKit.fadeIn(exploreTabView.getChildAt(0))
            3 -> UiKit.fadeIn(settingsTabView.getChildAt(0))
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
                        .setTitle("Library Backup Ready")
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
            setPadding(dp(20), dp(10), dp(20), dp(10))
        }

        val input = EditText(this).apply {
            hint = "Paste WGT-... or LIB-... ID"
            isSingleLine = true
            setTextColor(UiKit.color(UiKit.TEXT))
            setHintTextColor(UiKit.color(UiKit.TEXT_MUTED))
            setPadding(dp(14), dp(13), dp(14), dp(13))
            typeface = UiKit.font(this@MainActivity, UiKit.Font.BODY)
            background = UiKit.drawable(this@MainActivity, R.drawable.bg_input)
        }
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("Import Widget or Backup")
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
        @DrawableRes iconRes: Int,
        bg: Drawable,
        tintHex: String = UiKit.TEXT,
        sizeDp: Int = 38
    ): FrameLayout {
        return UiKit.iconButton(
            this,
            iconRes,
            sizeDp.toFloat(),
            UiKit.color(tintHex),
            bg
        ).apply {
            elevation = dp(6).toFloat()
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

        val glassCircle = UiKit.solid(this, UiKit.color("#D9181E36"), 999f, 1f, UiKit.color("#66FFFFFF"))

        val btnUndo = makeActionBadge(R.drawable.ic_undo, glassCircle, UiKit.TEXT, 36).apply {
            val lp = FrameLayout.LayoutParams(dp(36), dp(36), Gravity.TOP or Gravity.START)
            lp.setMargins(dp(6), dp(6), 0, 0)
            layoutParams = lp
            visibility = View.GONE
            setOnClickListener { performUndo() }
        }
        btnUndoPreview = btnUndo
        wrapper.addView(btnUndo)

        // Read-only AI Auto-Zones Pill
        val btnZones = UiKit.pillButton(
            this, "Zones", R.drawable.ic_target,
            UiKit.solid(this, UiKit.color("#CC2B1B3B"), 999f, 1f, UiKit.color("#884FB39B")),
            UiKit.color("#F1F5FF"), 11f, 34f, 999f
        ) {
            showAutoZonesSummary()
        }.apply {
            elevation = dp(6).toFloat()
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(34),
                Gravity.TOP or Gravity.END
            )
            lp.setMargins(0, dp(6), dp(6), 0)
            layoutParams = lp
        }
        btnZonesBadge = btnZones
        wrapper.addView(btnZones)

        val btnAiEdit = UiKit.pillButton(
            this, "AI Edit", R.drawable.ic_sparkles,
            UiKit.gradient(
                this,
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(UiKit.color("#6D28D9"), UiKit.color("#9333EA")),
                999f, 1f, UiKit.color("#88C4B5FD")
            ),
            Color.WHITE, 11.5f, 36f, 999f
        ) {
            openAiEditDialog()
        }.apply {
            elevation = dp(6).toFloat()
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(36),
                Gravity.BOTTOM or Gravity.START
            )
            lp.setMargins(dp(6), 0, 0, dp(6))
            layoutParams = lp
        }
        btnAiEditPreview = btnAiEdit
        wrapper.addView(btnAiEdit)

        val btnRegen = makeActionBadge(R.drawable.ic_refresh, glassCircle, UiKit.TEXT, 38).apply {
            val lp = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(52), dp(6))
            layoutParams = lp
            setOnClickListener { regenerateLastWidget() }
        }
        btnRegeneratePreview = btnRegen
        wrapper.addView(btnRegen)

        val btnPlus = makeActionBadge(
            R.drawable.ic_plus,
            UiKit.gradient(
                this,
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(UiKit.color("#10B981"), UiKit.color("#22D3EE")),
                999f, 1f, UiKit.color("#66FFFFFF")
            ),
            UiKit.TEXT, 38
        ).apply {
            val lp = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(6), dp(6))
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
            background = UiKit.glass(this@MainActivity, 20f, "#ED0D1224", "#5C6366F1")
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            visibility = View.GONE
        }

        val spinnerBox = FrameLayout(this).apply {
            background = UiKit.drawable(this@MainActivity, R.drawable.bg_glow_orb)
            layoutParams = LinearLayout.LayoutParams(dp(68), dp(68)).apply {
                setMargins(0, 0, 0, dp(10))
            }
        }

        val progressBar = ProgressBar(this).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(UiKit.color(UiKit.CYAN))
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
        }

        val badgeIcon = UiKit.icon(this, R.drawable.ic_sparkles, 22f, Color.WHITE).apply {
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
        }
        tvLoadingBadge = badgeIcon

        spinnerBox.addView(progressBar)
        spinnerBox.addView(badgeIcon)

        val titleTv = UiKit.text(this, "Creating magic...", 15f, UiKit.color(UiKit.TEXT), UiKit.Font.DISPLAY, Gravity.CENTER)
        tvLoadingTitle = titleTv

        val subtitleTv = UiKit.text(
            this, "Matching colors, layout & icons", 11.5f,
            UiKit.color(UiKit.TEXT_SUB), UiKit.Font.BODY, Gravity.CENTER
        ).apply { setPadding(0, dp(5), 0, dp(12)) }
        tvLoadingSubtitle = subtitleTv

        val countdownTv = UiKit.text(
            this, "~25s remaining", 11.5f, UiKit.color("#CFFAFE"), UiKit.Font.LABEL, Gravity.CENTER
        ).apply {
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = UiKit.solid(this@MainActivity, UiKit.color("#CC113948"), 999f, 1f, UiKit.color("#6622D3EE"))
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
            setPadding(dp(20), dp(10), dp(20), dp(10))
        }

        val input = EditText(this).apply {
            hint = "e.g. Make text neon green, add weather on top right..."
            minLines = 2
            maxLines = 4
            setTextColor(UiKit.color(UiKit.TEXT))
            setHintTextColor(UiKit.color(UiKit.TEXT_MUTED))
            setPadding(dp(14), dp(13), dp(14), dp(13))
            typeface = UiKit.font(this@MainActivity, UiKit.Font.BODY)
            background = UiKit.drawable(this@MainActivity, R.drawable.bg_input)
        }
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle("Edit Widget with AI")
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
        showPreviewLoading("Applying AI Edit", "Updating layout & feature tap areas...", 18)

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
                    btnAiEditPreview?.text = "AI Edit"
                    btnGenerate.isEnabled = true
                    btnClonePhoto.isEnabled = true
                    Toast.makeText(this, "Widget updated! Tap the undo button to revert.", Toast.LENGTH_SHORT).show()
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
                }.copy(bgPhotoPath = current.bgPhotoPath, alpha = current.alpha, stylePreset = current.stylePreset)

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
        if (!WidgetPrefs.isLibraryCached()) {
            // Never parse the persisted library on the UI thread, even if the
            // user opens Library before the startup preload has finished.
            if (!libraryLoadInFlight) {
                libraryLoadInFlight = true
                thread {
                    WidgetPrefs.loadLibrary(this@MainActivity)
                    runOnUiThread {
                        libraryLoadInFlight = false
                        refreshLibraryUI()
                    }
                }
            }
            return
        }
        val library = WidgetPrefs.loadLibrary(this)
        if (::tvStatusBadge.isInitialized) {
            tvStatusBadge.text = "${library.size} Saved"
        }

        val snapshot = library.toList()
        val libraryVisible = ::libraryTabView.isInitialized && libraryTabView.visibility == View.VISIBLE
        if (!libraryVisible) {
            // Defer all thumbnail rendering until the user actually opens Library.
            if (snapshot != lastLibrarySnapshot || libraryContainer.childCount == 0) {
                libraryNeedsRefresh = true
            }
            return
        }
        if (!libraryNeedsRefresh && snapshot == lastLibrarySnapshot && libraryContainer.childCount > 0) {
            return
        }
        lastLibrarySnapshot = snapshot
        libraryNeedsRefresh = false
        HtmlWidgetRenderer.cancelPendingLowPriority("library")
        libraryContainer.removeAllViews()

        if (library.isEmpty()) {
            val emptyCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = UiKit.glass(this@MainActivity, 26f)
                setPadding(dp(20), dp(36), dp(20), dp(34))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            }
            val orb = FrameLayout(this).apply {
                background = UiKit.drawable(this@MainActivity, R.drawable.bg_glow_orb)
                layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
            }
            orb.addView(UiKit.icon(this, R.drawable.ic_plus, 28f, Color.WHITE).apply {
                layoutParams = FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER)
            })
            emptyCard.addView(orb)
            emptyCard.addView(UiKit.text(this, "Your library is waiting", 16f, UiKit.color(UiKit.TEXT), UiKit.Font.DISPLAY, Gravity.CENTER).apply {
                setPadding(0, dp(16), 0, 0)
            })
            emptyCard.addView(UiKit.text(
                this,
                "Create a widget in Studio and tap + to save it here, or import a share code above.",
                11.5f, UiKit.color(UiKit.TEXT_SUB), UiKit.Font.BODY, Gravity.CENTER
            ).apply { setPadding(dp(12), dp(8), dp(12), 0) })
            libraryContainer.addView(emptyCard)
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
            layoutParams = LinearLayout.LayoutParams(0, dp(182), 1f).apply {
                if (isLeft) setMargins(0, 0, dp(7), 0) else setMargins(dp(7), 0, 0, 0)
            }
            background = UiKit.glass(this@MainActivity, 24f)
            elevation = dp(4).toFloat()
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
        HtmlWidgetRenderer.renderToBitmap(this, item, thumbWidth(item), thumbHeight(item), priority = HtmlWidgetRenderer.PRIORITY_LOW, tag = "library") { bmp -> img.setImageBitmap(bmp) }

        val btnShare = UiKit.iconButton(
            this, R.drawable.ic_share, 32f, UiKit.color("#E0E7FF"),
            UiKit.solid(this, UiKit.color("#D93351C4"), 999f, 1f, UiKit.color("#55FFFFFF"))
        ) { shareWidgetAsUid(item) }.apply {
            val lp = FrameLayout.LayoutParams(dp(32), dp(32), Gravity.BOTTOM or Gravity.START)
            lp.setMargins(dp(2), 0, 0, dp(2))
            layoutParams = lp
        }
        card.addView(btnShare)

        val btnPin = UiKit.iconButton(
            this, R.drawable.ic_plus, 34f, Color.WHITE,
            UiKit.gradient(
                this,
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(UiKit.color("#10B981"), UiKit.color("#22D3EE")),
                999f, 1f, UiKit.color("#55FFFFFF")
            )
        ) { pinWidgetToHomeScreen(item) }.apply {
            val lp = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(2), dp(2))
            layoutParams = lp
        }
        card.addView(btnPin)

        val btnDelete = UiKit.iconButton(
            this, R.drawable.ic_close, 28f, UiKit.color(UiKit.ROSE),
            UiKit.solid(this, UiKit.color("#DD181D2F"), 999f, 1f, UiKit.color("#55FFFFFF"))
        ) {
            WidgetPrefs.removeFromLibrary(this@MainActivity, item.id)
            refreshLibraryUI()
        }.apply {
            val lp = FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END)
            lp.setMargins(0, dp(2), dp(2), 0)
            layoutParams = lp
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

    /** Half-scale render target for grid thumbnails (keeps the design aspect ratio). */
    private fun thumbWidth(config: WidgetConfig): Int = when (config.aspectRatio) {
        "square" -> 300
        "tall" -> 250
        else -> 400
    }

    private fun thumbHeight(config: WidgetConfig): Int = when (config.aspectRatio) {
        "square" -> 300
        "tall" -> 350
        else -> 220
    }

    private fun updateActivePreview() {
        HtmlWidgetRenderer.renderToBitmap(
            this,
            activeConfig,
            priority = HtmlWidgetRenderer.PRIORITY_HIGH
        ) { bmp ->
            activeWidgetPreview.setImageBitmap(bmp)
        }
    }

    private fun openEditorSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.dialog_edit_widget, null)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setContentView(view)

        val rgStyle = view.findViewById<RadioGroup>(R.id.editRgStyle)
        val rgFont = view.findViewById<RadioGroup>(R.id.editRgFont)
        val seekAlpha = view.findViewById<SeekBar>(R.id.editSeekAlpha)
        val seekRadius = view.findViewById<SeekBar>(R.id.editSeekRadius)
        val btnDone = view.findViewById<Button>(R.id.btnEditDone)

        // Expressive chip styling for both option rows
        val chipText = UiKit.checkedTextColor()
        for (group in listOf(rgStyle, rgFont)) {
            for (i in 0 until group.childCount) {
                val radio = group.getChildAt(i) as? RadioButton ?: continue
                radio.background = UiKit.chipStates(this)
                radio.setTextColor(chipText)
                radio.typeface = UiKit.font(this, UiKit.Font.LABEL)
                UiKit.bindPress(radio, 0.96f)
            }
        }

        btnDone.background = UiKit.pressable(this, UiKit.drawable(this, R.drawable.bg_primary_gradient), 18f)
        btnDone.typeface = UiKit.font(this, UiKit.Font.LABEL)
        UiKit.bindPress(btnDone)

        val sheetContainer = (btnDone.parent as? LinearLayout)
        if (sheetContainer != null) {
            val doneIdx = sheetContainer.indexOfChild(btnDone)
            val photoRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, dp(12)) }
            }

            val btnPickPhoto = UiKit.pillButton(
                this, "Background Photo", R.drawable.ic_photo,
                UiKit.gradient(
                    this,
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(UiKit.color("#5B5BF6"), UiKit.color("#7C5CFF")),
                    14f, 1f, UiKit.color("#55FFFFFF")
                ),
                Color.WHITE, 12f, 44f, 14f
            ) {
                dialog.dismiss()
                pickBgPhotoLauncher.launch("image/*")
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(0, 0, dp(8), 0) }
            }

            val btnClearPhoto = UiKit.pillButton(
                this, "Clear", R.drawable.ic_close,
                UiKit.solid(this, UiKit.color("#CC252B45"), 14f, 1f, UiKit.color("#554FB39B")),
                UiKit.color("#FCA5A5"), 12f, 44f, 14f
            ) {
                pushUndoState()
                activeConfig = activeConfig.copy(bgPhotoPath = "")
                WidgetPrefs.save(this@MainActivity, activeConfig)
                updateActivePreview()
                syncMatchingHomeScreenWidgets(activeConfig)
                Toast.makeText(this@MainActivity, "Background photo removed", Toast.LENGTH_SHORT).show()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(dp(104), dp(44))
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

        dialog.setOnShowListener {
            val sheetRoot = view as? ViewGroup
            if (sheetRoot != null) {
                UiKit.staggerIn(
                    (0 until sheetRoot.childCount).map { sheetRoot.getChildAt(it) },
                    35L
                )
            }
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
        HtmlWidgetRenderer.renderToBitmap(this, config, cacheable = false) { bmp ->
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
            title = if (isRegenerate) "Re-cloning in Background" else "Cloning in Background",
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
        btnGenerate.text = "Designing 3 Options..."
        showPreviewLoading(
            title = "Designing 3 Widgets",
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
                    btnGenerate.text = "Generate 3 Designs"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    hidePreviewLoading()
                    Toast.makeText(this, "AI Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnGenerate.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnGenerate.text = "Generate 3 Designs"
                }
            }
        }
    }
}

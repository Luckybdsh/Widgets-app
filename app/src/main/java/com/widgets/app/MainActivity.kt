package com.widgets.app

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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

    private lateinit var homeTabView: View
    private lateinit var libraryTabView: ScrollView
    private lateinit var libraryContainer: LinearLayout
    private lateinit var navHomeBtn: TextView
    private lateinit var navLibraryBtn: TextView
    private var btnRegeneratePreview: TextView? = null
    private var btnAiEditPreview: TextView? = null
    private var btnUndoPreview: TextView? = null

    private var activeConfig: WidgetConfig = WidgetConfig()
    private val undoStack = ArrayDeque<WidgetConfig>()
    private var lastClonedUri: Uri? = null
    private var lastGeneratedPrompt: String = ""
    private var lastSourceType: String = "" // "clone" or "prompt"

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) cloneWidgetFromPhoto(uri, isRegenerate = false)
    }

    private val pickBgPhotoLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) applyCustomBackgroundPhoto(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setupTabbedRootLayout()

        activeWidgetPreview = homeTabView.findViewById(R.id.activeWidgetPreview)
        btnEditPencil = homeTabView.findViewById(R.id.btnEditPencil)
        etPrompt = homeTabView.findViewById(R.id.etPrompt)
        btnGenerate = homeTabView.findViewById(R.id.btnGenerate)
        btnClonePhoto = homeTabView.findViewById(R.id.btnClonePhoto)
        tvGalleryLabel = homeTabView.findViewById(R.id.tvGalleryLabel)
        galleryContainer = homeTabView.findViewById(R.id.galleryContainer)
        btnSave = homeTabView.findViewById(R.id.btnSave)

        requestBluetoothPermissionIfNeeded()

        activeConfig = WidgetPrefs.load(this)
        addPreviewActionButtons()

        updateActivePreview()
        refreshLibraryUI()
        selectTab(isLibrary = false)

        btnEditPencil.setOnClickListener { openEditorSheet() }
        btnGenerate.setOnClickListener { generate3DesignsWithAI() }
        btnClonePhoto.setOnClickListener { pickImageLauncher.launch("image/*") }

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

    private fun pushUndoState() {
        undoStack.addLast(activeConfig)
        if (undoStack.size > 15) undoStack.removeFirst()
        updateUndoButtonVisibility()
    }

    private fun performUndo() {
        if (undoStack.isEmpty()) return
        activeConfig = undoStack.removeLast()
        WidgetPrefs.save(this, activeConfig)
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

        libraryTabView = ScrollView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B0B0F"))
            visibility = View.GONE
        }

        val libInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(22), dp(14), dp(24))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // Library Header Row (Title + Backup + Import)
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
            textSize = 21f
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
                setColor(Color.parseColor("#27272A"))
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
            text = "Tap to edit, + to place on Home Screen, or ⤴ to share UID."
            setTextColor(Color.parseColor("#9CA3AF"))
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
        libraryTabView.addView(libInner)
        contentFrame.addView(libraryTabView)

        val divider = View(this).apply {
            setBackgroundColor(Color.parseColor("#27272A"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        }

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#111116"))
            setPadding(dp(12), dp(8), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(64)
            )
        }

        navHomeBtn = makeNavTab("🏠  Home") { selectTab(isLibrary = false) }
        navLibraryBtn = makeNavTab("📚  Library") { selectTab(isLibrary = true) }

        bottomBar.addView(navHomeBtn)
        bottomBar.addView(navLibraryBtn)

        root.addView(contentFrame)
        root.addView(divider)
        root.addView(bottomBar)

        setContentView(root)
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
                val url = URL("https://paste.rs/")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                    connectTimeout = 10000
                    readTimeout = 10000
                    doOutput = true
                }
                OutputStreamWriter(conn.outputStream).use { it.write(bundleJson) }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val resp = stream.bufferedReader().readText().trim()
                if (conn.responseCode !in 200..299 || resp.isBlank()) {
                    throw Exception("Server error (${conn.responseCode})")
                }

                val shortCode = resp.substringAfterLast("/").trim()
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
                val url = URL("https://paste.rs/")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                }
                OutputStreamWriter(conn.outputStream).use { it.write(payloadJson) }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val resp = stream.bufferedReader().readText().trim()
                if (conn.responseCode !in 200..299 || resp.isBlank()) {
                    throw Exception("Server error (${conn.responseCode})")
                }

                val shortCode = resp.substringAfterLast("/").trim()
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
                val url = URL("https://paste.rs/$cleanId")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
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

    private fun makeNavTab(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                setMargins(dp(6), 0, dp(6), 0)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun selectTab(isLibrary: Boolean) {
        homeTabView.visibility = if (isLibrary) View.GONE else View.VISIBLE
        libraryTabView.visibility = if (isLibrary) View.VISIBLE else View.GONE

        val activeBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(Color.parseColor("#2563EB"))
        }
        val inactiveBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(Color.TRANSPARENT)
        }

        if (isLibrary) {
            navLibraryBtn.background = activeBg
            navLibraryBtn.setTextColor(Color.WHITE)
            navHomeBtn.background = inactiveBg
            navHomeBtn.setTextColor(Color.parseColor("#9CA3AF"))
            refreshLibraryUI()
        } else {
            navHomeBtn.background = activeBg
            navHomeBtn.setTextColor(Color.WHITE)
            navLibraryBtn.background = inactiveBg
            navLibraryBtn.setTextColor(Color.parseColor("#9CA3AF"))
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
        sizeDp: Int = 40,
        textSp: Float = 20f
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

        // Undo button (↶) top-left
        val btnUndo = makeActionBadge(
            symbol = "↶",
            bgColorHex = "#D918181B",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 38,
            textSp = 19f
        ).apply {
            val lp = FrameLayout.LayoutParams(dp(38), dp(38), Gravity.TOP or Gravity.START)
            lp.setMargins(dp(12), dp(12), 0, 0)
            layoutParams = lp
            visibility = View.GONE
            setOnClickListener { performUndo() }
        }
        btnUndoPreview = btnUndo
        wrapper.addView(btnUndo)

        // AI Edit pill button (bottom-left)
        val btnAiEdit = TextView(this).apply {
            text = "✨ AI Edit"
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#E67C3AED"))
                setStroke(dp(1), Color.parseColor("#66FFFFFF"))
            }
            elevation = dp(8).toFloat()
            val lp = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                dp(38),
                Gravity.BOTTOM or Gravity.START
            )
            lp.setMargins(dp(12), 0, 0, dp(14))
            layoutParams = lp
            setOnClickListener { openAiEditDialog() }
        }
        btnAiEditPreview = btnAiEdit
        wrapper.addView(btnAiEdit)

        // Regenerate button (↻)
        val btnRegen = makeActionBadge(
            symbol = "↻",
            bgColorHex = "#D918181B",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#55FFFFFF",
            sizeDp = 42,
            textSp = 21f
        ).apply {
            val lp = FrameLayout.LayoutParams(dp(42), dp(42), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(64), dp(12))
            layoutParams = lp
            setOnClickListener { regenerateLastWidget() }
        }
        btnRegeneratePreview = btnRegen
        wrapper.addView(btnRegen)

        // Add to Library button (+)
        val btnPlus = makeActionBadge(
            symbol = "+",
            bgColorHex = "#3B82F6",
            textColorHex = "#FFFFFF",
            strokeColorHex = "#66FFFFFF",
            sizeDp = 42,
            textSp = 24f
        ).apply {
            val lp = FrameLayout.LayoutParams(dp(42), dp(42), Gravity.BOTTOM or Gravity.END)
            lp.setMargins(0, 0, dp(12), dp(12))
            layoutParams = lp
            setOnClickListener {
                WidgetPrefs.save(this@MainActivity, activeConfig)
                WidgetPrefs.addToLibrary(this@MainActivity, activeConfig)
                refreshLibraryUI()
                Toast.makeText(this@MainActivity, "Saved to Library!", Toast.LENGTH_SHORT).show()
            }
        }
        wrapper.addView(btnPlus)
        parent.addView(wrapper, index)
    }

    private fun openAiEditDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
        }

        val input = EditText(this).apply {
            hint = "e.g. Make text neon green, add RAM % at bottom..."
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

        val dialog = AlertDialog.Builder(this)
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
            .create()

        dialog.show()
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

        val currentSnapshot = activeConfig

        thread {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }

                val instruction = """
                    You are an elite UI/SVG widget editor. Modify the EXISTING Android widget below according to the user's edit request.
                    Keep all parts of the existing design that the user did NOT ask to change!

                    CURRENT WIDGET:
                    aspectRatio: "${currentSnapshot.aspectRatio}"
                    radius: ${currentSnapshot.radius}
                    quickAction: "${currentSnapshot.quickAction}"
                    html:
                    ${currentSnapshot.html}

                    USER EDIT REQUEST:
                    $editPrompt

                    Return ONLY a raw JSON object (no markdown) with these exact keys:
                    "aspectRatio": "wide" (800px x 440px), "square" (600px x 600px), or "tall" (500px x 700px),
                    "radius": integer 0-90,
                    "quickAction": "clock"|"weather"|"battery"|"bluetooth"|"calendar"|"music"|"wifi"|"torch"|"sound"|"settings"|"",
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

                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }

                val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
                val responseText = stream.bufferedReader().readText()
                if (conn.responseCode !in 200..299) throw Exception("HTTP ${conn.responseCode}: $responseText")

                val rawText = JSONObject(responseText)
                    .getJSONArray("candidates").getJSONObject(0)
                    .getJSONObject("content").getJSONArray("parts")
                    .getJSONObject(0).getString("text")
                    .replace("```json", "").replace("```", "").trim()

                val edited = WidgetPrefs.fromJson(JSONObject(rawText)).copy(
                    id = currentSnapshot.id,
                    stylePreset = currentSnapshot.stylePreset,
                    alpha = currentSnapshot.alpha,
                    bgPhotoPath = currentSnapshot.bgPhotoPath
                )

                runOnUiThread {
                    pushUndoState()
                    activeConfig = edited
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

        if (library.isEmpty()) {
            val emptyTv = TextView(this).apply {
                text = "Your library is empty.\nGo to Home and tap + on any widget preview, or tap Import above."
                setTextColor(Color.parseColor("#9CA3AF"))
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(60), dp(16), dp(24))
            }
            libraryContainer.addView(emptyTv)
            return
        }

        // 2-Column Grid Layout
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
                setColor(Color.parseColor("#16161D"))
                setStroke(dp(1), Color.parseColor("#27272A"))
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
                updateActivePreview()
                selectTab(isLibrary = false)
                Toast.makeText(this@MainActivity, "Loaded into preview!", Toast.LENGTH_SHORT).show()
            }
        }
        card.addView(img)
        HtmlWidgetRenderer.renderToBitmap(this, item) { bmp -> img.setImageBitmap(bmp) }

        // Share UID button (bottom-left)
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

        // Pin to Home Screen button (bottom-right)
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

        // Delete button (top-right)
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

    private fun showGeneratedGallery(options: List<WidgetConfig>) {
        galleryContainer.removeAllViews()
        tvGalleryLabel.visibility = View.VISIBLE

        for (option in options) {
            val img = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                setPadding(0, 0, 0, 24)
                setOnClickListener {
                    pushUndoState()
                    activeConfig = option
                    updateActivePreview()
                    Toast.makeText(this@MainActivity, "Selected! Tap + on preview to save to Library.", Toast.LENGTH_SHORT).show()
                }
            }
            galleryContainer.addView(img)
            HtmlWidgetRenderer.renderToBitmap(this, option) { bmp -> img.setImageBitmap(bmp) }
        }
    }

    private fun uriToBase64(uri: Uri): String {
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
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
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
        btnClonePhoto.text = if (isRegenerate) "↻ Regenerating Cleaner Clone..." else "📷 Cloning with HTML/SVG Engine..."

        thread {
            try {
                val base64Image = uriToBase64(uri)
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }

                val retryNote = if (isRegenerate) {
                    "\nIMPORTANT RETRY: The previous attempt had layout or visual flaws. Pay extra attention to exact proportions, alignment, clean spacing, and zero overlapping elements."
                } else ""

                val instruction = """
                    You are an elite UI/SVG engineer. Recreate this widget photo accurately using self-contained HTML + CSS + inline SVG.
                    Return ONLY raw JSON (no markdown) with these exact keys:
                    "aspectRatio": "square" (exact 600px x 600px) if 1:1, "tall" (500px x 700px) if portrait, or "wide" (800px x 440px) if landscape,
                    "radius": integer 0-90 (use 55-75 for iOS rounded squares),
                    "quickAction": choose the best tap redirect for this widget: "clock", "weather", "battery", "bluetooth", "calendar", "music", "wifi", "torch", "sound", "settings", or "",
                    "html": a single root <div style="width:100%;height:100%;..."> containing the widget UI (do NOT include <html>, <head>, or <body> tags).

                    STRICT RULES:
                    1. Scale everything cleanly to the exact pixel box (600x600 for square, 800x440 for wide, 500x700 for tall) with comfortable padding (e.g. 36px) so nothing clips or overlaps.
                    2. ALWAYS use live placeholders instead of hardcoded numbers from the screenshot:
                       - Time & Alarm: {{TIME}}, {{TIME_24}}, {{HOUR}}, {{MINUTE}}, {{AMPM}}, {{NEXT_ALARM}}
                       - Date: {{DATE}}, {{DAY}}
                       - Battery: {{BATTERY}} (number only, e.g. 52), {{BATTERY_STATUS}}, {{CHARGE_ETA}}
                       - Bluetooth: {{BT_NAME}}, {{BT_BATTERY}}
                       - System: {{RAM_USED}}, {{RAM_TOTAL}}, {{RAM_PCT}}, {{STORAGE_FREE}}, {{STORAGE_TOTAL}}, {{STORAGE_PCT}}
                       - Analog clock hands: rotate({{HOUR_DEG}}deg) and rotate({{MIN_DEG}}deg)
                    3. Use inline <svg> for icons, rings, and liquid fills. No external URLs or external fonts.$retryNote
                """.trimIndent()

                val parts = JSONArray()
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", base64Image)))
                    .put(JSONObject().put("text", instruction))

                val payload = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                    .put(
                        "generationConfig",
                        JSONObject()
                            .put("temperature", if (isRegenerate) 0.35 else 0.1)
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

                val cloned = WidgetPrefs.fromJson(JSONObject(rawText)).copy(id = UUID.randomUUID().toString())

                runOnUiThread {
                    pushUndoState()
                    activeConfig = cloned
                    updateActivePreview()
                    WidgetPrefs.save(this, activeConfig)
                    btnClonePhoto.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnClonePhoto.text = "📷 Clone Widget from Photo"
                    Toast.makeText(this, "Cloned! Tap + to save or ✨ AI Edit to tweak.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Clone Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnClonePhoto.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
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

        lastGeneratedPrompt = userPrompt
        lastSourceType = "prompt"

        btnGenerate.isEnabled = false
        btnRegeneratePreview?.isEnabled = false
        btnAiEditPreview?.isEnabled = false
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
                    You are an elite UI/SVG widget designer. Create 3 distinctly different, stunning Android widgets for the user's request using pure HTML + CSS + inline SVG.
                    Return ONLY a raw JSON ARRAY of 3 objects (no markdown). Each object must have:
                    "aspectRatio": "wide" (800px x 440px), "square" (600px x 600px), or "tall" (500px x 700px),
                    "radius": integer 30-75,
                    "quickAction": choose the best tap redirect ("clock"|"weather"|"battery"|"bluetooth"|"calendar"|"music"|"wifi"|"torch"|"sound"|"settings"|""),
                    "html": a single root <div style="width:100%;height:100%;..."> (no <html>/<head>/<body> tags) using live placeholders:
                      {{TIME}}, {{TIME_24}}, {{DATE}}, {{DAY}}, {{NEXT_ALARM}}, {{BATTERY}}, {{BATTERY_STATUS}}, {{CHARGE_ETA}}, {{BT_NAME}}, {{BT_BATTERY}}, {{RAM_USED}}, {{RAM_TOTAL}}, {{RAM_PCT}}, {{STORAGE_FREE}}, {{STORAGE_TOTAL}}, {{STORAGE_PCT}}, {{HOUR_DEG}}, {{MIN_DEG}}.
                    No external images or fonts. Keep comfortable padding so nothing clips or overlaps.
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
                    designs.add(WidgetPrefs.fromJson(jsonArray.getJSONObject(i)))
                }

                runOnUiThread {
                    if (designs.isNotEmpty()) {
                        pushUndoState()
                        activeConfig = designs[0]
                        updateActivePreview()
                        showGeneratedGallery(designs)
                    }
                    btnGenerate.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnGenerate.text = "✨ Generate 3 Designs"
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "AI Error: ${e.message}", Toast.LENGTH_LONG).show()
                    btnGenerate.isEnabled = true
                    btnRegeneratePreview?.isEnabled = true
                    btnAiEditPreview?.isEnabled = true
                    btnGenerate.text = "✨ Generate 3 Designs"
                }
            }
        }
    }
}

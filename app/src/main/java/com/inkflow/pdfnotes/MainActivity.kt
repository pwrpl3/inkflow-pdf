package com.inkflow.pdfnotes

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.StickyNote2
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.FileProvider
import com.inkflow.pdfnotes.canvas.InkCanvasView
import com.inkflow.pdfnotes.model.BrushType
import com.inkflow.pdfnotes.model.CanvasObject
import com.inkflow.pdfnotes.model.CanvasObjectType
import com.inkflow.pdfnotes.model.DEFAULT_PEN_PRESETS
import com.inkflow.pdfnotes.model.DockEdge
import com.inkflow.pdfnotes.model.DocumentHistoryStack
import com.inkflow.pdfnotes.model.DocumentMeta
import com.inkflow.pdfnotes.model.EraserMode
import com.inkflow.pdfnotes.model.FolderMeta
import com.inkflow.pdfnotes.model.HistoryCommand
import com.inkflow.pdfnotes.model.LayoutMode
import com.inkflow.pdfnotes.model.PageEntry
import com.inkflow.pdfnotes.model.PageSize
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.PdfFilterMode
import com.inkflow.pdfnotes.model.PdfOutlineItem
import com.inkflow.pdfnotes.model.PenPreset
import com.inkflow.pdfnotes.model.StylusButtonAction
import com.inkflow.pdfnotes.model.ToolConfig
import com.inkflow.pdfnotes.model.ToolType
import com.inkflow.pdfnotes.model.VectorStroke
import com.inkflow.pdfnotes.model.resolveInkColor
import com.inkflow.pdfnotes.pdf.PdfEngine
import com.inkflow.pdfnotes.pdf.PdfOutlineParser
import com.inkflow.pdfnotes.storage.AppSettings
import com.inkflow.pdfnotes.storage.DocumentRepository
import com.inkflow.pdfnotes.storage.SettingsStore
import com.inkflow.pdfnotes.ui.CustomColorPickerDialog
import com.inkflow.pdfnotes.ui.ExtraNotesOverlay
import com.inkflow.pdfnotes.ui.InkFlowIcons
import com.inkflow.pdfnotes.ui.InkFlowMotion
import com.inkflow.pdfnotes.ui.InkFlowTheme
import com.inkflow.pdfnotes.ui.LibraryScreen
import com.inkflow.pdfnotes.ui.LocalInkFlowPalette
import com.inkflow.pdfnotes.ui.PageManagerOverlay
import com.inkflow.pdfnotes.ui.PhotoToPdfStudio
import com.inkflow.pdfnotes.ui.SettingsScreen
import com.inkflow.pdfnotes.ui.bounceClick
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val INK_PALETTE = listOf(
    0xFF18181B.toInt(),
    0xFF2563EB.toInt(),
    0xFFDC2626.toInt(),
    0xFF059669.toInt(),
    0xFFD97706.toInt(),
    0xFF0891B2.toInt(),
    0xFFE11D48.toInt(),
    0xFFFACC15.toInt(),
)

private val STICKY_COLORS = listOf(
    0xFFFEF08A.toInt(), // Soft Yellow
    0xFFBFDBFE.toInt(), // Sky Blue
    0xFFBBF7D0.toInt(), // Mint
    0xFFFECDD3.toInt()  // Rose
)

class MainActivity : ComponentActivity() {

    private var onStylusKeyPressed: (() -> Unit)? = null
    private var onCaptureStylusBindKey: ((Int) -> Unit)? = null
    private var customStylusKeyCode: Int = 0
    private var lastKeyDispatchMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val initialPdfUri: Uri? = if (intent?.action == Intent.ACTION_VIEW) intent.data else null

        setContent {
            InkFlowAppRoot(
                initialPdfUri = initialPdfUri,
                onKeepScreenAwakeChanged = { keepAwake ->
                    if (keepAwake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                },
                onCustomKeyCodeChanged = { code -> customStylusKeyCode = code },
                registerStylusBindListener = { cb -> onCaptureStylusBindKey = cb },
                registerStylusKeyCallback = { cb -> onStylusKeyPressed = cb }
            )
        }
    }

    /**
     * Intercepts Mi Focus Pen Pro / Samsung S Pen hardware & Bluetooth key events at the Window
     * level before any child view or Compose focus node can swallow them.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode

        // If user is binding their Mi Focus Pen Pro gesture in Settings, capture any non-system key
        val bindCb = onCaptureStylusBindKey
        if (bindCb != null && event.action == KeyEvent.ACTION_DOWN) {
            if (code != KeyEvent.KEYCODE_BACK && code != KeyEvent.KEYCODE_HOME && code != KeyEvent.KEYCODE_POWER) {
                bindCb.invoke(code)
                return true
            }
        }

        val isKnownStylusKey = code == KeyEvent.KEYCODE_STYLUS_BUTTON_PRIMARY ||
            code == KeyEvent.KEYCODE_STYLUS_BUTTON_SECONDARY ||
            code == KeyEvent.KEYCODE_STYLUS_BUTTON_TERTIARY ||
            code == KeyEvent.KEYCODE_STYLUS_BUTTON_TAIL ||
            code == KeyEvent.KEYCODE_F11 ||
            code == KeyEvent.KEYCODE_F12 ||
            (customStylusKeyCode != 0 && code == customStylusKeyCode)

        if (isKnownStylusKey) {
            if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
                val now = System.currentTimeMillis()
                if (event.action == KeyEvent.ACTION_DOWN && now - lastKeyDispatchMs > 220L) {
                    lastKeyDispatchMs = now
                    onStylusKeyPressed?.invoke()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
fun InkFlowAppRoot(
    initialPdfUri: Uri?,
    onKeepScreenAwakeChanged: (Boolean) -> Unit,
    onCustomKeyCodeChanged: (Int) -> Unit,
    registerStylusBindListener: (((Int) -> Unit)?) -> Unit,
    registerStylusKeyCallback: ((() -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { DocumentRepository(context) }
    val settingsStore = remember { SettingsStore(context) }

    var appSettings by remember { mutableStateOf(settingsStore.load()) }
    var settingsOpen by remember { mutableStateOf(false) }
    var listeningForStylusBind by remember { mutableStateOf(false) }
    var storageSizeLabel by remember { mutableStateOf("0.0 MB") }
    var documents by remember { mutableStateOf<List<DocumentMeta>>(emptyList()) }
    var folders by remember { mutableStateOf<List<FolderMeta>>(emptyList()) }
    var activeDoc by remember { mutableStateOf<DocumentMeta?>(null) }
    var libraryRefreshKey by remember { mutableIntStateOf(0) }
    var pendingImportFolderId by remember { mutableStateOf<String?>(null) }
    var photoStudioOpen by remember { mutableStateOf(false) }
    var pendingPhotoFolderId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(appSettings.keepScreenAwake) {
        onKeepScreenAwakeChanged(appSettings.keepScreenAwake)
    }
    LaunchedEffect(appSettings.customStylusKeyCode) {
        onCustomKeyCodeChanged(appSettings.customStylusKeyCode)
    }

    fun updateSettings(next: AppSettings) {
        appSettings = next
        settingsStore.save(next)
    }

    LaunchedEffect(listeningForStylusBind) {
        if (listeningForStylusBind) {
            registerStylusBindListener { keyCode ->
                listeningForStylusBind = false
                updateSettings(appSettings.copy(customStylusKeyCode = keyCode))
                Toast.makeText(
                    context,
                    "Bound Focus Pen gesture: ${KeyEvent.keyCodeToString(keyCode)}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            registerStylusBindListener(null)
        }
    }

    fun refreshLibrary() {
        scope.launch {
            val (docs, flds, bytes) = withContext(Dispatchers.IO) {
                Triple(repo.listDocuments(), repo.listFolders(), repo.totalStorageBytes())
            }
            documents = docs
            folders = flds
            storageSizeLabel = "%.1f MB".format(bytes / (1024.0 * 1024.0))
            libraryRefreshKey++
        }
    }

    LaunchedEffect(Unit) { refreshLibrary() }

    fun handleImportPdf(uri: Uri, folderId: String?) {
        scope.launch {
            val res = withContext(Dispatchers.IO) { repo.importPdf(uri, folderId) }
            res.onSuccess { meta ->
                refreshLibrary()
                activeDoc = meta
                Toast.makeText(context, "Saved \"${meta.title}\" (${meta.pageCount} pages)", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, "Could not import PDF: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(initialPdfUri) {
        if (initialPdfUri != null) handleImportPdf(initialPdfUri, null)
    }

    val openPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) handleImportPdf(uri, pendingImportFolderId)
    }

    val exportZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) { repo.exportLibraryZip(uri) }
                res.onSuccess { count -> Toast.makeText(context, "Backed up library ($count files)", Toast.LENGTH_SHORT).show() }
                    .onFailure { err -> Toast.makeText(context, "Backup failed: ${err.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    val importZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) { repo.importLibraryZip(uri) }
                res.onSuccess { count ->
                    refreshLibrary()
                    Toast.makeText(context, "Restored $count files from backup", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "Restore failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    InkFlowTheme(darkMode = appSettings.darkMode) {
        val doc = activeDoc
        val currentRoute = when {
            doc != null -> "editor:${doc.id}"
            photoStudioOpen -> "photo"
            settingsOpen -> "settings"
            else -> "library"
        }

        AnimatedContent(
            targetState = currentRoute,
            transitionSpec = {
                when {
                    targetState.startsWith("editor:") -> {
                        (fadeIn(tween(220)) + scaleIn(InkFlowMotion.gentleSpring(), initialScale = 0.96f)) togetherWith
                            fadeOut(tween(170))
                    }
                    initialState.startsWith("editor:") && targetState == "library" -> {
                        (fadeIn(tween(200)) + scaleIn(tween(220), initialScale = 0.98f)) togetherWith
                            (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f))
                    }
                    targetState == "settings" -> {
                        (slideInHorizontally(InkFlowMotion.gentleSpring()) { it / 4 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(180)) { -it / 6 } + fadeOut(tween(160)))
                    }
                    initialState == "settings" -> {
                        (slideInHorizontally(InkFlowMotion.gentleSpring()) { -it / 6 } + fadeIn(tween(200))) togetherWith
                            (slideOutHorizontally(tween(180)) { it / 4 } + fadeOut(tween(160)))
                    }
                    targetState == "photo" -> {
                        (slideInVertically(InkFlowMotion.gentleSpring()) { it / 5 } + fadeIn(tween(220))) togetherWith
                            fadeOut(tween(160))
                    }
                    else -> fadeIn(tween(200)) togetherWith fadeOut(tween(160))
                }
            },
            label = "rootNavigation"
        ) { route ->
            when {
                route == "photo" -> {
                    registerStylusKeyCallback(null)
                    BackHandler { photoStudioOpen = false }
                    PhotoToPdfStudio(
                        repo = repo,
                        darkMode = appSettings.darkMode,
                        isAddingToExistingPdf = false,
                        onCancel = { photoStudioOpen = false },
                        onComplete = { title, fitToA4, bitmaps ->
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    val result = repo.createPdfFromBitmaps(title, bitmaps, fitToA4, pendingPhotoFolderId)
                                    bitmaps.forEach { if (!it.isRecycled) it.recycle() }
                                    result
                                }
                                photoStudioOpen = false
                                res.onSuccess { meta ->
                                    refreshLibrary()
                                    activeDoc = meta
                                    Toast.makeText(context, "Created \"${meta.title}\" (${meta.pageCount} pages)", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, "Could not create PDF: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    )
                }
                route == "settings" -> {
                    registerStylusKeyCallback(null)
                    BackHandler { settingsOpen = false }
                    SettingsScreen(
                        settings = appSettings,
                        documentCount = documents.size,
                        storageSizeLabel = storageSizeLabel,
                        onUpdateSettings = { updateSettings(it) },
                        onExportBackupZip = { exportZipLauncher.launch("InkFlow_Library_Backup.zip") },
                        onImportBackupZip = { importZipLauncher.launch(arrayOf("application/zip")) },
                        onBack = { settingsOpen = false }
                    )
                }
                route == "library" -> {
                    registerStylusKeyCallback(null)
                    LibraryScreen(
                        documents = documents,
                        folders = folders,
                        sortMode = appSettings.librarySortMode,
                        onChangeSortMode = { mode -> updateSettings(appSettings.copy(librarySortMode = mode)) },
                        thumbnailProvider = { repo.thumbnailFile(it) },
                        refreshKey = libraryRefreshKey,
                        darkMode = appSettings.darkMode,
                        onToggleDarkMode = { updateSettings(appSettings.copy(darkMode = !appSettings.darkMode)) },
                        onOpenSettings = { settingsOpen = true },
                        onOpenDocument = { activeDoc = it },
                        onImportPdf = { fldId ->
                            pendingImportFolderId = fldId
                            openPdfLauncher.launch(arrayOf("application/pdf"))
                        },
                        onPhotoToPdf = { fldId ->
                            pendingPhotoFolderId = fldId
                            photoStudioOpen = true
                        },
                        onCreateNote = { fldId ->
                            scope.launch {
                                val created = withContext(Dispatchers.IO) {
                                    repo.createNote(
                                        title = "Note ${documents.size + 1}",
                                        template = appSettings.defaultTemplate,
                                        folderId = fldId
                                    )
                                }
                                refreshLibrary()
                                activeDoc = created
                            }
                        },
                        onCreateFolder = { name, color ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.createFolder(name, color) }
                                refreshLibrary()
                            }
                        },
                        onDeleteFolder = { fld ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.deleteFolder(fld.id) }
                                refreshLibrary()
                            }
                        },
                        onMoveToFolder = { target, fldId ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.moveToFolder(target.id, fldId) }
                                refreshLibrary()
                            }
                        },
                        onUpdateTags = { target, tags ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.updateTags(target.id, tags) }
                                refreshLibrary()
                            }
                        },
                        onTogglePin = { target ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.togglePin(target.id) }
                                refreshLibrary()
                            }
                        },
                        onRenameDocument = { target, newTitle ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.renameDocument(target.id, newTitle) }
                                refreshLibrary()
                            }
                        },
                        onMoveToTrash = { target ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.moveToTrash(target.id) }
                                refreshLibrary()
                                Toast.makeText(context, "Moved \"${target.title}\" to Trash", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onRestoreFromTrash = { target ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.restoreFromTrash(target.id) }
                                refreshLibrary()
                                Toast.makeText(context, "Restored \"${target.title}\"", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDeletePermanently = { target ->
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.deleteDocument(target.id) }
                                refreshLibrary()
                                Toast.makeText(context, "Permanently deleted \"${target.title}\"", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onEmptyTrash = {
                            scope.launch {
                                withContext(Dispatchers.IO) { repo.emptyTrash() }
                                refreshLibrary()
                                Toast.makeText(context, "Trash emptied", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onExportBackupZip = { exportZipLauncher.launch("InkFlow_Library_Backup.zip") },
                        onImportBackupZip = { importZipLauncher.launch(arrayOf("application/zip")) }
                    )
                }
                else -> {
                    val targetDoc = doc ?: documents.firstOrNull { "editor:${it.id}" == route }
                    if (targetDoc != null) {
                        DocumentEditorScreen(
                            initialDoc = targetDoc,
                            repo = repo,
                            appSettings = appSettings,
                            onUpdateSettings = { updateSettings(it) },
                            registerStylusKeyCallback = registerStylusKeyCallback,
                            onClose = {
                                activeDoc = null
                                refreshLibrary()
                            },
                            onBackgroundSaveComplete = {
                                refreshLibrary()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DocumentEditorScreen(
    initialDoc: DocumentMeta,
    repo: DocumentRepository,
    appSettings: AppSettings,
    onUpdateSettings: (AppSettings) -> Unit,
    registerStylusKeyCallback: ((() -> Unit)?) -> Unit,
    onClose: () -> Unit,
    onBackgroundSaveComplete: () -> Unit
) {
    val darkMode = appSettings.darkMode
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdfEngine = remember { PdfEngine(context) }
    val history = remember { DocumentHistoryStack() }

    var docMeta by remember { mutableStateOf(initialDoc) }
    var pages by remember {
        mutableStateOf(
            initialDoc.pages.ifEmpty {
                List(initialDoc.pageCount.coerceAtLeast(1)) { i ->
                    PageEntry(id = "p_$i", sourcePdfPageIndex = if (initialDoc.isPdf) i else null, template = initialDoc.template)
                }
            }
        )
    }
    var pageSizes by remember { mutableStateOf(List(pages.size) { PageSize(595f, 842f) }) }
    var strokesByPage by remember { mutableStateOf<Map<Int, List<VectorStroke>>>(emptyMap()) }
    var objectsByPage by remember { mutableStateOf<Map<Int, List<CanvasObject>>>(emptyMap()) }
    val imageCache = remember { mutableMapOf<String, Bitmap>() }

    var visiblePageIndex by remember { mutableIntStateOf(initialDoc.lastPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var toolConfig by remember {
        mutableStateOf(
            ToolConfig(
                holdToSnapShapes = appSettings.holdToSnapShapes,
                stylusButtonAction = appSettings.stylusButtonAction
            )
        )
    }
    var penPresets by remember { mutableStateOf(DEFAULT_PEN_PRESETS) }
    var layoutMode by remember { mutableStateOf(appSettings.defaultLayout) }
    var pdfFilterMode by remember { mutableStateOf(appSettings.pdfFilterMode) }
    var lastPenTool by remember { mutableStateOf(ToolType.FOUNTAIN) }
    var dockEdge by remember { mutableStateOf(appSettings.toolbarDockEdge) }
    var toolbarCollapsed by remember { mutableStateOf(false) }
    var inspectorOpen by remember { mutableStateOf(false) }
    var layoutMenuOpen by remember { mutableStateOf(false) }
    var filterMenuOpen by remember { mutableStateOf(false) }
    var insertMenuOpen by remember { mutableStateOf(false) }
    var pageManagerOpen by remember { mutableStateOf(false) }
    var extraNotesPageIndex by remember { mutableStateOf<Int?>(null) }
    var addPhotoPagesStudioOpen by remember { mutableStateOf(false) }
    var rulerVisible by remember { mutableStateOf(false) }
    var rulerAngle by remember { mutableFloatStateOf(0f) }
    var isDrawingActive by remember { mutableStateOf(false) }
    var selectionCount by remember { mutableIntStateOf(0) }
    var isExporting by remember { mutableStateOf(false) }
    var exportCurrentPage by remember { mutableIntStateOf(0) }
    var exportTotalPages by remember { mutableIntStateOf(0) }
    var exportActionLabel by remember { mutableStateOf("Exporting PDF") }
    var pendingExportScopeMode by remember { mutableStateOf<String?>(null) } // "share" or "save"
    var pendingSaveIndices by remember { mutableStateOf<List<Int>>(emptyList()) }
    val exportCancelFlag = remember { booleanArrayOf(false) }
    var exportMenuOpen by remember { mutableStateOf(false) }
    var outlineItems by remember { mutableStateOf<List<PdfOutlineItem>>(emptyList()) }
    var jumpPageDialogOpen by remember { mutableStateOf(false) }
    var jumpPageDraft by remember { mutableStateOf("") }
    var colorPickerOpen by remember { mutableStateOf(false) }
    var eyedropperActive by remember { mutableStateOf(false) }
    var isScrubbingPage by remember { mutableStateOf(false) }
    var scrubPreviewPage by remember { mutableIntStateOf(0) }
    var historyTick by remember { mutableIntStateOf(0) }
    var renderTick by remember { mutableIntStateOf(0) }

    fun applyCustomColorToActiveBrush(argb: Int) {
        val brush = when (toolConfig.activeTool) {
            ToolType.BALLPOINT -> BrushType.BALLPOINT
            ToolType.FOUNTAIN -> BrushType.FOUNTAIN
            ToolType.PENCIL -> BrushType.PENCIL
            ToolType.HIGHLIGHTER -> BrushType.HIGHLIGHTER
            else -> BrushType.FOUNTAIN
        }
        val curCfg = toolConfig.brushes[brush]
        if (curCfg != null) {
            val nextBrushes = toolConfig.brushes.toMutableMap()
            nextBrushes[brush] = curCfg.copy(colorArgb = argb)
            toolConfig = toolConfig.copy(brushes = nextBrushes)
        }
        val nextCustom = (listOf(argb) + appSettings.customInkColors.filterNot { it == argb }).take(8)
        onUpdateSettings(appSettings.copy(customInkColors = nextCustom))
    }

    // Text Box / Sticky Note / Photo creation & editing dialog state
    var editingObjectDialog by remember { mutableStateOf<Pair<Int, CanvasObject>?>(null) }
    var editingTextDraft by remember { mutableStateOf("") }
    var editingStickyColor by remember { mutableIntStateOf(STICKY_COLORS[0]) }
    var editingRotationDeg by remember { mutableFloatStateOf(0f) }

    var canvasViewRef by remember { mutableStateOf<InkCanvasView?>(null) }

    fun loadImageCached(fileName: String): Bitmap? = synchronized(imageCache) {
        imageCache[fileName]?.let { if (!it.isRecycled) return it }
        val bmp = repo.loadImageBitmap(docMeta.id, fileName) ?: return null
        imageCache[fileName] = bmp
        return bmp
    }

    fun autoSaveStrokesAsync(updated: Map<Int, List<VectorStroke>>) {
        val id = docMeta.id
        scope.launch(Dispatchers.IO) { repo.saveStrokes(id, updated) }
    }

    fun autoSaveObjectsAsync(updated: Map<Int, List<CanvasObject>>) {
        val id = docMeta.id
        scope.launch(Dispatchers.IO) { repo.saveObjects(id, updated) }
    }

    fun persistMetaPages(nextPages: List<PageEntry>) {
        pages = nextPages
        val updatedMeta = docMeta.copy(pages = nextPages, pageCount = nextPages.size)
        docMeta = updatedMeta
        pageSizes = pdfEngine.computeDisplaySizes(nextPages)
        scope.launch(Dispatchers.IO) { repo.updateMeta(updatedMeta) }
    }

    fun commitCommand(cmd: HistoryCommand) {
        val pageIdx = cmd.pageIndex
        val current = strokesByPage[pageIdx].orEmpty()
        val nextMap = strokesByPage.toMutableMap().apply { put(pageIdx, history.applyForward(current, cmd)) }
        strokesByPage = nextMap
        history.push(cmd)
        historyTick++
        autoSaveStrokesAsync(nextMap)
    }

    fun undo() {
        if (history.undoStack.isEmpty()) return
        val cmd = history.undoStack.removeLast()
        val current = strokesByPage[cmd.pageIndex].orEmpty()
        val nextMap = strokesByPage.toMutableMap().apply { put(cmd.pageIndex, history.applyBackward(current, cmd)) }
        strokesByPage = nextMap
        history.redoStack.addLast(cmd)
        historyTick++
        autoSaveStrokesAsync(nextMap)
    }

    fun redo() {
        if (history.redoStack.isEmpty()) return
        val cmd = history.redoStack.removeLast()
        val current = strokesByPage[cmd.pageIndex].orEmpty()
        val nextMap = strokesByPage.toMutableMap().apply { put(cmd.pageIndex, history.applyForward(current, cmd)) }
        strokesByPage = nextMap
        history.undoStack.addLast(cmd)
        historyTick++
        autoSaveStrokesAsync(nextMap)
    }

    fun handleStylusDoubleTap() {
        when (toolConfig.stylusButtonAction) {
            StylusButtonAction.UNDO -> undo()
            StylusButtonAction.ERASER -> {
                val next = if (toolConfig.activeTool == ToolType.ERASER) lastPenTool else ToolType.ERASER
                toolConfig = toolConfig.copy(activeTool = next)
                Toast.makeText(context, if (next == ToolType.ERASER) "Stylus: Eraser" else "Stylus: Pen", Toast.LENGTH_SHORT).show()
            }
            StylusButtonAction.LASSO -> {
                val next = if (toolConfig.activeTool == ToolType.LASSO) lastPenTool else ToolType.LASSO
                toolConfig = toolConfig.copy(activeTool = next)
                Toast.makeText(context, if (next == ToolType.LASSO) "Stylus: Lasso" else "Stylus: Pen", Toast.LENGTH_SHORT).show()
            }
            StylusButtonAction.HIGHLIGHTER -> {
                val next = if (toolConfig.activeTool == ToolType.HIGHLIGHTER) lastPenTool else ToolType.HIGHLIGHTER
                toolConfig = toolConfig.copy(activeTool = next)
                Toast.makeText(context, if (next == ToolType.HIGHLIGHTER) "Stylus: Highlighter" else "Stylus: Pen", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(toolConfig.activeTool, toolConfig.stylusButtonAction, lastPenTool) {
        registerStylusKeyCallback { handleStylusDoubleTap() }
    }

    // Load PDF, strokes, objects, and restore last reading page
    LaunchedEffect(initialDoc.id) {
        val (loadedStrokes, loadedObjects) = withContext(Dispatchers.IO) {
            repo.loadStrokes(initialDoc.id) to repo.loadObjects(initialDoc.id)
        }
        strokesByPage = loadedStrokes
        objectsByPage = loadedObjects

        if (initialDoc.isPdf) {
            val res = withContext(Dispatchers.IO) { pdfEngine.openPdfFile(repo.pdfFile(initialDoc.id)) }
            res.onSuccess {
                pageSizes = pdfEngine.computeDisplaySizes(pages)
                val resumeIdx = initialDoc.lastPageIndex.coerceIn(0, pages.lastIndex)
                withContext(Dispatchers.IO) {
                    pages.getOrNull(resumeIdx)?.sourcePdfPageIndex?.let { pdfEngine.renderSourcePageIfNeeded(it, 1) }
                    pages.getOrNull(resumeIdx + 1)?.sourcePdfPageIndex?.let { pdfEngine.renderSourcePageIfNeeded(it, 1) }
                }
                renderTick++
                canvasViewRef?.post {
                    canvasViewRef?.fitWidthToScreen()
                    if (resumeIdx > 0) canvasViewRef?.scrollToPage(resumeIdx)
                }
                // Parse embedded PDF Table of Contents asynchronously without delaying page render
                launch(Dispatchers.IO) {
                    val parsed = PdfOutlineParser.parseOutline(repo.pdfFile(initialDoc.id))
                    withContext(Dispatchers.Main) { outlineItems = parsed }
                }
            }.onFailure { err ->
                Toast.makeText(context, "Error opening PDF: ${err.message}", Toast.LENGTH_LONG).show()
            }
        } else {
            val resumeIdx = initialDoc.lastPageIndex.coerceIn(0, pages.lastIndex)
            canvasViewRef?.post {
                canvasViewRef?.fitWidthToScreen()
                if (resumeIdx > 0) canvasViewRef?.scrollToPage(resumeIdx)
            }
        }
    }

    val renderJobHolder = remember { arrayOfNulls<Job>(1) }
    val pageSaveJobHolder = remember { arrayOfNulls<Job>(1) }
    var isExiting by remember { mutableStateOf(false) }

    fun persistAndExit() {
        if (isExiting) return
        isExiting = true
        renderJobHolder[0]?.cancel()
        pageSaveJobHolder[0]?.cancel()
        // Signal PdfEngine to abort any in-flight page renders immediately (lock-free)
        pdfEngine.requestClose()

        val snapStrokes = strokesByPage
        val snapObjects = objectsByPage
        val snapMeta = docMeta.copy(pages = pages, pageCount = pages.size, lastPageIndex = visiblePageIndex)
        val cachedBitmaps = imageCache.values.toList()
        imageCache.clear()

        // Exit to Library IMMEDIATELY so the UI never freezes or ANRs on large PDFs
        onClose()

        // Persist strokes, objects, meta, close PdfRenderer, and refresh thumbnail on background IO
        CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            runCatching {
                repo.saveStrokes(snapMeta.id, snapStrokes)
                repo.saveObjects(snapMeta.id, snapObjects)
                repo.updateMeta(snapMeta)
                pdfEngine.close()
                cachedBitmaps.forEach { if (!it.isRecycled) it.recycle() }
                repo.regenerateThumbnail(snapMeta, snapStrokes[0].orEmpty())
            }
            withContext(Dispatchers.Main) {
                onBackgroundSaveComplete()
            }
        }
    }

    BackHandler(enabled = !pageManagerOpen && extraNotesPageIndex == null && !addPhotoPagesStudioOpen) { persistAndExit() }
    DisposableEffect(Unit) {
        onDispose {
            renderJobHolder[0]?.cancel()
            pageSaveJobHolder[0]?.cancel()
            pdfEngine.closeAsync()
        }
    }

    // Pick image to insert on current page
    val pickImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) { repo.importImage(docMeta.id, uri) }
                res.onSuccess { (fileName, aspect) ->
                    val pageSz = pageSizes.getOrNull(visiblePageIndex) ?: PageSize(595f, 842f)
                    val w = (pageSz.width * 0.4f).coerceIn(160f, pageSz.width * 0.7f)
                    val h = (w / aspect).coerceIn(80f, pageSz.height * 0.6f)
                    val obj = CanvasObject(
                        type = CanvasObjectType.IMAGE,
                        x = (pageSz.width - w) * 0.5f,
                        y = (pageSz.height - h) * 0.35f,
                        width = w,
                        height = h,
                        imageFileName = fileName
                    )
                    val nextList = objectsByPage[visiblePageIndex].orEmpty() + obj
                    val nextMap = objectsByPage.toMutableMap().apply { put(visiblePageIndex, nextList) }
                    objectsByPage = nextMap
                    autoSaveObjectsAsync(nextMap)
                    toolConfig = toolConfig.copy(activeTool = ToolType.LASSO)
                    Toast.makeText(context, "Blue dot = resize · Green dot = rotate", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "Image insert failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun sanitizedExportFileName(suffix: String = "_annotated.pdf"): String {
        val clean = docMeta.title
            .replace(Regex("[^a-zA-Z0-9._\\-\\s]"), "_")
            .trim()
            .take(64)
            .ifBlank { "InkFlow_Document" }
        return "$clean$suffix"
    }

    val exportPngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) {
            val snapS = strokesByPage; val snapO = objectsByPage; val snapP = pages; val meta = docMeta
            val targetPage = visiblePageIndex.coerceIn(0, snapP.lastIndex)
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    val srcPdf = if (meta.isPdf) repo.pdfFile(meta.id) else null
                    pdfEngine.exportPageAsPng(
                        outputUri = uri,
                        pageIndex = targetPage,
                        pages = snapP,
                        strokesByPage = snapS,
                        objectsByPage = snapO,
                        imageLoader = { loadImageCached(it) },
                        darkModeForNotes = darkMode && !meta.isPdf,
                        sourcePdfFileOverride = srcPdf
                    )
                }
                res.onSuccess {
                    Toast.makeText(context, "Saved Page ${targetPage + 1} as PNG!", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "PNG export failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            val snapS = strokesByPage; val snapO = objectsByPage; val snapP = pages; val meta = docMeta
            val chosenIndices = pendingSaveIndices.ifEmpty { snapP.indices.toList() }
            exportCancelFlag[0] = false
            exportActionLabel = "Saving PDF"
            exportCurrentPage = 0
            exportTotalPages = chosenIndices.size
            isExporting = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    val srcPdf = if (meta.isPdf) repo.pdfFile(meta.id) else null
                    pdfEngine.exportAnnotatedPdf(
                        outputUri = uri,
                        pages = snapP,
                        strokesByPage = snapS,
                        objectsByPage = snapO,
                        imageLoader = { loadImageCached(it) },
                        darkModeForNotes = darkMode && !meta.isPdf,
                        sourcePdfFileOverride = srcPdf,
                        pageIndicesToExport = chosenIndices,
                        isCancelled = { exportCancelFlag[0] },
                        onProgress = { cur, tot ->
                            scope.launch(Dispatchers.Main) {
                                exportCurrentPage = cur
                                exportTotalPages = tot
                            }
                        }
                    )
                }
                isExporting = false
                if (exportCancelFlag[0]) {
                    Toast.makeText(context, "Export cancelled", Toast.LENGTH_SHORT).show()
                } else {
                    res.onSuccess {
                        Toast.makeText(context, "Saved PDF (${chosenIndices.size} pages)!", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    fun startShareWithIndices(chosenIndices: List<Int>) {
        if (isExporting || chosenIndices.isEmpty()) return
        val snapS = strokesByPage; val snapO = objectsByPage; val snapP = pages; val meta = docMeta
        exportCancelFlag[0] = false
        exportActionLabel = "Preparing PDF to Share"
        exportCurrentPage = 0
        exportTotalPages = chosenIndices.size
        isExporting = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val file = repo.prepareShareFile(meta.title)
                val srcPdf = if (meta.isPdf) repo.pdfFile(meta.id) else null
                pdfEngine.exportAnnotatedPdfToFile(
                    outFile = file,
                    pages = snapP,
                    strokesByPage = snapS,
                    objectsByPage = snapO,
                    imageLoader = { loadImageCached(it) },
                    darkModeForNotes = darkMode && !meta.isPdf,
                    sourcePdfFileOverride = srcPdf,
                    pageIndicesToExport = chosenIndices,
                    isCancelled = { exportCancelFlag[0] },
                    onProgress = { cur, tot ->
                        scope.launch(Dispatchers.Main) {
                            exportCurrentPage = cur
                            exportTotalPages = tot
                        }
                    }
                )
            }
            isExporting = false
            if (exportCancelFlag[0]) {
                Toast.makeText(context, "Share cancelled", Toast.LENGTH_SHORT).show()
                return@launch
            }
            res.onSuccess { file ->
                runCatching {
                    val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val displayName = sanitizedExportFileName()
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, shareUri)
                        putExtra(Intent.EXTRA_SUBJECT, displayName)
                        clipData = ClipData.newRawUri(displayName, shareUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(shareIntent, "Share Annotated PDF").apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(chooser)
                }.onFailure { err ->
                    Toast.makeText(context, "Could not open share sheet: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }.onFailure { err ->
                Toast.makeText(context, "Share failed: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun requestSharePdf() {
        if (isExporting) return
        if (pages.size > 20) {
            pendingExportScopeMode = "share"
        } else {
            startShareWithIndices(pages.indices.toList())
        }
    }

    fun requestSavePdf() {
        if (isExporting) return
        if (pages.size > 20) {
            pendingExportScopeMode = "save"
        } else {
            pendingSaveIndices = pages.indices.toList()
            exportPdfLauncher.launch(sanitizedExportFileName())
        }
    }

    // Helper to remap page-indexed maps when pages are inserted, moved, or deleted
    fun <T> remapOnInsert(map: Map<Int, T>, insertAt: Int): Map<Int, T> =
        map.entries.associate { (k, v) -> (if (k >= insertAt) k + 1 else k) to v }

    fun <T> remapOnDelete(map: Map<Int, T>, deleteAt: Int): Map<Int, T> =
        map.entries.filter { it.key != deleteAt }.associate { (k, v) -> (if (k > deleteAt) k - 1 else k) to v }

    fun <T> remapOnSwap(map: Map<Int, T>, a: Int, b: Int): Map<Int, T> =
        map.entries.associate { (k, v) -> (when (k) { a -> b; b -> a; else -> k }) to v }

    val canUndo = remember(historyTick) { history.undoStack.isNotEmpty() }
    val canRedo = remember(historyTick) { history.redoStack.isNotEmpty() }
    val currentPageEntry = pages.getOrNull(visiblePageIndex)

    val palette = LocalInkFlowPalette.current
    val surfaceColor = palette.surfaceFrosted
    val borderColor = palette.border
    val textColor = palette.textPrimary
    val accentColor = palette.accent

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Main Multi-Page Canvas
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> InkCanvasView(ctx).also { canvasViewRef = it } },
            update = { view ->
                @Suppress("UNUSED_EXPRESSION")
                renderTick
                view.toolConfig = toolConfig
                view.alwaysVectorInk = appSettings.alwaysVectorInk
                view.highDpiZoomPdf = appSettings.highDpiZoomPdf
                view.showStylusHover = appSettings.showStylusHover
                view.pressureSensitivity = appSettings.pressureSensitivity
                view.stabilization = appSettings.stabilization
                view.lockHorizontalDrift = appSettings.lockHorizontalDrift
                view.pdfFilterMode = pdfFilterMode
                view.darkMode = darkMode
                view.isPdfMode = docMeta.isPdf
                view.template = docMeta.template
                view.layoutMode = layoutMode
                view.pageEntries = pages
                view.pageSizes = pageSizes
                view.strokesByPage = strokesByPage
                view.objectsByPage = objectsByPage
                view.rulerVisible = rulerVisible
                view.rulerAngleDeg = rulerAngle
                view.bitmapProvider = { srcIdx -> pdfEngine.getCachedSourceBitmap(srcIdx) }
                view.imageLoader = { fileName -> loadImageCached(fileName) }
                view.onRequestPages = { range, tier ->
                    if (docMeta.isPdf && !isExiting && !pdfEngine.isClosed) {
                        renderJobHolder[0]?.cancel()
                        val pagesSnapshot = pages
                        renderJobHolder[0] = scope.launch(Dispatchers.IO) {
                            var loadedAny = false
                            for (p in range) {
                                if (!isActive || pdfEngine.isClosed) break
                                val src = pagesSnapshot.getOrNull(p)?.sourcePdfPageIndex ?: continue
                                if (pdfEngine.needsRender(src, tier)) {
                                    pdfEngine.renderSourcePageIfNeeded(src, tier)
                                    loadedAny = true
                                }
                            }
                            if (loadedAny && isActive && !pdfEngine.isClosed) {
                                val updatedSizes = pdfEngine.computeDisplaySizes(pagesSnapshot)
                                withContext(Dispatchers.Main) {
                                    if (!isExiting && !pdfEngine.isClosed) {
                                        if (updatedSizes != pageSizes) pageSizes = updatedSizes
                                        renderTick++
                                        view.invalidate()
                                    }
                                }
                            }
                        }
                    }
                }
                view.onCurrentPageChanged = { idx ->
                    visiblePageIndex = idx
                    pageSaveJobHolder[0]?.cancel()
                    pageSaveJobHolder[0] = scope.launch(Dispatchers.IO) {
                        delay(500L)
                        if (isActive && !isExiting) {
                            repo.saveLastPageIndex(docMeta.id, idx)
                        }
                    }
                }
                view.onCommitCommand = { commitCommand(it) }
                view.onObjectMoved = { pIdx, updatedObj ->
                    val nextList = objectsByPage[pIdx].orEmpty().map { if (it.id == updatedObj.id) updatedObj else it }
                    val nextMap = objectsByPage.toMutableMap().apply { put(pIdx, nextList) }
                    objectsByPage = nextMap
                    autoSaveObjectsAsync(nextMap)
                }
                view.onObjectTapped = { pIdx, obj ->
                    editingTextDraft = obj.text
                    editingStickyColor = obj.bgColorArgb
                    editingRotationDeg = obj.rotationDeg
                    editingObjectDialog = pIdx to obj
                }
                view.onObjectDeleted = { pIdx, objId ->
                    val nextList = objectsByPage[pIdx].orEmpty().filterNot { it.id == objId }
                    val nextMap = objectsByPage.toMutableMap().apply { put(pIdx, nextList) }
                    objectsByPage = nextMap
                    autoSaveObjectsAsync(nextMap)
                }
                view.onZoomChanged = { scale -> zoomScale = scale }
                view.onTwoFingerTapUndo = { undo() }
                view.onThreeFingerTapRedo = { redo() }
                view.onSelectionChanged = { count -> selectionCount = count }
                view.onShapeSnapped = { Toast.makeText(context, "Shape snapped", Toast.LENGTH_SHORT).show() }
                view.onStylusDoubleTapGesture = { handleStylusDoubleTap() }
                view.onDrawingActiveChanged = { active -> isDrawingActive = active }
                view.eyedropperActive = eyedropperActive
                view.onColorPicked = { sampledArgb ->
                    eyedropperActive = false
                    applyCustomColorToActiveBrush(sampledArgb)
                    Toast.makeText(context, "Picked color from page", Toast.LENGTH_SHORT).show()
                }
                view.onStylusDetected = {
                    if (appSettings.autoPalmRejection && !toolConfig.palmRejection) {
                        toolConfig = toolConfig.copy(palmRejection = true)
                        Toast.makeText(context, "Stylus detected — Palm Rejection ON", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        // 2. Floating Top Bar (auto-hides smoothly while writing if enabled in Settings)
        AnimatedVisibility(
            visible = !(appSettings.autoHideTopBar && isDrawingActive),
            enter = fadeIn(tween(180)) + slideInVertically(InkFlowMotion.snappySpring()) { -it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: Back, Title, Share, Export (PDF / PNG)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = surfaceColor,
                    modifier = Modifier
                        .shadow(8.dp, RoundedCornerShape(12.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)) {
                        IconButton(onClick = { persistAndExit() }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Library", tint = textColor, modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = docMeta.title,
                            color = textColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(74.dp)
                        )
                        IconButton(enabled = !isExporting, onClick = { requestSharePdf() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share PDF", tint = accentColor, modifier = Modifier.size(17.dp))
                        }
                        Box {
                            IconButton(
                                enabled = !isExporting,
                                onClick = { exportMenuOpen = true },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.SaveAlt, contentDescription = "Export", tint = textColor, modifier = Modifier.size(17.dp))
                            }
                            DropdownMenu(expanded = exportMenuOpen, onDismissRequest = { exportMenuOpen = false }) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.SaveAlt, contentDescription = null) },
                                    text = { Text("Save Annotated PDF") },
                                    onClick = {
                                        exportMenuOpen = false
                                        requestSavePdf()
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                                    text = { Text("Save Page ${visiblePageIndex + 1} as PNG") },
                                    onClick = {
                                        exportMenuOpen = false
                                        exportPngLauncher.launch(sanitizedExportFileName("_page${visiblePageIndex + 1}.png"))
                                    }
                                )
                            }
                        }
                    }
                }

                // Right: Undo/Redo, Bookmark Star, Ruler, Insert (Page/Text/Sticky/Image), PDF Filter, Layout, Pages
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = surfaceColor,
                    modifier = Modifier
                        .shadow(8.dp, RoundedCornerShape(12.dp))
                        .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)) {
                        IconButton(onClick = { undo() }, enabled = canUndo, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", tint = if (canUndo) textColor else textColor.copy(alpha = 0.3f), modifier = Modifier.size(17.dp))
                        }
                        IconButton(onClick = { redo() }, enabled = canRedo, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo", tint = if (canRedo) textColor else textColor.copy(alpha = 0.3f), modifier = Modifier.size(17.dp))
                        }

                        // Bookmark current page
                        val isBookmarked = currentPageEntry?.bookmarked == true
                        IconButton(
                            onClick = {
                                val next = pages.mapIndexed { idx, p ->
                                    if (idx == visiblePageIndex) p.copy(bookmarked = !p.bookmarked) else p
                                }
                                persistMetaPages(next)
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                if (isBookmarked) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = "Bookmark Page",
                                tint = if (isBookmarked) Color(0xFFD97706) else textColor,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        // Ruler & Protractor toggle
                        IconButton(onClick = { rulerVisible = !rulerVisible }, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Rounded.Straighten,
                                contentDescription = "Ruler",
                                tint = if (rulerVisible) accentColor else textColor,
                                modifier = Modifier.size(17.dp)
                            )
                        }

                        // Insert Page / Text / Sticky Note / Image menu
                        Box {
                            IconButton(onClick = { insertMenuOpen = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.Add, contentDescription = "Insert", tint = textColor, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(expanded = insertMenuOpen, onDismissRequest = { insertMenuOpen = false }) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                                    text = { Text("Add Blank Page") },
                                    onClick = {
                                        insertMenuOpen = false
                                        val insertAt = (visiblePageIndex + 1).coerceIn(0, pages.size)
                                        val newEntry = PageEntry(sourcePdfPageIndex = null, template = appSettings.defaultTemplate)
                                        val nextPages = pages.toMutableList().apply { add(insertAt, newEntry) }
                                        strokesByPage = remapOnInsert(strokesByPage, insertAt)
                                        objectsByPage = remapOnInsert(objectsByPage, insertAt)
                                        autoSaveStrokesAsync(strokesByPage)
                                        autoSaveObjectsAsync(objectsByPage)
                                        persistMetaPages(nextPages)
                                        canvasViewRef?.post { canvasViewRef?.scrollToPage(insertAt) }
                                        Toast.makeText(context, "Added Page ${insertAt + 1}", Toast.LENGTH_SHORT).show()
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                                    text = { Text("Add Photo Page(s)") },
                                    onClick = {
                                        insertMenuOpen = false
                                        addPhotoPagesStudioOpen = true
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.TextFields, contentDescription = null) },
                                    text = { Text("Text Box") },
                                    onClick = {
                                        insertMenuOpen = false
                                        val pageSz = pageSizes.getOrNull(visiblePageIndex) ?: PageSize(595f, 842f)
                                        val w = (pageSz.width * 0.42f).coerceIn(180f, pageSz.width * 0.75f)
                                        val h = (w * 0.36f).coerceIn(72f, 240f)
                                        val fs = (pageSz.width / 38f).coerceIn(14f, 32f)
                                        val obj = CanvasObject(
                                            type = CanvasObjectType.TEXT_BOX,
                                            x = (pageSz.width - w) * 0.5f,
                                            y = pageSz.height * 0.25f,
                                            width = w,
                                            height = h,
                                            fontSizeSp = fs,
                                            text = ""
                                        )
                                        editingTextDraft = ""
                                        editingRotationDeg = 0f
                                        editingObjectDialog = visiblePageIndex to obj
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.StickyNote2, contentDescription = null) },
                                    text = { Text("Sticky Note") },
                                    onClick = {
                                        insertMenuOpen = false
                                        val pageSz = pageSizes.getOrNull(visiblePageIndex) ?: PageSize(595f, 842f)
                                        val w = (pageSz.width * 0.34f).coerceIn(160f, pageSz.width * 0.6f)
                                        val h = (w * 0.78f).coerceIn(120f, 340f)
                                        val fs = (pageSz.width / 40f).coerceIn(14f, 30f)
                                        val obj = CanvasObject(
                                            type = CanvasObjectType.STICKY_NOTE,
                                            x = (pageSz.width - w) * 0.5f,
                                            y = pageSz.height * 0.25f,
                                            width = w,
                                            height = h,
                                            fontSizeSp = fs,
                                            text = "",
                                            bgColorArgb = STICKY_COLORS[0]
                                        )
                                        editingTextDraft = ""
                                        editingStickyColor = STICKY_COLORS[0]
                                        editingRotationDeg = 0f
                                        editingObjectDialog = visiblePageIndex to obj
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null) },
                                    text = { Text("Insert Photo") },
                                    onClick = {
                                        insertMenuOpen = false
                                        pickImageLauncher.launch("image/*")
                                    }
                                )
                            }
                        }

                        // PDF Reading Comfort Filter (Original / Sepia / Night)
                        if (docMeta.isPdf) {
                            Box {
                                IconButton(onClick = { filterMenuOpen = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(
                                        Icons.Rounded.Visibility,
                                        contentDescription = "PDF Filter",
                                        tint = if (pdfFilterMode != PdfFilterMode.NORMAL) accentColor else textColor,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                DropdownMenu(expanded = filterMenuOpen, onDismissRequest = { filterMenuOpen = false }) {
                                    PdfFilterMode.entries.forEach { f ->
                                        DropdownMenuItem(
                                            text = { Text(if (f == pdfFilterMode) "✓ ${f.label}" else f.label) },
                                            onClick = {
                                                pdfFilterMode = f
                                                onUpdateSettings(appSettings.copy(pdfFilterMode = f))
                                                filterMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        // Layout Mode picker
                        Box {
                            IconButton(onClick = { layoutMenuOpen = true }, modifier = Modifier.size(32.dp)) {
                                Icon(Icons.Rounded.ViewCarousel, contentDescription = "Layout", tint = textColor, modifier = Modifier.size(17.dp))
                            }
                            DropdownMenu(expanded = layoutMenuOpen, onDismissRequest = { layoutMenuOpen = false }) {
                                LayoutMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(if (mode == layoutMode) "✓ ${mode.label}" else mode.label) },
                                        onClick = { layoutMode = mode; layoutMenuOpen = false }
                                    )
                                }
                            }
                        }

                        // Page Manager & Bookmarks
                        IconButton(onClick = { pageManagerOpen = true }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.GridView, contentDescription = "Pages & Bookmarks", tint = textColor, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }
        }

        // Live Page Pill (tap to type a page number or open Pages & Outline)
        Surface(
            shape = RoundedCornerShape(9.dp),
            color = surfaceColor,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 62.dp, end = 12.dp)
                .border(1.dp, borderColor, RoundedCornerShape(9.dp))
                .clip(RoundedCornerShape(9.dp))
                .clickable {
                    jumpPageDraft = "${visiblePageIndex + 1}"
                    jumpPageDialogOpen = true
                }
        ) {
            Text(
                text = "Page ${visiblePageIndex + 1}/${pages.size} · ${(zoomScale * 100).toInt()}%",
                color = textColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }

        // Eyedropper Active Banner
        AnimatedVisibility(
            visible = eyedropperActive,
            enter = fadeIn(tween(160)) + slideInVertically(InkFlowMotion.snappySpring()) { -it / 2 },
            exit = fadeOut(tween(130)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 62.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accentColor,
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Colorize, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text("Tap anywhere on the page to pick a color", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { eyedropperActive = false }) {
                        Text("Cancel", color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp)
                    }
                }
            }
        }

        // Quick Page Scrubber for multi-page PDFs (5+ pages)
        if (pages.size >= 5 && !isDrawingActive && !pageManagerOpen && extraNotesPageIndex == null && !addPhotoPagesStudioOpen) {
            val scrubberAlign = if (dockEdge == DockEdge.LEFT) Alignment.BottomEnd else Alignment.CenterStart
            val scrubberPad = if (dockEdge == DockEdge.LEFT) {
                Modifier.padding(end = 6.dp, bottom = 110.dp)
            } else {
                Modifier.padding(start = 6.dp)
            }
            val trackHeightDp = 220.dp
            val activeFraction = ((if (isScrubbingPage) scrubPreviewPage else visiblePageIndex).toFloat() /
                (pages.size - 1).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(scrubberAlign)
                    .then(scrubberPad)
            ) {
                if (dockEdge == DockEdge.LEFT && isScrubbingPage) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accentColor,
                        shadowElevation = 6.dp
                    ) {
                        Text(
                            text = "Page ${scrubPreviewPage + 1} / ${pages.size}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(trackHeightDp)
                        .pointerInput(pages.size) {
                            detectTapGestures { offset ->
                                val frac = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                val target = (frac * (pages.size - 1)).toInt().coerceIn(0, pages.lastIndex)
                                canvasViewRef?.scrollToPage(target)
                            }
                        }
                        .pointerInput(pages.size) {
                            detectVerticalDragGestures(
                                onDragStart = { offset ->
                                    isScrubbingPage = true
                                    val frac = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    scrubPreviewPage = (frac * (pages.size - 1)).toInt().coerceIn(0, pages.lastIndex)
                                    canvasViewRef?.scrollToPage(scrubPreviewPage)
                                },
                                onVerticalDrag = { change, _ ->
                                    change.consume()
                                    val frac = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                    val target = (frac * (pages.size - 1)).toInt().coerceIn(0, pages.lastIndex)
                                    if (target != scrubPreviewPage) {
                                        scrubPreviewPage = target
                                        canvasViewRef?.scrollToPage(target)
                                    }
                                },
                                onDragEnd = { isScrubbingPage = false },
                                onDragCancel = { isScrubbingPage = false }
                            )
                        },
                    contentAlignment = Alignment.TopCenter
                ) {
                    // Subtle vertical rail
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .width(4.dp)
                            .height(trackHeightDp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (darkMode) Color(0x38FFFFFF) else Color(0x280F172A))
                    )
                    // Draggable thumb
                    val thumbOffsetY = (trackHeightDp - 34.dp) * activeFraction
                    Box(
                        modifier = Modifier
                            .padding(top = thumbOffsetY)
                            .width(if (isScrubbingPage) 10.dp else 7.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(accentColor)
                    )
                }

                if (dockEdge != DockEdge.LEFT && isScrubbingPage) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = accentColor,
                        shadowElevation = 6.dp
                    ) {
                        Text(
                            text = "Page ${scrubPreviewPage + 1} / ${pages.size}",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // Right-Edge Per-Page EXTRA NOTES Floating Tab (attached to current Page X!)
        val extCount = currentPageEntry?.extraNotePageCount ?: 0
        Surface(
            shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
            color = if (extCount > 0) accentColor else surfaceColor,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .shadow(10.dp, RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                .border(1.dp, if (extCount > 0) accentColor else borderColor, RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                .clickable { extraNotesPageIndex = visiblePageIndex }
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.StickyNote2,
                    contentDescription = "Extra Notes for Page ${visiblePageIndex + 1}",
                    tint = if (extCount > 0) Color.White else accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (extCount > 0) "${extCount}p" else "Notes",
                    color = if (extCount > 0) Color.White else textColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Quick Ruler Angle Chips when Ruler is active
        AnimatedVisibility(
            visible = rulerVisible,
            enter = fadeIn(tween(180)) + scaleIn(InkFlowMotion.snappySpring(), initialScale = 0.88f) + slideInHorizontally(InkFlowMotion.snappySpring()) { -it / 3 },
            exit = fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(top = 62.dp, start = 12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = surfaceColor,
                modifier = Modifier
                    .shadow(8.dp, RoundedCornerShape(9.dp))
                    .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(0f to "0°", 30f to "30°", 45f to "45°", 90f to "90°").forEach { (deg, label) ->
                        val activeAngle = kotlin.math.abs(rulerAngle - deg) < 2f
                        Text(
                            text = label,
                            color = if (activeAngle) accentColor else textColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (activeAngle) palette.accentSoft else Color.Transparent)
                                .bounceClick { rulerAngle = deg }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }

        // Lasso Selection Floating Action Pill
        AnimatedVisibility(
            visible = selectionCount > 0,
            enter = fadeIn(tween(180)) + scaleIn(InkFlowMotion.snappySpring(), initialScale = 0.88f) + slideInVertically(InkFlowMotion.snappySpring()) { -it / 2 },
            exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 62.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = surfaceColor,
                modifier = Modifier
                    .shadow(12.dp, RoundedCornerShape(18.dp))
                    .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(18.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("$selectionCount", color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    INK_PALETTE.take(5).forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(21.dp)
                                .clip(CircleShape)
                                .background(Color(resolveInkColor(argb, darkMode && !docMeta.isPdf)))
                                .border(1.dp, borderColor, CircleShape)
                                .bounceClick(pressedScale = 0.86f) { canvasViewRef?.recolorSelection(argb) }
                        )
                    }
                    IconButton(onClick = { canvasViewRef?.duplicateSelection() }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Duplicate", tint = textColor, modifier = Modifier.size(16.dp))
                    }
                    IconButton(onClick = { canvasViewRef?.deleteSelection() }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = palette.danger, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = { canvasViewRef?.clearSelection() }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Check, contentDescription = "Done", tint = accentColor, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }

        // 3. Collapsible & Dockable Floating Toolbar + Favorite Pen Presets
        val toolbarAlignment = when (dockEdge) {
            DockEdge.BOTTOM -> Alignment.BottomCenter
            DockEdge.TOP -> Alignment.TopCenter
            DockEdge.LEFT -> Alignment.CenterStart
            DockEdge.RIGHT -> Alignment.CenterEnd
        }

        Box(
            modifier = Modifier
                .align(toolbarAlignment)
                .navigationBarsPadding()
                .padding(top = if (dockEdge == DockEdge.TOP) 72.dp else 10.dp, bottom = 12.dp, start = 10.dp, end = 10.dp)
        ) {
            AnimatedContent(
                targetState = toolbarCollapsed,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(InkFlowMotion.snappySpring(), initialScale = 0.86f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.86f))
                },
                label = "toolbarCollapse"
            ) { collapsed ->
                if (collapsed) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = surfaceColor,
                        modifier = Modifier
                            .shadow(12.dp, RoundedCornerShape(12.dp))
                            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                            .bounceClick(pressedScale = 0.90f) { toolbarCollapsed = false }
                    ) {
                        Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Create, contentDescription = "Expand Toolbar", tint = accentColor, modifier = Modifier.size(20.dp))
                        }
                    }
                } else {
                    val isVertical = dockEdge == DockEdge.LEFT || dockEdge == DockEdge.RIGHT

                    val presetsBar: @Composable () -> Unit = {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = surfaceColor,
                            modifier = Modifier.shadow(10.dp, RoundedCornerShape(12.dp)).border(1.dp, borderColor, RoundedCornerShape(12.dp))
                        ) {
                            val content: @Composable () -> Unit = {
                                penPresets.forEach { preset ->
                                    val activeBrush = toolConfig.brushes[preset.brush]
                                    val isMatch = toolConfig.activeTool.name == preset.brush.name &&
                                        activeBrush?.colorArgb == preset.colorArgb &&
                                        kotlin.math.abs((activeBrush.width) - preset.width) < 0.5f
                                    val presetScale by animateFloatAsState(
                                        targetValue = if (isMatch) 1.14f else 1f,
                                        animationSpec = InkFlowMotion.bouncySpring(),
                                        label = "presetScale"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .graphicsLayer { scaleX = presetScale; scaleY = presetScale }
                                            .clip(RoundedCornerShape(7.dp))
                                            .background(
                                                Color(resolveInkColor(preset.colorArgb, darkMode && !docMeta.isPdf))
                                                    .copy(alpha = if (preset.brush == BrushType.HIGHLIGHTER) 0.55f else 1f)
                                            )
                                            .border(if (isMatch) 2.5.dp else 1.dp, if (isMatch) accentColor else borderColor, RoundedCornerShape(7.dp))
                                            .bounceClick(pressedScale = 0.86f) {
                                                val tool = ToolType.valueOf(preset.brush.name)
                                                lastPenTool = tool
                                                val updatedBrushes = toolConfig.brushes.toMutableMap()
                                                updatedBrushes[preset.brush] = updatedBrushes[preset.brush]!!.copy(
                                                    colorArgb = preset.colorArgb, width = preset.width, opacity = preset.opacity
                                                )
                                                toolConfig = toolConfig.copy(activeTool = tool, brushes = updatedBrushes)
                                            }
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(RoundedCornerShape(7.dp))
                                        .border(1.dp, borderColor, RoundedCornerShape(7.dp))
                                        .bounceClick(pressedScale = 0.88f) {
                                            val brush = when (toolConfig.activeTool) {
                                                ToolType.BALLPOINT -> BrushType.BALLPOINT
                                                ToolType.FOUNTAIN -> BrushType.FOUNTAIN
                                                ToolType.PENCIL -> BrushType.PENCIL
                                                ToolType.HIGHLIGHTER -> BrushType.HIGHLIGHTER
                                                else -> null
                                            }
                                            if (brush != null) {
                                                val cfg = toolConfig.brushes[brush]!!
                                                penPresets = penPresets.takeLast(5) + PenPreset(brush = brush, colorArgb = cfg.colorArgb, width = cfg.width, opacity = cfg.opacity)
                                                Toast.makeText(context, "Pinned pen preset", Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Pin Pen", tint = textColor, modifier = Modifier.size(14.dp))
                                }
                            }

                            if (isVertical) {
                                Column(modifier = Modifier.padding(5.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) { content() }
                            } else {
                                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) { content() }
                            }
                        }
                    }

                    val dockContent: @Composable () -> Unit = {
                        val tools: List<Triple<ToolType, ImageVector, String>> = listOf(
                            Triple(ToolType.BALLPOINT, Icons.Rounded.Edit, "Ballpoint"),
                            Triple(ToolType.FOUNTAIN, Icons.Rounded.Create, "Fountain"),
                            Triple(ToolType.PENCIL, Icons.Rounded.Brush, "Pencil"),
                            Triple(ToolType.HIGHLIGHTER, Icons.Rounded.BorderColor, "Highlighter"),
                            Triple(ToolType.ERASER, InkFlowIcons.Eraser, "Eraser"),
                            Triple(ToolType.LASSO, Icons.Rounded.Gesture, "Lasso"),
                            Triple(ToolType.PAN, Icons.Rounded.PanTool, "Pan")
                        )

                        val renderItems: @Composable () -> Unit = {
                            tools.forEach { (type, icon, label) ->
                                val selected = toolConfig.activeTool == type
                                val brushDotColor = when (type) {
                                    ToolType.BALLPOINT -> toolConfig.brushes[BrushType.BALLPOINT]?.colorArgb
                                    ToolType.FOUNTAIN -> toolConfig.brushes[BrushType.FOUNTAIN]?.colorArgb
                                    ToolType.PENCIL -> toolConfig.brushes[BrushType.PENCIL]?.colorArgb
                                    ToolType.HIGHLIGHTER -> toolConfig.brushes[BrushType.HIGHLIGHTER]?.colorArgb
                                    else -> null
                                }
                                val itemBg by animateColorAsState(
                                    targetValue = if (selected) palette.accentSoft else Color.Transparent,
                                    animationSpec = tween(180),
                                    label = "toolBg"
                                )
                                val itemTint by animateColorAsState(
                                    targetValue = if (selected) accentColor else textColor,
                                    animationSpec = tween(180),
                                    label = "toolTint"
                                )
                                val itemScale by animateFloatAsState(
                                    targetValue = if (selected) 1.08f else 1f,
                                    animationSpec = InkFlowMotion.bouncySpring(),
                                    label = "toolScale"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(37.dp)
                                        .graphicsLayer { scaleX = itemScale; scaleY = itemScale }
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(itemBg)
                                        .bounceClick(pressedScale = 0.88f) {
                                            if (toolConfig.activeTool == type && type != ToolType.PAN && type != ToolType.LASSO) {
                                                inspectorOpen = !inspectorOpen
                                            } else {
                                                if (type != ToolType.ERASER && type != ToolType.PAN && type != ToolType.LASSO) lastPenTool = type
                                                toolConfig = toolConfig.copy(activeTool = type)
                                                if (type == ToolType.PAN || type == ToolType.LASSO) inspectorOpen = false
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(icon, contentDescription = label, tint = itemTint, modifier = Modifier.size(19.dp))
                                    if (brushDotColor != null) {
                                        Box(
                                            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(6.dp).clip(CircleShape)
                                                .background(Color(resolveInkColor(brushDotColor, darkMode && !docMeta.isPdf)))
                                        )
                                    }
                                }
                            }

                            IconButton(onClick = { inspectorOpen = !inspectorOpen }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Tune, contentDescription = "Settings", tint = if (inspectorOpen) accentColor else textColor, modifier = Modifier.size(18.dp))
                            }

                            IconButton(
                                onClick = {
                                    val next = !toolConfig.palmRejection
                                    toolConfig = toolConfig.copy(palmRejection = next)
                                    Toast.makeText(context, if (next) "Palm Rejection ON" else "Touch & Stylus drawing ON", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Rounded.Shield, contentDescription = "Palm Rejection", tint = if (toolConfig.palmRejection) accentColor else textColor.copy(alpha = 0.65f), modifier = Modifier.size(18.dp))
                            }

                            IconButton(onClick = { inspectorOpen = false; toolbarCollapsed = true }, modifier = Modifier.size(32.dp)) {
                                Icon(if (dockEdge == DockEdge.TOP) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = "Collapse", tint = textColor.copy(alpha = 0.7f), modifier = Modifier.size(17.dp))
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(13.dp),
                            color = surfaceColor,
                            modifier = Modifier.shadow(14.dp, RoundedCornerShape(13.dp)).border(1.dp, borderColor, RoundedCornerShape(13.dp))
                        ) {
                            if (isVertical) {
                                Column(modifier = Modifier.padding(5.dp), verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) { renderItems() }
                            } else {
                                Row(modifier = Modifier.padding(5.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) { renderItems() }
                            }
                        }
                    }

                    val inspectorPanel: @Composable () -> Unit = {
                        AnimatedVisibility(
                            visible = inspectorOpen,
                            enter = fadeIn(tween(170)) + scaleIn(InkFlowMotion.snappySpring(), initialScale = 0.92f),
                            exit = fadeOut(tween(120)) + scaleOut(tween(120), targetScale = 0.92f)
                        ) {
                            Box(
                                modifier = Modifier.padding(
                                    bottom = if (dockEdge == DockEdge.BOTTOM) 8.dp else 0.dp,
                                    top = if (dockEdge == DockEdge.TOP) 8.dp else 0.dp,
                                    start = if (dockEdge == DockEdge.LEFT) 8.dp else 0.dp,
                                    end = if (dockEdge == DockEdge.RIGHT) 8.dp else 0.dp
                                )
                            ) {
                                BrushInspectorCard(
                                    toolConfig = toolConfig,
                                    darkMode = darkMode && !docMeta.isPdf,
                                    dockEdge = dockEdge,
                                    customColors = appSettings.customInkColors,
                                    surfaceColor = surfaceColor,
                                    borderColor = borderColor,
                                    textColor = textColor,
                                    accentColor = accentColor,
                                    onUpdateConfig = { toolConfig = it },
                                    onOpenColorPicker = { colorPickerOpen = true },
                                    onStartEyedropper = {
                                        inspectorOpen = false
                                        eyedropperActive = true
                                    },
                                    onChangeDock = { edge ->
                                        dockEdge = edge
                                        onUpdateSettings(appSettings.copy(toolbarDockEdge = edge))
                                    }
                                )
                            }
                        }
                    }

                    when (dockEdge) {
                        DockEdge.BOTTOM -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            inspectorPanel()
                            presetsBar(); Spacer(Modifier.height(6.dp)); dockContent()
                        }
                        DockEdge.TOP -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            dockContent(); Spacer(Modifier.height(6.dp)); presetsBar()
                            inspectorPanel()
                        }
                        DockEdge.LEFT -> Row(verticalAlignment = Alignment.CenterVertically) {
                            dockContent(); Spacer(Modifier.width(6.dp)); presetsBar()
                            inspectorPanel()
                        }
                        DockEdge.RIGHT -> Row(verticalAlignment = Alignment.CenterVertically) {
                            inspectorPanel()
                            presetsBar(); Spacer(Modifier.width(6.dp)); dockContent()
                        }
                    }
                }
            }
        }

        // 4. Page Manager, Smart Bookmarks & PDF Outline Overlay
        AnimatedVisibility(
            visible = pageManagerOpen,
            enter = fadeIn(tween(200)) + slideInVertically(InkFlowMotion.gentleSpring()) { it / 6 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 6 }
        ) {
            PageManagerOverlay(
                pages = pages,
                currentPageIndex = visiblePageIndex,
                outlineItems = outlineItems,
                pdfEngine = pdfEngine,
                darkMode = darkMode,
                onJumpToPage = { idx ->
                    pageManagerOpen = false
                    canvasViewRef?.scrollToPage(idx)
                },
                onToggleBookmark = { idx ->
                    persistMetaPages(pages.mapIndexed { i, p -> if (i == idx) p.copy(bookmarked = !p.bookmarked) else p })
                },
                onUpdateBookmarkTitle = { idx, title ->
                    persistMetaPages(pages.mapIndexed { i, p -> if (i == idx) p.copy(bookmarked = true, bookmarkTitle = title) else p })
                },
                onInsertBlankAfter = { idx ->
                    val insertAt = idx + 1
                    val newEntry = PageEntry(sourcePdfPageIndex = null, template = appSettings.defaultTemplate)
                    val nextPages = pages.toMutableList().apply { add(insertAt, newEntry) }
                    strokesByPage = remapOnInsert(strokesByPage, insertAt)
                    objectsByPage = remapOnInsert(objectsByPage, insertAt)
                    autoSaveStrokesAsync(strokesByPage)
                    autoSaveObjectsAsync(objectsByPage)
                    persistMetaPages(nextPages)
                },
                onRotatePage = { idx ->
                    persistMetaPages(pages.mapIndexed { i, p -> if (i == idx) p.copy(rotationDeg = (p.rotationDeg + 90) % 360) else p })
                },
                onMovePage = { from, to ->
                    if (to in pages.indices) {
                        val nextPages = pages.toMutableList()
                        val item = nextPages.removeAt(from)
                        nextPages.add(to, item)
                        strokesByPage = remapOnSwap(strokesByPage, from, to)
                        objectsByPage = remapOnSwap(objectsByPage, from, to)
                        autoSaveStrokesAsync(strokesByPage)
                        autoSaveObjectsAsync(objectsByPage)
                        persistMetaPages(nextPages)
                    }
                },
                onDeletePage = { idx ->
                    if (pages.size > 1) {
                        val nextPages = pages.toMutableList().apply { removeAt(idx) }
                        strokesByPage = remapOnDelete(strokesByPage, idx)
                        objectsByPage = remapOnDelete(objectsByPage, idx)
                        autoSaveStrokesAsync(strokesByPage)
                        autoSaveObjectsAsync(objectsByPage)
                        visiblePageIndex = visiblePageIndex.coerceIn(0, nextPages.lastIndex)
                        persistMetaPages(nextPages)
                    }
                },
                onClose = { pageManagerOpen = false }
            )
        }

        // 5. Per-Page Extra Notes Scratchpad Overlay (slides in smoothly from right edge!)
        var lastExtraIdx by remember { mutableIntStateOf(0) }
        if (extraNotesPageIndex != null) lastExtraIdx = extraNotesPageIndex!!
        AnimatedVisibility(
            visible = extraNotesPageIndex != null,
            enter = slideInHorizontally(InkFlowMotion.gentleSpring()) { it } + fadeIn(tween(180)),
            exit = slideOutHorizontally(tween(200)) { it } + fadeOut(tween(160))
        ) {
            val targetEntry = pages.getOrNull(lastExtraIdx)
            if (targetEntry != null) {
                ExtraNotesOverlay(
                    docId = docMeta.id,
                    docTitle = docMeta.title,
                    parentPageNumber = lastExtraIdx + 1,
                    pageId = targetEntry.id,
                    repo = repo,
                    pdfEngine = pdfEngine,
                    appSettings = appSettings,
                    initialToolConfig = toolConfig,
                    onClose = { updatedCount ->
                        extraNotesPageIndex = null
                        val nextPages = pages.mapIndexed { i, p ->
                            if (i == lastExtraIdx) p.copy(extraNotePageCount = updatedCount) else p
                        }
                        persistMetaPages(nextPages)
                    }
                )
            }
        }

        // 6. Add Photo Page(s) Scanner Studio Overlay
        AnimatedVisibility(
            visible = addPhotoPagesStudioOpen,
            enter = slideInVertically(InkFlowMotion.gentleSpring()) { it / 4 } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(160)) { it / 4 } + fadeOut(tween(150))
        ) {
            BackHandler { addPhotoPagesStudioOpen = false }
            PhotoToPdfStudio(
                repo = repo,
                darkMode = darkMode,
                isAddingToExistingPdf = true,
                onCancel = { addPhotoPagesStudioOpen = false },
                onComplete = { _, _, bitmaps ->
                    scope.launch {
                        val savedFiles = withContext(Dispatchers.IO) {
                            bitmaps.map { bmp ->
                                val name = repo.savePageBitmap(docMeta.id, bmp)
                                if (!bmp.isRecycled) bmp.recycle()
                                name
                            }
                        }
                        if (savedFiles.isNotEmpty()) {
                            val insertAt = (visiblePageIndex + 1).coerceIn(0, pages.size)
                            val newEntries = savedFiles.map { fileName ->
                                PageEntry(
                                    sourcePdfPageIndex = null,
                                    imagePageFileName = fileName,
                                    template = PaperTemplate.BLANK
                                )
                            }
                            val nextPages = pages.toMutableList().apply { addAll(insertAt, newEntries) }
                            val count = newEntries.size
                            strokesByPage = strokesByPage.mapKeys { (k, _) -> if (k >= insertAt) k + count else k }
                            objectsByPage = objectsByPage.mapKeys { (k, _) -> if (k >= insertAt) k + count else k }
                            autoSaveStrokesAsync(strokesByPage)
                            autoSaveObjectsAsync(objectsByPage)
                            persistMetaPages(nextPages)
                            canvasViewRef?.post { canvasViewRef?.scrollToPage(insertAt) }
                            val label = if (count == 1) "Added 1 photo page" else "Added $count photo pages"
                            Toast.makeText(context, label, Toast.LENGTH_SHORT).show()
                        }
                        addPhotoPagesStudioOpen = false
                    }
                }
            )
        }
    }

    // Text Box / Sticky Note / Photo Editor, Angle & Delete Dialog
    editingObjectDialog?.let { (pIdx, obj) ->
        val isExisting = objectsByPage[pIdx].orEmpty().any { it.id == obj.id }
        AlertDialog(
            onDismissRequest = { editingObjectDialog = null },
            title = {
                Text(
                    when (obj.type) {
                        CanvasObjectType.STICKY_NOTE -> "Sticky Note"
                        CanvasObjectType.TEXT_BOX -> "Text Box"
                        CanvasObjectType.IMAGE -> "Photo"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (obj.type != CanvasObjectType.IMAGE) {
                        OutlinedTextField(
                            value = editingTextDraft,
                            onValueChange = { editingTextDraft = it },
                            label = { Text("Type note...") },
                            minLines = 3
                        )
                        if (obj.type == CanvasObjectType.STICKY_NOTE) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                STICKY_COLORS.forEach { c ->
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color(c))
                                            .border(if (editingStickyColor == c) 2.5.dp else 1.dp, if (editingStickyColor == c) accentColor else borderColor, CircleShape)
                                            .clickable { editingStickyColor = c }
                                    )
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "In Lasso mode, drag the blue corner dot to resize or the green top dot to rotate.",
                            fontSize = 12.5.sp
                        )
                    }

                    // Precision Angle Slider for Photos, Text Boxes, and Sticky Notes
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Angle: ${editingRotationDeg.toInt()}°", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        TextButton(onClick = { editingRotationDeg = 0f }) { Text("Reset 0°") }
                    }
                    Slider(
                        value = editingRotationDeg,
                        onValueChange = { editingRotationDeg = it },
                        valueRange = 0f..360f
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val savedObj = obj.copy(
                        text = if (obj.type == CanvasObjectType.IMAGE) obj.text else editingTextDraft,
                        bgColorArgb = editingStickyColor,
                        rotationDeg = editingRotationDeg % 360f
                    )
                    val curList = objectsByPage[pIdx].orEmpty()
                    val nextList = if (isExisting) curList.map { if (it.id == savedObj.id) savedObj else it } else curList + savedObj
                    val nextMap = objectsByPage.toMutableMap().apply { put(pIdx, nextList) }
                    objectsByPage = nextMap
                    autoSaveObjectsAsync(nextMap)
                    if (!isExisting) {
                        // Switch straight to Lasso so blue resize & green rotate handles show immediately!
                        toolConfig = toolConfig.copy(activeTool = ToolType.LASSO)
                        Toast.makeText(context, "Blue dot = resize · Green dot = rotate", Toast.LENGTH_SHORT).show()
                    }
                    editingObjectDialog = null
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (isExisting) {
                        TextButton(onClick = {
                            val nextList = objectsByPage[pIdx].orEmpty().filterNot { it.id == obj.id }
                            val nextMap = objectsByPage.toMutableMap().apply { put(pIdx, nextList) }
                            objectsByPage = nextMap
                            autoSaveObjectsAsync(nextMap)
                            editingObjectDialog = null
                        }) { Text("Delete", color = Color(0xFFDC2626)) }
                    }
                    TextButton(onClick = { editingObjectDialog = null }) { Text("Cancel") }
                }
            }
        )
    }

    // Large-PDF Export / Share Scope Picker (All Pages vs Annotated Only vs Current Page)
    pendingExportScopeMode?.let { mode ->
        val isShare = mode == "share"
        val annotatedIndices = remember(pages, strokesByPage, objectsByPage) {
            pages.indices.filter { idx ->
                !strokesByPage[idx].isNullOrEmpty() ||
                    !objectsByPage[idx].isNullOrEmpty() ||
                    pages[idx].sourcePdfPageIndex == null
            }
        }
        fun launchChoice(indices: List<Int>, suffix: String) {
            pendingExportScopeMode = null
            if (isShare) {
                startShareWithIndices(indices)
            } else {
                pendingSaveIndices = indices
                exportPdfLauncher.launch(sanitizedExportFileName(suffix))
            }
        }
        AlertDialog(
            onDismissRequest = { pendingExportScopeMode = null },
            title = { Text(if (isShare) "Share Large PDF" else "Save Large PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "This document has ${pages.size} pages. Choose which pages to ${if (isShare) "share" else "save"}:",
                        fontSize = 13.sp
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = accentColor.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { launchChoice(pages.indices.toList(), "_annotated.pdf") }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("All ${pages.size} Pages", fontWeight = FontWeight.SemiBold, color = accentColor, fontSize = 14.sp)
                            Text("Streams every page with annotations (compact & memory-safe)", fontSize = 11.5.sp)
                        }
                    }
                    if (annotatedIndices.isNotEmpty() && annotatedIndices.size < pages.size) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = borderColor,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { launchChoice(annotatedIndices, "_notes_only.pdf") }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("Annotated Pages Only (${annotatedIndices.size})", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text("Only pages where you drew, typed, or added pages — fastest", fontSize = 11.5.sp)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = borderColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { launchChoice(listOf(visiblePageIndex), "_page${visiblePageIndex + 1}.pdf") }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Current Page Only (Page ${visiblePageIndex + 1})", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Instant single-page PDF", fontSize = 11.5.sp)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingExportScopeMode = null }) { Text("Cancel") }
            }
        )
    }

    // Live Streaming Export / Share Progress Dialog
    if (isExporting) {
        val total = exportTotalPages.coerceAtLeast(1)
        val cur = exportCurrentPage.coerceIn(0, total)
        val progress = cur.toFloat() / total.toFloat()
        AlertDialog(
            onDismissRequest = {},
            title = { Text(exportActionLabel) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (cur == 0) "Starting export ($total pages)..." else "Processing page $cur of $total...",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { exportCancelFlag[0] = true }) {
                    Text("Cancel", color = Color(0xFFDC2626))
                }
            }
        )
    }

    // Direct Page-Number Jump Dialog
    if (jumpPageDialogOpen) {
        AlertDialog(
            onDismissRequest = { jumpPageDialogOpen = false },
            title = { Text("Go to Page", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = jumpPageDraft,
                        onValueChange = { raw -> jumpPageDraft = raw.filter { it.isDigit() }.take(5) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        label = { Text("Page number (1–${pages.size})") },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = {
                            jumpPageDialogOpen = false
                            pageManagerOpen = true
                        }
                    ) {
                        Text("Open Pages, Bookmarks & Outline", fontWeight = FontWeight.Medium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = (jumpPageDraft.toIntOrNull() ?: (visiblePageIndex + 1)).coerceIn(1, pages.size) - 1
                    jumpPageDialogOpen = false
                    canvasViewRef?.scrollToPage(target)
                }) { Text("Jump", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { jumpPageDialogOpen = false }) { Text("Cancel") }
            }
        )
    }

    // Custom HSV & Hex Color Picker Dialog
    if (colorPickerOpen) {
        val curBrush = when (toolConfig.activeTool) {
            ToolType.BALLPOINT -> BrushType.BALLPOINT
            ToolType.FOUNTAIN -> BrushType.FOUNTAIN
            ToolType.PENCIL -> BrushType.PENCIL
            ToolType.HIGHLIGHTER -> BrushType.HIGHLIGHTER
            else -> BrushType.FOUNTAIN
        }
        val initialArgb = toolConfig.brushes[curBrush]?.colorArgb ?: 0xFF18181B.toInt()
        CustomColorPickerDialog(
            initialColorArgb = initialArgb,
            onDismiss = { colorPickerOpen = false },
            onLaunchEyedropper = {
                colorPickerOpen = false
                inspectorOpen = false
                eyedropperActive = true
            },
            onColorConfirmed = { picked ->
                colorPickerOpen = false
                applyCustomColorToActiveBrush(picked)
            }
        )
    }
}

@Composable
private fun BrushInspectorCard(
    toolConfig: ToolConfig,
    darkMode: Boolean,
    dockEdge: DockEdge,
    customColors: List<Int>,
    surfaceColor: Color,
    borderColor: Color,
    textColor: Color,
    accentColor: Color,
    onUpdateConfig: (ToolConfig) -> Unit,
    onOpenColorPicker: () -> Unit,
    onStartEyedropper: () -> Unit,
    onChangeDock: (DockEdge) -> Unit
) {
    val activeBrush = when (toolConfig.activeTool) {
        ToolType.BALLPOINT -> BrushType.BALLPOINT
        ToolType.FOUNTAIN -> BrushType.FOUNTAIN
        ToolType.PENCIL -> BrushType.PENCIL
        ToolType.HIGHLIGHTER -> BrushType.HIGHLIGHTER
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = surfaceColor,
        modifier = Modifier.width(288.dp).shadow(14.dp, RoundedCornerShape(14.dp)).border(1.dp, borderColor, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (activeBrush != null) {
                val cfg = toolConfig.brushes[activeBrush]!!
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(activeBrush.name.lowercase().replaceFirstChar { it.uppercase() }, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("${"%.1f".format(cfg.width)} pt", color = textColor.copy(alpha = 0.65f), fontSize = 12.sp)
                }
                Slider(
                    value = cfg.width,
                    onValueChange = { v ->
                        val next = toolConfig.brushes.toMutableMap()
                        next[activeBrush] = cfg.copy(width = v)
                        onUpdateConfig(toolConfig.copy(brushes = next))
                    },
                    valueRange = if (activeBrush == BrushType.HIGHLIGHTER) 10f..48f else 1.2f..18f
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    INK_PALETTE.forEach { argb ->
                        val selected = cfg.colorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(resolveInkColor(argb, darkMode)))
                                .border(if (selected) 2.5.dp else 1.dp, if (selected) accentColor else borderColor, RoundedCornerShape(7.dp))
                                .clickable {
                                    val next = toolConfig.brushes.toMutableMap()
                                    next[activeBrush] = cfg.copy(colorArgb = argb)
                                    onUpdateConfig(toolConfig.copy(brushes = next))
                                }
                        )
                    }
                }
                // Saved custom colors + Custom Color Picker (+) & Eyedropper
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    customColors.take(6).forEach { argb ->
                        val selected = cfg.colorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(resolveInkColor(argb, darkMode)))
                                .border(if (selected) 2.dp else 1.dp, if (selected) accentColor else borderColor, RoundedCornerShape(6.dp))
                                .clickable {
                                    val next = toolConfig.brushes.toMutableMap()
                                    next[activeBrush] = cfg.copy(colorArgb = argb)
                                    onUpdateConfig(toolConfig.copy(brushes = next))
                                }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .border(1.dp, borderColor, RoundedCornerShape(7.dp))
                            .clickable(onClick = onOpenColorPicker),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Custom Color", tint = textColor, modifier = Modifier.size(15.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(accentColor.copy(alpha = 0.14f))
                            .clickable(onClick = onStartEyedropper),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Colorize, contentDescription = "Eyedropper", tint = accentColor, modifier = Modifier.size(15.dp))
                    }
                }
            } else if (toolConfig.activeTool == ToolType.ERASER) {
                Text("Eraser Mode", color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(EraserMode.STROKE to "Stroke", EraserMode.AREA to "Area").forEach { (mode, label) ->
                        val active = toolConfig.eraserMode == mode
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                .background(if (active) accentColor.copy(alpha = 0.16f) else borderColor)
                                .clickable { onUpdateConfig(toolConfig.copy(eraserMode = mode)) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = if (active) accentColor else textColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Slider(value = toolConfig.eraserRadius, onValueChange = { onUpdateConfig(toolConfig.copy(eraserRadius = it)) }, valueRange = 10f..60f)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Hold-to-snap shapes", color = textColor.copy(alpha = 0.85f), fontSize = 12.sp)
                Switch(checked = toolConfig.holdToSnapShapes, onCheckedChange = { onUpdateConfig(toolConfig.copy(holdToSnapShapes = it)) })
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Stylus side button", color = textColor.copy(alpha = 0.7f), fontSize = 11.5.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StylusButtonAction.entries.forEach { action ->
                        val active = toolConfig.stylusButtonAction == action
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .background(if (active) accentColor.copy(alpha = 0.18f) else borderColor)
                                .clickable { onUpdateConfig(toolConfig.copy(stylusButtonAction = action)) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(action.label, color = if (active) accentColor else textColor, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Dock", color = textColor.copy(alpha = 0.7f), fontSize = 11.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(DockEdge.BOTTOM to "B", DockEdge.TOP to "T", DockEdge.LEFT to "L", DockEdge.RIGHT to "R").forEach { (edge, tag) ->
                        val active = dockEdge == edge
                        Box(
                            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (active) accentColor.copy(alpha = 0.18f) else borderColor)
                                .clickable { onChangeDock(edge) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(tag, color = if (active) accentColor else textColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

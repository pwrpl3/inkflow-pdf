package com.inkflow.pdfnotes.ui

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.inkflow.pdfnotes.pdf.PhotoEditConfig
import com.inkflow.pdfnotes.pdf.PhotoEnhancer
import com.inkflow.pdfnotes.pdf.ScanFilter
import com.inkflow.pdfnotes.storage.DocumentRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.hypot

private data class PhotoScanItem(
    val id: String = UUID.randomUUID().toString().take(8),
    val uri: Uri,
    val rawBitmap: Bitmap,
    val config: PhotoEditConfig = PhotoEditConfig()
)

/**
 * Full-screen Document Scanner & Photo-to-PDF Studio:
 * - Capture photos via device Camera or multi-pick from Gallery
 * - Interactive 4-corner Crop + 90° Rotate
 * - 5 Document Scan Filters (Original, Magic Scan, Crisp B&W, No Shadow, Grayscale)
 * - Manual Brightness, Contrast & Text Sharpness sliders + Apply-to-All
 * - Reorder / delete pages in queue
 * - Per-document page sizing toggle (A4 Fit vs Original Photo Size)
 */
@Composable
fun PhotoToPdfStudio(
    repo: DocumentRepository,
    darkMode: Boolean,
    isAddingToExistingPdf: Boolean,
    onCancel: () -> Unit,
    onComplete: (title: String, fitToA4: Boolean, processedBitmaps: List<Bitmap>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var items by remember { mutableStateOf<List<PhotoScanItem>>(emptyList()) }
    var selectedIdx by remember { mutableIntStateOf(0) }
    var docTitle by remember { mutableStateOf("Scanned Document") }
    var fitToA4 by remember { mutableStateOf(true) }
    var activeTab by remember { mutableIntStateOf(0) } // 0=Filters, 1=Adjust Sliders, 2=Crop
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap?.recycle()
            items.forEach { if (!it.rawBitmap.isRecycled) it.rawBitmap.recycle() }
        }
    }

    val currentItem = items.getOrNull(selectedIdx)

    // Recompute live preview when selected photo or its edit config changes (when not in Crop mode)
    LaunchedEffect(currentItem?.id, currentItem?.config, activeTab) {
        val item = currentItem
        if (item == null) {
            previewBitmap = null
            return@LaunchedEffect
        }
        val previewCfg = if (activeTab == 2) {
            // In Crop mode show uncropped rotated image so user can drag all 4 crop corners freely
            item.config.copy(cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f)
        } else {
            item.config
        }
        val rendered = withContext(Dispatchers.Default) {
            PhotoEnhancer.processBitmap(item.rawBitmap, previewCfg, previewMaxSide = 880)
        }
        val old = previewBitmap
        previewBitmap = rendered
        if (old != null && old !== rendered && !old.isRecycled) old.recycle()
    }

    fun updateCurrentConfig(transform: (PhotoEditConfig) -> PhotoEditConfig) {
        if (selectedIdx !in items.indices) return
        items = items.mapIndexed { idx, it ->
            if (idx == selectedIdx) it.copy(config = transform(it.config)) else it
        }
    }

    // Gallery Multi-Pick Launcher
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isProcessing = true
                val loaded = withContext(Dispatchers.IO) {
                    uris.mapNotNull { u ->
                        PhotoEnhancer.loadOrientedBitmap(context, u, maxSidePx = 1800)?.let { bmp ->
                            PhotoScanItem(uri = u, rawBitmap = bmp)
                        }
                    }
                }
                isProcessing = false
                if (loaded.isNotEmpty()) {
                    val prevCount = items.size
                    items = items + loaded
                    selectedIdx = prevCount
                } else {
                    Toast.makeText(context, "Could not load selected photos", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Device Camera Capture Launcher
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (success && file != null && file.exists()) {
            scope.launch {
                isProcessing = true
                val uri = Uri.fromFile(file)
                val bmp = withContext(Dispatchers.IO) {
                    PhotoEnhancer.loadOrientedBitmap(context, uri, maxSidePx = 1800)
                }
                isProcessing = false
                if (bmp != null) {
                    val nextList = items + PhotoScanItem(uri = uri, rawBitmap = bmp)
                    items = nextList
                    selectedIdx = nextList.lastIndex
                }
            }
        }
    }

    fun launchCamera() {
        runCatching {
            val file = repo.createCameraCaptureFile()
            pendingCameraFile = file
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            cameraLauncher.launch(contentUri)
        }.onFailure { err ->
            Toast.makeText(context, "Camera unavailable: ${err.message}", Toast.LENGTH_LONG).show()
        }
    }

    BackHandler { if (!isProcessing) onCancel() }

    val bg = if (darkMode) Color(0xFF0E1014) else Color(0xFFF3F4F7)
    val cardBg = if (darkMode) Color(0xFF171A22) else Color.White
    val borderColor = if (darkMode) Color(0x22FFFFFF) else Color(0x180F172A)
    val textPrimary = if (darkMode) Color(0xFFF1F5F9) else Color(0xFF14171F)
    val textMuted = if (darkMode) Color(0xFF8B95A7) else Color(0xFF647084)
    val accent = Color(0xFF2563EB)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (!isProcessing) onCancel() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Cancel", tint = textPrimary)
                }
                Text(
                    text = if (isAddingToExistingPdf) "Add Photo Page(s)" else "Photo to PDF Studio",
                    color = textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (items.isNotEmpty() && !isProcessing) accent else borderColor,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = items.isNotEmpty() && !isProcessing) {
                        isProcessing = true
                        val snapshot = items
                        scope.launch {
                            val processed = withContext(Dispatchers.Default) {
                                snapshot.map { item ->
                                    PhotoEnhancer.processBitmap(item.rawBitmap, item.config, previewMaxSide = 0)
                                }
                            }
                            isProcessing = false
                            onComplete(docTitle, fitToA4, processed)
                        }
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (isAddingToExistingPdf) "Insert (${items.size})" else "Create PDF (${items.size})",
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Document title & A4 Fit vs Original Size selector (for new PDF creation)
        if (!isAddingToExistingPdf) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = docTitle,
                    onValueChange = { docTitle = it },
                    singleLine = true,
                    label = { Text("PDF Name", fontSize = 11.sp) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (fitToA4) accent.copy(alpha = 0.16f) else cardBg,
                        modifier = Modifier
                            .border(1.dp, if (fitToA4) accent else borderColor, RoundedCornerShape(8.dp))
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { fitToA4 = true }
                    ) {
                        Text(
                            text = "A4 Fit",
                            color = if (fitToA4) accent else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (!fitToA4) accent.copy(alpha = 0.16f) else cardBg,
                        modifier = Modifier
                            .border(1.dp, if (!fitToA4) accent else borderColor, RoundedCornerShape(8.dp))
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { fitToA4 = false }
                    ) {
                        Text(
                            text = "Original",
                            color = if (!fitToA4) accent else textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        // 2. Main Live Preview / Interactive Crop Area
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (darkMode) Color(0xFF12151C) else Color(0xFFE2E5EC))
                .border(1.dp, borderColor, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (isProcessing) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(color = accent)
                    Text("Enhancing document...", color = textPrimary, fontSize = 13.sp)
                }
            } else if (currentItem == null || previewBitmap == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text("Scan or Pick Photos", color = textPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Take crisp document photos with your Camera or pick multiple photos from Gallery to enhance text and build a PDF.",
                        color = textMuted,
                        fontSize = 12.5.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = accent,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { launchCamera() }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                Text("Camera", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = cardBg,
                            modifier = Modifier
                                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { galleryLauncher.launch("image/*") }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, tint = textPrimary, modifier = Modifier.size(18.dp))
                                Text("Gallery", color = textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            } else {
                val bmp = previewBitmap!!
                val imgAspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()

                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val maxW = constraints.maxWidth.toFloat()
                    val maxH = constraints.maxHeight.toFloat()
                    val fitW: Float
                    val fitH: Float
                    if (maxW / maxH > imgAspect) {
                        fitH = maxH
                        fitW = maxH * imgAspect
                    } else {
                        fitW = maxW
                        fitH = maxW / imgAspect
                    }

                    val density = LocalDensity.current
                    Box(
                        modifier = Modifier
                            .width(with(density) { fitW.toDp() })
                            .height(with(density) { fitH.toDp() })
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Document Preview",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Interactive 4-Corner Crop Overlay when Crop tab is active
                        if (activeTab == 2) {
                            var activeCorner by remember { mutableIntStateOf(-1) } // 0=TL, 1=TR, 2=BL, 3=BR
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(currentItem.id) {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                val cfg = items.getOrNull(selectedIdx)?.config ?: return@detectDragGestures
                                                val pts = listOf(
                                                    Offset(cfg.cropLeft * size.width, cfg.cropTop * size.height),
                                                    Offset(cfg.cropRight * size.width, cfg.cropTop * size.height),
                                                    Offset(cfg.cropLeft * size.width, cfg.cropBottom * size.height),
                                                    Offset(cfg.cropRight * size.width, cfg.cropBottom * size.height)
                                                )
                                                activeCorner = pts.indices.minByOrNull { i ->
                                                    hypot(start.x - pts[i].x, start.y - pts[i].y)
                                                } ?: -1
                                            },
                                            onDragEnd = { activeCorner = -1 },
                                            onDragCancel = { activeCorner = -1 },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                updateCurrentConfig { c ->
                                                    when (activeCorner) {
                                                        0 -> c.copy(cropLeft = nx.coerceAtMost(c.cropRight - 0.1f), cropTop = ny.coerceAtMost(c.cropBottom - 0.1f))
                                                        1 -> c.copy(cropRight = nx.coerceAtLeast(c.cropLeft + 0.1f), cropTop = ny.coerceAtMost(c.cropBottom - 0.1f))
                                                        2 -> c.copy(cropLeft = nx.coerceAtMost(c.cropRight - 0.1f), cropBottom = ny.coerceAtLeast(c.cropTop + 0.1f))
                                                        3 -> c.copy(cropRight = nx.coerceAtLeast(c.cropLeft + 0.1f), cropBottom = ny.coerceAtLeast(c.cropTop + 0.1f))
                                                        else -> c
                                                    }
                                                }
                                            }
                                        )
                                    }
                            ) {
                                val cfg = currentItem.config
                                val l = cfg.cropLeft * size.width
                                val t = cfg.cropTop * size.height
                                val r = cfg.cropRight * size.width
                                val b = cfg.cropBottom * size.height

                                // Dim outside crop area
                                val dim = Color(0x88000000)
                                drawRect(dim, Offset(0f, 0f), Size(size.width, t))
                                drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
                                drawRect(dim, Offset(0f, t), Size(l, b - t))
                                drawRect(dim, Offset(r, t), Size(size.width - r, b - t))

                                // Crop border & 4 draggable corner circles
                                drawRect(accent, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 3f))
                                listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { pt ->
                                    drawCircle(accent, radius = 16f, center = pt)
                                    drawCircle(Color.White, radius = 16f, center = pt, style = Stroke(width = 3f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Editing Controls Panel (Filters / Adjust Sliders / Crop & Rotate)
        if (currentItem != null) {
            Surface(
                color = cardBg,
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, borderColor, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Mode Tabs + Rotate 90° + Apply to All
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0 to "Filters", 1 to "Adjust", 2 to "Crop").forEach { (tabId, label) ->
                                val active = activeTab == tabId
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (active) accent.copy(alpha = 0.16f) else Color.Transparent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { activeTab = tabId }
                                ) {
                                    Text(
                                        text = label,
                                        color = if (active) accent else textPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { updateCurrentConfig { it.copy(rotationDeg = (it.rotationDeg + 90) % 360) } },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate 90°", tint = textPrimary, modifier = Modifier.size(19.dp))
                            }
                            if (items.size > 1) {
                                IconButton(
                                    onClick = {
                                        val ref = currentItem.config
                                        items = items.map {
                                            it.copy(
                                                config = it.config.copy(
                                                    filter = ref.filter,
                                                    brightness = ref.brightness,
                                                    contrast = ref.contrast,
                                                    sharpness = ref.sharpness
                                                )
                                            )
                                        }
                                        Toast.makeText(context, "Applied filter & sliders to all ${items.size} pages", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.DoneAll, contentDescription = "Apply to All", tint = accent, modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }

                    when (activeTab) {
                        0 -> {
                            // 5 Document Scan Filter Chips
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ScanFilter.entries.forEach { f ->
                                    val selected = currentItem.config.filter == f
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) accent else borderColor,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { updateCurrentConfig { it.copy(filter = f) } }
                                    ) {
                                        Text(
                                            text = f.label,
                                            color = if (selected) Color.White else textPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                        1 -> {
                            // Brightness, Contrast, and Sharpness (Text Clarity) sliders
                            CompactSliderRow(
                                label = "Brightness",
                                valueText = "${currentItem.config.brightness.toInt()}",
                                value = currentItem.config.brightness,
                                range = -60f..60f,
                                textPrimary = textPrimary,
                                accent = accent
                            ) { v -> updateCurrentConfig { it.copy(brightness = v) } }

                            CompactSliderRow(
                                label = "Contrast",
                                valueText = "${(currentItem.config.contrast * 100).toInt()}%",
                                value = currentItem.config.contrast,
                                range = 0.6f..2.2f,
                                textPrimary = textPrimary,
                                accent = accent
                            ) { v -> updateCurrentConfig { it.copy(contrast = v) } }

                            CompactSliderRow(
                                label = "Text Sharpness",
                                valueText = "${(currentItem.config.sharpness * 100).toInt()}%",
                                value = currentItem.config.sharpness,
                                range = 0f..1f,
                                textPrimary = textPrimary,
                                accent = accent
                            ) { v -> updateCurrentConfig { it.copy(sharpness = v) } }
                        }
                        2 -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Drag the 4 blue corners on the photo to crop", color = textMuted, fontSize = 12.sp)
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = borderColor,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                        updateCurrentConfig { it.copy(cropLeft = 0f, cropTop = 0f, cropRight = 1f, cropBottom = 1f) }
                                    }
                                ) {
                                    Text("Reset Crop", color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                                }
                            }
                        }
                    }

                    // 4. Multi-Page Queue Strip (+ Camera, + Gallery, Reorder, Delete)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Add via Camera
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = accent.copy(alpha = 0.14f),
                            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).clickable { launchCamera() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = "Camera", tint = accent, modifier = Modifier.size(22.dp))
                            }
                        }
                        // Add via Gallery
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = borderColor,
                            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).clickable { galleryLauncher.launch("image/*") }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Gallery", tint = textPrimary, modifier = Modifier.size(22.dp))
                            }
                        }

                        items.forEachIndexed { idx, item ->
                            val isSel = idx == selectedIdx
                            Box(
                                modifier = Modifier
                                    .size(width = 48.dp, height = 56.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(if (isSel) 2.5.dp else 1.dp, if (isSel) accent else borderColor, RoundedCornerShape(8.dp))
                                    .clickable { selectedIdx = idx }
                            ) {
                                Image(
                                    bitmap = item.rawBitmap.asImageBitmap(),
                                    contentDescription = "Page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Text(
                                    text = "${idx + 1}",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .background(Color(0xAA000000), RoundedCornerShape(topStart = 4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }

                        // Reorder & Delete controls for active photo
                        if (items.size > 1) {
                            IconButton(
                                enabled = selectedIdx > 0,
                                onClick = {
                                    val list = items.toMutableList()
                                    val moved = list.removeAt(selectedIdx)
                                    list.add(selectedIdx - 1, moved)
                                    items = list
                                    selectedIdx--
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.ChevronLeft, contentDescription = "Move Left", tint = textPrimary)
                            }
                            IconButton(
                                enabled = selectedIdx < items.lastIndex,
                                onClick = {
                                    val list = items.toMutableList()
                                    val moved = list.removeAt(selectedIdx)
                                    list.add(selectedIdx + 1, moved)
                                    items = list
                                    selectedIdx++
                                },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Move Right", tint = textPrimary)
                            }
                        }
                        IconButton(
                            onClick = {
                                val removed = items[selectedIdx]
                                val next = items.toMutableList().apply { removeAt(selectedIdx) }
                                items = next
                                selectedIdx = selectedIdx.coerceAtMost((next.size - 1).coerceAtLeast(0))
                                if (!removed.rawBitmap.isRecycled) removed.rawBitmap.recycle()
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove Photo", tint = Color(0xFFDC2626))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    textPrimary: Color,
    accent: Color,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            Text(valueText, color = accent, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.height(30.dp))
    }
}

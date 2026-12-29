package com.inkflow.pdfnotes.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.inkflow.pdfnotes.canvas.InkCanvasView
import com.inkflow.pdfnotes.model.DocumentHistoryStack
import com.inkflow.pdfnotes.model.HistoryCommand
import com.inkflow.pdfnotes.model.PageEntry
import com.inkflow.pdfnotes.model.PageSize
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.ToolConfig
import com.inkflow.pdfnotes.model.ToolType
import com.inkflow.pdfnotes.model.VectorStroke
import com.inkflow.pdfnotes.pdf.PdfEngine
import com.inkflow.pdfnotes.storage.AppSettings
import com.inkflow.pdfnotes.storage.DocumentRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Per-Page Extra Notes Pad attached to Page X of any PDF or Note.
 * Supports multiple scrollable pages, auto-saving to permanent app storage,
 * and one-tap PDF export for printing.
 */
@Composable
fun ExtraNotesOverlay(
    docId: String,
    docTitle: String,
    parentPageNumber: Int,
    pageId: String,
    repo: DocumentRepository,
    pdfEngine: PdfEngine,
    appSettings: AppSettings,
    initialToolConfig: ToolConfig,
    onClose: (updatedExtraPageCount: Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val history = remember { DocumentHistoryStack() }

    var extraPageCount by remember { mutableIntStateOf(1) }
    var strokesByPage by remember { mutableStateOf<Map<Int, List<VectorStroke>>>(emptyMap()) }
    var template by remember { mutableStateOf(appSettings.defaultTemplate) }
    var toolConfig by remember { mutableStateOf(initialToolConfig) }
    var templateMenuOpen by remember { mutableStateOf(false) }
    var historyTick by remember { mutableIntStateOf(0) }
    var canvasRef by remember { mutableStateOf<InkCanvasView?>(null) }

    LaunchedEffect(docId, pageId) {
        val (count, loaded) = withContext(Dispatchers.IO) { repo.loadExtraNotes(docId, pageId) }
        extraPageCount = count
        strokesByPage = loaded
        canvasRef?.post { canvasRef?.fitWidthToScreen() }
    }

    fun persistAsync(count: Int = extraPageCount, map: Map<Int, List<VectorStroke>> = strokesByPage) {
        scope.launch(Dispatchers.IO) {
            repo.saveExtraNotes(docId, pageId, count, map)
        }
    }

    fun commitCommand(cmd: HistoryCommand) {
        val cur = strokesByPage[cmd.pageIndex].orEmpty()
        val next = strokesByPage.toMutableMap().apply { put(cmd.pageIndex, history.applyForward(cur, cmd)) }
        strokesByPage = next
        history.push(cmd)
        historyTick++
        persistAsync(extraPageCount, next)
    }

    fun undo() {
        if (history.undoStack.isEmpty()) return
        val cmd = history.undoStack.removeLast()
        val cur = strokesByPage[cmd.pageIndex].orEmpty()
        val next = strokesByPage.toMutableMap().apply { put(cmd.pageIndex, history.applyBackward(cur, cmd)) }
        strokesByPage = next
        history.redoStack.addLast(cmd)
        historyTick++
        persistAsync(extraPageCount, next)
    }

    fun redo() {
        if (history.redoStack.isEmpty()) return
        val cmd = history.redoStack.removeLast()
        val cur = strokesByPage[cmd.pageIndex].orEmpty()
        val next = strokesByPage.toMutableMap().apply { put(cmd.pageIndex, history.applyForward(cur, cmd)) }
        strokesByPage = next
        history.undoStack.addLast(cmd)
        historyTick++
        persistAsync(extraPageCount, next)
    }

    val exportExtraPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val snap = strokesByPage
            val count = extraPageCount
            val tpl = template
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    pdfEngine.exportExtraNotesPdf(uri, count, snap, tpl)
                }
                res.onSuccess {
                    Toast.makeText(context, "Extra Notes PDF saved (ready to print!)", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun closeAndReturn() {
        val totalHasStrokes = strokesByPage.values.any { it.isNotEmpty() }
        val reportedCount = if (totalHasStrokes || extraPageCount > 1) extraPageCount else 0
        persistAsync()
        onClose(reportedCount)
    }

    BackHandler { closeAndReturn() }

    val dark = appSettings.darkMode
    val surfaceColor = if (dark) Color(0xF01B1F28) else Color(0xF2FFFFFF)
    val borderColor = if (dark) Color(0x22FFFFFF) else Color(0x180F172A)
    val textColor = if (dark) Color(0xFFF1F5F9) else Color(0xFF14171F)
    val accent = Color(0xFF2563EB)

    val canUndo = remember(historyTick) { history.undoStack.isNotEmpty() }
    val canRedo = remember(historyTick) { history.redoStack.isNotEmpty() }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx -> InkCanvasView(ctx).also { canvasRef = it } },
            update = { view ->
                view.toolConfig = toolConfig
                view.alwaysVectorInk = appSettings.alwaysVectorInk
                view.showStylusHover = appSettings.showStylusHover
                view.pressureSensitivity = appSettings.pressureSensitivity
                view.stabilization = appSettings.stabilization
                view.lockHorizontalDrift = appSettings.lockHorizontalDrift
                view.darkMode = dark
                view.isPdfMode = false
                view.template = template
                view.pageEntries = List(extraPageCount) { i -> PageEntry(id = "ext_$i", template = template) }
                view.pageSizes = List(extraPageCount) { PageSize(595f, 842f) }
                view.strokesByPage = strokesByPage
                view.onCommitCommand = { commitCommand(it) }
                view.onTwoFingerTapUndo = { undo() }
                view.onThreeFingerTapRedo = { redo() }
                view.onStylusDoubleTapGesture = {
                    val next = if (toolConfig.activeTool == ToolType.ERASER) ToolType.FOUNTAIN else ToolType.ERASER
                    toolConfig = toolConfig.copy(activeTool = next)
                }
            }
        )

        // Header bar
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = surfaceColor,
                modifier = Modifier
                    .shadow(8.dp, RoundedCornerShape(16.dp))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                    IconButton(onClick = { closeAndReturn() }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to PDF", tint = textColor, modifier = Modifier.size(19.dp))
                    }
                    Text(
                        text = "Page $parentPageNumber · Extra Notes (${extraPageCount}p)",
                        color = textColor,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(end = 10.dp)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = surfaceColor,
                modifier = Modifier
                    .shadow(8.dp, RoundedCornerShape(16.dp))
                    .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)) {
                    IconButton(onClick = { undo() }, enabled = canUndo, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", tint = if (canUndo) textColor else textColor.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { redo() }, enabled = canRedo, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo", tint = if (canRedo) textColor else textColor.copy(alpha = 0.3f), modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = {
                            extraPageCount++
                            persistAsync(extraPageCount, strokesByPage)
                            canvasRef?.post { canvasRef?.scrollToPage(extraPageCount - 1) }
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add Extra Page", tint = accent, modifier = Modifier.size(19.dp))
                    }
                    Box {
                        IconButton(onClick = { templateMenuOpen = true }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.GridOn, contentDescription = "Template", tint = textColor, modifier = Modifier.size(17.dp))
                        }
                        DropdownMenu(expanded = templateMenuOpen, onDismissRequest = { templateMenuOpen = false }) {
                            PaperTemplate.entries.forEach { tpl ->
                                DropdownMenuItem(
                                    text = { Text(tpl.label) },
                                    onClick = { template = tpl; templateMenuOpen = false }
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { exportExtraPdfLauncher.launch("${docTitle}_Page${parentPageNumber}_Notes.pdf") },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.Print, contentDescription = "Export Printable PDF", tint = accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Compact Bottom Tool Pill
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = surfaceColor,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
                .shadow(10.dp, RoundedCornerShape(18.dp))
                .border(1.dp, borderColor, RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier.padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    ToolType.BALLPOINT to Icons.Rounded.Edit,
                    ToolType.FOUNTAIN to Icons.Rounded.Create,
                    ToolType.PENCIL to Icons.Rounded.Brush,
                    ToolType.HIGHLIGHTER to Icons.Rounded.BorderColor,
                    ToolType.ERASER to Icons.Rounded.AutoFixHigh,
                    ToolType.PAN to Icons.Rounded.PanTool
                ).forEach { (type, icon) ->
                    val selected = toolConfig.activeTool == type
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                            .clickable { toolConfig = toolConfig.copy(activeTool = type) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = type.name, tint = if (selected) accent else textColor, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
    }
}

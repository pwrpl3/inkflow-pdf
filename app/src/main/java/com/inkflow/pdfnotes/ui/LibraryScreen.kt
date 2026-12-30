package com.inkflow.pdfnotes.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkflow.pdfnotes.model.DocumentMeta
import com.inkflow.pdfnotes.model.FolderMeta
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val FOLDER_COLORS = listOf(
    0xFF2F5CE0.toInt(),
    0xFF2D8A68.toInt(),
    0xFFD97706.toInt(),
    0xFFD14B4B.toInt(),
    0xFF1F8EA3.toInt(),
    0xFF5D6270.toInt()
)

@Composable
fun LibraryScreen(
    documents: List<DocumentMeta>,
    folders: List<FolderMeta>,
    thumbnailProvider: (String) -> File,
    refreshKey: Int,
    darkMode: Boolean,
    onToggleDarkMode: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDocument: (DocumentMeta) -> Unit,
    onImportPdf: (folderId: String?) -> Unit,
    onPhotoToPdf: (folderId: String?) -> Unit,
    onCreateNote: (folderId: String?) -> Unit,
    onCreateFolder: (name: String, colorArgb: Int) -> Unit,
    onDeleteFolder: (FolderMeta) -> Unit,
    onMoveToFolder: (DocumentMeta, String?) -> Unit,
    onTogglePin: (DocumentMeta) -> Unit,
    onRenameDocument: (DocumentMeta, String) -> Unit,
    onDeleteDocument: (DocumentMeta) -> Unit,
    onExportBackupZip: () -> Unit,
    onImportBackupZip: () -> Unit
) {
    val palette = LocalInkFlowPalette.current

    var searchQuery by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var fabExpanded by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf("ALL") } // "ALL", "PINNED", or folderId
    var renameTarget by remember { mutableStateOf<DocumentMeta?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var moveTarget by remember { mutableStateOf<DocumentMeta?>(null) }
    var createFolderOpen by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var newFolderColor by remember { mutableIntStateOf(FOLDER_COLORS[0]) }

    val filteredDocs = remember(documents, searchQuery, selectedFilter) {
        documents.filter { doc ->
            val matchesFilter = when (selectedFilter) {
                "ALL" -> true
                "PINNED" -> doc.pinned
                else -> doc.folderId == selectedFilter
            }
            val matchesQuery = searchQuery.isBlank() || doc.title.contains(searchQuery.trim(), ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }

    val activeFolderId = if (selectedFilter != "ALL" && selectedFilter != "PINNED") selectedFilter else null
    val activeFilterTitle = when (selectedFilter) {
        "ALL" -> "Library"
        "PINNED" -> "Pinned"
        else -> folders.firstOrNull { it.id == selectedFilter }?.name ?: "Library"
    }

    val fabRotation by animateFloatAsState(
        targetValue = if (fabExpanded) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMedium),
        label = "fabRotate"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Editorial Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeFilterTitle,
                        color = palette.textPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${filteredDocs.size} ${if (filteredDocs.size == 1) "item" else "items"}",
                        color = palette.textMuted,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HeaderIconCircle(
                        icon = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "Search",
                        active = searchOpen,
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        }
                    )
                    HeaderIconCircle(
                        icon = if (darkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Toggle Theme",
                        active = false,
                        onClick = onToggleDarkMode
                    )
                    HeaderIconCircle(
                        icon = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        active = false,
                        onClick = onOpenSettings
                    )
                }
            }

            // Spring-animated Search Bar
            AnimatedVisibility(
                visible = searchOpen,
                enter = expandVertically(InkFlowMotion.snappySpring()) + fadeIn(tween(180)),
                exit = shrinkVertically(InkFlowMotion.snappySpring()) + fadeOut(tween(140))
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search PDFs and notebooks…", fontSize = 13.5.sp, color = palette.textMuted) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = palette.textMuted, modifier = Modifier.size(17.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.surface,
                        unfocusedContainerColor = palette.surface,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                )
            }

            // Folder filter strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChipPill(
                    label = "All",
                    selected = selectedFilter == "ALL",
                    dotColor = null,
                    onClick = { selectedFilter = "ALL" }
                )
                FilterChipPill(
                    label = "Pinned",
                    selected = selectedFilter == "PINNED",
                    dotColor = palette.warmAccent,
                    onClick = { selectedFilter = "PINNED" }
                )
                folders.forEach { folder ->
                    FilterChipPill(
                        label = folder.name,
                        selected = selectedFilter == folder.id,
                        dotColor = Color(folder.colorArgb),
                        onClick = { selectedFilter = folder.id }
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .border(1.dp, palette.borderStrong, RoundedCornerShape(9.dp))
                        .bounceClick { createFolderOpen = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(14.dp))
                        Text("New Folder", color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            if (filteredDocs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 36.dp, vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.border, RoundedCornerShape(22.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Description,
                                contentDescription = null,
                                tint = palette.textMuted.copy(alpha = 0.65f),
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching files" else "Your desk is clear",
                            color = palette.textPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                "Try a different keyword or switch folder filters."
                            } else {
                                "Tap + to import a PDF, scan pages from photos, or start a new notebook."
                            },
                            color = palette.textMuted,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredDocs, key = { it.id }) { doc ->
                        val folder = folders.firstOrNull { it.id == doc.folderId }
                        DocumentPreviewCard(
                            modifier = Modifier.animateItem(
                                placementSpec = spring(
                                    dampingRatio = 0.82f,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ),
                            doc = doc,
                            folder = folder,
                            thumbFile = thumbnailProvider(doc.id),
                            refreshKey = refreshKey,
                            onClick = { onOpenDocument(doc) },
                            onTogglePin = { onTogglePin(doc) },
                            onMoveToFolder = { moveTarget = doc },
                            onRename = {
                                renameTarget = doc
                                renameDraft = doc.title
                            },
                            onDelete = { onDeleteDocument(doc) }
                        )
                    }
                }
            }
        }

        // Dimmed Scrim when Speed-Dial FAB is expanded
        AnimatedVisibility(
            visible = fabExpanded,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (darkMode) 0.52f else 0.24f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { fabExpanded = false }
            )
        }

        // Single Sleek Expandable Speed-Dial FAB
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 20.dp, bottom = 20.dp)
        ) {
            AnimatedVisibility(
                visible = fabExpanded,
                enter = fadeIn(tween(180)) +
                    slideInVertically(InkFlowMotion.snappySpring()) { it / 2 } +
                    scaleIn(InkFlowMotion.snappySpring(), initialScale = 0.88f),
                exit = fadeOut(tween(130)) +
                    slideOutVertically(tween(140)) { it / 3 } +
                    scaleOut(tween(130), targetScale = 0.9f)
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SpeedDialActionPill(
                        label = "New Notebook",
                        icon = Icons.AutoMirrored.Rounded.NoteAdd,
                        iconTint = palette.textPrimary,
                        iconBg = palette.surfaceSubtle,
                        onClick = {
                            fabExpanded = false
                            onCreateNote(activeFolderId)
                        }
                    )
                    SpeedDialActionPill(
                        label = "Scan Photos to PDF",
                        icon = Icons.Rounded.CameraAlt,
                        iconTint = Color(0xFF1F8A65),
                        iconBg = Color(0xFF1F8A65).copy(alpha = 0.14f),
                        onClick = {
                            fabExpanded = false
                            onPhotoToPdf(activeFolderId)
                        }
                    )
                    SpeedDialActionPill(
                        label = "Import PDF",
                        icon = Icons.Rounded.FolderOpen,
                        iconTint = palette.accent,
                        iconBg = palette.accentSoft,
                        onClick = {
                            fabExpanded = false
                            onImportPdf(activeFolderId)
                        }
                    )
                }
            }

            // Primary + FAB
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (darkMode) palette.accent else palette.textPrimary,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .size(56.dp)
                    .bounceClick(pressedScale = 0.90f) { fabExpanded = !fabExpanded }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = if (fabExpanded) "Close menu" else "Create or import",
                        tint = Color.White,
                        modifier = Modifier
                            .size(26.dp)
                            .rotate(fabRotation)
                    )
                }
            }
        }
    }

    // Rename Dialog
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Document", fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    label = { Text("Title") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameDocument(target, renameDraft)
                    renameTarget = null
                }) { Text("Save", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    // Create Folder Dialog
    if (createFolderOpen) {
        AlertDialog(
            onDismissRequest = { createFolderOpen = false },
            title = { Text("New Folder", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        label = { Text("Folder name") }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FOLDER_COLORS.forEach { c ->
                            val isSelected = newFolderColor == c
                            val scale by animateFloatAsState(
                                targetValue = if (isSelected) 1.15f else 1f,
                                animationSpec = InkFlowMotion.bouncySpring(),
                                label = "fldColorScale"
                            )
                            Box(
                                modifier = Modifier
                                    .size((26 * scale).dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .border(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) palette.textPrimary else palette.border,
                                        shape = CircleShape
                                    )
                                    .clickable { newFolderColor = c }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newFolderName.isNotBlank()) {
                        onCreateFolder(newFolderName, newFolderColor)
                        newFolderName = ""
                        createFolderOpen = false
                    }
                }) { Text("Create", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { createFolderOpen = false }) { Text("Cancel") }
            }
        )
    }

    // Move to Folder Dialog
    moveTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("Move to Folder", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "None (Unfiled)",
                        fontSize = 14.sp,
                        fontWeight = if (target.folderId == null) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (target.folderId == null) palette.accent else palette.textPrimary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (target.folderId == null) palette.accentSoft else Color.Transparent)
                            .clickable {
                                onMoveToFolder(target, null)
                                moveTarget = null
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                    folders.forEach { fld ->
                        val isCurrent = target.folderId == fld.id
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isCurrent) palette.accentSoft else Color.Transparent)
                                .clickable {
                                    onMoveToFolder(target, fld.id)
                                    moveTarget = null
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(Color(fld.colorArgb))
                            )
                            Text(
                                text = fld.name,
                                fontSize = 14.sp,
                                color = if (isCurrent) palette.accent else palette.textPrimary,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { moveTarget = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun HeaderIconCircle(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalInkFlowPalette.current
    val bg by animateColorAsState(
        targetValue = if (active) palette.accentSoft else palette.surface,
        animationSpec = tween(180),
        label = "hdrBg"
    )
    val tint by animateColorAsState(
        targetValue = if (active) palette.accent else palette.textPrimary,
        animationSpec = tween(180),
        label = "hdrTint"
    )
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, if (active) palette.accent.copy(alpha = 0.35f) else palette.border, RoundedCornerShape(10.dp))
            .bounceClick(pressedScale = 0.90f, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun SpeedDialActionPill(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    iconBg: Color,
    onClick: () -> Unit
) {
    val palette = LocalInkFlowPalette.current
    Surface(
        shape = RoundedCornerShape(11.dp),
        color = palette.surfaceElevated,
        shadowElevation = 8.dp,
        modifier = Modifier
            .border(1.dp, palette.border, RoundedCornerShape(11.dp))
            .bounceClick(pressedScale = 0.94f, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Text(
                text = label,
                color = palette.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    dotColor: Color?,
    onClick: () -> Unit
) {
    val palette = LocalInkFlowPalette.current
    val bg by animateColorAsState(
        targetValue = if (selected) (if (palette.isDark) palette.accent else palette.textPrimary) else palette.surface,
        animationSpec = tween(200),
        label = "chipBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) Color.White else palette.textSecondary,
        animationSpec = tween(200),
        label = "chipText"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.Transparent else palette.border,
        animationSpec = tween(200),
        label = "chipBorder"
    )

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(9.dp))
            .bounceClick(pressedScale = 0.94f, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (selected) Color.White.copy(alpha = 0.9f) else dotColor)
                )
            }
            Text(
                text = label,
                color = textColor,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun DocumentPreviewCard(
    modifier: Modifier = Modifier,
    doc: DocumentMeta,
    folder: FolderMeta?,
    thumbFile: File,
    refreshKey: Int,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveToFolder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalInkFlowPalette.current
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbBitmap = remember(doc.id, doc.updatedAt, refreshKey) {
        if (thumbFile.exists()) {
            runCatching { BitmapFactory.decodeFile(thumbFile.absolutePath)?.asImageBitmap() }.getOrNull()
        } else null
    }

    val dateStr = remember(doc.updatedAt) {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(doc.updatedAt))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .bounceClick(pressedScale = 0.965f, onClick = onClick)
    ) {
        // Tactile Paper Sheet Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.75f)
                .shadow(
                    elevation = if (palette.isDark) 6.dp else 8.dp,
                    shape = RoundedCornerShape(14.dp),
                    ambientColor = Color.Black.copy(alpha = 0.14f),
                    spotColor = Color.Black.copy(alpha = 0.18f)
                )
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFFFCFBF8))
                .border(0.75.dp, palette.border, RoundedCornerShape(14.dp))
        ) {
            if (thumbBitmap != null) {
                Image(
                    bitmap = thumbBitmap,
                    contentDescription = doc.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Subtle bottom depth vignette so white paper corners feel grounded
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.10f))
                        )
                    )
            )

            // Understated frosted page count badge at bottom-right
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xCC17181C))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (doc.isPdf) "PDF · ${doc.pageCount}p" else "${doc.pageCount}p",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.2.sp
                )
            }

            // Animated Pin Badge
            androidx.compose.animation.AnimatedVisibility(
                visible = doc.pinned,
                enter = scaleIn(InkFlowMotion.bouncySpring()) + fadeIn(),
                exit = scaleOut(tween(120)) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(palette.warmAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = "Pinned",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        // Clean editorial caption row below the paper sheet (GoodNotes / Samsung Notes style)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 0.dp, top = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.title,
                    color = palette.textPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    letterSpacing = (-0.15).sp
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (folder != null) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(Color(folder.colorArgb))
                        )
                        Text(
                            text = "${folder.name} · $dateStr",
                            color = palette.textMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = dateStr,
                            color = palette.textMuted,
                            fontSize = 11.5.sp,
                            maxLines = 1
                        )
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Rounded.MoreHoriz,
                        contentDescription = "Options",
                        tint = palette.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(if (doc.pinned) "Unpin" else "Pin to top") },
                        onClick = {
                            menuExpanded = false
                            onTogglePin()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Move to Folder") },
                        onClick = {
                            menuExpanded = false
                            onMoveToFolder()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = palette.danger) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

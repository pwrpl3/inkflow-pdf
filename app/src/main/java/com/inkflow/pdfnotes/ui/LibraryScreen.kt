package com.inkflow.pdfnotes.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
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
    0xFF2563EB.toInt(),
    0xFF059669.toInt(),
    0xFFD97706.toInt(),
    0xFFDC2626.toInt(),
    0xFF0891B2.toInt(),
    0xFF52525B.toInt()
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
    val bg = if (darkMode) Color(0xFF0E1014) else Color(0xFFF3F4F7)
    val cardBg = if (darkMode) Color(0xFF171A22) else Color(0xFFFFFFFF)
    val borderColor = if (darkMode) Color(0x1FFFFFFF) else Color(0x160F172A)
    val textPrimary = if (darkMode) Color(0xFFF1F5F9) else Color(0xFF14171F)
    val textMuted = if (darkMode) Color(0xFF8B95A7) else Color(0xFF647084)
    val accent = Color(0xFF2563EB)

    var searchQuery by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "InkFlow Library",
                        color = textPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp
                    )
                    Text(
                        text = "${filteredDocs.size} ${if (filteredDocs.size == 1) "document" else "documents"}",
                        color = textMuted,
                        fontSize = 12.sp
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    }) {
                        Icon(
                            if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = textPrimary
                        )
                    }
                    IconButton(onClick = onExportBackupZip) {
                        Icon(Icons.Rounded.Archive, contentDescription = "Backup Library (.zip)", tint = textPrimary)
                    }
                    IconButton(onClick = onImportBackupZip) {
                        Icon(Icons.Rounded.Unarchive, contentDescription = "Restore Backup (.zip)", tint = textPrimary)
                    }
                    IconButton(onClick = onToggleDarkMode) {
                        Icon(
                            if (darkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Toggle Theme",
                            tint = textPrimary
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = textPrimary
                        )
                    }
                }
            }

            // Search bar
            if (searchOpen) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search PDFs and notes...", fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            // Folder filter strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterPill(
                    label = "All",
                    selected = selectedFilter == "ALL",
                    dotColor = null,
                    cardBg = cardBg,
                    borderColor = borderColor,
                    textPrimary = textPrimary,
                    accent = accent,
                    onClick = { selectedFilter = "ALL" }
                )
                FilterPill(
                    label = "Pinned",
                    selected = selectedFilter == "PINNED",
                    dotColor = Color(0xFFD97706),
                    cardBg = cardBg,
                    borderColor = borderColor,
                    textPrimary = textPrimary,
                    accent = accent,
                    onClick = { selectedFilter = "PINNED" }
                )
                folders.forEach { folder ->
                    FilterPill(
                        label = folder.name,
                        selected = selectedFilter == folder.id,
                        dotColor = Color(folder.colorArgb),
                        cardBg = cardBg,
                        borderColor = borderColor,
                        textPrimary = textPrimary,
                        accent = accent,
                        onClick = { selectedFilter = folder.id }
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .border(1.dp, borderColor, RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { createFolderOpen = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = textMuted, modifier = Modifier.size(14.dp))
                        Text("Folder", color = textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            if (filteredDocs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Description,
                            contentDescription = null,
                            tint = textMuted.copy(alpha = 0.5f),
                            modifier = Modifier.size(52.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) "No matching documents" else "No PDFs or Notes Here",
                            color = textPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Import a PDF to annotate page by page, or start a fresh notebook. Everything auto-saves with live previews.",
                            color = textMuted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 158.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredDocs, key = { it.id }) { doc ->
                        val folderName = folders.firstOrNull { it.id == doc.folderId }?.name
                        DocumentPreviewCard(
                            doc = doc,
                            folderName = folderName,
                            thumbFile = thumbnailProvider(doc.id),
                            refreshKey = refreshKey,
                            cardBg = cardBg,
                            borderColor = borderColor,
                            textPrimary = textPrimary,
                            textMuted = textMuted,
                            accent = accent,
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

        // Bottom-right floating actions
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExtendedFloatingActionButton(
                onClick = { onCreateNote(activeFolderId) },
                containerColor = cardBg,
                contentColor = textPrimary,
                shape = RoundedCornerShape(14.dp),
                icon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("Note", fontWeight = FontWeight.SemiBold, fontSize = 12.sp) }
            )
            ExtendedFloatingActionButton(
                onClick = { onPhotoToPdf(activeFolderId) },
                containerColor = Color(0xFF059669),
                contentColor = Color.White,
                shape = RoundedCornerShape(14.dp),
                icon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("Photo PDF", fontWeight = FontWeight.SemiBold, fontSize = 12.sp) }
            )
            ExtendedFloatingActionButton(
                onClick = { onImportPdf(activeFolderId) },
                containerColor = accent,
                contentColor = Color.White,
                shape = RoundedCornerShape(14.dp),
                icon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp)) },
                text = { Text("PDF", fontWeight = FontWeight.SemiBold, fontSize = 12.sp) }
            )
        }
    }

    // Rename Dialog
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text("Title") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameDocument(target, renameDraft)
                    renameTarget = null
                }) { Text("Save") }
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
            title = { Text("New Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newFolderName,
                        onValueChange = { newFolderName = it },
                        singleLine = true,
                        label = { Text("Folder name") }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FOLDER_COLORS.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .border(
                                        width = if (newFolderColor == c) 2.5.dp else 1.dp,
                                        color = if (newFolderColor == c) textPrimary else borderColor,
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
                }) { Text("Create") }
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
            title = { Text("Move to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "None (Unfiled)",
                        fontSize = 14.sp,
                        fontWeight = if (target.folderId == null) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                onMoveToFolder(target, null)
                                moveTarget = null
                            }
                            .padding(10.dp)
                    )
                    folders.forEach { fld ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    onMoveToFolder(target, fld.id)
                                    moveTarget = null
                                }
                                .padding(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color(fld.colorArgb))
                            )
                            Text(
                                text = fld.name,
                                fontSize = 14.sp,
                                fontWeight = if (target.folderId == fld.id) FontWeight.Bold else FontWeight.Normal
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
private fun FilterPill(
    label: String,
    selected: Boolean,
    dotColor: Color?,
    cardBg: Color,
    borderColor: Color,
    textPrimary: Color,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else cardBg,
        modifier = Modifier
            .border(1.dp, if (selected) accent else borderColor, RoundedCornerShape(999.dp))
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Text(
                text = label,
                color = if (selected) accent else textPrimary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            )
        }
    }
}

@Composable
private fun DocumentPreviewCard(
    doc: DocumentMeta,
    folderName: String?,
    thumbFile: File,
    refreshKey: Int,
    cardBg: Color,
    borderColor: Color,
    textPrimary: Color,
    textMuted: Color,
    accent: Color,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveToFolder: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbBitmap = remember(doc.id, doc.updatedAt, refreshKey) {
        if (thumbFile.exists()) {
            runCatching { BitmapFactory.decodeFile(thumbFile.absolutePath)?.asImageBitmap() }.getOrNull()
        } else null
    }

    val dateStr = remember(doc.updatedAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(doc.updatedAt))
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, RoundedCornerShape(16.dp))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.76f)
                    .background(Color(0xFFFCFBF9))
            ) {
                if (thumbBitmap != null) {
                    Image(
                        bitmap = thumbBitmap,
                        contentDescription = doc.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (doc.isPdf) accent else Color(0xFF18181B),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = if (doc.isPdf) "PDF · ${doc.pageCount}p" else "NOTE · ${doc.pageCount}p",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }

                if (doc.pinned) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFD97706),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(22.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.PushPin,
                                contentDescription = "Pinned",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.title,
                        color = textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (folderName != null) "$folderName · $dateStr" else dateStr,
                        color = textMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Options",
                            tint = textMuted,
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
                            text = { Text("Delete", color = Color(0xFFDC2626)) },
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
}

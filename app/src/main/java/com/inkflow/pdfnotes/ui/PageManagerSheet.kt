package com.inkflow.pdfnotes.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkflow.pdfnotes.model.PageEntry
import com.inkflow.pdfnotes.model.PdfOutlineItem
import com.inkflow.pdfnotes.pdf.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen Page Manager, Smart Bookmarks & PDF Table of Contents overlay:
 * - All Pages grid (jump, insert blank, rotate 90°, reorder, delete, star)
 * - Smart Bookmarks with custom titles (e.g., "Ch. 4 Formulas", "Exam Review")
 * - Embedded PDF Table of Contents (/Outlines) chapter navigation
 */
@Composable
fun PageManagerOverlay(
    pages: List<PageEntry>,
    currentPageIndex: Int,
    outlineItems: List<PdfOutlineItem>,
    pdfEngine: PdfEngine,
    darkMode: Boolean,
    onJumpToPage: (Int) -> Unit,
    onToggleBookmark: (Int) -> Unit,
    onUpdateBookmarkTitle: (Int, String?) -> Unit,
    onInsertBlankAfter: (Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onMovePage: (from: Int, to: Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) } // 0=All, 1=Bookmarks, 2=Outline
    var editingBookmarkPage by remember { mutableStateOf<Int?>(null) }
    var bookmarkTitleDraft by remember { mutableStateOf("") }

    val palette = LocalInkFlowPalette.current
    val bg = palette.background.copy(alpha = 0.97f)
    val cardBg = palette.surface
    val borderColor = palette.border
    val textPrimary = palette.textPrimary
    val textMuted = palette.textMuted
    val accent = palette.accent

    val bookmarkedCount = remember(pages) { pages.count { it.bookmarked } }
    val displayedIndices = remember(pages, activeTab) {
        if (activeTab == 1) pages.indices.filter { pages[it].bookmarked } else pages.indices.toList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pages & Outline", color = textPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("(${pages.size})", color = textMuted, fontSize = 14.sp)
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = textPrimary)
            }
        }

        // Tabs: All Pages | ★ Bookmarks | Contents (TOC)
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val tabs = listOf(
                0 to "All Pages",
                1 to "★ Bookmarks ($bookmarkedCount)",
                2 to if (outlineItems.isNotEmpty()) "Contents (${outlineItems.size})" else "Contents"
            )
            tabs.forEach { (idx, label) ->
                val selected = activeTab == idx
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) accent.copy(alpha = 0.16f) else cardBg,
                    modifier = Modifier
                        .border(1.dp, if (selected) accent else borderColor, RoundedCornerShape(9.dp))
                        .clip(RoundedCornerShape(9.dp))
                        .clickable { activeTab = idx }
                ) {
                    Text(
                        text = label,
                        color = if (selected) accent else textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (activeTab == 2) {
            // PDF Table of Contents (/Outlines)
            if (outlineItems.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "This PDF does not include an embedded Table of Contents.\nYou can add named ★ Bookmarks on any page instead.",
                        color = textMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(outlineItems) { item ->
                        // Map original PDF source page index to current PageEntry index (accounts for inserted pages)
                        val targetDisplayIdx = pages.indexOfFirst { it.sourcePdfPageIndex == item.pageIndex }
                            .takeIf { it >= 0 } ?: item.pageIndex.coerceIn(0, pages.lastIndex)
                        val isCurrent = targetDisplayIdx == currentPageIndex
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCurrent) palette.accentSoft else cardBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = (item.level * 16).dp)
                                .border(1.dp, if (isCurrent) accent else borderColor, RoundedCornerShape(10.dp))
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onJumpToPage(targetDisplayIdx) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.title,
                                    color = if (isCurrent) accent else textPrimary,
                                    fontSize = if (item.level == 0) 13.5.sp else 12.5.sp,
                                    fontWeight = if (item.level == 0) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 10.dp)
                                )
                                Text(
                                    text = "p. ${targetDisplayIdx + 1}",
                                    color = if (isCurrent) accent else textMuted,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        } else if (displayedIndices.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No bookmarked pages yet. Tap ★ on any page to bookmark it.", color = textMuted, fontSize = 13.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                contentPadding = PaddingValues(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(displayedIndices.size) { pos ->
                    val pageIdx = displayedIndices[pos]
                    val entry = pages[pageIdx]
                    var thumb by remember(entry.id, entry.sourcePdfPageIndex) { mutableStateOf<Bitmap?>(null) }

                    LaunchedEffect(entry.sourcePdfPageIndex) {
                        val src = entry.sourcePdfPageIndex
                        if (src != null) {
                            thumb = withContext(Dispatchers.IO) { pdfEngine.renderThumbnail(src) }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cardBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (pageIdx == currentPageIndex) 2.dp else 1.dp,
                                color = if (pageIdx == currentPageIndex) accent else borderColor,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onJumpToPage(pageIdx) }
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(0.76f)
                                    .background(Color(0xFFFCFBF9)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumb != null && !thumb!!.isRecycled) {
                                    Image(
                                        bitmap = thumb!!.asImageBitmap(),
                                        contentDescription = "Page ${pageIdx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = when {
                                            entry.imagePageFileName != null -> "Photo Page"
                                            entry.sourcePdfPageIndex == null -> "${entry.template.label}\nNote Page"
                                            else -> "Page ${pageIdx + 1}"
                                        },
                                        color = Color(0xFF647084),
                                        fontSize = 11.sp
                                    )
                                }

                                // Page number badge
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (pageIdx == currentPageIndex) accent else Color(0xCC18181B),
                                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                                ) {
                                    Text(
                                        text = "${pageIdx + 1}",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }

                                // Bookmark star toggle
                                IconButton(
                                    onClick = { onToggleBookmark(pageIdx) },
                                    modifier = Modifier.align(Alignment.TopEnd).size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = if (entry.bookmarked) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "Bookmark",
                                        tint = if (entry.bookmarked) palette.warmAccent else Color(0xFF647084),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Custom Smart Bookmark title row when bookmarked
                            if (entry.bookmarked) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(palette.warmAccent.copy(alpha = 0.10f))
                                        .clickable {
                                            editingBookmarkPage = pageIdx
                                            bookmarkTitleDraft = entry.bookmarkTitle.orEmpty()
                                        }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = entry.bookmarkTitle?.takeIf { it.isNotBlank() } ?: "Add bookmark title…",
                                        color = if (entry.bookmarkTitle.isNullOrBlank()) textMuted else textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = if (entry.bookmarkTitle.isNullOrBlank()) FontWeight.Normal else FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Rounded.Edit, contentDescription = "Name bookmark", tint = palette.warmAccent, modifier = Modifier.size(13.dp))
                                }
                            }

                            // Compact page actions row
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { onInsertBlankAfter(pageIdx) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Insert blank after", tint = accent, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onRotatePage(pageIdx) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate 90°", tint = textPrimary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    enabled = pageIdx > 0,
                                    onClick = { onMovePage(pageIdx, pageIdx - 1) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowUpward,
                                        contentDescription = "Move Up",
                                        tint = if (pageIdx > 0) textPrimary else textMuted.copy(alpha = 0.3f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                IconButton(
                                    enabled = pageIdx < pages.lastIndex,
                                    onClick = { onMovePage(pageIdx, pageIdx + 1) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowDownward,
                                        contentDescription = "Move Down",
                                        tint = if (pageIdx < pages.lastIndex) textPrimary else textMuted.copy(alpha = 0.3f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                if (pages.size > 1) {
                                    IconButton(onClick = { onDeletePage(pageIdx) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Page", tint = palette.danger, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingBookmarkPage?.let { targetIdx ->
        AlertDialog(
            onDismissRequest = { editingBookmarkPage = null },
            title = { Text("Bookmark Title (Page ${targetIdx + 1})", fontWeight = FontWeight.SemiBold) },
            text = {
                OutlinedTextField(
                    value = bookmarkTitleDraft,
                    onValueChange = { bookmarkTitleDraft = it },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    placeholder = { Text("e.g., Chapter 4 Formulas") },
                    label = { Text("Title") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateBookmarkTitle(targetIdx, bookmarkTitleDraft.trim().ifEmpty { null })
                    editingBookmarkPage = null
                }) { Text("Save", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { editingBookmarkPage = null }) { Text("Cancel") }
            }
        )
    }
}

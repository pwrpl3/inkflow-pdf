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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inkflow.pdfnotes.model.PageEntry
import com.inkflow.pdfnotes.pdf.PdfEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Full-screen Page Manager & Bookmarks overlay:
 * - Filter All Pages vs ★ Bookmarked Study Pages
 * - Insert blank note pages between PDF pages
 * - Rotate pages 90°, Move Up / Down to reorder, Delete page, Star/Bookmark page
 */
@Composable
fun PageManagerOverlay(
    pages: List<PageEntry>,
    currentPageIndex: Int,
    pdfEngine: PdfEngine,
    darkMode: Boolean,
    onJumpToPage: (Int) -> Unit,
    onToggleBookmark: (Int) -> Unit,
    onInsertBlankAfter: (Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onMovePage: (from: Int, to: Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onClose: () -> Unit
) {
    var bookmarksOnly by remember { mutableStateOf(false) }

    val bg = if (darkMode) Color(0xF80E1014) else Color(0xF8F3F4F7)
    val cardBg = if (darkMode) Color(0xFF171A22) else Color.White
    val borderColor = if (darkMode) Color(0x22FFFFFF) else Color(0x180F172A)
    val textPrimary = if (darkMode) Color(0xFFF1F5F9) else Color(0xFF14171F)
    val textMuted = if (darkMode) Color(0xFF8B95A7) else Color(0xFF647084)
    val accent = Color(0xFF2563EB)

    val displayedIndices = remember(pages, bookmarksOnly) {
        pages.indices.filter { !bookmarksOnly || pages[it].bookmarked }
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pages & Bookmarks", color = textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("(${pages.size})", color = textMuted, fontSize = 14.sp)
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = textPrimary)
            }
        }

        // All vs Bookmarks toggle pills
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(false to "All Pages", true to "★ Bookmarks (${pages.count { it.bookmarked }})").forEach { (isBm, label) ->
                val selected = bookmarksOnly == isBm
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (selected) accent.copy(alpha = 0.16f) else cardBg,
                    modifier = Modifier
                        .border(1.dp, if (selected) accent else borderColor, RoundedCornerShape(999.dp))
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { bookmarksOnly = isBm }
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

        if (displayedIndices.isEmpty()) {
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
                        shape = RoundedCornerShape(14.dp),
                        color = cardBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (pageIdx == currentPageIndex) 2.dp else 1.dp,
                                color = if (pageIdx == currentPageIndex) accent else borderColor,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clip(RoundedCornerShape(14.dp))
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
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb!!.asImageBitmap(),
                                        contentDescription = "Page ${pageIdx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Text(
                                        text = entry.template.label,
                                        color = Color(0xFF647084),
                                        fontSize = 12.sp
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (entry.sourcePdfPageIndex != null) accent else Color(0xFF18181B),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(6.dp)
                                ) {
                                    Text(
                                        text = "P${pageIdx + 1}" + if (entry.rotationDeg != 0) " · ${entry.rotationDeg}°" else "",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }

                                IconButton(
                                    onClick = { onToggleBookmark(pageIdx) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(30.dp)
                                ) {
                                    Icon(
                                        if (entry.bookmarked) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "Bookmark",
                                        tint = if (entry.bookmarked) Color(0xFFD97706) else Color(0xFF647084),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Action strip: Insert blank, Rotate, Up, Down, Delete
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                IconButton(onClick = { onInsertBlankAfter(pageIdx) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Insert Blank After", tint = accent, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { onRotatePage(pageIdx) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Rounded.RotateRight, contentDescription = "Rotate 90°", tint = textPrimary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(
                                    enabled = pageIdx > 0,
                                    onClick = { onMovePage(pageIdx, pageIdx - 1) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move Up", tint = if (pageIdx > 0) textPrimary else textMuted.copy(alpha = 0.3f), modifier = Modifier.size(15.dp))
                                }
                                IconButton(
                                    enabled = pageIdx < pages.lastIndex,
                                    onClick = { onMovePage(pageIdx, pageIdx + 1) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move Down", tint = if (pageIdx < pages.lastIndex) textPrimary else textMuted.copy(alpha = 0.3f), modifier = Modifier.size(15.dp))
                                }
                                IconButton(
                                    enabled = pages.size > 1,
                                    onClick = { onDeletePage(pageIdx) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = if (pages.size > 1) Color(0xFFDC2626) else textMuted.copy(alpha = 0.25f), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

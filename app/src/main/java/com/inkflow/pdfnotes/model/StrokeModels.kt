package com.inkflow.pdfnotes.model

import android.graphics.Color
import android.graphics.RectF
import java.util.UUID
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

enum class BrushType {
    BALLPOINT,
    FOUNTAIN,
    PENCIL,
    HIGHLIGHTER
}

enum class ToolType {
    BALLPOINT,
    FOUNTAIN,
    PENCIL,
    HIGHLIGHTER,
    ERASER,
    LASSO,
    PAN
}

enum class EraserMode {
    STROKE,
    AREA
}

enum class StylusButtonAction(val label: String) {
    ERASER("Eraser"),
    LASSO("Lasso"),
    HIGHLIGHTER("Highlighter"),
    UNDO("Undo")
}

enum class LayoutMode(val label: String) {
    VERTICAL("Vertical"),
    HORIZONTAL("Horizontal"),
    TWO_PAGE_SPREAD("2-Page")
}

enum class PdfFilterMode(val label: String) {
    NORMAL("Original"),
    SEPIA("Sepia"),
    NIGHT("Night")
}

enum class PaperTemplate(val label: String) {
    BLANK("Blank"),
    LINED("Lined"),
    GRID("Grid"),
    DOTTED("Dotted"),
    CORNELL("Cornell")
}

enum class DockEdge {
    BOTTOM,
    TOP,
    LEFT,
    RIGHT
}

data class FolderMeta(
    val id: String,
    val name: String,
    val colorArgb: Int = 0xFF2563EB.toInt()
)

/**
 * Represents a single page in a document (either backed by an original PDF page index
 * or an inserted blank/template note page). Supports rotation, reordering, bookmarking,
 * and attached per-page Extra Notes!
 */
data class PageEntry(
    val id: String = UUID.randomUUID().toString().take(8),
    /** Original 0-based page index inside source.pdf, or null for an inserted blank/photo page. */
    val sourcePdfPageIndex: Int? = null,
    /** Saved photo filename in documents/<docId>/pages/ when this page is an inserted photo page. */
    val imagePageFileName: String? = null,
    val rotationDeg: Int = 0, // 0, 90, 180, 270
    val template: PaperTemplate = PaperTemplate.DOTTED,
    val bookmarked: Boolean = false,
    val bookmarkTitle: String? = null,
    val extraNotePageCount: Int = 0
)

enum class LibrarySortMode(val label: String) {
    RECENT("Recent"),
    NAME("Name A–Z"),
    SIZE("Size")
}

data class PdfOutlineItem(
    val title: String,
    val pageIndex: Int,
    val level: Int = 0
)

enum class CanvasObjectType {
    TEXT_BOX,
    STICKY_NOTE,
    IMAGE
}

/**
 * Placed object on a page (Typed Text Box, Sticky Note, or Image) in page-local coordinates.
 */
data class CanvasObject(
    val id: String = UUID.randomUUID().toString().take(8),
    val type: CanvasObjectType,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float = 0f,
    val text: String = "",
    val colorArgb: Int = 0xFF18181B.toInt(),
    val bgColorArgb: Int = 0xFFFEF08A.toInt(), // Sticky note yellow
    val fontSizeSp: Float = 15f,
    val imageFileName: String? = null
)

data class DocumentMeta(
    val id: String,
    val title: String,
    val isPdf: Boolean,
    val pageCount: Int,
    val template: PaperTemplate = PaperTemplate.DOTTED,
    val folderId: String? = null,
    val pinned: Boolean = false,
    val lastPageIndex: Int = 0,
    val pages: List<PageEntry> = emptyList(),
    val tags: List<String> = emptyList(),
    val deletedAt: Long? = null,
    val fileSizeBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class PageSize(
    val width: Float,
    val height: Float
)

data class PenPreset(
    val id: String = UUID.randomUUID().toString(),
    val brush: BrushType,
    val colorArgb: Int,
    val width: Float,
    val opacity: Float
)

data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
    val tilt: Float = 0f,
    val timestampMs: Long = 0L
)

data class VectorStroke(
    val id: String = UUID.randomUUID().toString(),
    val brush: BrushType,
    val colorArgb: Int,
    val width: Float,
    val opacity: Float,
    val points: List<StrokePoint>,
    val bounds: RectF = computeBounds(points, width * 1.5f)
)

data class BrushConfig(
    val colorArgb: Int,
    val width: Float,
    val opacity: Float
)

data class ToolConfig(
    val activeTool: ToolType = ToolType.FOUNTAIN,
    val eraserMode: EraserMode = EraserMode.STROKE,
    val eraserRadius: Float = 24f,
    val palmRejection: Boolean = false,
    val holdToSnapShapes: Boolean = true,
    val stylusButtonAction: StylusButtonAction = StylusButtonAction.ERASER,
    val brushes: Map<BrushType, BrushConfig> = mapOf(
        BrushType.BALLPOINT to BrushConfig(0xFF18181B.toInt(), 2.8f, 1.0f),
        BrushType.FOUNTAIN to BrushConfig(0xFF18181B.toInt(), 4.0f, 1.0f),
        BrushType.PENCIL to BrushConfig(0xFF3F3F46.toInt(), 3.6f, 0.85f),
        BrushType.HIGHLIGHTER to BrushConfig(0xFFFACC15.toInt(), 24.0f, 0.36f)
    )
)

val DEFAULT_PEN_PRESETS = listOf(
    PenPreset("p_black", BrushType.FOUNTAIN, 0xFF18181B.toInt(), 3.8f, 1.0f),
    PenPreset("p_blue", BrushType.BALLPOINT, 0xFF2563EB.toInt(), 2.8f, 1.0f),
    PenPreset("p_red", BrushType.BALLPOINT, 0xFFDC2626.toInt(), 2.6f, 1.0f),
    PenPreset("p_hl_yellow", BrushType.HIGHLIGHTER, 0xFFFACC15.toInt(), 24.0f, 0.36f)
)

sealed class HistoryCommand {
    abstract val pageIndex: Int

    data class AddStroke(
        override val pageIndex: Int,
        val stroke: VectorStroke
    ) : HistoryCommand()

    data class AddStrokes(
        override val pageIndex: Int,
        val strokes: List<VectorStroke>
    ) : HistoryCommand()

    data class RemoveStrokes(
        override val pageIndex: Int,
        val strokes: List<VectorStroke>
    ) : HistoryCommand()

    data class ReplaceStrokes(
        override val pageIndex: Int,
        val removed: List<VectorStroke>,
        val added: List<VectorStroke>
    ) : HistoryCommand()

    data class ClearPage(
        override val pageIndex: Int,
        val previous: List<VectorStroke>
    ) : HistoryCommand()
}

class DocumentHistoryStack(private val maxDepth: Int = 100) {
    val undoStack = ArrayDeque<HistoryCommand>()
    val redoStack = ArrayDeque<HistoryCommand>()

    fun push(cmd: HistoryCommand) {
        undoStack.addLast(cmd)
        if (undoStack.size > maxDepth) undoStack.removeFirst()
        redoStack.clear()
    }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    fun applyForward(strokes: List<VectorStroke>, cmd: HistoryCommand): List<VectorStroke> {
        return when (cmd) {
            is HistoryCommand.AddStroke -> strokes + cmd.stroke
            is HistoryCommand.AddStrokes -> strokes + cmd.strokes
            is HistoryCommand.RemoveStrokes -> {
                val ids = cmd.strokes.map { it.id }.toSet()
                strokes.filterNot { it.id in ids }
            }
            is HistoryCommand.ReplaceStrokes -> {
                val removedIds = cmd.removed.map { it.id }.toSet()
                strokes.filterNot { it.id in removedIds } + cmd.added
            }
            is HistoryCommand.ClearPage -> emptyList()
        }
    }

    fun applyBackward(strokes: List<VectorStroke>, cmd: HistoryCommand): List<VectorStroke> {
        return when (cmd) {
            is HistoryCommand.AddStroke -> strokes.filterNot { it.id == cmd.stroke.id }
            is HistoryCommand.AddStrokes -> {
                val ids = cmd.strokes.map { it.id }.toSet()
                strokes.filterNot { it.id in ids }
            }
            is HistoryCommand.RemoveStrokes -> strokes + cmd.strokes
            is HistoryCommand.ReplaceStrokes -> {
                val addedIds = cmd.added.map { it.id }.toSet()
                strokes.filterNot { it.id in addedIds } + cmd.removed
            }
            is HistoryCommand.ClearPage -> cmd.previous
        }
    }
}

fun computeBounds(points: List<StrokePoint>, padding: Float): RectF {
    if (points.isEmpty()) return RectF()
    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    for (pt in points) {
        if (pt.x < minX) minX = pt.x
        if (pt.y < minY) minY = pt.y
        if (pt.x > maxX) maxX = pt.x
        if (pt.y > maxY) maxY = pt.y
    }
    return RectF(minX - padding, minY - padding, maxX + padding, maxY + padding)
}

fun pointToSegmentDistance(
    px: Float, py: Float,
    x1: Float, y1: Float,
    x2: Float, y2: Float
): Float {
    val dx = x2 - x1
    val dy = y2 - y1
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0f) return hypot(px - x1, py - y1)
    val t = max(0f, min(1f, ((px - x1) * dx + (py - y1) * dy) / lenSq))
    return hypot(px - (x1 + t * dx), py - (y1 + t * dy))
}

fun hitTestStroke(stroke: VectorStroke, x: Float, y: Float, radius: Float): Boolean {
    val pad = radius + stroke.width * 0.6f
    if (x < stroke.bounds.left - pad || x > stroke.bounds.right + pad ||
        y < stroke.bounds.top - pad || y > stroke.bounds.bottom + pad
    ) {
        return false
    }
    val pts = stroke.points
    if (pts.size == 1) return hypot(x - pts[0].x, y - pts[0].y) <= pad
    for (i in 1 until pts.size) {
        if (pointToSegmentDistance(x, y, pts[i - 1].x, pts[i - 1].y, pts[i].x, pts[i].y) <= pad) {
            return true
        }
    }
    return false
}

fun splitStrokeByAreaEraser(
    stroke: VectorStroke,
    cx: Float,
    cy: Float,
    radius: Float
): Pair<Boolean, List<VectorStroke>> {
    val pad = radius + stroke.width * 0.4f
    if (cx < stroke.bounds.left - pad || cx > stroke.bounds.right + pad ||
        cy < stroke.bounds.top - pad || cy > stroke.bounds.bottom + pad
    ) {
        return false to listOf(stroke)
    }
    val segments = mutableListOf<List<StrokePoint>>()
    var current = mutableListOf<StrokePoint>()
    var hit = false

    for (pt in stroke.points) {
        if (hypot(pt.x - cx, pt.y - cy) <= pad) {
            hit = true
            if (current.size >= 2) segments.add(current)
            current = mutableListOf()
        } else {
            current.add(pt)
        }
    }
    if (current.size >= 2) segments.add(current)

    if (!hit) return false to listOf(stroke)
    val replacements = segments.map { pts ->
        stroke.copy(
            id = UUID.randomUUID().toString(),
            points = pts,
            bounds = computeBounds(pts, stroke.width * 1.5f)
        )
    }
    return true to replacements
}

fun isPointInPolygon(x: Float, y: Float, polygon: List<StrokePoint>): Boolean {
    if (polygon.size < 3) return false
    var inside = false
    var j = polygon.lastIndex
    for (i in polygon.indices) {
        val xi = polygon[i].x
        val yi = polygon[i].y
        val xj = polygon[j].x
        val yj = polygon[j].y
        val intersect = ((yi > y) != (yj > y)) &&
            (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { it != 0f } ?: 0.0001f) + xi)
        if (intersect) inside = !inside
        j = i
    }
    return inside
}

fun transformStroke(
    stroke: VectorStroke,
    dx: Float,
    dy: Float,
    scaleX: Float = 1f,
    scaleY: Float = 1f,
    pivotX: Float = 0f,
    pivotY: Float = 0f
): VectorStroke {
    val newPts = stroke.points.map { pt ->
        pt.copy(
            x = pivotX + (pt.x - pivotX) * scaleX + dx,
            y = pivotY + (pt.y - pivotY) * scaleY + dy
        )
    }
    val avgScale = (scaleX + scaleY) * 0.5f
    val newW = (stroke.width * avgScale).coerceIn(0.8f, 64f)
    return stroke.copy(
        width = newW,
        points = newPts,
        bounds = computeBounds(newPts, newW * 1.5f)
    )
}

fun resolveInkColor(colorArgb: Int, invertForDarkPaper: Boolean): Int {
    if (!invertForDarkPaper) return colorArgb
    val hsv = FloatArray(3)
    Color.colorToHSV(colorArgb, hsv)
    val sat = hsv[1]
    val value = hsv[2]
    if (sat < 0.16f) {
        val invVal = max(0.12f, min(0.96f, 1.0f - value))
        return Color.HSVToColor(Color.alpha(colorArgb), floatArrayOf(hsv[0], sat, invVal))
    }
    if (value < 0.5f) {
        val lifted = min(0.92f, 1.0f - value * 0.55f)
        return Color.HSVToColor(Color.alpha(colorArgb), floatArrayOf(hsv[0], sat * 0.85f, lifted))
    }
    return colorArgb
}

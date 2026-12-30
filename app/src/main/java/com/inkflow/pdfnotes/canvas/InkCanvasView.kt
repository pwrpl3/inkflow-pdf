package com.inkflow.pdfnotes.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderNode
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.widget.OverScroller
import com.inkflow.pdfnotes.model.BrushType
import com.inkflow.pdfnotes.model.CanvasObject
import com.inkflow.pdfnotes.model.EraserMode
import com.inkflow.pdfnotes.model.HistoryCommand
import com.inkflow.pdfnotes.model.LayoutMode
import com.inkflow.pdfnotes.model.PageEntry
import com.inkflow.pdfnotes.model.PageSize
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.PdfFilterMode
import com.inkflow.pdfnotes.model.StrokePoint
import com.inkflow.pdfnotes.model.StylusButtonAction
import com.inkflow.pdfnotes.model.ToolConfig
import com.inkflow.pdfnotes.model.ToolType
import com.inkflow.pdfnotes.model.VectorStroke
import com.inkflow.pdfnotes.model.computeBounds
import com.inkflow.pdfnotes.model.hitTestStroke
import com.inkflow.pdfnotes.model.isPointInPolygon
import com.inkflow.pdfnotes.model.resolveInkColor
import com.inkflow.pdfnotes.model.splitStrokeByAreaEraser
import com.inkflow.pdfnotes.model.transformStroke
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private data class InkCacheEntry(
    val bitmap: Bitmap,
    val signature: Int
)

/**
 * Multi-page PDF & Note canvas supporting:
 * - Pure crisp vector rendering (zero post-stroke blur at any zoom up to 500%)
 * - Vertical, Horizontal, and 2-Page Spread layouts + Lock Horizontal Drift
 * - Mi Focus Pen Pro / S Pen: onGenericMotionEvent ACTION_BUTTON_PRESS, hover button edge
 *   detection, unbuffered dispatch, hover cursor, pressure curve, handwriting stabilization
 * - Interactive Ruler & Protractor with magnetic stroke snapping
 * - PDF Night & Sepia non-destructive reading filters + per-page rotation & blank page inserts
 * - Lasso Selection (move, resize, recolor, duplicate, delete) & Hold-to-Snap Smart Shapes
 * - CanvasObjects (Text Boxes, Sticky Notes, Images) with drag-to-move
 */
class InkCanvasView(context: Context) : View(context) {

    companion object {
        private const val PAGE_GAP = 28f
        private const val SPREAD_GAP = 14f
        private const val MIN_SCALE = 0.25f
        private const val MAX_SCALE = 5.0f
        private const val SNAP_HOLD_MS = 460L
        private const val RULER_HALF_LEN = 420f
        private const val RULER_HALF_THICK = 34f
    }

    var toolConfig: ToolConfig = ToolConfig()
    var alwaysVectorInk: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                inkLayerCache.evictAll()
                invalidate()
            }
        }
    var highDpiZoomPdf: Boolean = true
    var showStylusHover: Boolean = true
    var pressureSensitivity: Float = 1.0f
    var stabilization: Float = 0.25f
    var lockHorizontalDrift: Boolean = true
    var pdfFilterMode: PdfFilterMode = PdfFilterMode.NORMAL
        set(value) {
            if (field != value) {
                field = value
                updatePdfColorFilter()
                invalidate()
            }
        }
    var darkMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                inkLayerCache.evictAll()
                invalidate()
            }
        }
    var isPdfMode: Boolean = false
    var template: PaperTemplate = PaperTemplate.DOTTED
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var layoutMode: LayoutMode = LayoutMode.VERTICAL
        set(value) {
            if (field != value) {
                field = value
                rebuildPageLayout()
                fitWidthToScreen()
            }
        }

    var pageEntries: List<PageEntry> = listOf(PageEntry(id = "p_0"))
    var pageSizes: List<PageSize> = listOf(PageSize(595f, 842f))
        set(value) {
            if (field != value) {
                field = value.ifEmpty { listOf(PageSize(595f, 842f)) }
                rebuildPageLayout()
                invalidate()
            }
        }

    var strokesByPage: Map<Int, List<VectorStroke>> = emptyMap()
        set(value) {
            if (field !== value) {
                field = value
                invalidate()
            }
        }

    var objectsByPage: Map<Int, List<CanvasObject>> = emptyMap()
        set(value) {
            if (field !== value) {
                field = value
                invalidate()
            }
        }

    // Ruler & Protractor state (screen-space coordinates for intuitive tablet handling)
    var rulerVisible: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (value && rulerCenterX == 0f && width > 0) {
                    rulerCenterX = width * 0.5f
                    rulerCenterY = height * 0.5f
                }
                invalidate()
            }
        }
    var rulerAngleDeg: Float = 0f
        set(value) {
            val normalized = ((value % 180f) + 180f) % 180f
            if (field != normalized) {
                field = normalized
                invalidate()
            }
        }
    private var rulerCenterX: Float = 0f
    private var rulerCenterY: Float = 0f
    private var isDraggingRuler: Boolean = false
    private var isRotatingRuler: Boolean = false
    private var lastRulerTouchAngle: Float = 0f
    private var lastRulerDragX: Float = 0f
    private var lastRulerDragY: Float = 0f

    // Callbacks
    var bitmapProvider: ((Int) -> Bitmap?)? = null
    var imageLoader: ((String) -> Bitmap?)? = null
    var onRequestPages: ((IntRange, Int) -> Unit)? = null
    var onCurrentPageChanged: ((Int) -> Unit)? = null
    var onCommitCommand: ((HistoryCommand) -> Unit)? = null
    var onObjectMoved: ((pageIndex: Int, updated: CanvasObject) -> Unit)? = null
    var onObjectTapped: ((pageIndex: Int, obj: CanvasObject) -> Unit)? = null
    var onObjectDeleted: ((pageIndex: Int, objId: String) -> Unit)? = null
    var onZoomChanged: ((Float) -> Unit)? = null
    var onTwoFingerTapUndo: (() -> Unit)? = null
    var onThreeFingerTapRedo: (() -> Unit)? = null
    var onStylusDetected: (() -> Unit)? = null
    var onStylusDoubleTapGesture: (() -> Unit)? = null
    var onSelectionChanged: ((Int) -> Unit)? = null
    var onShapeSnapped: (() -> Unit)? = null
    var onDrawingActiveChanged: ((Boolean) -> Unit)? = null
    var eyedropperActive: Boolean = false
    var onColorPicked: ((Int) -> Unit)? = null

    private val inkLayerCache = LruCache<Int, InkCacheEntry>(6)
    private val pageRenderNodeCache = LruCache<Int, Pair<Int, Any>>(12)
    private var pageRects: List<RectF> = emptyList()
    private var docBounds = RectF(-300f, 0f, 300f, 842f)
    private var primaryFitWidth: Float = 595f
    private var fitWidthScale: Float = 1f

    private var offsetX: Float = 0f
    private var offsetY: Float = 0f
    private var scaleFactor: Float = 1f
    private var hasInitializedFit = false
    private var lastReportedPage = 0
    private var lastRequestedRange: IntRange = IntRange.EMPTY
    private var lastRequestedTier: Int = 0
    private var notifiedStylus = false

    // Stylus double-tap / side-button debounce & Smart Palm Rejection state
    private var lastStylusGestureTimeMs = 0L
    private var lastHoverButtonState = 0
    private var lastStylusActivityMs = 0L
    private var lastStylusHoverMs = 0L
    private var activePointerIsStylus = false
    private var panSlopPassed = false
    private var panStartOffsetX = 0f
    private var panStartOffsetY = 0f

    // Inertial scroll
    private val scroller = OverScroller(context)
    private var velocityTracker: VelocityTracker? = null

    // Active drawing state
    private var activePageIndex: Int = -1
    private var activeStroke: VectorStroke? = null
    private var activePoints = mutableListOf<StrokePoint>()
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var strokeStartTimeMs: Long = 0L
    private var tempStylusTool: ToolType? = null
    private var snappedToRulerThisStroke = false

    // Hold-to-Snap timer
    private val snapHandler = Handler(Looper.getMainLooper())
    private var hasSnappedCurrentStroke = false
    private val snapRunnable = Runnable {
        if (!hasSnappedCurrentStroke && activeStroke != null && toolConfig.holdToSnapShapes && !snappedToRulerThisStroke) {
            val snapped = ShapeRecognizer.recognizeAndSnap(activePoints)
            if (snapped != null) {
                hasSnappedCurrentStroke = true
                activePoints = snapped.toMutableList()
                activeStroke = activeStroke?.copy(points = activePoints)
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onShapeSnapped?.invoke()
                invalidate()
            }
        }
    }

    // Eraser session
    private var eraserPageIndex: Int = -1
    private var eraserCursorWorldX: Float? = null
    private var eraserCursorWorldY: Float? = null
    private var erasingWorkingList: MutableList<VectorStroke>? = null
    private val erasedOriginals = linkedMapOf<String, VectorStroke>()
    private val erasedAddedFragments = linkedMapOf<String, VectorStroke>()

    // Lasso Selection & CanvasObject drag state
    private var lassoPageIndex: Int = -1
    private var lassoDrawPoints = mutableListOf<StrokePoint>()
    private var selectedPageIndex: Int = -1
    private var selectedStrokeIds = mutableSetOf<String>()
    private var selectionBoundsLocal: RectF? = null
    private var lassoDragMode: Int = 0 // 0=none, 1=move, 2=resize
    private var lassoDragStartX = 0f
    private var lassoDragStartY = 0f
    private var lassoDeltaX = 0f
    private var lassoDeltaY = 0f
    private var lassoScaleX = 1f
    private var lassoScaleY = 1f
    private var draggingObject: CanvasObject? = null
    private var draggingObjectPageIndex: Int = -1
    private var draggingObjectMode: Int = 0 // 0=none, 1=move, 2=resize, 3=rotate
    private var dragObjInitObj: CanvasObject? = null
    private var dragObjAspect: Float = 1f
    private var dragObjOffsetX = 0f
    private var dragObjOffsetY = 0f
    private var dragObjStartAngle = 0f
    private var dragObjMoved = false

    // Hover cursor
    private var hoverWorldX: Float? = null
    private var hoverWorldY: Float? = null
    private var hoverTempTool: ToolType? = null

    // Pan & pinch
    private var isPanning = false
    private var lastPanX = 0f
    private var lastPanY = 0f
    private var isPinching = false
    private var lastPinchDist = 0f
    private var lastPinchMidX = 0f
    private var lastPinchMidY = 0f
    private var gestureStartTime = 0L
    private var maxPointerCountInGesture = 0
    private var gestureMovedSignificantly = false
    private var gestureDownX = 0f
    private var gestureDownY = 0f

    // Reusable paints
    private val bgPaint = Paint()
    private val bitmapFilterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pdfPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x20000000; style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pageNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; textAlign = Paint.Align.RIGHT }
    private val placeholderPaint = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
    private val hoverRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val eraserReticlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
    }
    private val lassoStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt(); style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
    }
    private val lassoFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1A2563EB; style = Paint.Style.FILL }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2563EB.toInt(); style = Paint.Style.FILL }
    private val rotateHandleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF059669.toInt(); style = Paint.Style.FILL }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE }
    private val handleStemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF059669.toInt(); style = Paint.Style.STROKE }
    private val angleBadgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF059669.toInt(); textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }
    private val rulerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xD9F8FAFC.toInt(); style = Paint.Style.FILL }
    private val rulerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2563EB.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.2f }
    private val rulerTickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF334155.toInt(); strokeWidth = 1.6f }
    private val rulerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2563EB.toInt(); textSize = 26f; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        rebuildPageLayout()
        updatePdfColorFilter()
    }

    private fun updatePdfColorFilter() {
        pdfPaint.colorFilter = when (pdfFilterMode) {
            PdfFilterMode.NORMAL -> null
            PdfFilterMode.SEPIA -> ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        0.96f, 0f, 0f, 0f, 6f,
                        0f, 0.90f, 0f, 0f, 2f,
                        0f, 0f, 0.78f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PdfFilterMode.NIGHT -> ColorMatrixColorFilter(
                ColorMatrix(
                    floatArrayOf(
                        -0.92f, 0f, 0f, 0f, 240f,
                        0f, -0.92f, 0f, 0f, 242f,
                        0f, 0f, -0.90f, 0f, 246f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
    }

    private fun rebuildPageLayout() {
        val rects = ArrayList<RectF>(pageSizes.size)
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        when (layoutMode) {
            LayoutMode.VERTICAL -> {
                var y = 0f
                var maxW = 595f
                for (size in pageSizes) {
                    maxW = max(maxW, size.width)
                    val left = -size.width * 0.5f
                    val r = RectF(left, y, left + size.width, y + size.height)
                    rects.add(r)
                    minX = min(minX, r.left); minY = min(minY, r.top)
                    maxX = max(maxX, r.right); maxY = max(maxY, r.bottom)
                    y += size.height + PAGE_GAP
                }
                primaryFitWidth = maxW
            }

            LayoutMode.HORIZONTAL -> {
                var x = 0f
                var maxW = 595f
                for (size in pageSizes) {
                    maxW = max(maxW, size.width)
                    val top = -size.height * 0.5f
                    val r = RectF(x, top, x + size.width, top + size.height)
                    rects.add(r)
                    minX = min(minX, r.left); minY = min(minY, r.top)
                    maxX = max(maxX, r.right); maxY = max(maxY, r.bottom)
                    x += size.width + PAGE_GAP
                }
                primaryFitWidth = maxW
            }

            LayoutMode.TWO_PAGE_SPREAD -> {
                var y = 0f
                var maxPairW = 595f * 2f + SPREAD_GAP
                var i = 0
                while (i < pageSizes.size) {
                    val leftSize = pageSizes[i]
                    val rightSize = pageSizes.getOrNull(i + 1)
                    if (rightSize != null) {
                        val pairW = leftSize.width + rightSize.width + SPREAD_GAP
                        maxPairW = max(maxPairW, pairW)
                        val rowH = max(leftSize.height, rightSize.height)
                        val startX = -pairW * 0.5f
                        val r1 = RectF(startX, y, startX + leftSize.width, y + leftSize.height)
                        val r2 = RectF(startX + leftSize.width + SPREAD_GAP, y, startX + pairW, y + rightSize.height)
                        rects.add(r1); rects.add(r2)
                        minX = min(minX, r1.left); minY = min(minY, r1.top)
                        maxX = max(maxX, r2.right); maxY = max(maxY, max(r1.bottom, r2.bottom))
                        y += rowH + PAGE_GAP
                        i += 2
                    } else {
                        val left = -leftSize.width * 0.5f
                        val r = RectF(left, y, left + leftSize.width, y + leftSize.height)
                        rects.add(r)
                        minX = min(minX, r.left); minY = min(minY, r.top)
                        maxX = max(maxX, r.right); maxY = max(maxY, r.bottom)
                        y += leftSize.height + PAGE_GAP
                        i += 1
                    }
                }
                primaryFitWidth = maxPairW
            }
        }

        pageRects = rects
        docBounds = if (rects.isNotEmpty()) RectF(minX, minY, maxX, maxY) else RectF(-300f, 0f, 300f, 842f)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (rulerCenterX == 0f && w > 0) {
            rulerCenterX = w * 0.5f
            rulerCenterY = h * 0.5f
        }
        if (!hasInitializedFit && w > 0 && h > 0) {
            fitWidthToScreen()
            hasInitializedFit = true
        }
    }

    fun fitWidthToScreen() {
        if (width <= 0 || height <= 0) return
        scroller.forceFinished(true)
        val availW = max(160f, width - 56f)
        fitWidthScale = (availW / primaryFitWidth).coerceIn(MIN_SCALE, 2.5f)
        scaleFactor = fitWidthScale
        if (layoutMode == LayoutMode.HORIZONTAL) {
            val first = pageRects.firstOrNull()
            offsetX = if (first != null) (width - first.width() * scaleFactor) * 0.5f - first.left * scaleFactor else width * 0.5f
            offsetY = height * 0.5f
        } else {
            offsetX = width * 0.5f
            offsetY = 160f
        }
        clampViewport()
        onZoomChanged?.invoke(scaleFactor)
        notifyVisiblePages(forceQualityCheck = true)
        invalidate()
    }

    fun scrollToPage(pageIndex: Int) {
        val rect = pageRects.getOrNull(pageIndex) ?: return
        scroller.forceFinished(true)
        if (layoutMode == LayoutMode.HORIZONTAL) {
            offsetX = (width - rect.width() * scaleFactor) * 0.5f - rect.left * scaleFactor
            offsetY = height * 0.5f - rect.centerY() * scaleFactor
        } else {
            offsetY = 150f - rect.top * scaleFactor
            if (layoutMode == LayoutMode.TWO_PAGE_SPREAD || lockHorizontalDrift) {
                offsetX = width * 0.5f
            }
        }
        clampViewport()
        notifyVisiblePages(forceQualityCheck = true)
        invalidate()
    }

    // --- Public Lasso Actions ---

    fun clearSelection() {
        if (selectedStrokeIds.isNotEmpty()) {
            selectedStrokeIds.clear()
            selectedPageIndex = -1
            selectionBoundsLocal = null
            lassoDrawPoints.clear()
            onSelectionChanged?.invoke(0)
            invalidate()
        }
    }

    fun recolorSelection(newColorArgb: Int) {
        val pageIdx = selectedPageIndex
        if (pageIdx < 0 || selectedStrokeIds.isEmpty()) return
        val existing = strokesByPage[pageIdx].orEmpty().filter { it.id in selectedStrokeIds }
        if (existing.isEmpty()) return
        val updated = existing.map { it.copy(colorArgb = newColorArgb) }
        onCommitCommand?.invoke(HistoryCommand.ReplaceStrokes(pageIdx, existing, updated))
        invalidate()
    }

    fun duplicateSelection() {
        val pageIdx = selectedPageIndex
        if (pageIdx < 0 || selectedStrokeIds.isEmpty()) return
        val existing = strokesByPage[pageIdx].orEmpty().filter { it.id in selectedStrokeIds }
        if (existing.isEmpty()) return
        val clones = existing.map { s ->
            transformStroke(s, dx = 22f, dy = 22f).copy(id = UUID.randomUUID().toString())
        }
        onCommitCommand?.invoke(HistoryCommand.AddStrokes(pageIdx, clones))
        selectedStrokeIds = clones.map { it.id }.toMutableSet()
        recomputeSelectionBounds(clones)
        onSelectionChanged?.invoke(selectedStrokeIds.size)
        invalidate()
    }

    fun deleteSelection() {
        val pageIdx = selectedPageIndex
        if (pageIdx < 0 || selectedStrokeIds.isEmpty()) return
        val existing = strokesByPage[pageIdx].orEmpty().filter { it.id in selectedStrokeIds }
        if (existing.isNotEmpty()) {
            onCommitCommand?.invoke(HistoryCommand.RemoveStrokes(pageIdx, existing))
        }
        clearSelection()
    }

    private fun recomputeSelectionBounds(strokes: List<VectorStroke>) {
        if (strokes.isEmpty()) {
            selectionBoundsLocal = null
            return
        }
        val box = RectF(strokes.first().bounds)
        for (i in 1 until strokes.size) box.union(strokes[i].bounds)
        box.inset(-8f, -8f)
        selectionBoundsLocal = box
    }

    private fun clampViewport() {
        if (width <= 0 || height <= 0) return
        val pad = 220f
        if (layoutMode == LayoutMode.VERTICAL && lockHorizontalDrift && scaleFactor <= fitWidthScale * 1.05f) {
            offsetX = width * 0.5f
        } else {
            val minOffX = width - docBounds.right * scaleFactor - pad
            val maxOffX = -docBounds.left * scaleFactor + pad
            offsetX = if (minOffX <= maxOffX) offsetX.coerceIn(minOffX, maxOffX) else (minOffX + maxOffX) * 0.5f
        }
        val minOffY = height - docBounds.bottom * scaleFactor - pad
        val maxOffY = -docBounds.top * scaleFactor + pad
        offsetY = if (minOffY <= maxOffY) offsetY.coerceIn(minOffY, maxOffY) else (minOffY + maxOffY) * 0.5f
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            offsetX = scroller.currX.toFloat()
            offsetY = scroller.currY.toFloat()
            clampViewport()
            notifyVisiblePages()
            postInvalidateOnAnimation()
        }
    }

    private fun desiredPdfQualityTier(): Int = if (highDpiZoomPdf && scaleFactor > 1.75f) 2 else 1

    private fun notifyVisiblePages(forceQualityCheck: Boolean = false) {
        if (height <= 0 || width <= 0 || pageRects.isEmpty()) return
        val worldLeft = -offsetX / scaleFactor
        val worldTop = -offsetY / scaleFactor
        val worldRight = (width - offsetX) / scaleFactor
        val worldBottom = (height - offsetY) / scaleFactor
        val worldCx = (worldLeft + worldRight) * 0.5f
        val worldCy = (worldTop + worldBottom) * 0.5f

        var firstVisible = -1
        var lastVisible = -1
        var bestCenterPage = lastReportedPage
        var bestDist = Float.POSITIVE_INFINITY

        for (i in pageRects.indices) {
            val r = pageRects[i]
            val intersects = r.right >= worldLeft - 180f && r.left <= worldRight + 180f &&
                r.bottom >= worldTop - 180f && r.top <= worldBottom + 180f
            if (intersects) {
                if (firstVisible == -1) firstVisible = i
                lastVisible = i
            }
            val d = hypot(worldCx - r.centerX(), worldCy - r.centerY())
            if (d < bestDist) {
                bestDist = d
                bestCenterPage = i
            }
        }

        if (bestCenterPage != lastReportedPage) {
            lastReportedPage = bestCenterPage
            onCurrentPageChanged?.invoke(bestCenterPage)
        }

        if (firstVisible != -1 && lastVisible != -1) {
            val preloadRange = max(0, firstVisible - 1)..min(pageRects.lastIndex, lastVisible + 1)
            val tier = desiredPdfQualityTier()
            if (forceQualityCheck || preloadRange != lastRequestedRange || tier > lastRequestedTier) {
                lastRequestedRange = preloadRange
                lastRequestedTier = tier
                onRequestPages?.invoke(preloadRange, tier)
            }
        }
    }

    private fun getOrBuildInkCache(
        pageIndex: Int,
        pageW: Float,
        pageH: Float,
        strokes: List<VectorStroke>,
        invertForDarkPaper: Boolean
    ): Bitmap? {
        if (strokes.isEmpty()) return null
        val densityScale = max(2.5f, resources.displayMetrics.density)
        var sig = if (invertForDarkPaper) 31 else 17
        for (s in strokes) {
            sig = 31 * sig + s.id.hashCode()
            sig = 31 * sig + s.colorArgb
            sig = 31 * sig + s.points.size
        }
        val cached = inkLayerCache.get(pageIndex)
        if (cached != null && cached.signature == sig && !cached.bitmap.isRecycled) return cached.bitmap

        val bmpW = (pageW * densityScale).toInt().coerceIn(400, 2600)
        val bmpH = (pageH * densityScale).toInt().coerceIn(400, 3600)
        val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.scale(bmpW / pageW, bmpH / pageH)
        StrokeRenderer.drawStrokesLayered(c, strokes, invertForDarkPaper)
        inkLayerCache.put(pageIndex, InkCacheEntry(bmp, sig))
        return bmp
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun getOrBuildPageRenderNode(
        pageIndex: Int,
        pageW: Float,
        pageH: Float,
        objects: List<CanvasObject>,
        strokes: List<VectorStroke>,
        invertForDarkPaper: Boolean
    ): RenderNode {
        var sig = if (invertForDarkPaper) 31 else 17
        sig = 31 * sig + pageW.toRawBits()
        sig = 31 * sig + pageH.toRawBits()
        for (i in strokes.indices) {
            val s = strokes[i]
            sig = 31 * sig + s.id.hashCode()
            sig = 31 * sig + s.colorArgb
            sig = 31 * sig + s.width.toRawBits()
            sig = 31 * sig + s.points.size
            sig = 31 * sig + s.bounds.left.toRawBits()
            sig = 31 * sig + s.bounds.top.toRawBits()
        }
        for (i in objects.indices) {
            val o = objects[i]
            sig = 31 * sig + o.id.hashCode()
            sig = 31 * sig + o.x.toRawBits()
            sig = 31 * sig + o.y.toRawBits()
            sig = 31 * sig + o.width.toRawBits()
            sig = 31 * sig + o.height.toRawBits()
            sig = 31 * sig + o.rotationDeg.toRawBits()
            sig = 31 * sig + o.text.hashCode()
            sig = 31 * sig + o.bgColorArgb
            sig = 31 * sig + o.colorArgb
            sig = 31 * sig + o.fontSizeSp.toRawBits()
        }

        val cached = pageRenderNodeCache.get(pageIndex)
        if (cached != null && cached.first == sig) {
            val existingNode = cached.second as RenderNode
            if (existingNode.hasDisplayList()) return existingNode
        }

        val node = (cached?.second as? RenderNode) ?: RenderNode("InkPage_$pageIndex")
        val wInt = kotlin.math.ceil(pageW.toDouble()).toInt().coerceAtLeast(1)
        val hInt = kotlin.math.ceil(pageH.toDouble()).toInt().coerceAtLeast(1)
        node.setPosition(0, 0, wInt, hInt)
        node.setClipToBounds(false)
        val rec = node.beginRecording(wInt, hInt)
        try {
            if (objects.isNotEmpty()) {
                StrokeRenderer.drawCanvasObjects(rec, objects, { imageLoader?.invoke(it) }, invertForDarkPaper)
            }
            if (strokes.isNotEmpty()) {
                var hasHighlighter = false
                for (k in strokes.indices) {
                    if (strokes[k].brush == BrushType.HIGHLIGHTER) {
                        hasHighlighter = true
                        break
                    }
                }
                if (hasHighlighter) {
                    val saveCount = rec.saveLayer(0f, 0f, pageW, pageH, null)
                    for (k in strokes.indices) {
                        val s = strokes[k]
                        if (s.brush == BrushType.HIGHLIGHTER) {
                            StrokeRenderer.drawSingleStroke(rec, s, invertForDarkPaper)
                        }
                    }
                    rec.restoreToCount(saveCount)
                }
                for (k in strokes.indices) {
                    val s = strokes[k]
                    if (s.brush != BrushType.HIGHLIGHTER) {
                        StrokeRenderer.drawSingleStroke(rec, s, invertForDarkPaper)
                    }
                }
            }
        } finally {
            node.endRecording()
        }
        pageRenderNodeCache.put(pageIndex, sig to node)
        return node
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        bgPaint.color = if (darkMode) 0xFF0E0F12.toInt() else 0xFFECEAE3.toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        if (pageRects.isEmpty()) return
        notifyVisiblePages()

        val worldLeft = -offsetX / scaleFactor
        val worldTop = -offsetY / scaleFactor
        val worldRight = (width - offsetX) / scaleFactor
        val worldBottom = (height - offsetY) / scaleFactor

        canvas.save()
        canvas.translate(offsetX, offsetY)
        canvas.scale(scaleFactor, scaleFactor)

        val shadowOff = 3.5f / max(0.5f, scaleFactor)
        borderPaint.color = if (darkMode) 0x22FFFFFF else 0x1A0F172A
        borderPaint.strokeWidth = 1.1f / scaleFactor
        pageNumPaint.color = if (darkMode) 0x66FFFFFF else 0x660F172A

        for (i in pageRects.indices) {
            val rect = pageRects[i]
            if (rect.right < worldLeft - 100f || rect.left > worldRight + 100f ||
                rect.bottom < worldTop - 100f || rect.top > worldBottom + 100f
            ) continue

            val entry = pageEntries.getOrNull(i)
            val srcPdfIdx = entry?.sourcePdfPageIndex
            val imgPageName = entry?.imagePageFileName
            val isThisPagePdf = isPdfMode && srcPdfIdx != null
            val isPhotoPage = imgPageName != null
            val isLightSourcePage = isThisPagePdf || isPhotoPage
            val invertInk = (darkMode && !isLightSourcePage) || (isLightSourcePage && pdfFilterMode == PdfFilterMode.NIGHT)

            // Sheet shadow
            canvas.drawRect(
                rect.left + shadowOff,
                rect.top + shadowOff * 1.5f,
                rect.right + shadowOff,
                rect.bottom + shadowOff * 1.5f,
                shadowPaint
            )

            canvas.save()
            canvas.translate(rect.left, rect.top)
            canvas.clipRect(0f, 0f, rect.width(), rect.height())

            if (isThisPagePdf && srcPdfIdx != null) {
                val bmp = bitmapProvider?.invoke(srcPdfIdx)
                if (bmp != null && !bmp.isRecycled) {
                    val rot = entry.rotationDeg % 360
                    if (rot == 0) {
                        canvas.drawBitmap(bmp, null, RectF(0f, 0f, rect.width(), rect.height()), pdfPaint)
                    } else {
                        canvas.save()
                        canvas.translate(rect.width() * 0.5f, rect.height() * 0.5f)
                        canvas.rotate(rot.toFloat())
                        val drawW = if (rot % 180 != 0) rect.height() else rect.width()
                        val drawH = if (rot % 180 != 0) rect.width() else rect.height()
                        canvas.drawBitmap(bmp, null, RectF(-drawW * 0.5f, -drawH * 0.5f, drawW * 0.5f, drawH * 0.5f), pdfPaint)
                        canvas.restore()
                    }
                } else {
                    canvas.drawRect(0f, 0f, rect.width(), rect.height(), placeholderPaint)
                }
            } else if (imgPageName != null) {
                canvas.drawRect(0f, 0f, rect.width(), rect.height(), placeholderPaint)
                val photoBmp = imageLoader?.invoke(imgPageName)
                if (photoBmp != null && !photoBmp.isRecycled) {
                    canvas.save()
                    val rot = (entry?.rotationDeg ?: 0) % 360
                    if (rot != 0) {
                        canvas.translate(rect.width() * 0.5f, rect.height() * 0.5f)
                        canvas.rotate(rot.toFloat())
                        canvas.translate(-rect.width() * 0.5f, -rect.height() * 0.5f)
                    }
                    val pad = 8f
                    val availW = rect.width() - pad * 2f
                    val availH = rect.height() - pad * 2f
                    val sc = min(availW / photoBmp.width.coerceAtLeast(1), availH / photoBmp.height.coerceAtLeast(1))
                    val dw = photoBmp.width * sc
                    val dh = photoBmp.height * sc
                    val l = (rect.width() - dw) * 0.5f
                    val t = (rect.height() - dh) * 0.5f
                    canvas.drawBitmap(photoBmp, null, RectF(l, t, l + dw, t + dh), pdfPaint)
                    canvas.restore()
                }
            } else {
                StrokeRenderer.drawPaperTemplate(
                    canvas = canvas,
                    width = rect.width(),
                    height = rect.height(),
                    template = entry?.template ?: template,
                    darkPaper = darkMode
                )
            }

            // Render placed CanvasObjects (Text Boxes, Sticky Notes, Images) + Committed Strokes
            val pageObjs = objectsByPage[i].orEmpty()
            val isDraggingObjHere = draggingObject != null && draggingObjectPageIndex == i
            val isErasingHere = i == eraserPageIndex && erasingWorkingList != null
            val isLassoDraggingHere = i == selectedPageIndex && lassoDragMode != 0 && selectedStrokeIds.isNotEmpty()
            val pageStrokes = if (isErasingHere) erasingWorkingList!! else strokesByPage[i].orEmpty()

            val canUseGpuRenderNode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                canvas.isHardwareAccelerated &&
                alwaysVectorInk &&
                !isErasingHere &&
                !isLassoDraggingHere &&
                !isDraggingObjHere &&
                (pageStrokes.isNotEmpty() || pageObjs.isNotEmpty())

            if (canUseGpuRenderNode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val node = getOrBuildPageRenderNode(i, rect.width(), rect.height(), pageObjs, pageStrokes, invertInk)
                canvas.drawRenderNode(node)
            } else {
                if (pageObjs.isNotEmpty()) {
                    val displayObjs = if (isDraggingObjHere) {
                        pageObjs.map { if (it.id == draggingObject!!.id) draggingObject!! else it }
                    } else pageObjs
                    StrokeRenderer.drawCanvasObjects(canvas, displayObjs, { imageLoader?.invoke(it) }, invertInk)
                }

                val useHeavyBitmapCache = !alwaysVectorInk && !isErasingHere && !isLassoDraggingHere &&
                    pageStrokes.size >= 180 && scaleFactor <= 1.35f

                if (useHeavyBitmapCache) {
                    val cachedInk = getOrBuildInkCache(i, rect.width(), rect.height(), pageStrokes, invertInk)
                    if (cachedInk != null) {
                        canvas.drawBitmap(cachedInk, null, RectF(0f, 0f, rect.width(), rect.height()), bitmapFilterPaint)
                    }
                } else if (pageStrokes.isNotEmpty()) {
                    val localLeft = worldLeft - rect.left - 40f
                    val localTop = worldTop - rect.top - 40f
                    val localRight = worldRight - rect.left + 40f
                    val localBottom = worldBottom - rect.top + 40f
                    val box = selectionBoundsLocal

                    var hasHighlighter = false
                    for (k in pageStrokes.indices) {
                        if (pageStrokes[k].brush == BrushType.HIGHLIGHTER) {
                            hasHighlighter = true
                            break
                        }
                    }

                    if (hasHighlighter) {
                        val saveCount = canvas.saveLayer(0f, 0f, rect.width(), rect.height(), null)
                        for (s in pageStrokes) {
                            if (s.brush != BrushType.HIGHLIGHTER) continue
                            val drawStroke = if (isLassoDraggingHere && s.id in selectedStrokeIds && box != null) {
                                transformStroke(s, lassoDeltaX, lassoDeltaY, lassoScaleX, lassoScaleY, box.left, box.top)
                            } else s
                            if (drawStroke.bounds.right < localLeft || drawStroke.bounds.left > localRight ||
                                drawStroke.bounds.bottom < localTop || drawStroke.bounds.top > localBottom
                            ) continue
                            StrokeRenderer.drawSingleStroke(canvas, drawStroke, invertInk)
                        }
                        canvas.restoreToCount(saveCount)
                    }

                    for (s in pageStrokes) {
                        if (s.brush == BrushType.HIGHLIGHTER) continue
                        val drawStroke = if (isLassoDraggingHere && s.id in selectedStrokeIds && box != null) {
                            transformStroke(s, lassoDeltaX, lassoDeltaY, lassoScaleX, lassoScaleY, box.left, box.top)
                        } else s
                        if (drawStroke.bounds.right < localLeft || drawStroke.bounds.left > localRight ||
                            drawStroke.bounds.bottom < localTop || drawStroke.bounds.top > localBottom
                        ) continue
                        StrokeRenderer.drawSingleStroke(canvas, drawStroke, invertInk)
                    }
                }
            }

            // Draw Lasso resize/rotate handles on CanvasObjects when Lasso tool is active
            if (pageObjs.isNotEmpty() && toolConfig.activeTool == ToolType.LASSO) {
                val displayObjs = if (isDraggingObjHere) {
                    pageObjs.map { if (it.id == draggingObject!!.id) draggingObject!! else it }
                } else pageObjs
                lassoStrokePaint.strokeWidth = 1.4f / scaleFactor
                val handleR = 10f / scaleFactor
                val stemLen = 28f / scaleFactor
                handleStrokePaint.strokeWidth = 2f / scaleFactor
                handleStemPaint.strokeWidth = 1.8f / scaleFactor
                angleBadgeTextPaint.textSize = 12f / scaleFactor

                for (o in displayObjs) {
                    val oRect = RectF(o.x, o.y, o.x + o.width, o.y + o.height)
                    canvas.save()
                    if (o.rotationDeg != 0f) {
                        canvas.rotate(o.rotationDeg, oRect.centerX(), oRect.centerY())
                    }
                    canvas.drawRect(oRect, lassoStrokePaint)

                    // Bottom-right Resize handle (Blue)
                    canvas.drawCircle(oRect.right, oRect.bottom, handleR, handleFillPaint)
                    canvas.drawCircle(oRect.right, oRect.bottom, handleR, handleStrokePaint)

                    // Top-center Rotate handle (Green)
                    val rotX = oRect.centerX()
                    val rotY = oRect.top - stemLen
                    canvas.drawLine(rotX, oRect.top, rotX, rotY, handleStemPaint)
                    canvas.drawCircle(rotX, rotY, handleR, rotateHandleFillPaint)
                    canvas.drawCircle(rotX, rotY, handleR, handleStrokePaint)

                    if (draggingObjectMode == 3 && draggingObject?.id == o.id) {
                        canvas.drawText("${o.rotationDeg.roundToInt()}°", rotX, rotY - handleR - 6f / scaleFactor, angleBadgeTextPaint)
                    }
                    canvas.restore()
                }
            }

            if (i == activePageIndex && activeStroke != null) {
                val act = activeStroke!!
                if (act.brush == BrushType.HIGHLIGHTER) {
                    val saveCount = canvas.saveLayer(0f, 0f, rect.width(), rect.height(), null)
                    StrokeRenderer.drawSingleStroke(canvas, act, invertInk, useCache = false)
                    canvas.restoreToCount(saveCount)
                } else {
                    StrokeRenderer.drawSingleStroke(canvas, act, invertInk, useCache = false)
                }
            }

            if (i == lassoPageIndex && lassoDrawPoints.size >= 2) {
                val p = Path().apply {
                    moveTo(lassoDrawPoints[0].x, lassoDrawPoints[0].y)
                    for (k in 1 until lassoDrawPoints.size) lineTo(lassoDrawPoints[k].x, lassoDrawPoints[k].y)
                    close()
                }
                lassoStrokePaint.strokeWidth = 1.6f / scaleFactor
                canvas.drawPath(p, lassoFillPaint)
                canvas.drawPath(p, lassoStrokePaint)
            }

            if (i == selectedPageIndex && selectedStrokeIds.isNotEmpty()) {
                selectionBoundsLocal?.let { rawBox ->
                    val displayBox = RectF(
                        rawBox.left + lassoDeltaX,
                        rawBox.top + lassoDeltaY,
                        rawBox.left + rawBox.width() * lassoScaleX + lassoDeltaX,
                        rawBox.top + rawBox.height() * lassoScaleY + lassoDeltaY
                    )
                    lassoStrokePaint.strokeWidth = 1.6f / scaleFactor
                    canvas.drawRect(displayBox, lassoFillPaint)
                    canvas.drawRect(displayBox, lassoStrokePaint)
                    val handleR = 8f / scaleFactor
                    handleStrokePaint.strokeWidth = 2f / scaleFactor
                    canvas.drawCircle(displayBox.right, displayBox.bottom, handleR, handleFillPaint)
                    canvas.drawCircle(displayBox.right, displayBox.bottom, handleR, handleStrokePaint)
                }
            }

            canvas.restore()

            canvas.drawRect(rect, borderPaint)
            val bmPrefix = if (entry?.bookmarked == true) "★ " else ""
            canvas.drawText("$bmPrefix${i + 1} / ${pageRects.size}", rect.right - 4f, rect.bottom + 16f, pageNumPaint)
        }

        // Eraser reticle
        val ex = eraserCursorWorldX
        val ey = eraserCursorWorldY
        if (ex != null && ey != null) {
            eraserReticlePaint.color = if (darkMode) 0xCCFFFFFF.toInt() else 0xCC0F172A.toInt()
            eraserReticlePaint.strokeWidth = 1.5f / scaleFactor
            canvas.drawCircle(ex, ey, toolConfig.eraserRadius / scaleFactor, eraserReticlePaint)
        }

        // Stylus hover cursor
        val hx = hoverWorldX
        val hy = hoverWorldY
        if (showStylusHover && hx != null && hy != null && activeStroke == null && ex == null) {
            val effectiveTool = hoverTempTool ?: toolConfig.activeTool
            if (effectiveTool == ToolType.ERASER) {
                eraserReticlePaint.color = if (darkMode) 0xAAFFFFFF.toInt() else 0xAA0F172A.toInt()
                eraserReticlePaint.strokeWidth = 1.4f / scaleFactor
                canvas.drawCircle(hx, hy, toolConfig.eraserRadius / scaleFactor, eraserReticlePaint)
            } else {
                val brush = toolToBrush(effectiveTool)
                val cfg = brush?.let { toolConfig.brushes[it] }
                val ringRadius = max(3f / scaleFactor, (cfg?.width ?: 4f) * 0.5f)
                hoverRingPaint.color = cfg?.let { resolveInkColor(it.colorArgb, darkMode && !isPdfMode) }
                    ?: (if (darkMode) 0xAAFFFFFF.toInt() else 0xAA2563EB.toInt())
                hoverRingPaint.strokeWidth = 1.4f / scaleFactor
                canvas.drawCircle(hx, hy, ringRadius, hoverRingPaint)
            }
        }

        canvas.restore()

        // Screen-space Ruler & Protractor overlay
        if (rulerVisible) {
            drawRulerOverlay(canvas)
        }
    }

    private fun drawRulerOverlay(canvas: Canvas) {
        canvas.save()
        canvas.translate(rulerCenterX, rulerCenterY)
        canvas.rotate(rulerAngleDeg)

        val rect = RectF(-RULER_HALF_LEN, -RULER_HALF_THICK, RULER_HALF_LEN, RULER_HALF_THICK)
        canvas.drawRoundRect(rect, 10f, 10f, rulerBgPaint)
        canvas.drawRoundRect(rect, 10f, 10f, rulerBorderPaint)

        // Millimeter tick marks along top edge (the magnetic drawing edge)
        var x = -RULER_HALF_LEN + 20f
        var tickIdx = 0
        while (x <= RULER_HALF_LEN - 20f) {
            val tickLen = if (tickIdx % 5 == 0) 18f else 10f
            canvas.drawLine(x, -RULER_HALF_THICK, x, -RULER_HALF_THICK + tickLen, rulerTickPaint)
            x += 16f
            tickIdx++
        }

        // Protractor degree badge in center
        val degLabel = "${rulerAngleDeg.roundToInt()}°"
        canvas.drawText(degLabel, 0f, 11f, rulerTextPaint)
        canvas.restore()
    }

    private fun isPointOnRulerBody(sx: Float, sy: Float): Boolean {
        if (!rulerVisible) return false
        val rad = Math.toRadians(-rulerAngleDeg.toDouble())
        val dx = sx - rulerCenterX
        val dy = sy - rulerCenterY
        val rx = (dx * cos(rad) - dy * sin(rad)).toFloat()
        val ry = (dx * sin(rad) + dy * cos(rad)).toFloat()
        return abs(rx) <= RULER_HALF_LEN && abs(ry) <= RULER_HALF_THICK
    }

    /**
     * Projects screen point (sx, sy) onto the ruler's top straightedge if within magnetic snap range.
     */
    private fun snapScreenPointToRulerIfNear(sx: Float, sy: Float): Pair<Float, Float>? {
        if (!rulerVisible) return null
        val rad = Math.toRadians(-rulerAngleDeg.toDouble())
        val dx = sx - rulerCenterX
        val dy = sy - rulerCenterY
        val rx = (dx * cos(rad) - dy * sin(rad)).toFloat()
        val ry = (dx * sin(rad) + dy * cos(rad)).toFloat()
        val distToTopEdge = abs(ry - (-RULER_HALF_THICK))
        if (abs(rx) <= RULER_HALF_LEN + 24f && (distToTopEdge <= 32f || snappedToRulerThisStroke)) {
            snappedToRulerThisStroke = true
            val backRad = Math.toRadians(rulerAngleDeg.toDouble())
            val edgeY = -RULER_HALF_THICK - 2f
            val outX = rulerCenterX + (rx * cos(backRad) - edgeY * sin(backRad)).toFloat()
            val outY = rulerCenterY + (rx * sin(backRad) + edgeY * cos(backRad)).toFloat()
            return outX to outY
        }
        return null
    }

    /**
     * Catches Mi Focus Pen Pro / S Pen side double-tap & button press delivered via GenericMotionEvent!
     */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS) {
            val btn = event.actionButton
            if (btn == MotionEvent.BUTTON_STYLUS_PRIMARY ||
                btn == MotionEvent.BUTTON_STYLUS_SECONDARY ||
                btn == MotionEvent.BUTTON_TERTIARY ||
                btn == MotionEvent.BUTTON_BACK ||
                btn == MotionEvent.BUTTON_FORWARD
            ) {
                triggerStylusDoubleTapDebounced()
                return true
            }
        }
        return super.onGenericMotionEvent(event)
    }

    private fun triggerStylusDoubleTapDebounced() {
        val now = System.currentTimeMillis()
        if (now - lastStylusGestureTimeMs > 220L) {
            lastStylusGestureTimeMs = now
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            onStylusDoubleTapGesture?.invoke()
        }
    }

    private fun isStylusTool(toolType: Int): Boolean =
        toolType == MotionEvent.TOOL_TYPE_STYLUS || toolType == MotionEvent.TOOL_TYPE_ERASER

    private fun isStylusHoveringNow(): Boolean =
        (System.currentTimeMillis() - lastStylusHoverMs) < 180L

    private fun isStylusRecentlyActive(): Boolean {
        val now = System.currentTimeMillis()
        return (now - lastStylusHoverMs) < 180L || (now - lastStylusActivityMs) < 220L
    }

    private fun isPalmContact(event: MotionEvent, idx: Int): Boolean {
        if (idx !in 0 until event.pointerCount) return false
        val t = event.getToolType(idx)
        if (isStylusTool(t)) return false
        if (t == MotionEvent.TOOL_TYPE_UNKNOWN) return true
        val density = resources.displayMetrics.density
        val major = event.getTouchMajor(idx)
        // Only treat truly massive palm smudges (>68dp) as palm; never reject normal fingers/thumbs
        return major > 68f * density
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        val toolType = event.getToolType(0)
        if (!isStylusTool(toolType)) {
            return super.onHoverEvent(event)
        }

        // Track stylus proximity with auto-expiring timestamp so hover can never get stuck
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                val now = System.currentTimeMillis()
                lastStylusHoverMs = now
                lastStylusActivityMs = now
                if (toolConfig.palmRejection && toolConfig.activeTool != ToolType.PAN &&
                    isPanning && !panSlopPassed && !activePointerIsStylus
                ) {
                    isPanning = false
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                }
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                lastStylusHoverMs = 0L
            }
        }

        // Detect Focus Pen Pro hover button rising edge (when HyperOS flips buttonState during hover)
        val currButtons = event.buttonState
        val stylusMask = MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_STYLUS_SECONDARY or MotionEvent.BUTTON_TERTIARY
        if ((currButtons and stylusMask) != 0 && (lastHoverButtonState and stylusMask) == 0) {
            triggerStylusDoubleTapDebounced()
        }
        lastHoverButtonState = currButtons

        if (!showStylusHover) return true

        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                hoverWorldX = (event.x - offsetX) / scaleFactor
                hoverWorldY = (event.y - offsetY) / scaleFactor
                hoverTempTool = resolveStylusOverrideTool(event, toolType)
                invalidate()
                return true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                hoverWorldX = null
                hoverWorldY = null
                hoverTempTool = null
                lastHoverButtonState = 0
                invalidate()
                return true
            }
        }
        return super.onHoverEvent(event)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val actionMasked = event.actionMasked
        val pointerCount = event.pointerCount

        when (actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (eyedropperActive) {
                    val sampleBmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                    try {
                        val c = Canvas(sampleBmp)
                        c.translate(-event.x, -event.y)
                        draw(c)
                        val sampled = sampleBmp.getPixel(0, 0) or (0xFF shl 24)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onColorPicked?.invoke(sampled)
                    } finally {
                        sampleBmp.recycle()
                    }
                    return true
                }
                scroller.forceFinished(true)
                hoverWorldX = null
                hoverWorldY = null

                gestureStartTime = System.currentTimeMillis()
                maxPointerCountInGesture = 1
                gestureMovedSignificantly = false
                gestureDownX = event.x
                gestureDownY = event.y

                val toolType = event.getToolType(0)
                val isStylus = isStylusTool(toolType)

                // Check if user grabbed the Ruler body directly with a finger
                if (rulerVisible && !isStylus && !isPalmContact(event, 0) && isPointOnRulerBody(event.x, event.y)) {
                    isDraggingRuler = true
                    activePointerId = event.getPointerId(0)
                    activePointerIsStylus = false
                    lastRulerDragX = event.x
                    lastRulerDragY = event.y
                    return true
                }

                if (isStylus) {
                    lastStylusHoverMs = 0L
                    lastStylusActivityMs = System.currentTimeMillis()
                    activePointerIsStylus = true
                    requestUnbufferedDispatch(event)
                    if (!notifiedStylus) {
                        notifiedStylus = true
                        onStylusDetected?.invoke()
                    }
                    if (isStylusButtonPressed(event) && toolConfig.stylusButtonAction == StylusButtonAction.UNDO) {
                        onTwoFingerTapUndo?.invoke()
                        return true
                    }
                } else {
                    activePointerIsStylus = false
                    // Ignore resting palm only while stylus is actively hovering/just lifted, or on a massive palm smudge
                    if (toolConfig.palmRejection && toolConfig.activeTool != ToolType.PAN &&
                        (isStylusRecentlyActive() || isPalmContact(event, 0))
                    ) {
                        isPanning = false
                        isPinching = false
                        panSlopPassed = false
                        activePointerId = MotionEvent.INVALID_POINTER_ID
                        return true
                    }
                }

                val shouldPan = toolConfig.activeTool == ToolType.PAN ||
                    (toolConfig.palmRejection && !isStylus)

                activePointerId = event.getPointerId(0)
                if (shouldPan) {
                    isPanning = true
                    panSlopPassed = false
                    panStartOffsetX = offsetX
                    panStartOffsetY = offsetY
                    lastPanX = event.x
                    lastPanY = event.y
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                } else {
                    tempStylusTool = if (isStylus) resolveStylusOverrideTool(event, toolType) else null
                    beginToolAction(event, 0)
                }
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val newIdx = event.actionIndex
                val newToolType = event.getToolType(newIdx)
                val newIsStylus = isStylusTool(newToolType)

                // Case 1: Stylus just landed while a palm/hand was already resting on the screen!
                // Abort any accidental palm pan/pinch, restore tiny palm drift if it just happened, and start drawing.
                if (newIsStylus) {
                    lastStylusHoverMs = 0L
                    lastStylusActivityMs = System.currentTimeMillis()
                    requestUnbufferedDispatch(event)
                    if (!notifiedStylus) {
                        notifiedStylus = true
                        onStylusDetected?.invoke()
                    }
                    val hadRecentPalmPan = isPanning && (System.currentTimeMillis() - gestureStartTime) < 400L
                    isPanning = false
                    isPinching = false
                    panSlopPassed = false
                    velocityTracker?.recycle()
                    velocityTracker = null
                    if (hadRecentPalmPan) {
                        offsetX = panStartOffsetX
                        offsetY = panStartOffsetY
                        clampViewport()
                        invalidate()
                    }
                    activePointerId = event.getPointerId(newIdx)
                    activePointerIsStylus = true
                    if (toolConfig.activeTool == ToolType.PAN) {
                        isPanning = true
                        panSlopPassed = true
                        lastPanX = event.getX(newIdx)
                        lastPanY = event.getY(newIdx)
                    } else {
                        tempStylusTool = resolveStylusOverrideTool(event, newToolType)
                        beginToolAction(event, newIdx)
                    }
                    return true
                }

                // Case 2: Stylus is ALREADY drawing and user's palm/hand just touched down -> IGNORE palm!
                if (activePointerIsStylus) {
                    return true
                }

                // Case 3: Palm Rejection ON and stylus is actively hovering/just lifted OR this contact is a huge palm -> IGNORE!
                if (toolConfig.palmRejection && toolConfig.activeTool != ToolType.PAN &&
                    (isStylusRecentlyActive() || isPalmContact(event, newIdx) || isPalmContact(event, 0))
                ) {
                    return true
                }

                maxPointerCountInGesture = max(maxPointerCountInGesture, pointerCount)
                if (isDraggingRuler && pointerCount >= 2) {
                    isRotatingRuler = true
                    lastRulerTouchAngle = Math.toDegrees(
                        atan2((event.getY(1) - event.getY(0)).toDouble(), (event.getX(1) - event.getX(0)).toDouble())
                    ).toFloat()
                    return true
                }
                if (pointerCount >= 2) {
                    cancelActiveAction()
                    isPanning = false
                    panSlopPassed = false
                    isPinching = true
                    scroller.forceFinished(true)
                    lastPinchDist = spacing(event)
                    lastPinchMidX = (event.getX(0) + event.getX(1)) * 0.5f
                    lastPinchMidY = (event.getY(0) + event.getY(1)) * 0.5f
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (hypot(event.x - gestureDownX, event.y - gestureDownY) > 18f) {
                    gestureMovedSignificantly = true
                }

                // If stylus is active, ONLY track the stylus pointer and ignore any resting palm completely
                if (activePointerIsStylus) {
                    lastStylusActivityMs = System.currentTimeMillis()
                    val idx = event.findPointerIndex(activePointerId)
                    if (idx < 0) return true
                    if (isPanning) {
                        val dx = event.getX(idx) - lastPanX
                        val dy = event.getY(idx) - lastPanY
                        offsetX += dx
                        offsetY += dy
                        lastPanX = event.getX(idx)
                        lastPanY = event.getY(idx)
                        clampViewport()
                        notifyVisiblePages()
                        invalidate()
                        return true
                    }
                    continueToolAction(event, idx)
                    return true
                }

                if (isDraggingRuler) {
                    if (isRotatingRuler && pointerCount >= 2) {
                        val currAngle = Math.toDegrees(
                            atan2((event.getY(1) - event.getY(0)).toDouble(), (event.getX(1) - event.getX(0)).toDouble())
                        ).toFloat()
                        rulerAngleDeg += (currAngle - lastRulerTouchAngle)
                        lastRulerTouchAngle = currAngle
                    } else {
                        val idx = event.findPointerIndex(activePointerId)
                        if (idx >= 0) {
                            rulerCenterX += event.getX(idx) - lastRulerDragX
                            rulerCenterY += event.getY(idx) - lastRulerDragY
                            lastRulerDragX = event.getX(idx)
                            lastRulerDragY = event.getY(idx)
                        }
                    }
                    invalidate()
                    return true
                }

                if (isPinching && pointerCount >= 2) {
                    if (toolConfig.palmRejection && toolConfig.activeTool != ToolType.PAN && isStylusHoveringNow()) {
                        isPinching = false
                        return true
                    }
                    val newDist = spacing(event)
                    val midX = (event.getX(0) + event.getX(1)) * 0.5f
                    val midY = (event.getY(0) + event.getY(1)) * 0.5f

                    if (lastPinchDist > 8f) {
                        val dx = midX - lastPinchMidX
                        val dy = midY - lastPinchMidY
                        val nextScale = (scaleFactor * (newDist / lastPinchDist)).coerceIn(MIN_SCALE, MAX_SCALE)
                        val ratio = nextScale / scaleFactor

                        offsetX = midX - (midX - (offsetX + dx)) * ratio
                        offsetY = midY - (midY - (offsetY + dy)) * ratio
                        scaleFactor = nextScale
                        clampViewport()
                        onZoomChanged?.invoke(scaleFactor)
                        notifyVisiblePages()
                        invalidate()
                    }
                    lastPinchDist = newDist
                    lastPinchMidX = midX
                    lastPinchMidY = midY
                    return true
                }

                val idx = event.findPointerIndex(activePointerId)
                if (idx < 0) return true

                if (isPanning) {
                    if (toolConfig.palmRejection && toolConfig.activeTool != ToolType.PAN && isStylusHoveringNow()) {
                        isPanning = false
                        panSlopPassed = false
                        activePointerId = MotionEvent.INVALID_POINTER_ID
                        return true
                    }
                    val curX = event.getX(idx)
                    val curY = event.getY(idx)
                    if (!panSlopPassed) {
                        val slopPx = 8f * resources.displayMetrics.density
                        if (hypot(curX - gestureDownX, curY - gestureDownY) < slopPx) {
                            return true
                        }
                        panSlopPassed = true
                        lastPanX = curX
                        lastPanY = curY
                    }
                    velocityTracker?.addMovement(event)
                    val dx = curX - lastPanX
                    val dy = curY - lastPanY
                    offsetX += dx
                    offsetY += dy
                    lastPanX = curX
                    lastPanY = curY
                    clampViewport()
                    notifyVisiblePages()
                    invalidate()
                    return true
                }

                continueToolAction(event, idx)
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val upId = event.getPointerId(event.actionIndex)
                // If the stylus lifted while the user's palm is still resting on the glass, commit the stroke immediately!
                if (upId == activePointerId && activePointerIsStylus) {
                    lastStylusActivityMs = System.currentTimeMillis()
                    finishToolAction()
                    activePointerIsStylus = false
                    tempStylusTool = null
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    isPanning = false
                    return true
                }
                if (pointerCount <= 2) {
                    isPinching = false
                    isRotatingRuler = false
                    notifyVisiblePages(forceQualityCheck = true)
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (activePointerIsStylus) {
                    lastStylusActivityMs = System.currentTimeMillis()
                }
                if (isDraggingRuler) {
                    isDraggingRuler = false
                    isRotatingRuler = false
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    return true
                }

                val elapsed = System.currentTimeMillis() - gestureStartTime
                if (actionMasked == MotionEvent.ACTION_UP && !gestureMovedSignificantly && elapsed < 320L && !activePointerIsStylus) {
                    when (maxPointerCountInGesture) {
                        1 -> if (isPanning) {
                            val wx = (event.x - offsetX) / scaleFactor
                            val wy = (event.y - offsetY) / scaleFactor
                            val pIdx = findPageIndexAtWorld(wx, wy)
                            val rect = pageRects.getOrNull(pIdx)
                            if (rect != null) {
                                val lx = wx - rect.left
                                val ly = wy - rect.top
                                val hitObj = objectsByPage[pIdx].orEmpty().lastOrNull { o ->
                                    isPointInObject(lx, ly, o)
                                }
                                if (hitObj != null) onObjectTapped?.invoke(pIdx, hitObj)
                            }
                        }
                        2 -> if (!isStylusRecentlyActive()) onTwoFingerTapUndo?.invoke()
                        3 -> if (!isStylusRecentlyActive()) onThreeFingerTapRedo?.invoke()
                    }
                }

                if (isPanning && panSlopPassed && actionMasked == MotionEvent.ACTION_UP) {
                    velocityTracker?.let { vt ->
                        vt.addMovement(event)
                        vt.computeCurrentVelocity(1000, 9000f)
                        val vx = if (layoutMode == LayoutMode.VERTICAL && lockHorizontalDrift && scaleFactor <= fitWidthScale * 1.05f) 0 else vt.xVelocity.toInt()
                        val vy = vt.yVelocity.toInt()
                        if (hypot(vx.toDouble(), vy.toDouble()) > 240) {
                            val pad = 220f
                            val minOffX = (width - docBounds.right * scaleFactor - pad).toInt()
                            val maxOffX = (-docBounds.left * scaleFactor + pad).toInt()
                            val minOffY = (height - docBounds.bottom * scaleFactor - pad).toInt()
                            val maxOffY = (-docBounds.top * scaleFactor + pad).toInt()
                            scroller.fling(
                                offsetX.toInt(),
                                offsetY.toInt(),
                                vx,
                                vy,
                                min(minOffX, maxOffX),
                                max(minOffX, maxOffX),
                                min(minOffY, maxOffY),
                                max(minOffY, maxOffY)
                            )
                            postInvalidateOnAnimation()
                        }
                    }
                }
                velocityTracker?.recycle()
                velocityTracker = null

                finishToolAction()
                isPanning = false
                isPinching = false
                panSlopPassed = false
                activePointerIsStylus = false
                tempStylusTool = null
                activePointerId = MotionEvent.INVALID_POINTER_ID
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun resolveStylusOverrideTool(event: MotionEvent, toolType: Int): ToolType? {
        if (toolType == MotionEvent.TOOL_TYPE_ERASER) return ToolType.ERASER
        if (!isStylusButtonPressed(event)) return null
        return when (toolConfig.stylusButtonAction) {
            StylusButtonAction.ERASER -> ToolType.ERASER
            StylusButtonAction.LASSO -> ToolType.LASSO
            StylusButtonAction.HIGHLIGHTER -> ToolType.HIGHLIGHTER
            StylusButtonAction.UNDO -> null
        }
    }

    private fun findPageIndexAtWorld(wx: Float, wy: Float): Int {
        var bestIdx = 0
        var bestDist = Float.POSITIVE_INFINITY
        for (i in pageRects.indices) {
            val r = pageRects[i]
            if (wx >= r.left - 12f && wx <= r.right + 12f && wy >= r.top - 12f && wy <= r.bottom + 12f) return i
            val dx = when {
                wx < r.left -> r.left - wx
                wx > r.right -> wx - r.right
                else -> 0f
            }
            val dy = when {
                wy < r.top -> r.top - wy
                wy > r.bottom -> wy - r.bottom
                else -> 0f
            }
            val d = hypot(dx, dy)
            if (d < bestDist) {
                bestDist = d; bestIdx = i
            }
        }
        return bestIdx
    }

    private fun toObjectLocalCentered(px: Float, py: Float, obj: CanvasObject): Pair<Float, Float> {
        val cx = obj.x + obj.width * 0.5f
        val cy = obj.y + obj.height * 0.5f
        val dx = px - cx
        val dy = py - cy
        if (obj.rotationDeg == 0f) return dx to dy
        val rad = Math.toRadians(-obj.rotationDeg.toDouble())
        val rx = (dx * cos(rad) - dy * sin(rad)).toFloat()
        val ry = (dx * sin(rad) + dy * cos(rad)).toFloat()
        return rx to ry
    }

    private fun isPointInObject(px: Float, py: Float, obj: CanvasObject, pad: Float = 0f): Boolean {
        val (rx, ry) = toObjectLocalCentered(px, py, obj)
        return abs(rx) <= obj.width * 0.5f + pad && abs(ry) <= obj.height * 0.5f + pad
    }

    private fun beginToolAction(event: MotionEvent, pointerIndex: Int) {
        snappedToRulerThisStroke = false
        var sx = event.getX(pointerIndex)
        var sy = event.getY(pointerIndex)

        val effectiveTool = tempStylusTool ?: toolConfig.activeTool

        if (toolToBrush(effectiveTool) != null) {
            snapScreenPointToRulerIfNear(sx, sy)?.let { (rx, ry) -> sx = rx; sy = ry }
        }

        val wx = (sx - offsetX) / scaleFactor
        val wy = (sy - offsetY) / scaleFactor
        val pageIdx = findPageIndexAtWorld(wx, wy)
        val rect = pageRects.getOrNull(pageIdx) ?: return
        val lx = wx - rect.left
        val ly = wy - rect.top

        if (effectiveTool == ToolType.LASSO) {
            val handleHit = 32f / scaleFactor
            val stemLen = 28f / scaleFactor
            val objs = objectsByPage[pageIdx].orEmpty()

            // 1. Check top-center green Rotate handle first
            val rotateHitObj = objs.lastOrNull { o ->
                val (rx, ry) = toObjectLocalCentered(lx, ly, o)
                hypot(rx, ry - (-o.height * 0.5f - stemLen)) <= handleHit
            }
            if (rotateHitObj != null) {
                draggingObject = rotateHitObj
                draggingObjectPageIndex = pageIdx
                draggingObjectMode = 3
                dragObjInitObj = rotateHitObj
                val cx = rotateHitObj.x + rotateHitObj.width * 0.5f
                val cy = rotateHitObj.y + rotateHitObj.height * 0.5f
                dragObjStartAngle = Math.toDegrees(atan2((ly - cy).toDouble(), (lx - cx).toDouble())).toFloat()
                dragObjMoved = true
                return
            }

            // 2. Check bottom-right blue Resize handle
            val resizeHitObj = objs.lastOrNull { o ->
                val (rx, ry) = toObjectLocalCentered(lx, ly, o)
                hypot(rx - o.width * 0.5f, ry - o.height * 0.5f) <= handleHit
            }
            if (resizeHitObj != null) {
                draggingObject = resizeHitObj
                draggingObjectPageIndex = pageIdx
                draggingObjectMode = 2
                dragObjInitObj = resizeHitObj
                dragObjAspect = resizeHitObj.width / max(1f, resizeHitObj.height)
                dragObjMoved = true
                return
            }

            // 3. Check inside object body (Move or Tap to Edit/Delete)
            val hitObj = objs.lastOrNull { o -> isPointInObject(lx, ly, o, pad = 4f / scaleFactor) }
            if (hitObj != null) {
                draggingObject = hitObj
                draggingObjectPageIndex = pageIdx
                draggingObjectMode = 1
                dragObjInitObj = hitObj
                dragObjOffsetX = lx - hitObj.x
                dragObjOffsetY = ly - hitObj.y
                dragObjMoved = false
                return
            }

            if (pageIdx == selectedPageIndex && selectedStrokeIds.isNotEmpty()) {
                val box = selectionBoundsLocal
                if (box != null) {
                    if (hypot(lx - box.right, ly - box.bottom) <= handleHit) {
                        lassoDragMode = 2
                        lassoDragStartX = lx; lassoDragStartY = ly
                        lassoDeltaX = 0f; lassoDeltaY = 0f; lassoScaleX = 1f; lassoScaleY = 1f
                        return
                    }
                    if (box.contains(lx, ly)) {
                        lassoDragMode = 1
                        lassoDragStartX = lx; lassoDragStartY = ly
                        lassoDeltaX = 0f; lassoDeltaY = 0f; lassoScaleX = 1f; lassoScaleY = 1f
                        return
                    }
                }
            }
            clearSelection()
            lassoPageIndex = pageIdx
            lassoDrawPoints = mutableListOf(StrokePoint(lx, ly))
            invalidate()
            return
        }

        clearSelection()

        if (effectiveTool == ToolType.ERASER) {
            eraserPageIndex = pageIdx
            eraserCursorWorldX = wx
            eraserCursorWorldY = wy
            erasingWorkingList = strokesByPage[pageIdx].orEmpty().toMutableList()
            erasedOriginals.clear()
            erasedAddedFragments.clear()
            eraseAtPageLocal(lx, ly)
            invalidate()
            return
        }

        val brush = toolToBrush(effectiveTool) ?: return
        val cfg = toolConfig.brushes[brush] ?: return
        onDrawingActiveChanged?.invoke(true)
        activePageIndex = pageIdx
        strokeStartTimeMs = event.eventTime
        hasSnappedCurrentStroke = false
        activePoints = mutableListOf(
            StrokePoint(
                x = lx,
                y = ly,
                pressure = extractPressure(event, pointerIndex),
                tilt = event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex),
                timestampMs = 0L
            )
        )
        activeStroke = VectorStroke(
            brush = brush,
            colorArgb = cfg.colorArgb,
            width = cfg.width,
            opacity = cfg.opacity,
            points = activePoints
        )
        invalidate()
    }

    private fun continueToolAction(event: MotionEvent, pointerIndex: Int) {
        if (draggingObject != null && draggingObjectPageIndex >= 0) {
            val rect = pageRects.getOrNull(draggingObjectPageIndex) ?: return
            val lx = (event.getX(pointerIndex) - offsetX) / scaleFactor - rect.left
            val ly = (event.getY(pointerIndex) - offsetY) / scaleFactor - rect.top
            val obj = draggingObject!!
            val initObj = dragObjInitObj ?: obj

            when (draggingObjectMode) {
                3 -> {
                    // Rotate smoothly around object center with soft magnetic snap at 0°, 90°, 180°, 270°
                    val cx = initObj.x + initObj.width * 0.5f
                    val cy = initObj.y + initObj.height * 0.5f
                    val currAngle = Math.toDegrees(atan2((ly - cy).toDouble(), (lx - cx).toDouble())).toFloat()
                    var deg = ((initObj.rotationDeg + (currAngle - dragObjStartAngle)) % 360f + 360f) % 360f
                    for (snap in listOf(0f, 90f, 180f, 270f, 360f)) {
                        if (abs(deg - snap) < 4.5f) {
                            deg = snap % 360f
                            break
                        }
                    }
                    draggingObject = obj.copy(rotationDeg = deg)
                    dragObjMoved = true
                }
                2 -> {
                    // Resize in object's unrotated local frame so resizing works at ANY angle!
                    val (rx, ry) = toObjectLocalCentered(lx, ly, initObj)
                    val maxW = max(80f, rect.width() * 0.95f)
                    val maxH = max(60f, rect.height() * 0.95f)
                    val rawW = (rx + initObj.width * 0.5f).coerceIn(64f, maxW)
                    val rawH = (ry + initObj.height * 0.5f).coerceIn(48f, maxH)

                    val finalW: Float
                    val finalH: Float
                    val newFontSize: Float
                    if (initObj.type == com.inkflow.pdfnotes.model.CanvasObjectType.IMAGE) {
                        val hFromW = (rawW / max(0.15f, dragObjAspect)).coerceIn(48f, maxH)
                        finalH = hFromW
                        finalW = (finalH * dragObjAspect).coerceIn(64f, maxW)
                        newFontSize = initObj.fontSizeSp
                    } else {
                        finalW = rawW
                        finalH = rawH
                        val scaleRatio = (finalH / max(24f, initObj.height))
                        newFontSize = (initObj.fontSizeSp * (0.45f + 0.55f * scaleRatio)).coerceIn(10f, 64f)
                    }

                    // Keep top-left corner anchored in rotated space
                    val dw = (finalW - initObj.width) * 0.5f
                    val dh = (finalH - initObj.height) * 0.5f
                    val rad = Math.toRadians(initObj.rotationDeg.toDouble())
                    val shiftCx = (dw * cos(rad) - dh * sin(rad)).toFloat()
                    val shiftCy = (dw * sin(rad) + dh * cos(rad)).toFloat()
                    val newCx = initObj.x + initObj.width * 0.5f + shiftCx
                    val newCy = initObj.y + initObj.height * 0.5f + shiftCy

                    draggingObject = obj.copy(
                        x = newCx - finalW * 0.5f,
                        y = newCy - finalH * 0.5f,
                        width = finalW,
                        height = finalH,
                        fontSizeSp = newFontSize
                    )
                    dragObjMoved = true
                }
                else -> {
                    // Move freely
                    val nextX = (lx - dragObjOffsetX).coerceIn(-obj.width * 0.4f, rect.width() - obj.width * 0.6f)
                    val nextY = (ly - dragObjOffsetY).coerceIn(-obj.height * 0.4f, rect.height() - obj.height * 0.6f)
                    if (hypot(nextX - obj.x, nextY - obj.y) > 4f) dragObjMoved = true
                    draggingObject = obj.copy(x = nextX, y = nextY)
                }
            }
            invalidate()
            return
        }

        val effectiveTool = tempStylusTool ?: toolConfig.activeTool

        if (effectiveTool == ToolType.LASSO) {
            val targetPage = if (lassoDragMode != 0) selectedPageIndex else lassoPageIndex
            val rect = pageRects.getOrNull(targetPage) ?: return
            val lx = (event.getX(pointerIndex) - offsetX) / scaleFactor - rect.left
            val ly = (event.getY(pointerIndex) - offsetY) / scaleFactor - rect.top

            if (lassoDragMode == 1) {
                lassoDeltaX = lx - lassoDragStartX
                lassoDeltaY = ly - lassoDragStartY
                invalidate()
            } else if (lassoDragMode == 2) {
                val box = selectionBoundsLocal ?: return
                lassoScaleX = ((lx - box.left) / max(16f, box.width())).coerceIn(0.25f, 4.0f)
                lassoScaleY = ((ly - box.top) / max(16f, box.height())).coerceIn(0.25f, 4.0f)
                invalidate()
            } else if (lassoPageIndex >= 0) {
                val prev = lassoDrawPoints.lastOrNull()
                if (prev == null || hypot(lx - prev.x, ly - prev.y) >= 3f / scaleFactor) {
                    lassoDrawPoints.add(StrokePoint(lx, ly))
                    invalidate()
                }
            }
            return
        }

        if (effectiveTool == ToolType.ERASER) {
            val rect = pageRects.getOrNull(eraserPageIndex) ?: return
            for (h in 0 until event.historySize) {
                val wx = (event.getHistoricalX(pointerIndex, h) - offsetX) / scaleFactor
                val wy = (event.getHistoricalY(pointerIndex, h) - offsetY) / scaleFactor
                eraserCursorWorldX = wx; eraserCursorWorldY = wy
                eraseAtPageLocal(wx - rect.left, wy - rect.top)
            }
            val wx = (event.getX(pointerIndex) - offsetX) / scaleFactor
            val wy = (event.getY(pointerIndex) - offsetY) / scaleFactor
            eraserCursorWorldX = wx; eraserCursorWorldY = wy
            eraseAtPageLocal(wx - rect.left, wy - rect.top)
            invalidate()
            return
        }

        val stroke = activeStroke ?: return
        val rect = pageRects.getOrNull(activePageIndex) ?: return
        val minStep = 1.1f / scaleFactor
        val alpha = (1f - stabilization.coerceIn(0f, 0.75f))
        var movedDistance = 0f

        fun appendSample(rawSx: Float, rawSy: Float, pressure: Float, tilt: Float, ts: Long) {
            var sx = rawSx
            var sy = rawSy
            if (snappedToRulerThisStroke) {
                snapScreenPointToRulerIfNear(sx, sy)?.let { (rx, ry) -> sx = rx; sy = ry }
            }
            val rawLx = (sx - offsetX) / scaleFactor - rect.left
            val rawLy = (sy - offsetY) / scaleFactor - rect.top
            val prev = activePoints.lastOrNull()
            val fx = if (prev != null && !snappedToRulerThisStroke) prev.x + alpha * (rawLx - prev.x) else rawLx
            val fy = if (prev != null && !snappedToRulerThisStroke) prev.y + alpha * (rawLy - prev.y) else rawLy
            val d = if (prev == null) minStep else hypot(fx - prev.x, fy - prev.y)
            if (d >= minStep) {
                movedDistance += d
                if (!hasSnappedCurrentStroke) {
                    activePoints.add(StrokePoint(fx, fy, pressure, tilt, ts))
                }
            }
        }

        for (h in 0 until event.historySize) {
            appendSample(
                event.getHistoricalX(pointerIndex, h),
                event.getHistoricalY(pointerIndex, h),
                extractHistoricalPressure(event, pointerIndex, h),
                event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pointerIndex, h),
                event.getHistoricalEventTime(h) - strokeStartTimeMs
            )
        }
        appendSample(
            event.getX(pointerIndex),
            event.getY(pointerIndex),
            extractPressure(event, pointerIndex),
            event.getAxisValue(MotionEvent.AXIS_TILT, pointerIndex),
            event.eventTime - strokeStartTimeMs
        )

        if (toolConfig.holdToSnapShapes && !hasSnappedCurrentStroke && !snappedToRulerThisStroke && movedDistance > 1.8f / scaleFactor) {
            snapHandler.removeCallbacks(snapRunnable)
            snapHandler.postDelayed(snapRunnable, SNAP_HOLD_MS)
        }

        activeStroke = stroke.copy(points = activePoints)
        invalidate()
    }

    private fun finishToolAction() {
        snapHandler.removeCallbacks(snapRunnable)
        eraserCursorWorldX = null
        eraserCursorWorldY = null
        snappedToRulerThisStroke = false

        if (draggingObject != null && draggingObjectPageIndex >= 0) {
            val obj = draggingObject!!
            val pIdx = draggingObjectPageIndex
            val wasMoved = dragObjMoved
            draggingObject = null
            draggingObjectPageIndex = -1
            draggingObjectMode = 0
            dragObjInitObj = null
            if (wasMoved) {
                val nextList = objectsByPage[pIdx].orEmpty().map { if (it.id == obj.id) obj else it }
                objectsByPage = objectsByPage.toMutableMap().apply { put(pIdx, nextList) }
                onObjectMoved?.invoke(pIdx, obj)
            } else {
                onObjectTapped?.invoke(pIdx, obj)
            }
            invalidate()
            return
        }

        if (lassoDragMode != 0) {
            val pageIdx = selectedPageIndex
            val box = selectionBoundsLocal
            if (pageIdx >= 0 && box != null && (lassoDeltaX != 0f || lassoDeltaY != 0f || lassoScaleX != 1f || lassoScaleY != 1f)) {
                val originals = strokesByPage[pageIdx].orEmpty().filter { it.id in selectedStrokeIds }
                val transformed = originals.map {
                    transformStroke(it, lassoDeltaX, lassoDeltaY, lassoScaleX, lassoScaleY, box.left, box.top)
                }
                if (originals.isNotEmpty()) {
                    // Optimistic local update to prevent 1-frame snap-back flicker
                    val origIds = originals.map { it.id }.toSet()
                    val nextList = strokesByPage[pageIdx].orEmpty().filterNot { it.id in origIds } + transformed
                    strokesByPage = strokesByPage.toMutableMap().apply { put(pageIdx, nextList) }
                    onCommitCommand?.invoke(HistoryCommand.ReplaceStrokes(pageIdx, originals, transformed))
                    recomputeSelectionBounds(transformed)
                }
            }
            lassoDragMode = 0
            lassoDeltaX = 0f; lassoDeltaY = 0f; lassoScaleX = 1f; lassoScaleY = 1f
            invalidate()
            return
        }

        if (lassoPageIndex >= 0) {
            val pageIdx = lassoPageIndex
            val poly = lassoDrawPoints.toList()
            lassoPageIndex = -1
            lassoDrawPoints.clear()
            if (poly.size >= 3) {
                val pageStrokes = strokesByPage[pageIdx].orEmpty()
                val hits = pageStrokes.filter { s -> s.points.any { pt -> isPointInPolygon(pt.x, pt.y, poly) } }
                if (hits.isNotEmpty()) {
                    selectedPageIndex = pageIdx
                    selectedStrokeIds = hits.map { it.id }.toMutableSet()
                    recomputeSelectionBounds(hits)
                    onSelectionChanged?.invoke(hits.size)
                }
            }
            invalidate()
            return
        }

        if (erasingWorkingList != null && eraserPageIndex >= 0) {
            val targetPage = eraserPageIndex
            val survivingSnapshot = erasingWorkingList!!.toList()
            val removed = erasedOriginals.values.toList()
            val added = erasedAddedFragments.values.toList()
            erasingWorkingList = null
            eraserPageIndex = -1
            erasedOriginals.clear()
            erasedAddedFragments.clear()
            if (removed.isNotEmpty() || added.isNotEmpty()) {
                // Optimistic local update so erased strokes never flash back
                strokesByPage = strokesByPage.toMutableMap().apply { put(targetPage, survivingSnapshot) }
                val cmd = if (added.isEmpty()) HistoryCommand.RemoveStrokes(targetPage, removed)
                else HistoryCommand.ReplaceStrokes(targetPage, removed, added)
                onCommitCommand?.invoke(cmd)
            }
            invalidate()
            return
        }

        val finalized = activeStroke
        val targetPage = activePageIndex
        activeStroke = null
        activePageIndex = -1
        hasSnappedCurrentStroke = false
        if (finalized != null) {
            onDrawingActiveChanged?.invoke(false)
            if (targetPage >= 0 && finalized.points.isNotEmpty()) {
                val immutablePoints = finalized.points.toList()
                val ready = finalized.copy(
                    points = immutablePoints,
                    bounds = computeBounds(immutablePoints, finalized.width * 1.5f)
                )
                // Optimistically append to local strokesByPage BEFORE invalidate() so the stroke
                // NEVER disappears for 0.1-0.2s while waiting for Compose recomposition!
                val currentList = strokesByPage[targetPage].orEmpty()
                strokesByPage = strokesByPage.toMutableMap().apply { put(targetPage, currentList + ready) }
                onCommitCommand?.invoke(HistoryCommand.AddStroke(targetPage, ready))
            }
        }
        invalidate()
    }

    private fun cancelActiveAction() {
        snapHandler.removeCallbacks(snapRunnable)
        if (activeStroke != null) onDrawingActiveChanged?.invoke(false)
        activeStroke = null
        activePageIndex = -1
        erasingWorkingList = null
        eraserPageIndex = -1
        eraserCursorWorldX = null
        eraserCursorWorldY = null
        lassoPageIndex = -1
        lassoDrawPoints.clear()
        lassoDragMode = 0
        draggingObject = null
        draggingObjectMode = 0
        dragObjInitObj = null
        invalidate()
    }

    private fun eraseAtPageLocal(lx: Float, ly: Float) {
        val working = erasingWorkingList ?: return
        val worldRadius = toolConfig.eraserRadius / scaleFactor
        var changed = false

        // Also allow Eraser to delete Sticky Notes, Text Boxes, and Images on contact (even when rotated)
        val pageObjs = objectsByPage[eraserPageIndex].orEmpty()
        if (pageObjs.isNotEmpty()) {
            val hitObj = pageObjs.lastOrNull { o ->
                isPointInObject(lx, ly, o, pad = worldRadius * 0.4f)
            }
            if (hitObj != null) {
                val remainingObjs = pageObjs.filterNot { it.id == hitObj.id }
                objectsByPage = objectsByPage.toMutableMap().apply { put(eraserPageIndex, remainingObjs) }
                onObjectDeleted?.invoke(eraserPageIndex, hitObj.id)
            }
        }

        if (toolConfig.eraserMode == EraserMode.STROKE) {
            val iter = working.iterator()
            while (iter.hasNext()) {
                val stroke = iter.next()
                if (hitTestStroke(stroke, lx, ly, worldRadius)) {
                    iter.remove()
                    changed = true
                    if (!erasedAddedFragments.containsKey(stroke.id)) erasedOriginals[stroke.id] = stroke
                    else erasedAddedFragments.remove(stroke.id)
                }
            }
        } else {
            val next = mutableListOf<VectorStroke>()
            for (stroke in working) {
                val (modified, replacements) = splitStrokeByAreaEraser(stroke, lx, ly, worldRadius)
                if (modified) {
                    changed = true
                    if (!erasedAddedFragments.containsKey(stroke.id)) erasedOriginals[stroke.id] = stroke
                    else erasedAddedFragments.remove(stroke.id)
                    for (frag in replacements) {
                        erasedAddedFragments[frag.id] = frag
                        next.add(frag)
                    }
                } else next.add(stroke)
            }
            if (changed) {
                working.clear()
                working.addAll(next)
            }
        }
    }

    private fun isStylusButtonPressed(event: MotionEvent): Boolean {
        val state = event.buttonState
        return (state and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0 ||
            (state and MotionEvent.BUTTON_STYLUS_SECONDARY) != 0 ||
            (state and MotionEvent.BUTTON_TERTIARY) != 0
    }

    private fun extractPressure(event: MotionEvent, pointerIndex: Int): Float {
        return if (event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS) {
            (event.getPressure(pointerIndex) * pressureSensitivity).coerceIn(0.06f, 1.0f)
        } else 0.5f
    }

    private fun extractHistoricalPressure(event: MotionEvent, pointerIndex: Int, pos: Int): Float {
        return if (event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS) {
            (event.getHistoricalPressure(pointerIndex, pos) * pressureSensitivity).coerceIn(0.06f, 1.0f)
        } else 0.5f
    }

    private fun spacing(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1))
    }

    private fun toolToBrush(tool: ToolType): BrushType? = when (tool) {
        ToolType.BALLPOINT -> BrushType.BALLPOINT
        ToolType.FOUNTAIN -> BrushType.FOUNTAIN
        ToolType.PENCIL -> BrushType.PENCIL
        ToolType.HIGHLIGHTER -> BrushType.HIGHLIGHTER
        else -> null
    }
}

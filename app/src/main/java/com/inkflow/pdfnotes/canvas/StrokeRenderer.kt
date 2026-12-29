package com.inkflow.pdfnotes.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import com.inkflow.pdfnotes.model.BrushType
import com.inkflow.pdfnotes.model.CanvasObject
import com.inkflow.pdfnotes.model.CanvasObjectType
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.VectorStroke
import com.inkflow.pdfnotes.model.resolveInkColor
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private data class WidthPathBatch(
    val width: Float,
    val path: Path
)

private sealed class CompiledStroke {
    data class SingleDot(val x: Float, val y: Float, val radius: Float) : CompiledStroke()
    data class HighlighterPath(val path: Path) : CompiledStroke()
    data class BatchedPenPaths(val batches: List<WidthPathBatch>) : CompiledStroke()
    data class PencilBuckets(
        val dotSize: Float,
        val buckets: Array<FloatArray>,
        val alphas: FloatArray
    ) : CompiledStroke()
}

private data class StrokeCacheKey(
    val id: String,
    val pointCount: Int,
    val widthBits: Int,
    val brush: BrushType,
    val firstXBits: Int,
    val lastXBits: Int
)

private data class TextLayoutKey(
    val text: String,
    val textSizeBits: Int,
    val maxWidth: Int,
    val color: Int
)

/**
 * High-performance shared native Android Canvas renderer used by both InkCanvasView
 * and the PDF exporters.
 *
 * Performance optimizations:
 * - Pre-compiles & caches batched vector Paths per stroke (cuts 100+ drawPath calls/stroke down to ~1-8)
 * - Pre-computes Pencil grain dots into 4 alpha-bucketed FloatArrays rendered with GPU drawPoints()
 * - Caches StaticLayout instances for Text Boxes & Sticky Notes so typing-heavy pages never re-shape text per frame
 * - Thread-local reusable Paints to eliminate per-frame allocations
 */
object StrokeRenderer {

    private val strokeCache = object : LruCache<StrokeCacheKey, CompiledStroke>(900) {}
    private val textLayoutCache = object : LruCache<TextLayoutKey, StaticLayout>(256) {}

    private val multiplyXfer = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    private val screenXfer = PorterDuffXfermode(PorterDuff.Mode.SCREEN)

    private class ReusablePaints {
        val bgPaint = Paint().apply { style = Paint.Style.FILL }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.2f; style = Paint.Style.STROKE }
        val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1.6f; style = Paint.Style.STROKE }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

        val highlighterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.ROUND
        }
        val penPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        val pencilPointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
        }
        val objBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val objStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f }
        val objTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        val objBmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val tmpRect = RectF()
    }

    private val threadPaints = object : ThreadLocal<ReusablePaints>() {
        override fun initialValue(): ReusablePaints = ReusablePaints()
    }

    fun drawPaperTemplate(
        canvas: Canvas,
        width: Float,
        height: Float,
        template: PaperTemplate,
        darkPaper: Boolean
    ) {
        val paints = threadPaints.get()!!
        paints.bgPaint.color = if (darkPaper) 0xFF161920.toInt() else 0xFFFCFBF9.toInt()
        canvas.drawRect(0f, 0f, width, height, paints.bgPaint)

        if (template == PaperTemplate.BLANK) return

        paints.linePaint.color = if (darkPaper) 0x16FFFFFF else 0x180F172A
        paints.marginPaint.color = if (darkPaper) 0x48EF6C6C else 0x48DC4444
        paints.dotPaint.color = if (darkPaper) 0x2EFFFFFF else 0x320F172A

        val spacing = 34f
        when (template) {
            PaperTemplate.LINED -> {
                var y = 76f
                while (y < height - 32f) {
                    canvas.drawLine(0f, y, width, y, paints.linePaint)
                    y += spacing
                }
                val marginX = width * 0.11f
                canvas.drawLine(marginX, 0f, marginX, height, paints.marginPaint)
            }
            PaperTemplate.GRID -> {
                val step = 30f
                var x = step
                while (x < width) {
                    canvas.drawLine(x, 0f, x, height, paints.linePaint)
                    x += step
                }
                var y = step
                while (y < height) {
                    canvas.drawLine(0f, y, width, y, paints.linePaint)
                    y += step
                }
            }
            PaperTemplate.DOTTED -> {
                val step = 30f
                val cols = ((width - 1f) / step).toInt().coerceAtLeast(0)
                val rows = ((height - 1f) / step).toInt().coerceAtLeast(0)
                if (cols > 0 && rows > 0) {
                    val pts = FloatArray(cols * rows * 2)
                    var idx = 0
                    var x = step
                    while (x < width && idx < pts.size - 1) {
                        var y = step
                        while (y < height && idx < pts.size - 1) {
                            pts[idx++] = x
                            pts[idx++] = y
                            y += step
                        }
                        x += step
                    }
                    paints.dotPaint.strokeWidth = 3f
                    paints.dotPaint.strokeCap = Paint.Cap.ROUND
                    canvas.drawPoints(pts, 0, idx, paints.dotPaint)
                }
            }
            PaperTemplate.CORNELL -> {
                val headerY = height * 0.1f
                val cueX = width * 0.28f
                val summaryY = height * 0.8f
                var y = headerY + spacing
                while (y < summaryY) {
                    canvas.drawLine(cueX, y, width, y, paints.linePaint)
                    y += spacing
                }
                canvas.drawLine(0f, headerY, width, headerY, paints.marginPaint)
                canvas.drawLine(cueX, headerY, cueX, summaryY, paints.marginPaint)
                canvas.drawLine(0f, summaryY, width, summaryY, paints.marginPaint)
            }
            PaperTemplate.BLANK -> Unit
        }
    }

    fun drawStrokesLayered(
        canvas: Canvas,
        strokes: List<VectorStroke>,
        invertForDarkPaper: Boolean
    ) {
        if (strokes.isEmpty()) return
        // Pass 1: Highlighters behind dark ink
        for (i in strokes.indices) {
            val stroke = strokes[i]
            if (stroke.brush == BrushType.HIGHLIGHTER) {
                drawSingleStroke(canvas, stroke, invertForDarkPaper)
            }
        }
        // Pass 2: Pens & Pencils on top
        for (i in strokes.indices) {
            val stroke = strokes[i]
            if (stroke.brush != BrushType.HIGHLIGHTER) {
                drawSingleStroke(canvas, stroke, invertForDarkPaper)
            }
        }
    }

    fun drawSingleStroke(
        canvas: Canvas,
        stroke: VectorStroke,
        invertForDarkPaper: Boolean,
        useCache: Boolean = true
    ) {
        val pts = stroke.points
        if (pts.isEmpty()) return

        val resolvedColor = resolveInkColor(stroke.colorArgb, invertForDarkPaper)
        val alphaInt = (stroke.opacity.coerceIn(0.05f, 1f) * 255f).toInt()
        val colorWithAlpha = Color.argb(
            alphaInt,
            Color.red(resolvedColor),
            Color.green(resolvedColor),
            Color.blue(resolvedColor)
        )

        val compiled = if (useCache) {
            val key = StrokeCacheKey(
                id = stroke.id,
                pointCount = pts.size,
                widthBits = stroke.width.toRawBits(),
                brush = stroke.brush,
                firstXBits = pts.first().x.toRawBits(),
                lastXBits = pts.last().x.toRawBits()
            )
            strokeCache.get(key) ?: compileStroke(stroke).also { strokeCache.put(key, it) }
        } else {
            compileStroke(stroke)
        }

        val paints = threadPaints.get()!!
        when (compiled) {
            is CompiledStroke.SingleDot -> {
                paints.fillPaint.color = colorWithAlpha
                canvas.drawCircle(compiled.x, compiled.y, compiled.radius, paints.fillPaint)
            }
            is CompiledStroke.HighlighterPath -> {
                val p = paints.highlighterPaint
                p.color = colorWithAlpha
                p.strokeWidth = stroke.width
                p.xfermode = if (invertForDarkPaper) screenXfer else multiplyXfer
                canvas.drawPath(compiled.path, p)
                p.xfermode = null
            }
            is CompiledStroke.BatchedPenPaths -> {
                val p = paints.penPaint
                p.color = colorWithAlpha
                val batches = compiled.batches
                for (i in batches.indices) {
                    val b = batches[i]
                    p.strokeWidth = b.width
                    canvas.drawPath(b.path, p)
                }
            }
            is CompiledStroke.PencilBuckets -> {
                val p = paints.pencilPointPaint
                p.strokeWidth = compiled.dotSize
                val r = Color.red(resolvedColor)
                val g = Color.green(resolvedColor)
                val b = Color.blue(resolvedColor)
                for (bi in compiled.buckets.indices) {
                    val arr = compiled.buckets[bi]
                    if (arr.isEmpty()) continue
                    val a = (stroke.opacity * compiled.alphas[bi] * 255f).toInt().coerceIn(18, 225)
                    p.color = Color.argb(a, r, g, b)
                    canvas.drawPoints(arr, p)
                }
            }
        }
    }

    private fun compileStroke(stroke: VectorStroke): CompiledStroke {
        val pts = stroke.points
        if (pts.size == 1) {
            return CompiledStroke.SingleDot(pts[0].x, pts[0].y, stroke.width * 0.5f)
        }
        return when (stroke.brush) {
            BrushType.HIGHLIGHTER -> {
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (i in 1 until pts.size - 1) {
                        val midX = (pts[i].x + pts[i + 1].x) * 0.5f
                        val midY = (pts[i].y + pts[i + 1].y) * 0.5f
                        quadTo(pts[i].x, pts[i].y, midX, midY)
                    }
                    lineTo(pts.last().x, pts.last().y)
                }
                CompiledStroke.HighlighterPath(path)
            }
            BrushType.FOUNTAIN -> compileBatchedPen(stroke, isFountain = true)
            BrushType.BALLPOINT -> compileBatchedPen(stroke, isFountain = false)
            BrushType.PENCIL -> compilePencil(stroke)
        }
    }

    /**
     * Merges consecutive quadratic segments with nearly identical quantized stroke widths into
     * continuous Paths. Cuts drawPath() calls from 100-300 per stroke down to ~1-8 while
     * preserving smooth Bézier curves and fountain-pen pressure taper!
     */
    private fun compileBatchedPen(stroke: VectorStroke, isFountain: Boolean): CompiledStroke.BatchedPenPaths {
        val pts = stroke.points
        val batches = ArrayList<WidthPathBatch>(8)
        val quantStep = max(0.30f, stroke.width * 0.08f)

        var prevX = pts[0].x
        var prevY = pts[0].y
        var currentBatchWidth = -1f
        var currentPath: Path? = null

        for (i in 1 until pts.size) {
            val curr = pts[i]
            val prev = pts[i - 1]
            val next = if (i + 1 < pts.size) pts[i + 1] else null
            val endX = if (next != null) (curr.x + next.x) * 0.5f else curr.x
            val endY = if (next != null) (curr.y + next.y) * 0.5f else curr.y

            val p = curr.pressure.coerceIn(0.1f, 1.0f)
            val widthMult = if (isFountain) {
                val dt = max(1L, curr.timestampMs - prev.timestampMs).toFloat()
                val speed = hypot(curr.x - prev.x, curr.y - prev.y) / dt
                val velFactor = max(0.55f, min(1.2f, 1.15f - speed * 0.25f))
                (0.35f + p.toDouble().pow(1.15).toFloat() * 1.25f) * velFactor
            } else {
                0.78f + p * 0.42f
            }

            val rawW = max(0.9f, stroke.width * widthMult)
            val qW = (rawW / quantStep).roundToInt() * quantStep

            if (currentPath == null || kotlin.math.abs(qW - currentBatchWidth) >= quantStep * 0.9f) {
                currentPath = Path().apply { moveTo(prevX, prevY) }
                currentBatchWidth = qW
                batches.add(WidthPathBatch(qW, currentPath))
            }
            currentPath.quadTo(curr.x, curr.y, endX, endY)

            prevX = endX
            prevY = endY
        }
        return CompiledStroke.BatchedPenPaths(batches)
    }

    /**
     * Precomputes textured graphite grain points into 4 pressure-alpha buckets rendered with
     * hardware drawPoints() instead of thousands of individual drawRect() calls per frame.
     */
    private fun compilePencil(stroke: VectorStroke): CompiledStroke.PencilBuckets {
        val pts = stroke.points
        fun hash(n: Int): Float {
            val s = sin(n * 127.1 + 311.7) * 43758.5453
            return (s - floor(s)).toFloat()
        }

        val bucketLists = Array(4) { ArrayList<Float>(128) }
        val bucketAlphas = floatArrayOf(0.32f, 0.46f, 0.60f, 0.74f)

        for (i in pts.indices) {
            val curr = pts[i]
            val prev = if (i > 0) pts[i - 1] else curr
            val dist = hypot(curr.x - prev.x, curr.y - prev.y)
            val steps = max(1, (dist / 3.2f).toInt()).coerceAtMost(24)
            val tiltBoost = 1f + curr.tilt.coerceIn(0f, 1.2f) * 1.1f
            val radius = max(0.8f, stroke.width * 0.5f * (0.55f + curr.pressure * 0.65f) * tiltBoost)
            val grains = max(2, (radius * 1.8f).toInt()).coerceAtMost(14)

            val bucketIdx = (curr.pressure.coerceIn(0f, 0.999f) * 4f).toInt().coerceIn(0, 3)
            val target = bucketLists[bucketIdx]

            for (s in 0 until steps) {
                val t = s.toFloat() / steps
                val bx = prev.x + (curr.x - prev.x) * t
                val by = prev.y + (curr.y - prev.y) * t
                for (k in 0 until grains) {
                    val seed = i * 97 + s * 31 + k * 13
                    val angle = hash(seed) * (Math.PI * 2.0)
                    val ro = sqrt(hash(seed + 1).toDouble()).toFloat() * radius
                    target.add(bx + cos(angle).toFloat() * ro)
                    target.add(by + sin(angle).toFloat() * ro)
                }
            }
        }

        val arrays = Array(4) { idx ->
            val list = bucketLists[idx]
            FloatArray(list.size) { list[it] }
        }
        val dotSize = (1.25f + stroke.width * 0.08f).coerceIn(1.2f, 2.6f)
        return CompiledStroke.PencilBuckets(dotSize, arrays, bucketAlphas)
    }

    fun drawCanvasObjects(
        canvas: Canvas,
        objects: List<CanvasObject>,
        imageLoader: (String) -> Bitmap?,
        invertForDarkPaper: Boolean
    ) {
        if (objects.isEmpty()) return
        val paints = threadPaints.get()!!
        val bgPaint = paints.objBgPaint
        val strokePaint = paints.objStrokePaint
        val textPaint = paints.objTextPaint
        val bmpPaint = paints.objBmpPaint
        val rect = paints.tmpRect

        for (i in objects.indices) {
            val obj = objects[i]
            rect.set(obj.x, obj.y, obj.x + obj.width, obj.y + obj.height)
            canvas.save()
            if (obj.rotationDeg != 0f) {
                canvas.rotate(obj.rotationDeg, rect.centerX(), rect.centerY())
            }
            when (obj.type) {
                CanvasObjectType.IMAGE -> {
                    val bmp = obj.imageFileName?.let(imageLoader)
                    if (bmp != null && !bmp.isRecycled) {
                        canvas.drawBitmap(bmp, null, rect, bmpPaint)
                    } else {
                        bgPaint.color = 0x2264748B
                        canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
                    }
                }
                CanvasObjectType.STICKY_NOTE -> {
                    bgPaint.color = obj.bgColorArgb
                    canvas.drawRoundRect(rect, 10f, 10f, bgPaint)
                    strokePaint.color = 0x28000000
                    canvas.drawRoundRect(rect, 10f, 10f, strokePaint)
                    canvas.clipRect(rect)
                    drawWrappedTextCached(
                        canvas = canvas,
                        text = obj.text,
                        color = 0xFF18181B.toInt(),
                        textSize = obj.fontSizeSp,
                        scratchPaint = textPaint,
                        x = rect.left + 10f,
                        y = rect.top + 10f,
                        maxWidth = (rect.width() - 20f).toInt().coerceAtLeast(24)
                    )
                }
                CanvasObjectType.TEXT_BOX -> {
                    canvas.clipRect(rect)
                    drawWrappedTextCached(
                        canvas = canvas,
                        text = obj.text,
                        color = resolveInkColor(obj.colorArgb, invertForDarkPaper),
                        textSize = obj.fontSizeSp,
                        scratchPaint = textPaint,
                        x = rect.left + 6f,
                        y = rect.top + 6f,
                        maxWidth = (rect.width() - 12f).toInt().coerceAtLeast(24)
                    )
                }
            }
            canvas.restore()
        }
    }

    private fun drawWrappedTextCached(
        canvas: Canvas,
        text: String,
        color: Int,
        textSize: Float,
        scratchPaint: TextPaint,
        x: Float,
        y: Float,
        maxWidth: Int
    ) {
        if (text.isBlank()) return
        val key = TextLayoutKey(text, textSize.toRawBits(), maxWidth, color)
        val layout = textLayoutCache.get(key) ?: run {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                this.textSize = textSize
            }
            StaticLayout.Builder
                .obtain(text, 0, text.length, tp, maxWidth)
                .setIncludePad(false)
                .build()
                .also { textLayoutCache.put(key, it) }
        }
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }
}

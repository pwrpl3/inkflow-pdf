package com.inkflow.pdfnotes.canvas

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.inkflow.pdfnotes.model.BrushType
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.VectorStroke
import com.inkflow.pdfnotes.model.resolveInkColor
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared native Android Canvas renderer used by both the interactive InkCanvasView
 * and the PdfDocument exporter so screen ink and exported PDF ink match faithfully.
 */
object StrokeRenderer {

    fun drawPaperTemplate(
        canvas: Canvas,
        width: Float,
        height: Float,
        template: PaperTemplate,
        darkPaper: Boolean
    ) {
        val bgPaint = Paint().apply {
            color = if (darkPaper) 0xFF161920.toInt() else 0xFFFCFBF9.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawRect(0f, 0f, width, height, bgPaint)

        if (template == PaperTemplate.BLANK) return

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkPaper) 0x16FFFFFF else 0x180F172A
            strokeWidth = 1.2f
            style = Paint.Style.STROKE
        }
        val marginPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkPaper) 0x48EF6C6C else 0x48DC4444
            strokeWidth = 1.6f
            style = Paint.Style.STROKE
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkPaper) 0x2EFFFFFF else 0x320F172A
            style = Paint.Style.FILL
        }

        val spacing = 34f
        when (template) {
            PaperTemplate.LINED -> {
                var y = 76f
                while (y < height - 32f) {
                    canvas.drawLine(0f, y, width, y, linePaint)
                    y += spacing
                }
                val marginX = width * 0.11f
                canvas.drawLine(marginX, 0f, marginX, height, marginPaint)
            }
            PaperTemplate.GRID -> {
                val step = 30f
                var x = step
                while (x < width) {
                    canvas.drawLine(x, 0f, x, height, linePaint)
                    x += step
                }
                var y = step
                while (y < height) {
                    canvas.drawLine(0f, y, width, y, linePaint)
                    y += step
                }
            }
            PaperTemplate.DOTTED -> {
                val step = 30f
                var x = step
                while (x < width) {
                    var y = step
                    while (y < height) {
                        canvas.drawCircle(x, y, 1.5f, dotPaint)
                        y += step
                    }
                    x += step
                }
            }
            PaperTemplate.CORNELL -> {
                val headerY = height * 0.1f
                val cueX = width * 0.28f
                val summaryY = height * 0.8f
                var y = headerY + spacing
                while (y < summaryY) {
                    canvas.drawLine(cueX, y, width, y, linePaint)
                    y += spacing
                }
                canvas.drawLine(0f, headerY, width, headerY, marginPaint)
                canvas.drawLine(cueX, headerY, cueX, summaryY, marginPaint)
                canvas.drawLine(0f, summaryY, width, summaryY, marginPaint)
            }
            PaperTemplate.BLANK -> Unit
        }
    }

    fun drawStrokesLayered(
        canvas: Canvas,
        strokes: List<VectorStroke>,
        invertForDarkPaper: Boolean
    ) {
        // Pass 1: Highlighters behind dark ink
        for (stroke in strokes) {
            if (stroke.brush == BrushType.HIGHLIGHTER) {
                drawSingleStroke(canvas, stroke, invertForDarkPaper)
            }
        }
        // Pass 2: Pens & Pencils on top
        for (stroke in strokes) {
            if (stroke.brush != BrushType.HIGHLIGHTER) {
                drawSingleStroke(canvas, stroke, invertForDarkPaper)
            }
        }
    }

    fun drawSingleStroke(
        canvas: Canvas,
        stroke: VectorStroke,
        invertForDarkPaper: Boolean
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

        when (stroke.brush) {
            BrushType.HIGHLIGHTER -> drawHighlighter(canvas, stroke, colorWithAlpha, invertForDarkPaper)
            BrushType.PENCIL -> drawPencil(canvas, stroke, resolvedColor, stroke.opacity)
            BrushType.FOUNTAIN -> drawPressurePen(canvas, stroke, colorWithAlpha, isFountain = true)
            BrushType.BALLPOINT -> drawPressurePen(canvas, stroke, colorWithAlpha, isFountain = false)
        }
    }

    private fun drawHighlighter(
        canvas: Canvas,
        stroke: VectorStroke,
        colorWithAlpha: Int,
        darkPaper: Boolean
    ) {
        val pts = stroke.points
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorWithAlpha
            strokeWidth = stroke.width
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.ROUND
            xfermode = PorterDuffXfermode(
                if (darkPaper) PorterDuff.Mode.SCREEN else PorterDuff.Mode.MULTIPLY
            )
        }
        if (pts.size == 1) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(pts[0].x, pts[0].y, stroke.width * 0.5f, paint)
            return
        }
        val path = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 1 until pts.size - 1) {
                val midX = (pts[i].x + pts[i + 1].x) * 0.5f
                val midY = (pts[i].y + pts[i + 1].y) * 0.5f
                quadTo(pts[i].x, pts[i].y, midX, midY)
            }
            lineTo(pts.last().x, pts.last().y)
        }
        canvas.drawPath(path, paint)
    }

    private fun drawPressurePen(
        canvas: Canvas,
        stroke: VectorStroke,
        colorWithAlpha: Int,
        isFountain: Boolean
    ) {
        val pts = stroke.points
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorWithAlpha
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        if (pts.size == 1) {
            paint.style = Paint.Style.FILL
            canvas.drawCircle(pts[0].x, pts[0].y, stroke.width * 0.5f, paint)
            return
        }

        val segPath = Path()
        var prevX = pts[0].x
        var prevY = pts[0].y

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

            paint.strokeWidth = max(0.9f, stroke.width * widthMult)
            segPath.reset()
            segPath.moveTo(prevX, prevY)
            segPath.quadTo(curr.x, curr.y, endX, endY)
            canvas.drawPath(segPath, paint)

            prevX = endX
            prevY = endY
        }
    }

    private fun drawPencil(
        canvas: Canvas,
        stroke: VectorStroke,
        baseColor: Int,
        opacity: Float
    ) {
        val pts = stroke.points
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        fun hash(n: Int): Float {
            val s = sin(n * 127.1 + 311.7) * 43758.5453
            return (s - floor(s)).toFloat()
        }

        val r = Color.red(baseColor)
        val g = Color.green(baseColor)
        val b = Color.blue(baseColor)

        for (i in pts.indices) {
            val curr = pts[i]
            val prev = if (i > 0) pts[i - 1] else curr
            val dist = hypot(curr.x - prev.x, curr.y - prev.y)
            val steps = max(1, (dist / 2.6f).toInt())
            val tiltBoost = 1f + curr.tilt.coerceIn(0f, 1.2f) * 1.1f
            val radius = max(0.8f, stroke.width * 0.5f * (0.55f + curr.pressure * 0.65f) * tiltBoost)
            val grains = max(3, (radius * 2.2f).toInt())

            val alpha = (opacity * (0.28f + curr.pressure * 0.42f) * 255f).toInt().coerceIn(20, 220)
            paint.color = Color.argb(alpha, r, g, b)

            for (s in 0 until steps) {
                val t = s.toFloat() / steps
                val bx = prev.x + (curr.x - prev.x) * t
                val by = prev.y + (curr.y - prev.y) * t
                for (k in 0 until grains) {
                    val seed = i * 97 + s * 31 + k * 13
                    val angle = hash(seed) * (Math.PI * 2.0)
                    val ro = sqrt(hash(seed + 1).toDouble()).toFloat() * radius
                    val gx = bx + cos(angle).toFloat() * ro
                    val gy = by + sin(angle).toFloat() * ro
                    val dot = 0.8f + hash(seed + 2) * 1.1f
                    canvas.drawRect(gx, gy, gx + dot, gy + dot, paint)
                }
            }
        }
    }

    fun drawCanvasObjects(
        canvas: Canvas,
        objects: List<com.inkflow.pdfnotes.model.CanvasObject>,
        imageLoader: (String) -> android.graphics.Bitmap?,
        invertForDarkPaper: Boolean
    ) {
        if (objects.isEmpty()) return
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
        }
        val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        for (obj in objects) {
            val rect = android.graphics.RectF(obj.x, obj.y, obj.x + obj.width, obj.y + obj.height)
            canvas.save()
            if (obj.rotationDeg != 0f) {
                canvas.rotate(obj.rotationDeg, rect.centerX(), rect.centerY())
            }
            when (obj.type) {
                com.inkflow.pdfnotes.model.CanvasObjectType.IMAGE -> {
                    val bmp = obj.imageFileName?.let(imageLoader)
                    if (bmp != null && !bmp.isRecycled) {
                        canvas.drawBitmap(bmp, null, rect, bmpPaint)
                    } else {
                        bgPaint.color = 0x2264748B
                        canvas.drawRoundRect(rect, 8f, 8f, bgPaint)
                    }
                }
                com.inkflow.pdfnotes.model.CanvasObjectType.STICKY_NOTE -> {
                    bgPaint.color = obj.bgColorArgb
                    canvas.drawRoundRect(rect, 10f, 10f, bgPaint)
                    strokePaint.color = 0x28000000
                    canvas.drawRoundRect(rect, 10f, 10f, strokePaint)
                    canvas.clipRect(rect)
                    textPaint.color = 0xFF18181B.toInt()
                    textPaint.textSize = obj.fontSizeSp
                    drawWrappedText(canvas, obj.text, textPaint, rect.left + 10f, rect.top + 10f, (rect.width() - 20f).toInt().coerceAtLeast(24))
                }
                com.inkflow.pdfnotes.model.CanvasObjectType.TEXT_BOX -> {
                    canvas.clipRect(rect)
                    textPaint.color = resolveInkColor(obj.colorArgb, invertForDarkPaper)
                    textPaint.textSize = obj.fontSizeSp
                    drawWrappedText(canvas, obj.text, textPaint, rect.left + 6f, rect.top + 6f, (rect.width() - 12f).toInt().coerceAtLeast(24))
                }
            }
            canvas.restore()
        }
    }

    private fun drawWrappedText(
        canvas: Canvas,
        text: String,
        paint: android.text.TextPaint,
        x: Float,
        y: Float,
        maxWidth: Int
    ) {
        if (text.isBlank()) return
        val layout = android.text.StaticLayout.Builder
            .obtain(text, 0, text.length, paint, maxWidth)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }
}

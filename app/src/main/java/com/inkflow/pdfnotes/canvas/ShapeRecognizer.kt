package com.inkflow.pdfnotes.canvas

import com.inkflow.pdfnotes.model.StrokePoint
import com.inkflow.pdfnotes.model.pointToSegmentDistance
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Geometric hold-to-snap shape recognizer for freehand strokes:
 * Detects Straight Lines, Arrows, Circles/Ellipses, Triangles, and Rectangles.
 */
object ShapeRecognizer {

    fun recognizeAndSnap(points: List<StrokePoint>): List<StrokePoint>? {
        if (points.size < 6) return null

        var pathLen = 0f
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY

        for (i in points.indices) {
            val p = points[i]
            if (p.x < minX) minX = p.x
            if (p.y < minY) minY = p.y
            if (p.x > maxX) maxX = p.x
            if (p.y > maxY) maxY = p.y
            if (i > 0) {
                pathLen += hypot(p.x - points[i - 1].x, p.y - points[i - 1].y)
            }
        }

        val diag = hypot(maxX - minX, maxY - minY)
        if (pathLen < 28f || diag < 20f) return null

        val avgPressure = points.map { it.pressure }.average().toFloat().coerceIn(0.35f, 0.85f)
        val first = points.first()
        val last = points.last()
        val endDist = hypot(last.x - first.x, last.y - first.y)

        // 1. Straight Line (open stroke whose chord length is nearly equal to its arc length)
        if (endDist / pathLen > 0.90f) {
            val snappedEnd = snapAngleIfClose(first.x, first.y, last.x, last.y)
            return interpolateSegment(first.x, first.y, snappedEnd.first, snappedEnd.second, avgPressure, 24)
        }

        // 2. Arrow detection (mostly straight shaft + short hook at the end)
        val splitIdx = (points.size * 0.72f).toInt().coerceIn(3, points.size - 3)
        val shaftEnd = points[splitIdx]
        var shaftLen = 0f
        for (i in 1..splitIdx) {
            shaftLen += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        }
        val shaftChord = hypot(shaftEnd.x - first.x, shaftEnd.y - first.y)
        val headLen = pathLen - shaftLen
        if (shaftChord > 36f && shaftChord / max(1f, shaftLen) > 0.88f && headLen in (shaftChord * 0.12f)..(shaftChord * 0.65f)) {
            return buildCleanArrow(first.x, first.y, shaftEnd.x, shaftEnd.y, avgPressure)
        }

        // 3. Closed shapes (Circle / Ellipse / Triangle / Rectangle)
        val isClosed = endDist < max(36f, diag * 0.32f)
        if (!isClosed) return null

        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val rx = max(8f, (maxX - minX) * 0.5f)
        val ry = max(8f, (maxY - minY) * 0.5f)

        // Check normalized ellipse radial fit
        var radialErrSum = 0f
        for (p in points) {
            val nx = (p.x - cx) / rx
            val ny = (p.y - cy) / ry
            val r = hypot(nx, ny)
            radialErrSum += abs(r - 1f)
        }
        val meanRadialErr = radialErrSum / points.size

        // Simplify polygon with Ramer-Douglas-Peucker
        val simplified = rdpSimplify(points, max(8f, diag * 0.085f))
        // Remove closing duplicate vertex
        val vertices = if (simplified.size > 2 &&
            hypot(simplified.first().x - simplified.last().x, simplified.first().y - simplified.last().y) < diag * 0.25f
        ) {
            simplified.dropLast(1)
        } else {
            simplified
        }

        // 3a. Triangle
        if (vertices.size == 3 && meanRadialErr > 0.14f) {
            return buildPolygon(vertices, avgPressure)
        }

        // 3b. Rectangle (4 corners, or axis-aligned box fit)
        if (vertices.size == 4 && meanRadialErr > 0.13f) {
            // Check if nearly axis-aligned; if so snap to crisp rectangle
            val boxPts = listOf(
                StrokePoint(minX, minY, avgPressure),
                StrokePoint(maxX, minY, avgPressure),
                StrokePoint(maxX, maxY, avgPressure),
                StrokePoint(minX, maxY, avgPressure)
            )
            return buildPolygon(boxPts, avgPressure)
        }

        // 3c. Circle / Ellipse
        if (meanRadialErr < 0.22f) {
            // Snap nearly circular ellipses to perfect circles
            val aspect = min(rx, ry) / max(rx, ry)
            val finalRx = if (aspect > 0.84f) (rx + ry) * 0.5f else rx
            val finalRy = if (aspect > 0.84f) (rx + ry) * 0.5f else ry
            return buildEllipse(cx, cy, finalRx, finalRy, avgPressure)
        }

        // Fallback: if 5 vertices (common when rectangle closure adds a tiny extra corner), snap rectangle
        if (vertices.size == 5) {
            val boxPts = listOf(
                StrokePoint(minX, minY, avgPressure),
                StrokePoint(maxX, minY, avgPressure),
                StrokePoint(maxX, maxY, avgPressure),
                StrokePoint(minX, maxY, avgPressure)
            )
            return buildPolygon(boxPts, avgPressure)
        }

        return null
    }

    private fun snapAngleIfClose(x1: Float, y1: Float, x2: Float, y2: Float): Pair<Float, Float> {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = hypot(dx, dy)
        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
        val nearest15 = (Math.round(angleDeg / 15.0) * 15.0)
        return if (abs(angleDeg - nearest15) < 6.5) {
            val rad = Math.toRadians(nearest15)
            Pair(x1 + (cos(rad) * len).toFloat(), y1 + (sin(rad) * len).toFloat())
        } else {
            Pair(x2, y2)
        }
    }

    private fun buildCleanArrow(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        pressure: Float
    ): List<StrokePoint> {
        val shaft = interpolateSegment(x1, y1, x2, y2, pressure, 18).toMutableList()
        val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val len = hypot(x2 - x1, y2 - y1)
        val headSize = (len * 0.16f).coerceIn(12f, 28f)
        val wingAngle = Math.toRadians(150.0)

        val lx = x2 + (cos(angle + wingAngle) * headSize).toFloat()
        val ly = y2 + (sin(angle + wingAngle) * headSize).toFloat()
        val rx = x2 + (cos(angle - wingAngle) * headSize).toFloat()
        val ry = y2 + (sin(angle - wingAngle) * headSize).toFloat()

        shaft.addAll(interpolateSegment(x2, y2, lx, ly, pressure, 6))
        shaft.addAll(interpolateSegment(lx, ly, x2, y2, pressure, 4))
        shaft.addAll(interpolateSegment(x2, y2, rx, ry, pressure, 6))
        return shaft
    }

    private fun buildPolygon(corners: List<StrokePoint>, pressure: Float): List<StrokePoint> {
        val out = mutableListOf<StrokePoint>()
        for (i in corners.indices) {
            val a = corners[i]
            val b = corners[(i + 1) % corners.size]
            val seg = interpolateSegment(a.x, a.y, b.x, b.y, pressure, 12)
            if (i > 0) out.addAll(seg.drop(1)) else out.addAll(seg)
        }
        return out
    }

    private fun buildEllipse(
        cx: Float, cy: Float,
        rx: Float, ry: Float,
        pressure: Float
    ): List<StrokePoint> {
        val steps = 56
        val out = ArrayList<StrokePoint>(steps + 1)
        for (i in 0..steps) {
            val theta = (i.toDouble() / steps) * (PI * 2.0)
            out.add(
                StrokePoint(
                    x = cx + (cos(theta) * rx).toFloat(),
                    y = cy + (sin(theta) * ry).toFloat(),
                    pressure = pressure
                )
            )
        }
        return out
    }

    private fun interpolateSegment(
        x1: Float, y1: Float,
        x2: Float, y2: Float,
        pressure: Float,
        steps: Int
    ): List<StrokePoint> {
        val out = ArrayList<StrokePoint>(steps + 1)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            out.add(StrokePoint(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, pressure))
        }
        return out
    }

    private fun rdpSimplify(pts: List<StrokePoint>, epsilon: Float): List<StrokePoint> {
        if (pts.size < 3) return pts
        var maxDist = 0f
        var index = 0
        val start = pts.first()
        val end = pts.last()
        for (i in 1 until pts.lastIndex) {
            val d = pointToSegmentDistance(pts[i].x, pts[i].y, start.x, start.y, end.x, end.y)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        return if (maxDist > epsilon) {
            val left = rdpSimplify(pts.subList(0, index + 1), epsilon)
            val right = rdpSimplify(pts.subList(index, pts.size), epsilon)
            left.dropLast(1) + right
        } else {
            listOf(start, end)
        }
    }
}

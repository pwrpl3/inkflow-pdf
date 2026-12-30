package com.inkflow.pdfnotes.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.inkflow.pdfnotes.canvas.StrokeRenderer
import com.inkflow.pdfnotes.model.CanvasObject
import com.inkflow.pdfnotes.model.PageEntry
import com.inkflow.pdfnotes.model.PageSize
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.VectorStroke
import java.io.File
import java.io.FileOutputStream

private data class CachedPageEntry(
    val bitmap: Bitmap,
    val qualityTier: Int
)

/**
 * Native Android PDF engine supporting:
 * - PageEntry lists (original PDF pages + inserted blank pages + 90°/180°/270° rotation)
 * - Dynamic zoom-aware PDF re-rendering (1.7x -> 3.0x above 175% zoom)
 * - Mini thumbnails for Page Jump Strip & Page Manager
 * - Exporting annotated PDFs (including CanvasObjects) and printable Extra Notes PDFs
 */
class PdfEngine(private val context: Context) {

    private var fileDescriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var sourceFile: File? = null

    @Volatile
    var isPdfLoaded: Boolean = false
        private set

    @Volatile
    var isClosed: Boolean = false
        private set

    private var _sourcePageSizes: MutableList<PageSize> = mutableListOf()
    val sourcePageSizes: List<PageSize>
        get() = _sourcePageSizes

    val sourcePageCount: Int
        get() = renderer?.pageCount ?: 0

    private val pageCache = LruCache<Int, CachedPageEntry>(6)
    private val thumbCache = LruCache<Int, Bitmap>(32)

    @Synchronized
    fun openPdfFile(file: File): Result<List<PageSize>> {
        return runCatching {
            close()
            isClosed = false
            if (!file.exists()) error("Saved PDF file missing")
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val pdfRenderer = PdfRenderer(pfd)
            val count = pdfRenderer.pageCount
            // Only open page 0 upfront so even 500+ page PDFs open instantaneously (<20ms).
            // Individual page sizes are refined lazily when each page is rendered.
            val defaultSize = if (count > 0) {
                pdfRenderer.openPage(0).use { p -> PageSize(p.width.toFloat(), p.height.toFloat()) }
            } else {
                PageSize(595f, 842f)
            }
            val sizes = MutableList(count) { defaultSize }
            fileDescriptor = pfd
            renderer = pdfRenderer
            sourceFile = file
            _sourcePageSizes = sizes
            isPdfLoaded = true
            sizes.toList()
        }
    }

    fun computeDisplaySizes(pages: List<PageEntry>): List<PageSize> {
        val snapshot = _sourcePageSizes.toList()
        val defaultPdfSize = snapshot.firstOrNull() ?: PageSize(595f, 842f)
        return pages.mapIndexed { idx, entry ->
            val base = if (entry.sourcePdfPageIndex != null) {
                snapshot.getOrNull(entry.sourcePdfPageIndex) ?: defaultPdfSize
            } else {
                // Match the nearest preceding PDF page (or default PDF page size) so inserted blank pages
                // are the exact same width & height as the surrounding PDF pages.
                val prevPdfSize = (idx - 1 downTo 0)
                    .firstNotNullOfOrNull { pIdx ->
                        pages[pIdx].sourcePdfPageIndex?.let { src ->
                            val s = snapshot.getOrNull(src)
                            if (s != null && pages[pIdx].rotationDeg % 180 != 0) PageSize(s.height, s.width) else s
                        }
                    }
                prevPdfSize ?: defaultPdfSize
            }
            if (entry.rotationDeg % 180 != 0) PageSize(base.height, base.width) else base
        }
    }

    fun getCachedSourceBitmap(sourcePageIndex: Int): Bitmap? = pageCache.get(sourcePageIndex)?.bitmap

    fun needsRender(sourcePageIndex: Int, desiredTier: Int): Boolean {
        if (isClosed) return false
        val entry = pageCache.get(sourcePageIndex) ?: return true
        return entry.qualityTier < desiredTier
    }

    fun renderSourcePageIfNeeded(sourcePageIndex: Int, desiredTier: Int = 1): Bitmap? {
        if (isClosed) return null
        val existing = pageCache.get(sourcePageIndex)
        if (existing != null && existing.qualityTier >= desiredTier) return existing.bitmap
        synchronized(this) {
            if (isClosed) return null
            val recheck = pageCache.get(sourcePageIndex)
            if (recheck != null && recheck.qualityTier >= desiredTier) return recheck.bitmap
            val r = renderer ?: return null
            if (sourcePageIndex !in 0 until r.pageCount) return null

            val renderScale = if (desiredTier >= 2) 3.0f else 1.7f
            val maxW = if (desiredTier >= 2) 3200 else 2200
            val maxH = if (desiredTier >= 2) 4400 else 3000

            return runCatching {
                r.openPage(sourcePageIndex).use { page ->
                    if (sourcePageIndex in _sourcePageSizes.indices) {
                        val actual = PageSize(page.width.toFloat(), page.height.toFloat())
                        if (_sourcePageSizes[sourcePageIndex] != actual) {
                            _sourcePageSizes[sourcePageIndex] = actual
                        }
                    }
                    val bmpW = (page.width * renderScale).toInt().coerceIn(240, maxW)
                    val bmpH = (page.height * renderScale).toInt().coerceIn(240, maxH)
                    val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pageCache.put(sourcePageIndex, CachedPageEntry(bmp, desiredTier))
                    bmp
                }
            }.getOrNull()
        }
    }

    fun renderThumbnail(sourcePageIndex: Int): Bitmap? {
        if (isClosed) return null
        thumbCache.get(sourcePageIndex)?.let { return it }
        synchronized(this) {
            if (isClosed) return null
            thumbCache.get(sourcePageIndex)?.let { return it }
            val r = renderer ?: return null
            if (sourcePageIndex !in 0 until r.pageCount) return null
            return runCatching {
                r.openPage(sourcePageIndex).use { page ->
                    val targetW = 140
                    val scale = targetW.toFloat() / page.width.coerceAtLeast(1)
                    val targetH = (page.height * scale).toInt().coerceIn(100, 240)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    thumbCache.put(sourcePageIndex, bmp)
                    bmp
                }
            }.getOrNull()
        }
    }

    fun exportAnnotatedPdf(
        outputUri: Uri,
        pages: List<PageEntry>,
        strokesByPage: Map<Int, List<VectorStroke>>,
        objectsByPage: Map<Int, List<CanvasObject>>,
        imageLoader: (String) -> Bitmap?,
        darkModeForNotes: Boolean,
        sourcePdfFileOverride: File? = null,
        pageIndicesToExport: List<Int> = pages.indices.toList(),
        isCancelled: () -> Boolean = { false },
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Unit> {
        return runCatching {
            val indices = pageIndicesToExport.filter { it in pages.indices }
            if (indices.isEmpty()) error("No pages to export")
            val pdfSource = sourcePdfFileOverride ?: sourceFile
            val hasPdfOrPhoto = (pdfSource != null && pdfSource.exists()) ||
                indices.any { pages[it].imagePageFileName != null }

            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                if (hasPdfOrPhoto || indices.size > 15) {
                    FastPdfExporter.exportStreamingPdf(
                        outputStream = out,
                        sourcePdfFile = pdfSource,
                        pages = pages,
                        pageIndicesToExport = indices,
                        displaySizes = computeDisplaySizes(pages),
                        strokesByPage = strokesByPage,
                        objectsByPage = objectsByPage,
                        imageLoader = imageLoader,
                        darkModeForNotes = darkModeForNotes,
                        isCancelled = isCancelled,
                        onProgress = onProgress
                    )
                } else {
                    val subPages = indices.map { pages[it] }
                    val subStrokes = indices.mapIndexedNotNull { newIdx, oldIdx ->
                        strokesByPage[oldIdx]?.let { newIdx to it }
                    }.toMap()
                    val subObjects = indices.mapIndexedNotNull { newIdx, oldIdx ->
                        objectsByPage[oldIdx]?.let { newIdx to it }
                    }.toMap()
                    onProgress(1, subPages.size)
                    val pdfDoc = buildAnnotatedPdfDocument(subPages, subStrokes, subObjects, imageLoader, darkModeForNotes)
                    try {
                        pdfDoc.writeTo(out)
                        onProgress(subPages.size, subPages.size)
                    } finally {
                        pdfDoc.close()
                    }
                }
            } ?: error("Unable to write exported PDF")
        }
    }

    fun exportAnnotatedPdfToFile(
        outFile: File,
        pages: List<PageEntry>,
        strokesByPage: Map<Int, List<VectorStroke>>,
        objectsByPage: Map<Int, List<CanvasObject>>,
        imageLoader: (String) -> Bitmap?,
        darkModeForNotes: Boolean,
        sourcePdfFileOverride: File? = null,
        pageIndicesToExport: List<Int> = pages.indices.toList(),
        isCancelled: () -> Boolean = { false },
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<File> {
        return runCatching {
            val indices = pageIndicesToExport.filter { it in pages.indices }
            if (indices.isEmpty()) error("No pages to export")
            val pdfSource = sourcePdfFileOverride ?: sourceFile
            val hasPdfOrPhoto = (pdfSource != null && pdfSource.exists()) ||
                indices.any { pages[it].imagePageFileName != null }

            outFile.parentFile?.mkdirs()
            val tmpFile = File(outFile.parentFile, "${outFile.name}.tmp")
            try {
                FileOutputStream(tmpFile).use { out ->
                    if (hasPdfOrPhoto || indices.size > 15) {
                        FastPdfExporter.exportStreamingPdf(
                            outputStream = out,
                            sourcePdfFile = pdfSource,
                            pages = pages,
                            pageIndicesToExport = indices,
                            displaySizes = computeDisplaySizes(pages),
                            strokesByPage = strokesByPage,
                            objectsByPage = objectsByPage,
                            imageLoader = imageLoader,
                            darkModeForNotes = darkModeForNotes,
                            isCancelled = isCancelled,
                            onProgress = onProgress
                        )
                    } else {
                        val subPages = indices.map { pages[it] }
                        val subStrokes = indices.mapIndexedNotNull { newIdx, oldIdx ->
                            strokesByPage[oldIdx]?.let { newIdx to it }
                        }.toMap()
                        val subObjects = indices.mapIndexedNotNull { newIdx, oldIdx ->
                            objectsByPage[oldIdx]?.let { newIdx to it }
                        }.toMap()
                        onProgress(1, subPages.size)
                        val pdfDoc = buildAnnotatedPdfDocument(subPages, subStrokes, subObjects, imageLoader, darkModeForNotes)
                        try {
                            pdfDoc.writeTo(out)
                            onProgress(subPages.size, subPages.size)
                        } finally {
                            pdfDoc.close()
                        }
                    }
                }
                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
            } catch (t: Throwable) {
                tmpFile.delete()
                throw t
            }
            outFile
        }
    }

    /**
     * Exports a single page (PDF, Photo, or Note) with all annotations as a crisp high-res PNG image.
     */
    fun exportPageAsPng(
        outputUri: Uri,
        pageIndex: Int,
        pages: List<PageEntry>,
        strokesByPage: Map<Int, List<VectorStroke>>,
        objectsByPage: Map<Int, List<CanvasObject>>,
        imageLoader: (String) -> Bitmap?,
        darkModeForNotes: Boolean,
        sourcePdfFileOverride: File? = null
    ): Result<Unit> {
        return runCatching {
            val entry = pages.getOrNull(pageIndex) ?: error("Invalid page index")
            val size = computeDisplaySizes(pages).getOrNull(pageIndex) ?: PageSize(595f, 842f)
            val pageStrokes = strokesByPage[pageIndex].orEmpty()
            val pageObjs = objectsByPage[pageIndex].orEmpty()

            val scale = minOf(2.5f, 2400f / size.width.coerceAtLeast(1f), 3400f / size.height.coerceAtLeast(1f))
            val bmpW = (size.width * scale).toInt().coerceIn(400, 2400)
            val bmpH = (size.height * scale).toInt().coerceIn(400, 3400)
            val outBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            try {
                outBmp.eraseColor(Color.WHITE)
                val canvas = android.graphics.Canvas(outBmp)
                val pdfSource = sourcePdfFileOverride ?: sourceFile
                val srcIdx = entry.sourcePdfPageIndex
                val imgPageName = entry.imagePageFileName

                if (pdfSource != null && pdfSource.exists() && srcIdx != null) {
                    val pfd = ParcelFileDescriptor.open(pdfSource, ParcelFileDescriptor.MODE_READ_ONLY)
                    try {
                        PdfRenderer(pfd).use { r ->
                            if (srcIdx in 0 until r.pageCount) {
                                if (entry.rotationDeg % 360 == 0) {
                                    r.openPage(srcIdx).use { p ->
                                        p.render(outBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                    }
                                } else {
                                    val rawBmp = r.openPage(srcIdx).use { p ->
                                        val rw = if (entry.rotationDeg % 180 != 0) bmpH else bmpW
                                        val rh = if (entry.rotationDeg % 180 != 0) bmpW else bmpH
                                        Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888).apply {
                                            eraseColor(Color.WHITE)
                                            p.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                        }
                                    }
                                    try {
                                        val m = Matrix().apply { postRotate(entry.rotationDeg.toFloat()) }
                                        val rotBmp = Bitmap.createBitmap(rawBmp, 0, 0, rawBmp.width, rawBmp.height, m, true)
                                        try {
                                            canvas.drawBitmap(rotBmp, null, RectF(0f, 0f, bmpW.toFloat(), bmpH.toFloat()), null)
                                        } finally {
                                            if (rotBmp !== rawBmp) rotBmp.recycle()
                                        }
                                    } finally {
                                        rawBmp.recycle()
                                    }
                                }
                            }
                        }
                    } finally {
                        pfd.close()
                    }
                    canvas.save()
                    canvas.scale(bmpW / size.width, bmpH / size.height)
                    StrokeRenderer.drawCanvasObjects(canvas, pageObjs, imageLoader, invertForDarkPaper = false)
                    StrokeRenderer.drawStrokesLayered(canvas, pageStrokes, invertForDarkPaper = false)
                    canvas.restore()
                } else if (imgPageName != null) {
                    canvas.save()
                    canvas.scale(bmpW / size.width, bmpH / size.height)
                    val photoBmp = imageLoader(imgPageName)
                    if (photoBmp != null && !photoBmp.isRecycled) {
                        canvas.save()
                        if (entry.rotationDeg != 0) {
                            canvas.translate(size.width * 0.5f, size.height * 0.5f)
                            canvas.rotate(entry.rotationDeg.toFloat())
                            canvas.translate(-size.width * 0.5f, -size.height * 0.5f)
                        }
                        val pad = 8f
                        val availW = size.width - pad * 2f
                        val availH = size.height - pad * 2f
                        val sc = minOf(availW / photoBmp.width.coerceAtLeast(1), availH / photoBmp.height.coerceAtLeast(1))
                        val dw = photoBmp.width * sc
                        val dh = photoBmp.height * sc
                        canvas.drawBitmap(
                            photoBmp,
                            null,
                            RectF((size.width - dw) * 0.5f, (size.height - dh) * 0.5f, (size.width + dw) * 0.5f, (size.height + dh) * 0.5f),
                            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
                        )
                        canvas.restore()
                    }
                    StrokeRenderer.drawCanvasObjects(canvas, pageObjs, imageLoader, invertForDarkPaper = false)
                    StrokeRenderer.drawStrokesLayered(canvas, pageStrokes, invertForDarkPaper = false)
                    canvas.restore()
                } else {
                    canvas.save()
                    canvas.scale(bmpW / size.width, bmpH / size.height)
                    StrokeRenderer.drawPaperTemplate(canvas, size.width, size.height, entry.template, darkModeForNotes)
                    StrokeRenderer.drawCanvasObjects(canvas, pageObjs, imageLoader, invertForDarkPaper = darkModeForNotes)
                    StrokeRenderer.drawStrokesLayered(canvas, pageStrokes, invertForDarkPaper = darkModeForNotes)
                    canvas.restore()
                }

                context.contentResolver.openOutputStream(outputUri)?.use { out ->
                    outBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: error("Unable to write PNG image")
            } finally {
                outBmp.recycle()
            }
        }
    }

    /**
     * Exports a standalone printable PDF of a page's Extra Notes scratchpad!
     */
    fun exportExtraNotesPdf(
        outputUri: Uri,
        extraPageCount: Int,
        strokesByPage: Map<Int, List<VectorStroke>>,
        template: PaperTemplate
    ): Result<Unit> {
        return runCatching {
            val pdfDoc = PdfDocument()
            try {
                val w = 595
                val h = 842
                for (i in 0 until extraPageCount.coerceAtLeast(1)) {
                    val pageInfo = PdfDocument.PageInfo.Builder(w, h, i + 1).create()
                    val outPage = pdfDoc.startPage(pageInfo)
                    val canvas = outPage.canvas
                    StrokeRenderer.drawPaperTemplate(canvas, w.toFloat(), h.toFloat(), template, darkPaper = false)
                    StrokeRenderer.drawStrokesLayered(canvas, strokesByPage[i].orEmpty(), invertForDarkPaper = false)
                    pdfDoc.finishPage(outPage)
                }
                context.contentResolver.openOutputStream(outputUri)?.use { out -> pdfDoc.writeTo(out) }
                    ?: error("Cannot write Extra Notes PDF")
            } finally {
                pdfDoc.close()
            }
        }
    }

    private fun buildAnnotatedPdfDocument(
        pages: List<PageEntry>,
        strokesByPage: Map<Int, List<VectorStroke>>,
        objectsByPage: Map<Int, List<CanvasObject>>,
        imageLoader: (String) -> Bitmap?,
        darkModeForNotes: Boolean
    ): PdfDocument {
        val pdfDoc = PdfDocument()
        val displaySizes = computeDisplaySizes(pages)

        for (i in pages.indices) {
            val entry = pages[i]
            val size = displaySizes[i]
            val pageStrokes = strokesByPage[i].orEmpty()
            val pageObjs = objectsByPage[i].orEmpty()

            val pageInfo = PdfDocument.PageInfo.Builder(size.width.toInt(), size.height.toInt(), i + 1).create()
            val outPage = pdfDoc.startPage(pageInfo)
            val canvas = outPage.canvas

            val srcIdx = entry.sourcePdfPageIndex
            val imgPageName = entry.imagePageFileName
            if (isPdfLoaded && srcIdx != null && srcIdx in 0 until sourcePageCount) {
                val exportBmp = renderer?.openPage(srcIdx)?.use { p ->
                    val w = (p.width * 2f).toInt().coerceIn(300, 2800)
                    val h = (p.height * 2f).toInt().coerceIn(300, 3800)
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                        eraseColor(Color.WHITE)
                        p.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    }
                }
                if (exportBmp != null) {
                    val rotated = if (entry.rotationDeg != 0) {
                        val m = Matrix().apply { postRotate(entry.rotationDeg.toFloat()) }
                        Bitmap.createBitmap(exportBmp, 0, 0, exportBmp.width, exportBmp.height, m, true).also {
                            exportBmp.recycle()
                        }
                    } else exportBmp
                    canvas.drawBitmap(rotated, null, RectF(0f, 0f, size.width, size.height), null)
                    rotated.recycle()
                }
                StrokeRenderer.drawCanvasObjects(canvas, pageObjs, imageLoader, invertForDarkPaper = false)
                StrokeRenderer.drawStrokesLayered(canvas, pageStrokes, invertForDarkPaper = false)
            } else if (imgPageName != null) {
                canvas.drawColor(Color.WHITE)
                val photoBmp = imageLoader(imgPageName)
                if (photoBmp != null && !photoBmp.isRecycled) {
                    canvas.save()
                    if (entry.rotationDeg != 0) {
                        canvas.translate(size.width * 0.5f, size.height * 0.5f)
                        canvas.rotate(entry.rotationDeg.toFloat())
                        canvas.translate(-size.width * 0.5f, -size.height * 0.5f)
                    }
                    val pad = 8f
                    val availW = size.width - pad * 2f
                    val availH = size.height - pad * 2f
                    val scale = minOf(availW / photoBmp.width.coerceAtLeast(1), availH / photoBmp.height.coerceAtLeast(1))
                    val dw = photoBmp.width * scale
                    val dh = photoBmp.height * scale
                    val left = (size.width - dw) * 0.5f
                    val top = (size.height - dh) * 0.5f
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(photoBmp, null, RectF(left, top, left + dw, top + dh), paint)
                    canvas.restore()
                }
                StrokeRenderer.drawCanvasObjects(canvas, pageObjs, imageLoader, invertForDarkPaper = false)
                StrokeRenderer.drawStrokesLayered(canvas, pageStrokes, invertForDarkPaper = false)
            } else {
                StrokeRenderer.drawPaperTemplate(canvas, size.width, size.height, entry.template, darkModeForNotes)
                StrokeRenderer.drawCanvasObjects(canvas, pageObjs, imageLoader, invertForDarkPaper = darkModeForNotes)
                StrokeRenderer.drawStrokesLayered(canvas, pageStrokes, invertForDarkPaper = darkModeForNotes)
            }
            pdfDoc.finishPage(outPage)
        }
        return pdfDoc
    }

    /**
     * Signals any in-flight page renders to stop immediately without blocking the caller.
     */
    fun requestClose() {
        isClosed = true
        isPdfLoaded = false
    }

    /**
     * Closes the native PdfRenderer on a background thread so the Main UI thread is NEVER blocked.
     */
    fun closeAsync() {
        requestClose()
        Thread({ close() }, "InkFlow-PdfClose").start()
    }

    @Synchronized
    fun close() {
        isClosed = true
        isPdfLoaded = false
        pageCache.evictAll()
        thumbCache.evictAll()
        runCatching { renderer?.close() }
        runCatching { fileDescriptor?.close() }
        renderer = null
        fileDescriptor = null
        _sourcePageSizes = mutableListOf()
    }
}

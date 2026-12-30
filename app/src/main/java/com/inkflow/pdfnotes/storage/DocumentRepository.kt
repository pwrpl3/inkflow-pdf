package com.inkflow.pdfnotes.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.inkflow.pdfnotes.canvas.StrokeRenderer
import com.inkflow.pdfnotes.model.BrushType
import com.inkflow.pdfnotes.model.CanvasObject
import com.inkflow.pdfnotes.model.CanvasObjectType
import com.inkflow.pdfnotes.model.DocumentMeta
import com.inkflow.pdfnotes.model.FolderMeta
import com.inkflow.pdfnotes.model.PageEntry
import com.inkflow.pdfnotes.model.PaperTemplate
import com.inkflow.pdfnotes.model.StrokePoint
import com.inkflow.pdfnotes.model.VectorStroke
import com.inkflow.pdfnotes.model.computeBounds
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Local-first storage for saved PDFs, notebooks, page entries (insert/rotate/reorder/bookmarks),
 * strokes, placed objects (Text/Sticky/Image), per-page Extra Notes, thumbnails, and .zip backups.
 */
class DocumentRepository(private val context: Context) {

    private val rootDir: File
        get() = File(context.filesDir, "documents").apply { if (!exists()) mkdirs() }

    private val foldersFile: File
        get() = File(context.filesDir, "folders.json")

    fun docDir(docId: String): File = File(rootDir, docId)
    fun pdfFile(docId: String): File = File(docDir(docId), "source.pdf")
    fun thumbnailFile(docId: String): File = File(docDir(docId), "thumbnail.png")
    fun imagesDir(docId: String): File = File(docDir(docId), "images").apply { if (!exists()) mkdirs() }
    private fun metaFile(docId: String): File = File(docDir(docId), "meta.json")
    private fun annotationsFile(docId: String): File = File(docDir(docId), "annotations.json")
    private fun objectsFile(docId: String): File = File(docDir(docId), "objects.json")
    private fun extraNotesFile(docId: String, pageId: String): File =
        File(docDir(docId), "extra_notes_$pageId.json")

    fun prepareShareFile(title: String): File {
        val dir = File(context.cacheDir, "shared").apply { if (!exists()) mkdirs() }
        val safeName = title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "InkFlow_Note" }
        return File(dir, "${safeName}_annotated.pdf")
    }

    fun totalStorageBytes(): Long {
        fun dirSize(f: File): Long = if (f.isDirectory) {
            f.listFiles()?.sumOf { dirSize(it) } ?: 0L
        } else f.length()
        return dirSize(rootDir)
    }

    // --- Images for CanvasObject.IMAGE ---

    fun importImage(docId: String, uri: Uri): Result<Pair<String, Float>> {
        return runCatching {
            val fileName = "img_${UUID.randomUUID().toString().take(8)}.jpg"
            val dest = File(imagesDir(docId), fileName)
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: error("Cannot decode selected image")
            val aspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()
            FileOutputStream(dest).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            bmp.recycle()
            fileName to aspect
        }
    }

    fun loadImageBitmap(docId: String, fileName: String): Bitmap? {
        val f = File(imagesDir(docId), fileName)
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    fun savePageBitmap(docId: String, bitmap: Bitmap): String {
        val fileName = "page_${UUID.randomUUID().toString().take(8)}.jpg"
        val dest = File(imagesDir(docId), fileName)
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        return fileName
    }

    fun createCameraCaptureFile(): File {
        val dir = File(context.cacheDir, "camera").apply { if (!exists()) mkdirs() }
        return File(dir, "scan_${System.currentTimeMillis()}.jpg")
    }

    /**
     * Builds a real multi-page PDF document from edited/scanned photo Bitmaps and saves it
     * permanently into the local InkFlow Library.
     */
    fun createPdfFromBitmaps(
        title: String,
        bitmaps: List<Bitmap>,
        fitToA4: Boolean,
        folderId: String? = null
    ): Result<DocumentMeta> {
        return runCatching {
            if (bitmaps.isEmpty()) error("No photos to create PDF")
            val id = "pdf_${UUID.randomUUID().toString().take(8)}"
            val dir = docDir(id).apply { mkdirs() }
            val destPdf = File(dir, "source.pdf")

            val pdfDoc = android.graphics.pdf.PdfDocument()
            try {
                for (i in bitmaps.indices) {
                    val bmp = bitmaps[i]
                    val pageW: Int
                    val pageH: Int
                    val dstRect: RectF

                    if (fitToA4) {
                        // Uniform A4 point dimensions (portrait or landscape matching photo orientation, or uniform portrait A4 595x842)
                        pageW = 595
                        pageH = 842
                        val margin = 12f
                        val availW = pageW - margin * 2f
                        val availH = pageH - margin * 2f
                        val scale = minOf(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                        val drawW = bmp.width * scale
                        val drawH = bmp.height * scale
                        val left = (pageW - drawW) * 0.5f
                        val top = (pageH - drawH) * 0.5f
                        dstRect = RectF(left, top, left + drawW, top + drawH)
                    } else {
                        // Match photo aspect ratio normalized to ~595pt width so strokes stay consistently sized
                        val normScale = 595f / bmp.width.coerceAtLeast(1)
                        pageW = 595
                        pageH = (bmp.height * normScale).toInt().coerceIn(200, 1600)
                        dstRect = RectF(0f, 0f, pageW.toFloat(), pageH.toFloat())
                    }

                    val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(pageW, pageH, i + 1).create()
                    val page = pdfDoc.startPage(pageInfo)
                    page.canvas.drawColor(Color.WHITE)
                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
                    page.canvas.drawBitmap(bmp, null, dstRect, paint)
                    pdfDoc.finishPage(page)
                }

                FileOutputStream(destPdf).use { out -> pdfDoc.writeTo(out) }
            } finally {
                pdfDoc.close()
            }

            // Generate crisp Library thumbnail from Page 1
            val pfd = ParcelFileDescriptor.open(destPdf, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount > 0) {
                        renderer.openPage(0).use { p ->
                            saveThumbnailBitmap(
                                docId = id,
                                pageWidth = p.width.toFloat(),
                                pageHeight = p.height.toFloat(),
                                pdfPage = p,
                                strokes = emptyList(),
                                template = PaperTemplate.BLANK
                            )
                        }
                    }
                }
            } finally {
                pfd.close()
            }

            val cleanTitle = title.trim().ifEmpty { "Scanned PDF" }
            val pages = List(bitmaps.size) { idx ->
                PageEntry(id = "p_$idx", sourcePdfPageIndex = idx, template = PaperTemplate.BLANK)
            }
            val now = System.currentTimeMillis()
            val meta = DocumentMeta(
                id = id,
                title = cleanTitle,
                isPdf = true,
                pageCount = bitmaps.size,
                template = PaperTemplate.BLANK,
                folderId = folderId,
                pinned = false,
                lastPageIndex = 0,
                pages = pages,
                createdAt = now,
                updatedAt = now
            )
            writeMeta(meta)
            meta
        }
    }

    // --- Folders ---

    fun listFolders(): List<FolderMeta> {
        if (!foldersFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(foldersFile.readText())
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                FolderMeta(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    colorArgb = obj.optInt("color", 0xFF2563EB.toInt())
                )
            }
        }.getOrDefault(emptyList())
    }

    fun createFolder(name: String, colorArgb: Int): FolderMeta {
        val folder = FolderMeta(
            id = "fld_${UUID.randomUUID().toString().take(8)}",
            name = name.trim().ifEmpty { "Folder" },
            colorArgb = colorArgb
        )
        writeFolders(listFolders() + folder)
        return folder
    }

    fun deleteFolder(folderId: String) {
        writeFolders(listFolders().filterNot { it.id == folderId })
        listDocuments().filter { it.folderId == folderId }.forEach { doc ->
            writeMeta(doc.copy(folderId = null))
        }
    }

    private fun writeFolders(folders: List<FolderMeta>) {
        val arr = JSONArray()
        for (f in folders) {
            arr.put(JSONObject().apply {
                put("id", f.id); put("name", f.name); put("color", f.colorArgb)
            })
        }
        foldersFile.writeText(arr.toString())
    }

    // --- Documents ---

    fun listDocuments(): List<DocumentMeta> {
        val dirs = rootDir.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        val now = System.currentTimeMillis()
        val thirtyDaysMs = 30L * 24L * 60L * 60L * 1000L

        fun dirSize(f: File): Long = if (f.isDirectory) {
            f.listFiles()?.sumOf { dirSize(it) } ?: 0L
        } else f.length()

        return dirs.mapNotNull { dir ->
            val meta = readMeta(File(dir, "meta.json")) ?: return@mapNotNull null
            if (meta.deletedAt != null && (now - meta.deletedAt) > thirtyDaysMs) {
                dir.deleteRecursively()
                return@mapNotNull null
            }
            meta.copy(fileSizeBytes = dirSize(dir))
        }.sortedWith(compareByDescending<DocumentMeta> { it.pinned }.thenByDescending { it.updatedAt })
    }

    fun importPdf(uri: Uri, folderId: String? = null): Result<DocumentMeta> {
        return runCatching {
            val id = "pdf_${UUID.randomUUID().toString().take(8)}"
            val dir = docDir(id).apply { mkdirs() }
            val destPdf = File(dir, "source.pdf")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destPdf).use { output -> input.copyTo(output) }
            } ?: error("Cannot read PDF file")

            val rawName = queryDisplayName(uri) ?: "Imported PDF"
            val cleanTitle = rawName.removeSuffix(".pdf").removeSuffix(".PDF")

            val pfd = ParcelFileDescriptor.open(destPdf, ParcelFileDescriptor.MODE_READ_ONLY)
            val pageCount: Int
            try {
                PdfRenderer(pfd).use { renderer ->
                    pageCount = renderer.pageCount.coerceAtLeast(1)
                    if (renderer.pageCount > 0) {
                        renderer.openPage(0).use { page ->
                            saveThumbnailBitmap(
                                docId = id,
                                pageWidth = page.width.toFloat(),
                                pageHeight = page.height.toFloat(),
                                pdfPage = page,
                                strokes = emptyList(),
                                template = PaperTemplate.BLANK
                            )
                        }
                    }
                }
            } finally {
                pfd.close()
            }

            val pages = List(pageCount) { idx ->
                PageEntry(id = "p_$idx", sourcePdfPageIndex = idx, template = PaperTemplate.BLANK)
            }

            val now = System.currentTimeMillis()
            val meta = DocumentMeta(
                id = id,
                title = cleanTitle,
                isPdf = true,
                pageCount = pageCount,
                template = PaperTemplate.BLANK,
                folderId = folderId,
                pinned = false,
                lastPageIndex = 0,
                pages = pages,
                createdAt = now,
                updatedAt = now
            )
            writeMeta(meta)
            meta
        }
    }

    fun createNote(
        title: String = "Untitled Note",
        template: PaperTemplate = PaperTemplate.DOTTED,
        folderId: String? = null
    ): DocumentMeta {
        val id = "note_${UUID.randomUUID().toString().take(8)}"
        docDir(id).mkdirs()
        val now = System.currentTimeMillis()
        val pages = listOf(PageEntry(id = "p_0", sourcePdfPageIndex = null, template = template))
        val meta = DocumentMeta(
            id = id,
            title = title,
            isPdf = false,
            pageCount = 1,
            template = template,
            folderId = folderId,
            pinned = false,
            lastPageIndex = 0,
            pages = pages,
            createdAt = now,
            updatedAt = now
        )
        writeMeta(meta)
        regenerateThumbnail(meta, emptyList())
        return meta
    }

    fun updateMeta(meta: DocumentMeta) {
        writeMeta(meta.copy(pageCount = meta.pages.size.coerceAtLeast(1), updatedAt = System.currentTimeMillis()))
    }

    fun saveLastPageIndex(docId: String, pageIndex: Int) {
        val existing = readMeta(metaFile(docId)) ?: return
        if (existing.lastPageIndex != pageIndex) {
            writeMeta(existing.copy(lastPageIndex = pageIndex))
        }
    }

    fun togglePin(docId: String) {
        val existing = readMeta(metaFile(docId)) ?: return
        writeMeta(existing.copy(pinned = !existing.pinned))
    }

    fun moveToFolder(docId: String, folderId: String?) {
        val existing = readMeta(metaFile(docId)) ?: return
        writeMeta(existing.copy(folderId = folderId))
    }

    fun renameDocument(docId: String, newTitle: String) {
        val existing = readMeta(metaFile(docId)) ?: return
        writeMeta(existing.copy(title = newTitle.trim().ifEmpty { existing.title }, updatedAt = System.currentTimeMillis()))
    }

    fun updateTags(docId: String, tags: List<String>) {
        val existing = readMeta(metaFile(docId)) ?: return
        val cleaned = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        writeMeta(existing.copy(tags = cleaned))
    }

    fun moveToTrash(docId: String) {
        val existing = readMeta(metaFile(docId)) ?: return
        writeMeta(existing.copy(deletedAt = System.currentTimeMillis(), pinned = false))
    }

    fun restoreFromTrash(docId: String) {
        val existing = readMeta(metaFile(docId)) ?: return
        writeMeta(existing.copy(deletedAt = null))
    }

    fun emptyTrash() {
        val dirs = rootDir.listFiles()?.filter { it.isDirectory } ?: return
        for (dir in dirs) {
            val meta = readMeta(File(dir, "meta.json")) ?: continue
            if (meta.deletedAt != null) dir.deleteRecursively()
        }
    }

    fun deleteDocument(docId: String) {
        docDir(docId).deleteRecursively()
    }

    // --- Library .zip Backup & Restore ---

    fun exportLibraryZip(outputUri: Uri): Result<Int> {
        return runCatching {
            var entryCount = 0
            context.contentResolver.openOutputStream(outputUri)?.use { out ->
                ZipOutputStream(out).use { zos ->
                    if (foldersFile.exists()) {
                        addFileToZip(zos, foldersFile, "folders.json")
                        entryCount++
                    }
                    fun addDirRecursive(dir: File, prefix: String) {
                        dir.listFiles()?.forEach { child ->
                            val path = "$prefix/${child.name}"
                            if (child.isDirectory) addDirRecursive(child, path)
                            else {
                                addFileToZip(zos, child, path)
                                entryCount++
                            }
                        }
                    }
                    rootDir.listFiles()?.filter { it.isDirectory }?.forEach { docFolder ->
                        addDirRecursive(docFolder, "documents/${docFolder.name}")
                    }
                }
            } ?: error("Cannot open output stream for backup")
            entryCount
        }
    }

    fun importLibraryZip(inputUri: Uri): Result<Int> {
        return runCatching {
            var restoredFiles = 0
            val baseCanonical = context.filesDir.canonicalPath
            context.contentResolver.openInputStream(inputUri)?.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry: ZipEntry? = zis.nextEntry
                    while (entry != null) {
                        if (!entry.isDirectory) {
                            val name = entry.name
                            if (name == "folders.json" || name.startsWith("documents/")) {
                                val outFile = File(context.filesDir, name)
                                if (outFile.canonicalPath.startsWith(baseCanonical)) {
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                                    restoredFiles++
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } ?: error("Cannot read backup zip")
            restoredFiles
        }
    }

    private fun addFileToZip(zos: ZipOutputStream, file: File, entryName: String) {
        zos.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { fis -> fis.copyTo(zos) }
        zos.closeEntry()
    }

    // --- Main Document Strokes (keyed by page index) ---

    fun loadStrokes(docId: String): Map<Int, List<VectorStroke>> =
        readStrokesFromFile(annotationsFile(docId))

    fun saveStrokes(docId: String, strokesByPage: Map<Int, List<VectorStroke>>) {
        val dir = docDir(docId)
        if (!dir.exists()) return
        writeStrokesToFile(annotationsFile(docId), strokesByPage)
        readMeta(metaFile(docId))?.let { meta ->
            writeMeta(meta.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    // --- Per-Page Extra Notes (saved permanently per PageEntry.id) ---

    fun loadExtraNotes(docId: String, pageId: String): Pair<Int, Map<Int, List<VectorStroke>>> {
        val file = extraNotesFile(docId, pageId)
        if (!file.exists()) return 1 to emptyMap()
        return runCatching {
            val root = JSONObject(file.readText())
            val count = root.optInt("pageCount", 1).coerceAtLeast(1)
            val strokes = parsePagesJson(root.optJSONObject("pages"))
            count to strokes
        }.getOrDefault(1 to emptyMap())
    }

    fun saveExtraNotes(
        docId: String,
        pageId: String,
        pageCount: Int,
        strokesByPage: Map<Int, List<VectorStroke>>
    ) {
        val dir = docDir(docId)
        if (!dir.exists()) return
        runCatching {
            val root = JSONObject().apply {
                put("version", 1)
                put("pageCount", pageCount.coerceAtLeast(1))
                put("pages", serializePagesJson(strokesByPage))
            }
            val tmp = File(dir, "extra_notes_${pageId}.tmp")
            tmp.writeText(root.toString())
            tmp.renameTo(extraNotesFile(docId, pageId))
        }
    }

    // --- Placed Objects (Text Boxes, Sticky Notes, Images) ---

    fun loadObjects(docId: String): Map<Int, List<CanvasObject>> {
        val file = objectsFile(docId)
        if (!file.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(file.readText())
            val result = mutableMapOf<Int, List<CanvasObject>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val pageIdx = key.toIntOrNull() ?: continue
                val arr = root.optJSONArray(key) ?: continue
                val list = mutableListOf<CanvasObject>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val type = runCatching { CanvasObjectType.valueOf(o.getString("t")) }
                        .getOrDefault(CanvasObjectType.TEXT_BOX)
                    list.add(
                        CanvasObject(
                            id = o.optString("id", UUID.randomUUID().toString().take(8)),
                            type = type,
                            x = o.getDouble("x").toFloat(),
                            y = o.getDouble("y").toFloat(),
                            width = o.getDouble("w").toFloat(),
                            height = o.getDouble("h").toFloat(),
                            rotationDeg = o.optDouble("rot", 0.0).toFloat(),
                            text = o.optString("txt", ""),
                            colorArgb = o.optInt("c", 0xFF18181B.toInt()),
                            bgColorArgb = o.optInt("bg", 0xFFFEF08A.toInt()),
                            fontSizeSp = o.optDouble("fs", 15.0).toFloat(),
                            imageFileName = if (o.isNull("img")) null else o.optString("img", "").ifEmpty { null }
                        )
                    )
                }
                if (list.isNotEmpty()) result[pageIdx] = list
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun saveObjects(docId: String, objectsByPage: Map<Int, List<CanvasObject>>) {
        val dir = docDir(docId)
        if (!dir.exists()) return
        runCatching {
            val root = JSONObject()
            for ((pageIdx, objs) in objectsByPage) {
                if (objs.isEmpty()) continue
                val arr = JSONArray()
                for (o in objs) {
                    arr.put(JSONObject().apply {
                        put("id", o.id)
                        put("t", o.type.name)
                        put("x", o.x.toDouble())
                        put("y", o.y.toDouble())
                        put("w", o.width.toDouble())
                        put("h", o.height.toDouble())
                        put("rot", o.rotationDeg.toDouble())
                        put("txt", o.text)
                        put("c", o.colorArgb)
                        put("bg", o.bgColorArgb)
                        put("fs", o.fontSizeSp.toDouble())
                        put("img", o.imageFileName ?: JSONObject.NULL)
                    })
                }
                root.put(pageIdx.toString(), arr)
            }
            objectsFile(docId).writeText(root.toString())
        }
    }

    // --- Shared Stroke JSON helpers ---

    private fun readStrokesFromFile(file: File): Map<Int, List<VectorStroke>> {
        if (!file.exists()) return emptyMap()
        return runCatching {
            val root = JSONObject(file.readText())
            parsePagesJson(root.optJSONObject("pages"))
        }.getOrDefault(emptyMap())
    }

    private fun writeStrokesToFile(file: File, strokesByPage: Map<Int, List<VectorStroke>>) {
        runCatching {
            val root = JSONObject().apply {
                put("version", 1)
                put("pages", serializePagesJson(strokesByPage))
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(root.toString())
            tmp.renameTo(file)
        }
    }

    private fun parsePagesJson(pagesObj: JSONObject?): Map<Int, List<VectorStroke>> {
        if (pagesObj == null) return emptyMap()
        val result = mutableMapOf<Int, List<VectorStroke>>()
        val keys = pagesObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val pageIdx = key.toIntOrNull() ?: continue
            val arr = pagesObj.optJSONArray(key) ?: continue
            val list = mutableListOf<VectorStroke>()
            for (i in 0 until arr.length()) {
                val sObj = arr.getJSONObject(i)
                val brush = runCatching { BrushType.valueOf(sObj.getString("b")) }
                    .getOrDefault(BrushType.FOUNTAIN)
                val color = sObj.getInt("c")
                val width = sObj.getDouble("w").toFloat()
                val opacity = sObj.getDouble("o").toFloat()
                val ptsArr = sObj.getJSONArray("p")
                val pts = ArrayList<StrokePoint>(ptsArr.length() / 5)
                var j = 0
                while (j + 4 < ptsArr.length()) {
                    pts.add(
                        StrokePoint(
                            x = ptsArr.getDouble(j).toFloat(),
                            y = ptsArr.getDouble(j + 1).toFloat(),
                            pressure = ptsArr.getDouble(j + 2).toFloat(),
                            tilt = ptsArr.getDouble(j + 3).toFloat(),
                            timestampMs = ptsArr.getLong(j + 4)
                        )
                    )
                    j += 5
                }
                list.add(
                    VectorStroke(
                        id = sObj.optString("id", UUID.randomUUID().toString()),
                        brush = brush,
                        colorArgb = color,
                        width = width,
                        opacity = opacity,
                        points = pts,
                        bounds = computeBounds(pts, width * 1.5f)
                    )
                )
            }
            if (list.isNotEmpty()) result[pageIdx] = list
        }
        return result
    }

    private fun serializePagesJson(strokesByPage: Map<Int, List<VectorStroke>>): JSONObject {
        val pagesObj = JSONObject()
        for ((pageIdx, strokes) in strokesByPage) {
            if (strokes.isEmpty()) continue
            val arr = JSONArray()
            for (s in strokes) {
                val sObj = JSONObject()
                sObj.put("id", s.id)
                sObj.put("b", s.brush.name)
                sObj.put("c", s.colorArgb)
                sObj.put("w", s.width.toDouble())
                sObj.put("o", s.opacity.toDouble())
                val ptsArr = JSONArray()
                for (pt in s.points) {
                    ptsArr.put(pt.x.toDouble())
                    ptsArr.put(pt.y.toDouble())
                    ptsArr.put(pt.pressure.toDouble())
                    ptsArr.put(pt.tilt.toDouble())
                    ptsArr.put(pt.timestampMs)
                }
                sObj.put("p", ptsArr)
                arr.put(sObj)
            }
            pagesObj.put(pageIdx.toString(), arr)
        }
        return pagesObj
    }

    // --- Thumbnails ---

    fun regenerateThumbnail(meta: DocumentMeta, page0Strokes: List<VectorStroke>) {
        runCatching {
            val firstEntry = meta.pages.firstOrNull()
            val srcIdx = firstEntry?.sourcePdfPageIndex ?: if (meta.isPdf) 0 else null
            if (srcIdx != null && pdfFile(meta.id).exists()) {
                val pfd = ParcelFileDescriptor.open(pdfFile(meta.id), ParcelFileDescriptor.MODE_READ_ONLY)
                try {
                    PdfRenderer(pfd).use { renderer ->
                        if (srcIdx in 0 until renderer.pageCount) {
                            renderer.openPage(srcIdx).use { page ->
                                saveThumbnailBitmap(
                                    docId = meta.id,
                                    pageWidth = page.width.toFloat(),
                                    pageHeight = page.height.toFloat(),
                                    pdfPage = page,
                                    strokes = page0Strokes,
                                    template = PaperTemplate.BLANK
                                )
                            }
                        }
                    }
                } finally {
                    pfd.close()
                }
            } else {
                saveThumbnailBitmap(
                    docId = meta.id,
                    pageWidth = 595f,
                    pageHeight = 842f,
                    pdfPage = null,
                    strokes = page0Strokes,
                    template = firstEntry?.template ?: meta.template
                )
            }
        }
    }

    private fun saveThumbnailBitmap(
        docId: String,
        pageWidth: Float,
        pageHeight: Float,
        pdfPage: PdfRenderer.Page?,
        strokes: List<VectorStroke>,
        template: PaperTemplate
    ) {
        val targetW = 360
        val scale = targetW / pageWidth
        val targetH = (pageHeight * scale).toInt().coerceIn(220, 620)
        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)

        if (pdfPage != null) {
            pdfPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }

        val canvas = Canvas(bmp)
        canvas.save()
        canvas.scale(scale, scale)
        if (pdfPage == null) {
            StrokeRenderer.drawPaperTemplate(canvas, pageWidth, pageHeight, template, darkPaper = false)
        }
        val saveCount = canvas.saveLayer(RectF(0f, 0f, pageWidth, pageHeight), null)
        StrokeRenderer.drawStrokesLayered(canvas, strokes, invertForDarkPaper = false)
        canvas.restoreToCount(saveCount)
        canvas.restore()

        FileOutputStream(thumbnailFile(docId)).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 90, out) }
        bmp.recycle()
    }

    private fun writeMeta(meta: DocumentMeta) {
        val pagesArr = JSONArray()
        for (p in meta.pages) {
            pagesArr.put(JSONObject().apply {
                put("id", p.id)
                put("src", p.sourcePdfPageIndex ?: JSONObject.NULL)
                put("imgPage", p.imagePageFileName ?: JSONObject.NULL)
                put("rot", p.rotationDeg)
                put("tpl", p.template.name)
                put("bm", p.bookmarked)
                put("bmTitle", p.bookmarkTitle ?: JSONObject.NULL)
                put("ext", p.extraNotePageCount)
            })
        }
        val tagsArr = JSONArray()
        for (t in meta.tags) tagsArr.put(t)

        val obj = JSONObject().apply {
            put("id", meta.id)
            put("title", meta.title)
            put("isPdf", meta.isPdf)
            put("pageCount", meta.pages.size.coerceAtLeast(meta.pageCount).coerceAtLeast(1))
            put("template", meta.template.name)
            put("folderId", meta.folderId ?: JSONObject.NULL)
            put("pinned", meta.pinned)
            put("lastPageIndex", meta.lastPageIndex)
            put("pages", pagesArr)
            put("tags", tagsArr)
            put("deletedAt", meta.deletedAt ?: JSONObject.NULL)
            put("createdAt", meta.createdAt)
            put("updatedAt", meta.updatedAt)
        }
        metaFile(meta.id).writeText(obj.toString())
    }

    private fun readMeta(file: File): DocumentMeta? {
        if (!file.exists()) return null
        return runCatching {
            val obj = JSONObject(file.readText())
            val isPdf = obj.getBoolean("isPdf")
            val tpl = runCatching { PaperTemplate.valueOf(obj.optString("template", "DOTTED")) }
                .getOrDefault(PaperTemplate.DOTTED)
            val rawCount = obj.optInt("pageCount", 1).coerceAtLeast(1)

            val pagesArr = obj.optJSONArray("pages")
            val pages = if (pagesArr != null && pagesArr.length() > 0) {
                List(pagesArr.length()) { i ->
                    val po = pagesArr.getJSONObject(i)
                    PageEntry(
                        id = po.optString("id", "p_$i"),
                        sourcePdfPageIndex = if (po.isNull("src")) null else po.optInt("src", -1).takeIf { it >= 0 },
                        imagePageFileName = if (po.isNull("imgPage")) null else po.optString("imgPage", "").ifEmpty { null },
                        rotationDeg = po.optInt("rot", 0),
                        template = runCatching { PaperTemplate.valueOf(po.optString("tpl", tpl.name)) }
                            .getOrDefault(tpl),
                        bookmarked = po.optBoolean("bm", false),
                        bookmarkTitle = if (po.isNull("bmTitle")) null else po.optString("bmTitle", "").ifEmpty { null },
                        extraNotePageCount = po.optInt("ext", 0)
                    )
                }
            } else {
                List(rawCount) { i ->
                    PageEntry(id = "p_$i", sourcePdfPageIndex = if (isPdf) i else null, template = tpl)
                }
            }

            val tagsArr = obj.optJSONArray("tags")
            val tags = if (tagsArr != null) {
                List(tagsArr.length()) { i -> tagsArr.optString(i, "").trim() }.filter { it.isNotEmpty() }
            } else emptyList()

            val deletedAt = if (obj.isNull("deletedAt")) null else obj.optLong("deletedAt", -1L).takeIf { it > 0L }

            DocumentMeta(
                id = obj.getString("id"),
                title = obj.getString("title"),
                isPdf = isPdf,
                pageCount = pages.size,
                template = tpl,
                folderId = if (obj.isNull("folderId")) null else obj.optString("folderId", "").ifEmpty { null },
                pinned = obj.optBoolean("pinned", false),
                lastPageIndex = obj.optInt("lastPageIndex", 0).coerceAtLeast(0),
                pages = pages,
                tags = tags,
                deletedAt = deletedAt,
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }
}

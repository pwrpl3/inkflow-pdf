package com.inkflow.pdfnotes.pdf

import com.inkflow.pdfnotes.model.PdfOutlineItem
import java.io.File
import java.nio.charset.StandardCharsets

/**
 * Lightweight, zero-dependency PDF Table of Contents (/Outlines) extractor.
 * Parses standard PDF 1.2-1.7 object dictionaries to extract chapter titles & target page numbers
 * without requiring heavy native PDF libraries.
 */
object PdfOutlineParser {

    private val OBJ_REGEX = Regex("""(\d+)\s+\d+\s+obj\b(.*?)endobj""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val REF_REGEX = Regex("""(\d+)\s+\d+\s+R""")
    private val FIRST_REGEX = Regex("""/First\s+(\d+)\s+\d+\s+R""")
    private val NEXT_REGEX = Regex("""/Next\s+(\d+)\s+\d+\s+R""")
    private val OUTLINES_REGEX = Regex("""/Outlines\s+(\d+)\s+\d+\s+R""")
    private val PAGES_REGEX = Regex("""/Pages\s+(\d+)\s+\d+\s+R""")
    private val KIDS_REGEX = Regex("""/Kids\s*\[(.*?)]""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val DEST_ARRAY_REGEX = Regex("""/(?:Dest|D)\s*\[\s*(\d+)\s+\d+\s+R""")
    private val TITLE_PAREN_REGEX = Regex("""/Title\s*\(((?:\\.|[^\\)])*)\)""")
    private val TITLE_HEX_REGEX = Regex("""/Title\s*<([0-9A-Fa-f\s]+)>""")

    fun parseOutline(pdfFile: File): List<PdfOutlineItem> {
        if (!pdfFile.exists() || pdfFile.length() > 40L * 1024L * 1024L) {
            // Skip raw regex scan on extremely huge (>40MB) PDFs to keep memory instantaneous
            return emptyList()
        }
        return runCatching {
            val raw = pdfFile.readBytes().toString(StandardCharsets.ISO_8859_1)
            val objects = HashMap<Int, String>(512)
            for (m in OBJ_REGEX.findAll(raw)) {
                val id = m.groupValues[1].toIntOrNull() ?: continue
                val body = m.groupValues[2]
                // Skip huge binary streams (only keep dictionary header portion before stream)
                val streamIdx = body.indexOf("stream")
                val header = if (streamIdx >= 0) body.substring(0, streamIdx) else body
                if (header.contains("/Outlines") || header.contains("/Pages") || header.contains("/Page") ||
                    header.contains("/Title") || header.contains("/First") || header.contains("/Kids") ||
                    header.contains("/GoTo")
                ) {
                    objects[id] = header
                }
            }

            // 1. Find Catalog -> /Outlines & /Pages
            var outlinesRootId: Int? = null
            var pagesRootId: Int? = null
            for ((_, body) in objects) {
                if (outlinesRootId == null) {
                    OUTLINES_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()?.let { outlinesRootId = it }
                }
                if (pagesRootId == null && body.contains("/Type") && body.contains("/Catalog")) {
                    PAGES_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()?.let { pagesRootId = it }
                }
            }
            val rootOutline = outlinesRootId ?: return emptyList()

            // 2. Build ordered list of Page object IDs -> 0-based page index
            val pageOrder = ArrayList<Int>(256)
            val visitedPages = HashSet<Int>()
            fun collectPages(nodeId: Int) {
                if (!visitedPages.add(nodeId)) return
                val body = objects[nodeId] ?: return
                val kidsMatch = KIDS_REGEX.find(body)
                if (kidsMatch != null) {
                    for (ref in REF_REGEX.findAll(kidsMatch.groupValues[1])) {
                        ref.groupValues[1].toIntOrNull()?.let { collectPages(it) }
                    }
                } else if (body.contains("/Page")) {
                    pageOrder.add(nodeId)
                }
            }
            if (pagesRootId != null) collectPages(pagesRootId!!)
            val pageIndexByObjId = HashMap<Int, Int>(pageOrder.size)
            pageOrder.forEachIndexed { idx, objId -> pageIndexByObjId[objId] = idx }

            // 3. Walk /Outlines tree (/First -> /Next, recursive children)
            val result = ArrayList<PdfOutlineItem>()
            val visitedOutline = HashSet<Int>()

            fun resolvePageIndex(body: String): Int? {
                val direct = DEST_ARRAY_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()
                if (direct != null) return pageIndexByObjId[direct]
                val actionRef = Regex("""/A\s+(\d+)\s+\d+\s+R""").find(body)?.groupValues?.get(1)?.toIntOrNull()
                if (actionRef != null) {
                    val actionBody = objects[actionRef] ?: return null
                    val target = DEST_ARRAY_REGEX.find(actionBody)?.groupValues?.get(1)?.toIntOrNull()
                    if (target != null) return pageIndexByObjId[target]
                }
                return null
            }

            fun walk(firstId: Int?, level: Int) {
                var cur = firstId
                var guard = 0
                while (cur != null && guard++ < 400 && result.size < 300) {
                    if (!visitedOutline.add(cur)) break
                    val body = objects[cur] ?: break
                    val title = extractTitle(body)
                    val pageIdx = resolvePageIndex(body)
                    if (!title.isNullOrBlank() && pageIdx != null) {
                        result.add(PdfOutlineItem(title = title, pageIndex = pageIdx, level = level.coerceAtMost(3)))
                    }
                    val childFirst = FIRST_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()
                    if (childFirst != null && level < 3) {
                        walk(childFirst, level + 1)
                    }
                    cur = NEXT_REGEX.find(body)?.groupValues?.get(1)?.toIntOrNull()
                }
            }

            val rootBody = objects[rootOutline] ?: return emptyList()
            val firstTop = FIRST_REGEX.find(rootBody)?.groupValues?.get(1)?.toIntOrNull()
            walk(firstTop, 0)
            result
        }.getOrDefault(emptyList())
    }

    private fun extractTitle(body: String): String? {
        TITLE_PAREN_REGEX.find(body)?.let { m ->
            val raw = m.groupValues[1]
            val sb = StringBuilder(raw.length)
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '\\' && i + 1 < raw.length) {
                    when (raw[i + 1]) {
                        'n' -> sb.append(' ')
                        'r' -> sb.append(' ')
                        't' -> sb.append(' ')
                        '(', ')', '\\' -> sb.append(raw[i + 1])
                        else -> sb.append(raw[i + 1])
                    }
                    i += 2
                } else {
                    sb.append(raw[i])
                    i++
                }
            }
            return sb.toString().trim()
        }
        TITLE_HEX_REGEX.find(body)?.let { m ->
            val hex = m.groupValues[1].replace(Regex("\\s+"), "")
            if (hex.length >= 4 && hex.length % 2 == 0) {
                val bytes = ByteArray(hex.length / 2) { idx ->
                    hex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
                }
                return if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                    String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE).trim()
                } else {
                    String(bytes, StandardCharsets.ISO_8859_1).trim()
                }
            }
        }
        return null
    }
}

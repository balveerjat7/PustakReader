package com.pustak.reader.data.book

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Normalized bounding box in 0f..1f coordinates relative to the rendered PDF page.
 */
data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class PdfWordBox(
    val index: Int,
    val text: String,
    val rect: NormalizedRect
)

object PdfTextExtractor {

    /**
     * Loads [pdfFile] once and extracts normalized word bounding boxes for [pageIndex].
     * Prefer the [PDDocument] overload when navigating multiple pages of the same book.
     */
    suspend fun extractPageWords(pdfFile: File, pageIndex: Int): List<PdfWordBox> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(pdfFile).use { document ->
                extractPageWordsFromDocument(document, pageIndex)
            }
        }.getOrDefault(emptyList())
    }

    /**
     * Extracts normalized word bounding boxes using an already-open [PDDocument].
     * Callers must synchronize access if sharing the same [PDDocument] across coroutines.
     */
    fun extractPageWordsFromDocument(document: PDDocument, pageIndex: Int): List<PdfWordBox> {
        return runCatching {
            if (pageIndex < 0 || pageIndex >= document.numberOfPages) {
                return emptyList()
            }
            val page = document.getPage(pageIndex)
            val pageBox = page.cropBox ?: page.mediaBox
            val rotation = ((page.rotation % 360) + 360) % 360
            val isSwapped = rotation == 90 || rotation == 270
            val pageWidth = (if (isSwapped) pageBox.height else pageBox.width).coerceAtLeast(1f)
            val pageHeight = (if (isSwapped) pageBox.width else pageBox.height).coerceAtLeast(1f)

            val words = mutableListOf<PdfWordBox>()
            val stripper = object : PDFTextStripper() {
                init {
                    sortByPosition = true
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                }

                override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                    if (textPositions.isEmpty()) return
                    val wordBuilder = StringBuilder()
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = Float.MIN_VALUE
                    var maxY = Float.MIN_VALUE

                    fun flushWord() {
                        val w = wordBuilder.toString().trim()
                        if (w.isNotEmpty() && minX < Float.MAX_VALUE && maxX > minX && maxY > minY) {
                            val norm = NormalizedRect(
                                left = (minX / pageWidth).coerceIn(0f, 1f),
                                top = (minY / pageHeight).coerceIn(0f, 1f),
                                right = (maxX / pageWidth).coerceIn(0f, 1f),
                                bottom = (maxY / pageHeight).coerceIn(0f, 1f)
                            )
                            words.add(PdfWordBox(words.size, w, norm))
                        }
                        wordBuilder.clear()
                        minX = Float.MAX_VALUE
                        minY = Float.MAX_VALUE
                        maxX = Float.MIN_VALUE
                        maxY = Float.MIN_VALUE
                    }

                    for (tp in textPositions) {
                        val ch = tp.unicode ?: continue
                        if (ch.isBlank()) {
                            flushWord()
                        } else {
                            wordBuilder.append(ch)
                            val x1 = tp.xDirAdj
                            val y1 = tp.yDirAdj - tp.heightDir
                            val x2 = x1 + tp.widthDirAdj
                            val y2 = tp.yDirAdj + (tp.heightDir * 0.25f)
                            if (x1 < minX) minX = x1
                            if (y1 < minY) minY = y1
                            if (x2 > maxX) maxX = x2
                            if (y2 > maxY) maxY = y2
                        }
                    }
                    flushWord()
                }
            }

            stripper.getText(document)
            words
        }.getOrDefault(emptyList())
    }

    /**
     * Strips surrounding quotes/punctuation from a selected PDF word/phrase for cleaner dictionary lookup.
     */
    fun cleanLookupWord(raw: String): String {
        return raw.trim()
            .trim('"', '\'', '“', '”', '‘', '’', '.', ',', ';', ':', '!', '?', '(', ')', '[', ']', '{', '}', '—', '–', '-')
            .trim()
    }

    /**
     * Reconstructs readable reflowable paragraphs from extracted PDF word boxes
     * by grouping words into visual lines, de-hyphenating broken line-end words,
     * and splitting paragraphs on larger vertical gaps or short sentence endings.
     */
    fun groupWordsIntoParagraphs(words: List<PdfWordBox>): List<String> {
        if (words.isEmpty()) return emptyList()

        data class LineBucket(
            var midY: Float,
            var top: Float,
            var bottom: Float,
            val items: MutableList<PdfWordBox>
        )

        val sorted = words.sortedWith(compareBy({ it.rect.top }, { it.rect.left }))
        val lines = mutableListOf<LineBucket>()
        for (w in sorted) {
            val wMid = (w.rect.top + w.rect.bottom) / 2f
            val wHeight = (w.rect.bottom - w.rect.top).coerceAtLeast(0.008f)
            val existing = lines.lastOrNull { line ->
                val lHeight = (line.bottom - line.top).coerceAtLeast(0.008f)
                val tol = maxOf(wHeight, lHeight) * 0.6f
                kotlin.math.abs(wMid - line.midY) <= tol
            }
            if (existing != null) {
                existing.items.add(w)
                existing.top = minOf(existing.top, w.rect.top)
                existing.bottom = maxOf(existing.bottom, w.rect.bottom)
                existing.midY = (existing.top + existing.bottom) / 2f
            } else {
                lines.add(LineBucket(wMid, w.rect.top, w.rect.bottom, mutableListOf(w)))
            }
        }

        if (lines.isEmpty()) return emptyList()
        lines.sortBy { it.midY }
        val lineTexts = lines.map { line ->
            line.items.sortedBy { it.rect.left }.joinToString(" ") { it.text }.trim()
        }
        val lineHeights = lines.map { (it.bottom - it.top).coerceAtLeast(0.008f) }.sorted()
        val medianHeight = lineHeights[lineHeights.size / 2]

        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()

        fun flushPara() {
            val p = current.toString().replace(Regex("\\s+"), " ").trim()
            if (p.isNotEmpty()) paragraphs.add(p)
            current.clear()
        }

        for (i in lines.indices) {
            val text = lineTexts[i]
            if (text.isEmpty()) continue
            if (current.isNotEmpty()) {
                val prev = lines[i - 1]
                val cur = lines[i]
                val gap = cur.top - prev.bottom
                val prevRight = prev.items.maxOfOrNull { it.rect.right } ?: 1f
                val prevText = lineTexts[i - 1]
                val endsSentence = prevText.endsWith(".") || prevText.endsWith("!") || prevText.endsWith("?") || prevText.endsWith("”") || prevText.endsWith("\"")
                val isShortLine = prevRight < 0.78f && endsSentence
                val isLargeGap = gap > medianHeight * 1.15f
                if (isLargeGap || isShortLine) {
                    flushPara()
                }
            }
            if (current.isNotEmpty() && current.endsWith("-")) {
                val firstChar = text.firstOrNull()
                if (firstChar != null && firstChar.isLowerCase()) {
                    current.deleteCharAt(current.lastIndex)
                    current.append(text)
                } else {
                    current.append(' ').append(text)
                }
            } else {
                if (current.isNotEmpty()) current.append(' ')
                current.append(text)
            }
        }
        flushPara()
        return paragraphs
    }

    fun serializeRects(rects: List<NormalizedRect>): String {
        return rects.joinToString(";") { r ->
            "${r.left},${r.top},${r.right},${r.bottom}"
        }
    }

    fun deserializeRects(serialized: String): List<NormalizedRect> {
        if (serialized.isBlank()) return emptyList()
        return serialized.split(";").mapNotNull { part ->
            val coords = part.split(",")
            if (coords.size == 4) {
                val l = coords[0].toFloatOrNull()
                val t = coords[1].toFloatOrNull()
                val r = coords[2].toFloatOrNull()
                val b = coords[3].toFloatOrNull()
                if (l != null && t != null && r != null && b != null) {
                    NormalizedRect(l, t, r, b)
                } else null
            } else null
        }
    }
}

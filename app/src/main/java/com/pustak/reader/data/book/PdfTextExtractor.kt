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

    suspend fun extractPageWords(pdfFile: File, pageIndex: Int): List<PdfWordBox> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(pdfFile).use { document ->
                if (pageIndex < 0 || pageIndex >= document.numberOfPages) {
                    return@withContext emptyList()
                }
                val page = document.getPage(pageIndex)
                val pageBox = page.cropBox ?: page.mediaBox
                val pageWidth = pageBox.width.coerceAtLeast(1f)
                val pageHeight = pageBox.height.coerceAtLeast(1f)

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

                // Trigger extraction
                stripper.getText(document)
                words
            }
        }.getOrDefault(emptyList())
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

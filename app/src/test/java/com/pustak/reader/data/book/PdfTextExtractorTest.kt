package com.pustak.reader.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextExtractorTest {

    @Test
    fun serializeAndDeserializeRoundTrip() {
        val input = listOf(
            NormalizedRect(0.1f, 0.2f, 0.35f, 0.24f),
            NormalizedRect(0.4f, 0.5f, 0.8f, 0.55f)
        )
        val encoded = PdfTextExtractor.serializeRects(input)
        val decoded = PdfTextExtractor.deserializeRects(encoded)

        assertEquals(2, decoded.size)
        assertEquals(0.1f, decoded[0].left, 0.0001f)
        assertEquals(0.2f, decoded[0].top, 0.0001f)
        assertEquals(0.35f, decoded[0].right, 0.0001f)
        assertEquals(0.24f, decoded[0].bottom, 0.0001f)
        assertEquals(0.8f, decoded[1].right, 0.0001f)
    }

    @Test
    fun blankSerializedStringReturnsEmptyList() {
        assertTrue(PdfTextExtractor.deserializeRects("").isEmpty())
        assertTrue(PdfTextExtractor.deserializeRects("   ").isEmpty())
    }

    @Test
    fun malformedSegmentsAreSkippedGracefully() {
        val decoded = PdfTextExtractor.deserializeRects("bad;0.1,0.2,0.3;0.1,0.2,0.3,0.4;x,y,z,w")
        assertEquals(1, decoded.size)
        assertEquals(0.1f, decoded[0].left, 0.0001f)
        assertEquals(0.4f, decoded[0].bottom, 0.0001f)
    }

    @Test
    fun cleanLookupWord_stripsSurroundingPunctuationAndQuotes() {
        assertEquals("grave", PdfTextExtractor.cleanLookupWord("“grave,”"))
        assertEquals("reluctant", PdfTextExtractor.cleanLookupWord("(reluctant!)"))
        assertEquals("well-known", PdfTextExtractor.cleanLookupWord("well-known."))
    }

    @Test
    fun groupWordsIntoParagraphs_mergesLinesDehyphenatesAndSplitsParagraphs() {
        val words = listOf(
            // Paragraph 1, line 1 (ends with hyphenated word)
            PdfWordBox(0, "The", NormalizedRect(0.05f, 0.10f, 0.15f, 0.12f)),
            PdfWordBox(1, "unbe-", NormalizedRect(0.17f, 0.10f, 0.30f, 0.12f)),
            // Paragraph 1, line 2 (continues right below)
            PdfWordBox(2, "lievable", NormalizedRect(0.05f, 0.125f, 0.25f, 0.145f)),
            PdfWordBox(3, "story", NormalizedRect(0.27f, 0.125f, 0.40f, 0.145f)),
            PdfWordBox(4, "ended.", NormalizedRect(0.42f, 0.125f, 0.56f, 0.145f)),
            // Paragraph 2 (larger vertical gap)
            PdfWordBox(5, "Everyone", NormalizedRect(0.05f, 0.20f, 0.25f, 0.22f)),
            PdfWordBox(6, "stayed.", NormalizedRect(0.27f, 0.20f, 0.42f, 0.22f))
        )
        val paragraphs = PdfTextExtractor.groupWordsIntoParagraphs(words)
        assertEquals(2, paragraphs.size)
        assertEquals("The unbelievable story ended.", paragraphs[0])
        assertEquals("Everyone stayed.", paragraphs[1])
    }
}

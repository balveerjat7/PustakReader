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
}

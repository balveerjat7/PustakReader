package com.pustak.reader.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WordSelectionHelperTest {

    @Test
    fun extractsExactWordWhenOffsetInsideWord() {
        val text = "Curiosity becomes a compass."
        val range = extractWordRangeAtOffset(text, 2) // inside "Curiosity"
        assertEquals("Curiosity", text.substring(range!!.first, range.last + 1))
    }

    @Test
    fun stepsToNearestWordWhenOffsetOnSpaceOrPunctuation() {
        val text = "Hello, world!"
        val range = extractWordRangeAtOffset(text, 6) // space after comma
        assertEquals("world", text.substring(range!!.first, range.last + 1))
    }

    @Test
    fun handlesDevanagariWords() {
        val text = "पुस्तक एक मित्र है"
        val range = extractWordRangeAtOffset(text, 11) // inside "मित्र"
        assertEquals("मित्र", text.substring(range!!.first, range.last + 1))
    }

    @Test
    fun returnsNullForEmptyOrPunctuationOnlyText() {
        assertNull(extractWordRangeAtOffset("", 0))
        assertNull(extractWordRangeAtOffset("... !", 1))
    }
}

package com.pustak.reader.data.dictionary

import com.pustak.reader.data.learning.EnglishHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryValidationTest {

    @Test
    fun isValidTranslation_rejectsMyMemoryWarningsAndUnchangedHindi() {
        assertFalse(
            DictionaryRepository.isValidTranslation(
                source = "Hello world",
                translated = "MYMEMORY WARNING: YOU USED ALL AVAILABLE FREE TRANSLATIONS FOR TODAY.",
                targetLangCode = "hi"
            )
        )
        assertFalse(
            DictionaryRepository.isValidTranslation(
                source = "reluctant",
                translated = "QUERY LENGTH LIMIT EXCEEDED. MAX ALLOWED QUERY : 500 CHARS",
                targetLangCode = "hi"
            )
        )
        assertFalse(
            DictionaryRepository.isValidTranslation(
                source = "reluctant",
                translated = "reluctant",
                targetLangCode = "hi"
            )
        )
        assertTrue(
            DictionaryRepository.isValidTranslation(
                source = "reluctant",
                translated = "अनिच्छुक",
                targetLangCode = "hi"
            )
        )
    }

    @Test
    fun splitForTranslation_splitsLongParagraphAtSentenceBoundary() {
        val longText = buildString {
            append("The night was cold and the wind swept gently through the tall pine trees outside the quiet cottage. ")
            append("She opened the old wooden chest near the fireplace and discovered a yellowed envelope sealed with dark wax. ")
            append("Inside lay a folded map showing trails across the northern ridge that no villager had crossed in decades. ")
            append("For a long moment she listened only to the crackling embers, wondering whether dawn would bring clear skies. ")
            append("At last she tucked the letter inside her coat pocket and stepped quietly toward the heavy oak door.")
        }
        val chunks = DictionaryRepository.splitForTranslation(longText, maxChunkLen = 240, maxChunks = 2)
        assertEquals(2, chunks.size)
        assertTrue(chunks[0].endsWith("."))
        assertTrue(chunks[0].length <= 240)
        assertTrue(chunks[1].length <= 240)
    }

    @Test
    fun paragraphKey_ignoresSmartQuotesGlossesAndSpacing() {
        val rawEpub = "“He seemed reluctant,” whispered Mira, looking toward the gate."
        val withDomArtifacts = "\"He seemed reluctant\" whispered Mira   looking toward the gate!"
        assertEquals(EnglishHelper.paragraphKey(rawEpub), EnglishHelper.paragraphKey(withDomArtifacts))
        assertTrue(EnglishHelper.paragraphKey(rawEpub).length <= 45)
    }
}

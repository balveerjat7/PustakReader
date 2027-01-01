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
    fun isValidSingleWordHint_rejectsScreenshotGarbageAndAcceptsCleanDevanagari() {
        // Real garbage strings observed in screenshot from MyMemory crowdsourced TM
        assertFalse(DictionaryRepository.isValidSingleWordHint("had", "That you had told me", "hi"))
        assertFalse(DictionaryRepository.isValidSingleWordHint("his", "uske", "hi"))
        assertFalse(DictionaryRepository.isValidSingleWordHint("car", "gari", "hi"))
        assertFalse(DictionaryRepository.isValidSingleWordHint("fucked", "जोरदार स्वागत है6", "hi"))
        assertFalse(DictionaryRepository.isValidSingleWordHint("who", "तैरना कौन नहीं जानता?", "hi"))
        assertFalse(DictionaryRepository.isValidSingleWordHint("Tessa", "इवध्या लावकर av", "hi"))
        assertFalse(DictionaryRepository.isValidSingleWordHint("wasted", "बर्बाद नहीं होता है।", "hi"))
        assertFalse(DictionaryRepository.isValidSingleWordHint("and", "मैंने समझा दिया है", "hi"))

        // Valid concise Devanagari word meanings
        assertTrue(DictionaryRepository.isValidSingleWordHint("stranger", "अजनबी", "hi"))
        assertTrue(DictionaryRepository.isValidSingleWordHint("huddled", "सिमट गई", "hi"))
        assertTrue(DictionaryRepository.isValidSingleWordHint("reluctant", "अनिच्छुक", "hi"))
        assertTrue(DictionaryRepository.isValidSingleWordHint("suffered", "पीड़ित हुए", "hi"))
    }

    @Test
    fun shortCommonWords_areNeverHintedEvenForBeginners() {
        val common = listOf(
            "the", "and", "for", "all", "she", "had", "was", "who",
            "his", "him", "car", "now", "out", "ask", "sin", "calm", "huge", "back",
            "somebody", "easily", "purple", "trouble", "caught", "broken", "talking",
            "appeared", "silence", "expression", "driver", "entrance", "criminals"
        )
        for (word in common) {
            assertEquals(
                "Expected '$word' to be EASY",
                EnglishHelper.WordLevel.EASY,
                EnglishHelper.wordLevel(word)
            )
            assertFalse(
                "Expected '$word' NOT to be hinted for BEGINNER",
                EnglishHelper.shouldShowHintForLevel(word, "BEGINNER")
            )
        }
        // Short genuine literary words remain HARD
        assertEquals(EnglishHelper.WordLevel.HARD, EnglishHelper.wordLevel("grim"))
        assertEquals(EnglishHelper.WordLevel.HARD, EnglishHelper.wordLevel("wry"))
        assertEquals(EnglishHelper.WordLevel.HARD, EnglishHelper.wordLevel("foe"))
    }

    @Test
    fun paragraphKey_ignoresSmartQuotesGlossesAndSpacing() {
        val rawEpub = "“He seemed reluctant,” whispered Mira, looking toward the gate."
        val withDomArtifacts = "\"He seemed reluctant\" whispered Mira   looking toward the gate!"
        assertEquals(EnglishHelper.paragraphKey(rawEpub), EnglishHelper.paragraphKey(withDomArtifacts))
        assertTrue(EnglishHelper.paragraphKey(rawEpub).length <= 45)
    }

    @Test
    fun contextTranslationHelpers_extractSentenceAndMarkersAccurately() {
        val paragraph = "It was late evening. He made a grave mistake in the dark hall. Everyone stayed quiet."
        val sentence = EnglishHelper.extractContainingSentence(paragraph, "grave")
        assertEquals("He made a grave mistake in the dark hall.", sentence)

        val wrapped = DictionaryRepository.wrapWordInSentence(sentence, "grave")
        assertEquals("He made a [[grave]] mistake in the dark hall.", wrapped)

        assertEquals("गंभीर", DictionaryRepository.extractMarkedTranslation("उसने अंधेरे हॉल में एक [[गंभीर]] गलती की।"))
        assertEquals("कब्र", DictionaryRepository.extractMarkedTranslation("वह 【कब्र】 के पास बैठ गया।"))
        assertEquals("गंभीर", DictionaryRepository.extractMarkedTranslation("यह एक «गंभीर» मामला है।"))
        assertEquals(
            "उसने अंधेरे हॉल में एक गंभीर गलती की।",
            DictionaryRepository.stripMarkers("उसने अंधेरे हॉल में एक [[गंभीर]] गलती की।")
        )

        val keyMistake = DictionaryRepository.contextCacheKey("grave", "He made a grave mistake.")
        val keyTomb = DictionaryRepository.contextCacheKey("grave", "He sat near the grave.")
        assertTrue(keyMistake != keyTomb)
    }

    @Test
    fun contextCacheKey_distinguishesLongSharedPrefixSentences() {
        val sentA = "When we reached the village after walking all morning, I saw her grave face."
        val sentB = "When we reached the village after walking all morning, we visited the old grave."
        val keyA = DictionaryRepository.contextCacheKey("grave", sentA)
        val keyB = DictionaryRepository.contextCacheKey("grave", sentB)
        assertTrue("Expected distinct SHA-256 cache keys for identical 24-char prefixes", keyA != keyB)
        assertEquals(keyA, DictionaryRepository.contextCacheKey("Grave", sentA.uppercase()))
    }

    @Test
    fun extractContainingSentence_prefersWholeWordOverSubstring() {
        val paragraph = "The road was covered in thick gravel near the bend. Her expression turned grave when she heard the news."
        val sentence = EnglishHelper.extractContainingSentence(paragraph, "grave")
        assertEquals("Her expression turned grave when she heard the news.", sentence)
    }

    @Test
    fun trimAroundTarget_keepsTargetWordInLongSentence() {
        val prefix = "Even though the travelers had crossed several quiet valleys and narrow wooden bridges during the long exhausting afternoon, " +
            "nobody spoke a single word while watching the dark clouds gather steadily over the eastern ridge until the guide stopped and made a "
        val longSentence = prefix + "grave warning about the coming storm before dusk settled."
        assertTrue(longSentence.length > 280)
        val trimmed = EnglishHelper.trimAroundTarget(longSentence, "grave", 280)
        assertTrue("Trimmed sentence must keep target word", trimmed.contains("grave"))
        assertTrue("Trimmed sentence must stay within limit", trimmed.length <= 280)
    }
}

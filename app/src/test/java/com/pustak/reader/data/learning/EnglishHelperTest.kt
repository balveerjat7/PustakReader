package com.pustak.reader.data.learning

import com.pustak.reader.data.dictionary.DictionaryResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnglishHelperTest {

    @Test
    fun lookupVerbForms_supportsDirectAndReverseLookup() {
        val v1 = EnglishHelper.lookupVerbForms("write")
        val v2 = EnglishHelper.lookupVerbForms("wrote")
        val v3 = EnglishHelper.lookupVerbForms("Written!")

        assertNotNull(v1)
        assertEquals("write", v1?.v1)
        assertEquals("wrote", v1?.v2)
        assertEquals("written", v1?.v3)
        assertEquals(v1, v2)
        assertEquals(v1, v3)
        assertNull(EnglishHelper.lookupVerbForms("notaverb"))
        assertNull(EnglishHelper.lookupVerbForms("give up"))
    }

    @Test
    fun detectIdiom_matchesKnownPhrases() {
        val match = EnglishHelper.detectIdiom("Never give up on your dreams.")
        assertNotNull(match)
        assertEquals("give up", match?.phrase)

        val rare = EnglishHelper.detectIdiom("He visits once   in a blue moon")
        assertNotNull(rare)
        assertEquals("once in a blue moon", rare?.phrase)

        assertNull(EnglishHelper.detectIdiom("The cat sat on the mat."))
    }

    @Test
    fun analyzeRoots_breaksPrefixRootSuffix() {
        val parts = EnglishHelper.analyzeRoots("unbelievable")
        assertEquals(3, parts.size)
        assertEquals("un-", parts[0].part)
        assertEquals("prefix", parts[0].role)
        assertEquals("believ", parts[1].part)
        assertEquals("root", parts[1].role)
        assertEquals("-able", parts[2].part)
        assertEquals("suffix", parts[2].role)

        assertTrue(EnglishHelper.analyzeRoots("cat").isEmpty())
    }

    @Test
    fun bionicBoldCount_scalesWithWordLength() {
        assertEquals(0, EnglishHelper.bionicBoldCount(1))
        assertEquals(1, EnglishHelper.bionicBoldCount(3))
        assertEquals(2, EnglishHelper.bionicBoldCount(5))
        assertEquals(3, EnglishHelper.bionicBoldCount(8))
        assertEquals(4, EnglishHelper.bionicBoldCount(12))
    }

    @Test
    fun wordLevel_ignoresRawLength() {
        // Long everyday words must still be EASY
        assertEquals(EnglishHelper.WordLevel.EASY, EnglishHelper.wordLevel("something"))
        assertEquals(EnglishHelper.WordLevel.EASY, EnglishHelper.wordLevel("afternoon"))
        assertEquals(EnglishHelper.WordLevel.EASY, EnglishHelper.wordLevel("understand"))
        assertEquals(false, EnglishHelper.shouldShowHintForLevel("something", "BEGINNER"))

        // Short literary/hard words must still be HARD
        assertEquals(EnglishHelper.WordLevel.HARD, EnglishHelper.wordLevel("grim"))
        assertEquals(EnglishHelper.WordLevel.HARD, EnglishHelper.wordLevel("wry"))
        assertEquals(EnglishHelper.WordLevel.HARD, EnglishHelper.wordLevel("aloof"))
        assertEquals(true, EnglishHelper.shouldShowHintForLevel("grim", "INTERMEDIATE"))
        assertEquals(true, EnglishHelper.shouldShowHintForLevel("wry", "ADVANCED"))
    }

    @Test
    fun estimateDifficulty_distinguishesEasyAndHard() {
        val easy = "Yesterday afternoon everything looked different because everyone remembered our wonderful breakfast together in the kitchen."
        val hard = "The austere stranger wore a grim expression, giving a curt, aloof reply that carried ominous apprehension and furtive malice."

        assertEquals("Easy", EnglishHelper.estimateDifficulty(easy))
        assertEquals("Hard", EnglishHelper.estimateDifficulty(hard))
    }

    @Test
    fun extractPreReadKeywords_returnsSortedMatches() {
        val dict = mapOf(
            "resilient" to DictionaryResult(
                word = "resilient",
                phonetic = "/rɪˈzɪljənt/",
                partOfSpeech = "adjective",
                definition = "Able to recover quickly.",
                hindiMeaning = "लचीला"
            ),
            "courage" to DictionaryResult(
                word = "courage",
                phonetic = "/ˈkʌrɪdʒ/",
                partOfSpeech = "noun",
                definition = "Bravery in difficulty.",
                hindiMeaning = "साहस"
            )
        )
        val text = "She showed great courage and remained resilient through the storm."
        val keywords = EnglishHelper.extractPreReadKeywords(text, dict, limit = 5)
        assertEquals(2, keywords.size)
        assertEquals("resilient", keywords[0].word)
        assertEquals("courage", keywords[1].word)
    }

    @Test
    fun computeNextReview_schedulesSpacedRepetition() {
        val now = 1_000_000L
        val hard = EnglishHelper.computeNextReview(currentMastery = 2, rating = ReviewRating.HARD, nowMs = now)
        assertEquals(1, hard.masteryLevel)
        assertEquals(now + 10L * 60L * 1000L, hard.nextReviewAt)

        val good = EnglishHelper.computeNextReview(currentMastery = 0, rating = ReviewRating.GOOD, nowMs = now)
        assertEquals(1, good.masteryLevel)
        assertEquals(now + 24L * 60L * 60L * 1000L, good.nextReviewAt)

        val easy = EnglishHelper.computeNextReview(currentMastery = 2, rating = ReviewRating.EASY, nowMs = now)
        assertEquals(3, easy.masteryLevel)
        assertEquals(now + 14L * 24L * 60L * 60L * 1000L, easy.nextReviewAt)
    }

    @Test
    fun splitIntoSentences_handlesEnglishAndHindiPunctuation() {
        val text = "Hello world! How are you? This is a test. यह एक वाक्य है।"
        val sentences = EnglishHelper.splitIntoSentences(text)
        assertEquals(4, sentences.size)
        assertEquals("Hello world!", sentences[0])
        assertEquals("यह एक वाक्य है।", sentences[3])
    }
}

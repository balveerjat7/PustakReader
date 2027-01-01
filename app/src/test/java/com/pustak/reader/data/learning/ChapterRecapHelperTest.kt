package com.pustak.reader.data.learning

import com.pustak.reader.data.dictionary.DictionaryResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterRecapHelperTest {

    @Test
    fun buildRecap_extractsKeyPointsAndMiniCheckQuestions() {
        val dict = mapOf(
            "resilient" to DictionaryResult(
                word = "resilient",
                phonetic = "",
                partOfSpeech = "adjective",
                definition = "Able to recover quickly from difficulties.",
                hindiMeaning = "लचीला / मजबूत"
            ),
            "courage" to DictionaryResult(
                word = "courage",
                phonetic = "",
                partOfSpeech = "noun",
                definition = "Strength in the face of pain or grief.",
                hindiMeaning = "साहस"
            )
        )
        val text = buildString {
            append("The morning began quietly as the traveler packed his bag with great courage. ")
            append("He walked through the long valley and remained resilient even when storms arrived. ")
            append("By sunset he reached the peaceful village and shared his story with everyone around the warm fire.")
        }

        val recap = ChapterRecapHelper.buildRecap(text, dict)
        assertTrue(recap.wordCount >= 30)
        assertTrue(recap.readMinutes >= 1)
        assertEquals(3, recap.keyPoints.size)
        assertEquals(2, recap.questions.size)
        recap.questions.forEach { q ->
            assertEquals(4, q.options.size)
            assertTrue(q.correctIndex in 0..3)
        }
    }

    @Test
    fun buildRecap_handlesShortEmptyTextSafely() {
        val recap = ChapterRecapHelper.buildRecap("", emptyMap())
        assertEquals(0, recap.wordCount)
        assertEquals(1, recap.readMinutes)
        assertTrue(recap.keyPoints.isEmpty())
        assertTrue(recap.questions.isEmpty())
    }
}

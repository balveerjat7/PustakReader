package com.pustak.reader.data.learning

import com.pustak.reader.data.dictionary.DictionaryResult

data class MiniCheckQuestion(
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String
)

data class ChapterRecap(
    val difficulty: String,
    val wordCount: Int,
    val readMinutes: Int,
    val keyPoints: List<String>,
    val questions: List<MiniCheckQuestion>
)

/**
 * Pure Kotlin offline generator for the 2-Minute Chapter Recap & Mini Check sheet.
 */
object ChapterRecapHelper {

    fun buildRecap(
        chapterText: String,
        offlineDict: Map<String, DictionaryResult>
    ): ChapterRecap {
        val cleanText = chapterText.replace(Regex("\\s+"), " ").trim()
        val words = cleanText.split(Regex("\\s+")).filter { it.isNotBlank() }
        val wordCount = words.size
        val readMinutes = (wordCount / 160).coerceAtLeast(1)
        val difficulty = EnglishHelper.estimateDifficulty(cleanText)

        val sentences = EnglishHelper.splitIntoSentences(cleanText)
            .filter { it.length in 35..220 }

        val keyPoints = when {
            sentences.isEmpty() -> emptyList()
            sentences.size <= 3 -> sentences
            else -> listOf(
                sentences.first(),
                sentences[sentences.size / 2],
                sentences.last()
            ).distinct()
        }

        val keywords = if (offlineDict.isEmpty()) emptyList()
        else EnglishHelper.extractPreReadKeywords(cleanText, offlineDict, limit = 3)

        val fallbackMeanings = listOf(
            "खुशी / आनंद",
            "तेज़ी से भागना",
            "बड़ा पत्थर या पहाड़",
            "शांत और चुपचाप",
            "अचानक गिर जाना",
            "गहरा रहस्य"
        )

        val allDictHindi = offlineDict.values
            .map { it.hindiMeaning.substringBefore('/').substringBefore(',').trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val questions = keywords.mapIndexed { idx, kw ->
            val correct = kw.hindiMeaning.substringBefore('/').substringBefore(',').trim()
                .ifBlank { kw.definition.take(40) }
            val distractors = (allDictHindi + fallbackMeanings)
                .filter { !it.equals(correct, ignoreCase = true) && it.isNotBlank() }
                .distinct()
                .drop(idx * 2)
                .take(3)
            val rawOptions = (listOf(correct) + distractors).distinct().take(4)
            val rotated = if (rawOptions.size >= 4) {
                val shift = (kw.word.length + idx) % rawOptions.size
                rawOptions.drop(shift) + rawOptions.take(shift)
            } else rawOptions
            val correctIndex = rotated.indexOf(correct).coerceAtLeast(0)

            MiniCheckQuestion(
                prompt = "\"${kw.word}\" ka sahi Hindi matlab kya hai?",
                options = rotated,
                correctIndex = correctIndex,
                explanation = "${kw.word}: ${kw.definition}"
            )
        }

        return ChapterRecap(
            difficulty = difficulty,
            wordCount = wordCount,
            readMinutes = readMinutes,
            keyPoints = keyPoints,
            questions = questions
        )
    }
}

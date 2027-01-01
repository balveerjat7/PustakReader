package com.pustak.reader.data.learning

import com.pustak.reader.data.dictionary.DictionaryResult

data class VerbForms(
    val v1: String,
    val v2: String,
    val v3: String,
    val hindi: String
) {
    fun display(): String = "$v1 → $v2 → $v3"
}

data class IdiomMatch(
    val phrase: String,
    val meaning: String,
    val hindi: String,
    val example: String = ""
)

data class RootPart(
    val part: String,
    val role: String, // "prefix", "root", "suffix"
    val hint: String
)

enum class ReviewRating { HARD, GOOD, EASY }

data class ReviewSchedule(
    val masteryLevel: Int,
    val nextReviewAt: Long
)

object EnglishHelper {

    // Common irregular verbs encountered in novels (reverse-indexed across V1, V2, V3)
    private val verbList = listOf(
        VerbForms("be", "was / were", "been", "होना"),
        VerbForms("begin", "began", "begun", "शुरू करना"),
        VerbForms("bite", "bit", "bitten", "काटना"),
        VerbForms("break", "broke", "broken", "तोड़ना"),
        VerbForms("bring", "brought", "brought", "लाना"),
        VerbForms("build", "built", "built", "बनाना"),
        VerbForms("buy", "bought", "bought", "खरीदना"),
        VerbForms("catch", "caught", "caught", "पकड़ना"),
        VerbForms("choose", "chose", "chosen", "चुनना"),
        VerbForms("come", "came", "come", "आना"),
        VerbForms("draw", "drew", "drawn", "खींचना / चित्र बनाना"),
        VerbForms("drink", "drank", "drunk", "पीना"),
        VerbForms("drive", "drove", "driven", "चलाना"),
        VerbForms("eat", "ate", "eaten", "खाना"),
        VerbForms("fall", "fell", "fallen", "गिरना"),
        VerbForms("feel", "felt", "felt", "महसूस करना"),
        VerbForms("fight", "fought", "fought", "लड़ना"),
        VerbForms("find", "found", "found", "खोजना / पाना"),
        VerbForms("fly", "flew", "flown", "उड़ना"),
        VerbForms("forget", "forgot", "forgotten", "भूलना"),
        VerbForms("forgive", "forgave", "forgiven", "माफ़ करना"),
        VerbForms("freeze", "froze", "frozen", "जमना"),
        VerbForms("get", "got", "gotten / got", "पाना / प्राप्त करना"),
        VerbForms("give", "gave", "given", "देना"),
        VerbForms("go", "went", "gone", "जाना"),
        VerbForms("grow", "grew", "grown", "बढ़ना / उगना"),
        VerbForms("hear", "heard", "heard", "सुनना"),
        VerbForms("hide", "hid", "hidden", "छिपना / छिपाना"),
        VerbForms("hold", "held", "held", "पकड़ना / थामना"),
        VerbForms("keep", "kept", "kept", "रखना"),
        VerbForms("know", "knew", "known", "जानना"),
        VerbForms("lead", "led", "led", "नेतृत्व करना"),
        VerbForms("leave", "left", "left", "छोड़ना / निकलना"),
        VerbForms("lose", "lost", "lost", "खोना / हारना"),
        VerbForms("make", "made", "made", "बनाना"),
        VerbForms("meet", "met", "met", "मिलना"),
        VerbForms("pay", "paid", "paid", "चुकाना"),
        VerbForms("read", "read", "read", "पढ़ना"),
        VerbForms("rise", "rose", "risen", "उठना / उगना"),
        VerbForms("run", "ran", "run", "दौड़ना"),
        VerbForms("say", "said", "said", "कहना"),
        VerbForms("see", "saw", "seen", "देखना"),
        VerbForms("sell", "sold", "sold", "बेचना"),
        VerbForms("send", "sent", "sent", "भेजना"),
        VerbForms("shake", "shook", "shaken", "हिलाना / कांपना"),
        VerbForms("shine", "shone", "shone", "चमकना"),
        VerbForms("show", "showed", "shown", "दिखाना"),
        VerbForms("sing", "sang", "sung", "गाना"),
        VerbForms("sit", "sat", "sat", "बैठना"),
        VerbForms("sleep", "slept", "slept", "सोना"),
        VerbForms("speak", "spoke", "spoken", "बोलना"),
        VerbForms("spend", "spent", "spent", "खर्च करना / बिताना"),
        VerbForms("stand", "stood", "stood", "खड़े होना"),
        VerbForms("steal", "stole", "stolen", "चुराना"),
        VerbForms("strike", "struck", "struck", "प्रहार करना"),
        VerbForms("swim", "swam", "swum", "तैरना"),
        VerbForms("take", "took", "taken", "लेना"),
        VerbForms("teach", "taught", "taught", "सिखाना / पढ़ाना"),
        VerbForms("tear", "tore", "torn", "फाड़ना"),
        VerbForms("tell", "told", "told", "बताना"),
        VerbForms("think", "thought", "thought", "सोचना"),
        VerbForms("throw", "threw", "thrown", "फेंकना"),
        VerbForms("understand", "understood", "understood", "समझना"),
        VerbForms("wake", "woke", "woken", "जागना"),
        VerbForms("wear", "wore", "worn", "पहनना"),
        VerbForms("win", "won", "won", "जीतना"),
        VerbForms("write", "wrote", "written", "लिखना")
    )

    private val verbIndex: Map<String, VerbForms> by lazy {
        val map = mutableMapOf<String, VerbForms>()
        for (v in verbList) {
            listOf(v.v1, v.v2, v.v3).forEach { form ->
                form.split("/").map { it.trim().lowercase() }.forEach { clean ->
                    if (clean.isNotBlank()) map.putIfAbsent(clean, v)
                }
            }
        }
        map
    }

    fun lookupVerbForms(rawWord: String): VerbForms? {
        val clean = rawWord.trim().lowercase().trim('-', '\'', '’', '.', ',', '!', '?')
        if (clean.isBlank() || clean.contains(' ')) return null
        return verbIndex[clean]
    }

    // High-frequency English idioms & phrasal verbs
    private val idioms = listOf(
        IdiomMatch("give up", "Stop trying or quit.", "हार मान लेना / छोड़ देना", "Never give up on learning."),
        IdiomMatch("give in", "Surrender or finally agree after resisting.", "झुक जाना / मान जाना"),
        IdiomMatch("break down", "Stop working, or lose emotional control.", "खराब हो जाना / टूट जाना"),
        IdiomMatch("figure out", "Understand or solve something.", "समझ लेना / हल निकालना"),
        IdiomMatch("find out", "Discover a fact or secret.", "पता लगाना"),
        IdiomMatch("turn out", "End up happening in a particular way.", "नतीजा निकलना / साबित होना"),
        IdiomMatch("come across", "Find or meet by chance.", "अचानक मिल जाना"),
        IdiomMatch("run into", "Meet someone unexpectedly.", "अचानक टकरा जाना / मिलना"),
        IdiomMatch("get over", "Recover from sadness, illness, or a setback.", "उबर जाना / भूल जाना"),
        IdiomMatch("put off", "Postpone or delay doing something.", "टाल देना"),
        IdiomMatch("take off", "Leave the ground, remove clothes, or succeed fast.", "उड़ान भरना / उतारना"),
        IdiomMatch("make up", "Invent a story, or become friends again.", "बना लेना / सुलह करना"),
        IdiomMatch("set off", "Begin a journey.", "यात्रा पर निकल पड़ना"),
        IdiomMatch("hold on", "Wait for a moment, or grip tightly.", "रुको / कसकर पकड़े रहना"),
        IdiomMatch("carry on", "Continue doing something.", "जारी रखना"),
        IdiomMatch("fade away", "Slowly disappear or grow weaker.", "धीरे-धीरे गायब हो जाना"),
        IdiomMatch("look forward to", "Feel excited about something coming.", "बेसब्री से इंतज़ार करना"),
        IdiomMatch("look after", "Take care of someone or something.", "देखभाल करना"),
        IdiomMatch("call it a day", "Stop working for the rest of the day.", "आज का काम ख़त्म करना"),
        IdiomMatch("piece of cake", "Something very easy to do.", "बहुत आसान काम"),
        IdiomMatch("once in a blue moon", "Very rarely.", "कभी-कभार / ईद का चाँद"),
        IdiomMatch("at first glance", "When seen for the first time briefly.", "पहली नज़र में"),
        IdiomMatch("break the ice", "Start a friendly conversation.", "चुप्पी तोड़ना / बातचीत शुरू करना"),
        IdiomMatch("on edge", "Nervous, tense, or irritable.", "बेचैन / तनाव में"),
        IdiomMatch("lose track", "Stop paying attention to time or events.", "ध्यान खो बैठना / भूल जाना"),
        IdiomMatch("pull yourself together", "Calm down and regain self-control.", "खुद को संभालना"),
        IdiomMatch("keep an eye on", "Watch carefully.", "नज़र रखना"),
        IdiomMatch("make sense", "Be logical or understandable.", "समझ में आना / सही लगना")
    )

    fun detectIdiom(rawText: String): IdiomMatch? {
        val normalized = rawText.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalized.isBlank()) return null
        return idioms.firstOrNull { normalized.contains(it.phrase) }
    }

    private val prefixes = listOf(
        "un" to "not / उल्टा",
        "re" to "again / फिर से",
        "dis" to "not / opposite",
        "mis" to "wrongly / गलत",
        "pre" to "before / पहले",
        "over" to "too much / ज़्यादा",
        "under" to "too little / कम",
        "non" to "not / बिना",
        "im" to "not / नहीं",
        "in" to "not / inside"
    )

    private val suffixes = listOf(
        "ation" to "process / action",
        "ment" to "state / result",
        "ness" to "quality / गुण",
        "able" to "can be / लायक",
        "ible" to "can be / लायक",
        "less" to "without / बिना",
        "ful" to "full of / से भरा",
        "ous" to "having quality",
        "tion" to "act / state",
        "ly" to "in a way / ढंग से",
        "er" to "one who does / वाला",
        "or" to "one who does / वाला"
    )

    /**
     * Breaks longer English words into recognizable prefix / root / suffix parts
     * to help learners decode unfamiliar words naturally.
     */
    fun analyzeRoots(rawWord: String): List<RootPart> {
        val w = rawWord.trim().lowercase().trim('-', '\'', '’', '.', ',', '!', '?')
        if (w.length < 6 || w.contains(' ')) return emptyList()

        var remaining = w
        var foundPrefix: RootPart? = null
        var foundSuffix: RootPart? = null

        for ((pre, hint) in prefixes) {
            if (remaining.startsWith(pre) && remaining.length - pre.length >= 4) {
                foundPrefix = RootPart("$pre-", "prefix", hint)
                remaining = remaining.removePrefix(pre)
                break
            }
        }
        for ((suf, hint) in suffixes) {
            if (remaining.endsWith(suf) && remaining.length - suf.length >= 3) {
                foundSuffix = RootPart("-$suf", "suffix", hint)
                remaining = remaining.removeSuffix(suf)
                break
            }
        }

        if (foundPrefix == null && foundSuffix == null) return emptyList()

        return buildList {
            foundPrefix?.let { add(it) }
            add(RootPart(remaining, "root", "main word"))
            foundSuffix?.let { add(it) }
        }
    }

    /**
     * Determines how many leading characters to bold in Bionic Reading mode.
     */
    fun bionicBoldCount(wordLength: Int): Int {
        return when {
            wordLength <= 1 -> 0
            wordLength <= 3 -> 1
            wordLength <= 5 -> 2
            wordLength <= 8 -> 3
            else -> 4
        }
    }

    /**
     * Estimates reading difficulty for a chapter or book snippet.
     */
    fun estimateDifficulty(text: String): String {
        val words = text.split(Regex("\\s+"))
            .map { it.trim('.', ',', '!', '?', ';', ':', '"', '“', '”', '‘', '’', '\'') }
            .filter { it.length >= 2 && it.all { c -> c.isLetter() } }
        if (words.size < 10) return "Easy"

        val avgLen = words.map { it.length }.average()
        val longRatio = words.count { it.length >= 8 }.toDouble() / words.size
        return when {
            avgLen >= 5.6 || longRatio >= 0.22 -> "Hard"
            avgLen >= 4.7 || longRatio >= 0.12 -> "Medium"
            else -> "Easy"
        }
    }

    private val commonStopWords = setOf(
        "about", "above", "after", "again", "against", "always", "another", "around",
        "because", "before", "behind", "below", "between", "could", "during", "every",
        "first", "found", "great", "having", "house", "inside", "little", "never",
        "night", "other", "people", "place", "right", "should", "since", "small",
        "something", "sound", "still", "their", "there", "these", "thing", "think",
        "those", "through", "under", "until", "water", "where", "which", "while",
        "without", "world", "would", "years", "young", "chapter", "story", "author", "prologue", "epilogue", "pages"
    )

    /**
     * Picks up to [limit] important/harder unique words from chapter text that exist
     * in our offline dictionary so learners can preview them before reading.
     */
    fun extractPreReadKeywords(
        chapterText: String,
        offlineDict: Map<String, DictionaryResult>,
        limit: Int = 10
    ): List<DictionaryResult> {
        val tokens = chapterText.lowercase()
            .split(Regex("[^a-zA-Z]+"))
            .filter { it.length >= 5 && it !in commonStopWords }

        val counts = mutableMapOf<String, Int>()
        tokens.forEach { token ->
            counts[token] = (counts[token] ?: 0) + 1
        }

        return counts.entries
            .mapNotNull { (word, _) ->
                offlineDict[word]?.let { word to it }
            }
            .sortedByDescending { (word, _) -> word.length }
            .distinctBy { it.second.word.lowercase() }
            .take(limit)
            .map { it.second }
    }

    /**
     * Simple Spaced Repetition scheduling (SM-2 inspired) for Vocabulary Flashcards.
     */
    fun computeNextReview(
        currentMastery: Int,
        rating: ReviewRating,
        nowMs: Long = System.currentTimeMillis()
    ): ReviewSchedule {
        val dayMs = 24L * 60L * 60L * 1000L
        return when (rating) {
            ReviewRating.HARD -> ReviewSchedule(
                masteryLevel = 1,
                nextReviewAt = nowMs + (10L * 60L * 1000L) // 10 minutes
            )
            ReviewRating.GOOD -> {
                val nextLevel = (currentMastery + 1).coerceAtMost(2)
                val intervalDays = if (nextLevel == 1) 1L else 3L
                ReviewSchedule(
                    masteryLevel = nextLevel,
                    nextReviewAt = nowMs + (intervalDays * dayMs)
                )
            }
            ReviewRating.EASY -> {
                val nextLevel = (currentMastery + 1).coerceAtLeast(2).coerceAtMost(3)
                val intervalDays = if (nextLevel >= 3) 14L else 7L
                ReviewSchedule(
                    masteryLevel = nextLevel,
                    nextReviewAt = nowMs + (intervalDays * dayMs)
                )
            }
        }
    }

    fun splitIntoSentences(text: String): List<String> {
        return text.replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?।])\\s+"))
            .map { it.trim() }
            .filter { it.length >= 3 }
    }
}

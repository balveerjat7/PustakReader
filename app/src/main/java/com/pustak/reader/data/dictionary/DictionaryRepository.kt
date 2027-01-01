package com.pustak.reader.data.dictionary

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class DictionaryResult(
    val word: String,
    val phonetic: String = "",
    val partOfSpeech: String = "",
    val definition: String,
    val example: String = "",
    val hindiMeaning: String = "",
    val sourceLabel: String = "Offline Dictionary"
)

data class WikipediaResult(
    val title: String,
    val description: String = "",
    val extract: String,
    val pageUrl: String,
    val langCode: String = "en"
)

data class ContextualWordResult(
    val word: String,
    val contextualMeaning: String,
    val fullSentenceTranslation: String,
    val usedSentenceContext: Boolean
)

data class LanguageOption(val code: String, val name: String)

val SUPPORTED_TRANSLATION_LANGUAGES = listOf(
    LanguageOption("hi", "Hindi"),
    LanguageOption("bn", "Bengali"),
    LanguageOption("ta", "Tamil"),
    LanguageOption("te", "Telugu"),
    LanguageOption("mr", "Marathi"),
    LanguageOption("gu", "Gujarati"),
    LanguageOption("es", "Spanish"),
    LanguageOption("fr", "French"),
    LanguageOption("de", "German"),
    LanguageOption("ar", "Arabic"),
    LanguageOption("ja", "Japanese")
)

class DictionaryRepository(private val context: Context) {

    @Volatile
    private var offlineEntries: Map<String, DictionaryResult>? = null

    private fun ensureLoaded(): Map<String, DictionaryResult> {
        offlineEntries?.let { return it }
        synchronized(this) {
            offlineEntries?.let { return it }
            val loaded = mutableMapOf<String, DictionaryResult>()
            runCatching {
                val jsonText = context.assets.open("dictionary.json")
                    .bufferedReader(Charsets.UTF_8).readText()
                val root = JSONObject(jsonText)
                val keys = root.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val obj = root.getJSONObject(key)
                    loaded[key.lowercase()] = DictionaryResult(
                        word = key,
                        phonetic = obj.optString("phonetic", ""),
                        partOfSpeech = obj.optString("partOfSpeech", ""),
                        definition = obj.optString("definition", ""),
                        example = obj.optString("example", ""),
                        hindiMeaning = obj.optString("hindi", ""),
                        sourceLabel = "Offline Dictionary"
                    )
                }
            }
            offlineEntries = loaded
            return loaded
        }
    }

    fun cleanQuery(raw: String): String {
        return raw.trim()
            .replace(Regex("^[^a-zA-Z0-9\\u0900-\\u097F]+|[^a-zA-Z0-9\\u0900-\\u097F]+$"), "")
    }

    suspend fun getOfflineDictionaryMap(): Map<String, DictionaryResult> = withContext(Dispatchers.IO) {
        ensureLoaded()
    }

    suspend fun lookupOffline(rawWord: String): DictionaryResult? = withContext(Dispatchers.IO) {
        val map = ensureLoaded()
        val cleaned = cleanQuery(rawWord).lowercase()
        if (cleaned.isEmpty()) return@withContext null

        // Direct match
        map[cleaned]?.let { return@withContext it }

        // Simple stemming fallbacks
        val candidates = buildList {
            if (cleaned.endsWith("ies") && cleaned.length > 4) add(cleaned.dropLast(3) + "y")
            if (cleaned.endsWith("es") && cleaned.length > 3) add(cleaned.dropLast(2))
            if (cleaned.endsWith("s") && cleaned.length > 3) add(cleaned.dropLast(1))
            if (cleaned.endsWith("ing") && cleaned.length > 5) {
                add(cleaned.dropLast(3))
                add(cleaned.dropLast(3) + "e")
            }
            if (cleaned.endsWith("ed") && cleaned.length > 4) {
                add(cleaned.dropLast(2))
                add(cleaned.dropLast(1))
            }
            if (cleaned.endsWith("ly") && cleaned.length > 4) add(cleaned.dropLast(2))
        }

        for (candidate in candidates) {
            map[candidate]?.let { return@withContext it }
        }
        null
    }

    suspend fun lookupOnline(rawWord: String): Result<DictionaryResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleaned = cleanQuery(rawWord).lowercase()
            require(cleaned.isNotEmpty()) { "Enter a word to look up." }
            val encoded = URLEncoder.encode(cleaned, "UTF-8")
            val url = URL("https://api.dictionaryapi.dev/api/v2/entries/en/$encoded")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "PustakReader/1.7 (Android)")
            }
            try {
                if (conn.responseCode != 200) {
                    throw IllegalStateException("No online definition found for \"$cleaned\".")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val arr = JSONArray(body)
                val first = arr.getJSONObject(0)
                val word = first.optString("word", cleaned)
                val phonetic = first.optString("phonetic", "")
                    .ifBlank {
                        val phonetics = first.optJSONArray("phonetics")
                        var found = ""
                        if (phonetics != null) {
                            for (i in 0 until phonetics.length()) {
                                val t = phonetics.getJSONObject(i).optString("text", "")
                                if (t.isNotBlank()) {
                                    found = t
                                    break
                                }
                            }
                        }
                        found
                    }
                val meanings = first.optJSONArray("meanings")
                val firstMeaning = meanings?.optJSONObject(0)
                val partOfSpeech = firstMeaning?.optString("partOfSpeech", "") ?: ""
                val firstDef = firstMeaning?.optJSONArray("definitions")?.optJSONObject(0)
                val definition = firstDef?.optString("definition", "Definition unavailable.") ?: "Definition unavailable."
                val example = firstDef?.optString("example", "") ?: ""

                // Merge offline Hindi meaning (with stemming) or cached online Hindi; otherwise fetch online
                val hindi = lookupOffline(cleaned)?.hindiMeaning?.takeIf { it.isNotBlank() }
                    ?: run {
                        ensureOnlineCacheLoaded()
                        onlineHindiCache[cleaned]
                    }
                    ?: run {
                        val hiRes = translateInline(cleaned, "hi", "Hindi").getOrNull()?.trim().orEmpty()
                        val shortHi = hiRes.substringBefore('/').substringBefore(',').trim()
                        if (shortHi.isNotBlank() && isValidSingleWordHint(cleaned, shortHi, "hi")) {
                            onlineHindiCache[cleaned] = shortHi
                            saveOnlineCache()
                            shortHi
                        } else ""
                    }

                DictionaryResult(
                    word = word,
                    phonetic = phonetic,
                    partOfSpeech = partOfSpeech,
                    definition = definition,
                    example = example,
                    hindiMeaning = hindi,
                    sourceLabel = "Online Dictionary"
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun translateInline(
        text: String,
        targetLangCode: String,
        targetLangName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return@withContext Result.failure(IllegalArgumentException("No text selected."))

        // Check offline Hindi word match first for single words
        if (targetLangCode == "hi" && !cleaned.contains(' ')) {
            lookupOffline(cleaned)?.hindiMeaning?.takeIf { it.isNotBlank() }?.let {
                return@withContext Result.success(it)
            }
        }

        // Primary: Google Translate Neural MT (clean accurate words & full paragraphs, no crowdsourced garbage)
        // Fallback: MyMemory with strict validation
        runCatching {
            val isSingleWord = !cleaned.contains(' ')
            val chunks = splitForTranslation(cleaned, maxChunkLen = 900, maxChunks = 2)
            val translatedParts = mutableListOf<String>()
            for (chunk in chunks) {
                val googleRes = runCatching { requestGoogleTranslate(chunk, targetLangCode) }.getOrNull()
                val part = if (!googleRes.isNullOrBlank() &&
                    isValidTranslation(chunk, googleRes, targetLangCode) &&
                    (!isSingleWord || isValidSingleWordHint(chunk, googleRes, targetLangCode))
                ) {
                    googleRes
                } else {
                    val mmRes = requestMyMemoryTranslation(chunk.take(420), targetLangCode, targetLangName)
                    if (isSingleWord && !isValidSingleWordHint(chunk, mmRes, targetLangCode)) {
                        throw IllegalStateException("No clean $targetLangName translation found for \"$chunk\".")
                    }
                    mmRes
                }
                if (part.isNotBlank()) translatedParts.add(part)
            }
            val joined = translatedParts.joinToString(" ").trim()
            if (joined.isBlank()) {
                throw IllegalStateException("No $targetLangName translation returned.")
            }
            joined
        }
    }

    private fun requestGoogleTranslate(text: String, targetLangCode: String): String {
        val encodedText = URLEncoder.encode(text, "UTF-8")
        val url = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=en&tl=$targetLangCode&dt=t&q=$encodedText")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 7000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "Mozilla/5.0")
        }
        return try {
            if (conn.responseCode != 200) {
                throw IllegalStateException("Google Translate HTTP ${conn.responseCode}")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONArray(body)
            val sentences = root.optJSONArray(0) ?: throw IllegalStateException("Empty translation array")
            val sb = StringBuilder()
            for (i in 0 until sentences.length()) {
                val seg = sentences.optJSONArray(i)?.optString(0, "").orEmpty()
                sb.append(seg)
            }
            sb.toString().trim()
        } finally {
            conn.disconnect()
        }
    }

    private fun requestMyMemoryTranslation(
        chunk: String,
        targetLangCode: String,
        targetLangName: String
    ): String {
        val encodedText = URLEncoder.encode(chunk, "UTF-8")
        val url = URL("https://api.mymemory.translated.net/get?q=$encodedText&langpair=en|$targetLangCode")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 7000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "PustakReader/1.7 (Android)")
        }
        return try {
            if (conn.responseCode != 200) {
                throw IllegalStateException("Translation service unavailable (HTTP ${conn.responseCode}).")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val status = json.optInt("responseStatus", 200)
            if (status != 200) {
                val details = json.optString("responseDetails", "").take(80)
                throw IllegalStateException(
                    if (details.isNotBlank()) "Translation limit/error: $details"
                    else "Translation service temporarily unavailable ($status)."
                )
            }
            val translated = json.optJSONObject("responseData")?.optString("translatedText", "").orEmpty().trim()
            if (!isValidTranslation(chunk, translated, targetLangCode)) {
                throw IllegalStateException("Translation service returned an invalid response. Please try again later.")
            }
            translated
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Sentence-context translation via Google Translate neural MT (no API key).
     * Wraps [rawWord] inside its real [sentence] with `[[...]]` markers and asks Google Neural MT
     * to translate the full sentence so dual-meaning words (e.g. "grave", "light", "fair", "left")
     * resolve to the exact sense used in that sentence. Falls back cleanly to single-word NMT
     * if markers are reordered/dropped.
     */
    suspend fun translateWordInContext(
        rawWord: String,
        sentence: String,
        targetLangCode: String = "hi",
        targetLangName: String = "Hindi"
    ): Result<ContextualWordResult> = withContext(Dispatchers.IO) {
        val word = cleanQuery(rawWord)
        val normalizedSentence = sentence.replace(Regex("\\s+"), " ").trim()
        val cleanSentence = if (normalizedSentence.length <= 280) {
            normalizedSentence
        } else {
            com.pustak.reader.data.learning.EnglishHelper.trimAroundTarget(normalizedSentence, word, 280)
        }
        if (word.isEmpty()) return@withContext Result.failure(IllegalArgumentException("No word selected."))
        if (cleanSentence.isEmpty() || cleanSentence.equals(word, ignoreCase = true)) {
            val single = translateInline(word, targetLangCode, targetLangName)
            return@withContext single.map {
                ContextualWordResult(
                    word = word,
                    contextualMeaning = it,
                    fullSentenceTranslation = "",
                    usedSentenceContext = false
                )
            }
        }

        val cKey = contextCacheKey(word, cleanSentence)
        if (targetLangCode == "hi") {
            ensureOnlineCacheLoaded()
            val cached = getContextCached(cKey)
            if (cached != null && isValidSingleWordHint(word, cached.meaning, "hi")) {
                return@withContext Result.success(
                    ContextualWordResult(
                        word = word,
                        contextualMeaning = cached.meaning,
                        fullSentenceTranslation = cached.fullSentence,
                        usedSentenceContext = true
                    )
                )
            }
        }

        runCatching {
            val wrapped = wrapWordInSentence(cleanSentence, word)
            var contextualMeaning = ""
            var fullSentence = ""
            var usedContext = false

            if (wrapped != cleanSentence) {
                val markedTrans = runCatching { requestGoogleTranslate(wrapped, targetLangCode) }.getOrNull()
                if (!markedTrans.isNullOrBlank() && isValidTranslation(wrapped, markedTrans, targetLangCode)) {
                    fullSentence = stripMarkers(markedTrans)
                    val extracted = extractMarkedTranslation(markedTrans)
                    if (!extracted.isNullOrBlank() &&
                        (targetLangCode != "hi" || isValidSingleWordHint(word, extracted, "hi"))
                    ) {
                        contextualMeaning = extracted
                        usedContext = true
                    }
                }
            }

            if (fullSentence.isBlank()) {
                fullSentence = runCatching { requestGoogleTranslate(cleanSentence, targetLangCode) }.getOrNull()
                    ?.takeIf { isValidTranslation(cleanSentence, it, targetLangCode) }
                    ?.let { stripMarkers(it) }
                    .orEmpty()
            }

            if (contextualMeaning.isBlank()) {
                val single = translateInline(word, targetLangCode, targetLangName).getOrNull()
                    ?.substringBefore('/')?.substringBefore(',')?.trim().orEmpty()
                if (single.isNotBlank() && (targetLangCode != "hi" || isValidSingleWordHint(word, single, "hi"))) {
                    contextualMeaning = single
                }
            }

            if (targetLangCode == "hi" && contextualMeaning.isNotBlank() && usedContext) {
                putContextCached(cKey, contextualMeaning, fullSentence)
                saveOnlineCache()
            }

            if (contextualMeaning.isBlank() && fullSentence.isBlank()) {
                throw IllegalStateException("No $targetLangName context translation available.")
            }

            ContextualWordResult(
                word = word,
                contextualMeaning = contextualMeaning,
                fullSentenceTranslation = fullSentence,
                usedSentenceContext = usedContext
            )
        }
    }

    companion object {
        private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
        private val LATIN_REGEX = Regex("[A-Za-z]")
        private val DIGIT_REGEX = Regex("[0-9]")
        private val MARKED_WORD_REGEX = Regex("""\[\[\s*([^\]]{1,36}?)\s*\]\]|【\s*([^】]{1,36}?)\s*】|«\s*([^»]{1,36}?)\s*»""")

        internal fun wrapWordInSentence(sentence: String, word: String): String {
            val cleanWord = word.trim()
            if (cleanWord.isEmpty()) return sentence
            val regex = Regex("\\b${Regex.escape(cleanWord)}\\b", RegexOption.IGNORE_CASE)
            val match = regex.find(sentence) ?: return sentence
            return sentence.replaceRange(match.range, "[[${match.value}]]")
        }

        internal fun extractMarkedTranslation(translatedSentence: String): String? {
            val match = MARKED_WORD_REGEX.find(translatedSentence) ?: return null
            val raw = listOf(match.groupValues[1], match.groupValues[2], match.groupValues[3])
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                ?.trim('"', '\'', '“', '”', '‘', '’', ',', '.', '।', '!', '?', ';', ':')
                ?.replace(Regex("\\s+"), " ")
                ?: return null
            return raw.takeIf { it.isNotBlank() }
        }

        internal fun stripMarkers(text: String): String {
            return text
                .replace("[[", "")
                .replace("]]", "")
                .replace("【", "")
                .replace("】", "")
                .replace("«", "")
                .replace("»", "")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        internal fun contextCacheKey(word: String, sentence: String): String {
            val normWord = word.lowercase().trim()
            val normSentence = sentence.lowercase()
                .replace(Regex("[^a-z0-9\\s]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$normWord|$normSentence".toByteArray(Charsets.UTF_8))
            val hex = digest.joinToString("") { "%02x".format(it) }.take(24)
            return "$normWord|$hex"
        }

        internal fun isValidTranslation(source: String, translated: String, targetLangCode: String): Boolean {
            val clean = translated.trim()
            if (clean.isBlank()) return false
            val upper = clean.uppercase()
            if (upper.startsWith("MYMEMORY WARNING") ||
                upper.contains("QUERY LENGTH LIMIT") ||
                upper.contains("PLEASE SELECT TWO DISTINCT") ||
                upper.contains("INVALID TARGET LANGUAGE") ||
                upper.contains("NO QUERY SPECIFIED") ||
                upper.contains("YOU USED ALL AVAILABLE FREE TRANSLATIONS")
            ) {
                return false
            }
            if (targetLangCode == "hi" && clean.equals(source.trim(), ignoreCase = true)) {
                return false
            }
            return true
        }

        /**
         * Strict validator for single-word inline Hindi hints.
         * Rejects crowdsourced MyMemory garbage such as:
         * - English sentences ("That you had told me")
         * - Romanized Hinglish ("uske", "gari")
         * - Mixed Latin/digits ("जोरदार स्वागत है6", "इवध्या लावकर av")
         * - Questions or full sentences ("तैरना कौन नहीं जानता?", "बर्बाद नहीं होता है।")
         */
        internal fun isValidSingleWordHint(source: String, hint: String, targetLangCode: String = "hi"): Boolean {
            if (!isValidTranslation(source, hint, targetLangCode)) return false
            val clean = hint.trim()
            if (clean.length > 28) return false
            if (DIGIT_REGEX.containsMatchIn(clean)) return false
            if (clean.contains('?') || clean.contains('!') || clean.contains('।') || clean.contains('.')) return false
            if (clean.split(Regex("\\s+")).size > 3) return false
            if (targetLangCode == "hi") {
                if (!DEVANAGARI_REGEX.containsMatchIn(clean)) return false
                if (LATIN_REGEX.containsMatchIn(clean)) return false
            }
            return true
        }

        internal fun splitForTranslation(text: String, maxChunkLen: Int = 420, maxChunks: Int = 2): List<String> {
            val normalized = text.replace(Regex("\\s+"), " ").trim()
            if (normalized.isEmpty()) return emptyList()
            if (normalized.length <= maxChunkLen) return listOf(normalized)

            val result = mutableListOf<String>()
            var start = 0
            while (start < normalized.length && result.size < maxChunks) {
                val hardEnd = (start + maxChunkLen).coerceAtMost(normalized.length)
                val end = if (hardEnd >= normalized.length) {
                    hardEnd
                } else {
                    val window = normalized.substring(start, hardEnd)
                    val sentenceCut = maxOf(
                        window.lastIndexOf(". "),
                        window.lastIndexOf("! "),
                        window.lastIndexOf("? ")
                    )
                    if (sentenceCut >= maxChunkLen / 2) {
                        start + sentenceCut + 1
                    } else {
                        val spaceCut = window.lastIndexOf(' ')
                        if (spaceCut >= maxChunkLen / 3) start + spaceCut else hardEnd
                    }
                }
                val chunk = normalized.substring(start, end).trim()
                if (chunk.isNotEmpty()) result.add(chunk)
                start = end
            }
            return result
        }
    }

    suspend fun lookupWikipedia(
        rawQuery: String,
        langCode: String = "en"
    ): Result<WikipediaResult> = withContext(Dispatchers.IO) {
        runCatching {
            val cleaned = cleanQuery(rawQuery)
            require(cleaned.isNotEmpty()) { "Enter a word or topic to search Wikipedia." }
            val safeLang = if (langCode == "hi") "hi" else "en"

            // Try direct REST summary first
            val direct = fetchWikipediaSummary(cleaned, safeLang)
            if (direct != null) return@runCatching direct

            // Fallback: search top matching article title via MediaWiki API
            val encodedSearch = URLEncoder.encode(cleaned, "UTF-8")
            val searchUrl = URL(
                "https://$safeLang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$encodedSearch&srlimit=1&format=json"
            )
            val searchConn = (searchUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "PustakReader/1.0 (Android Ebook Reader)")
            }
            val topTitle = try {
                if (searchConn.responseCode == 200) {
                    val body = searchConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val hits = JSONObject(body).optJSONObject("query")?.optJSONArray("search")
                    if (hits != null && hits.length() > 0) {
                        hits.getJSONObject(0).optString("title", "").takeIf { it.isNotBlank() }
                    } else null
                } else null
            } finally {
                searchConn.disconnect()
            }

            if (topTitle != null) {
                fetchWikipediaSummary(topTitle, safeLang)?.let { return@runCatching it }
            }

            throw IllegalStateException("No Wikipedia article found for \"$cleaned\".")
        }
    }

    private fun fetchWikipediaSummary(title: String, langCode: String): WikipediaResult? {
        val normalized = title.trim().replace(' ', '_')
        val encoded = URLEncoder.encode(normalized, "UTF-8").replace("+", "%20")
        val url = URL("https://$langCode.wikipedia.org/api/rest_v1/page/summary/$encoded")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 6000
            readTimeout = 6000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "PustakReader/1.7 (Android Ebook Reader)")
        }
        return try {
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val extract = json.optString("extract", "").trim()
            if (extract.isBlank()) return null
            val articleTitle = json.optString("title", title)
            val description = json.optString("description", "")
            val pageUrl = json.optJSONObject("content_urls")
                ?.optJSONObject("mobile")
                ?.optString("page", "")
                ?.ifBlank {
                    json.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page", "").orEmpty()
                }
                .orEmpty()
                .ifBlank { "https://$langCode.wikipedia.org/wiki/$encoded" }

            WikipediaResult(
                title = articleTitle,
                description = description,
                extract = extract,
                pageUrl = pageUrl,
                langCode = langCode
            )
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private data class CachedContextEntry(
        val meaning: String,
        val fullSentence: String = ""
    )

    private val onlineHindiCache = ConcurrentHashMap<String, String>()
    private val contextHindiCache = object : LinkedHashMap<String, CachedContextEntry>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedContextEntry>?): Boolean {
            return size > 800
        }
    }
    @Volatile
    private var cacheLoaded = false
    private val cacheLock = Any()

    private fun getContextCached(key: String): CachedContextEntry? = synchronized(cacheLock) {
        contextHindiCache[key]
    }

    private fun putContextCached(key: String, meaning: String, fullSentence: String) {
        synchronized(cacheLock) {
            contextHindiCache[key] = CachedContextEntry(meaning = meaning, fullSentence = fullSentence)
        }
    }

    private val hintStopWords = setOf(
        "about", "above", "after", "again", "against", "always", "another", "around",
        "because", "before", "behind", "below", "between", "could", "during", "every",
        "first", "found", "great", "having", "house", "inside", "little", "never",
        "night", "other", "people", "place", "right", "should", "since", "small",
        "something", "sound", "still", "their", "there", "these", "thing", "think",
        "those", "through", "under", "until", "water", "where", "which", "while",
        "without", "world", "would", "years", "young", "chapter", "story", "author",
        "prologue", "epilogue", "pages", "going", "being", "doing", "asked", "looked",
        "turned", "seemed", "stood", "pulled", "walked", "came", "went", "made", "said",
        "told", "knew", "thought", "really", "didn", "wasn", "couldn", "wouldn", "shouldn",
        "haven", "hadn", "aren", "isn", "don", "won", "that", "this", "with", "from", "have",
        "were", "been", "into", "more", "some", "them", "then", "than", "when", "what", "will"
    )

    private fun cacheFile(): File = File(context.filesDir, "online_hindi_cache_v2.json")
    private fun contextCacheFile(): File = File(context.filesDir, "context_hindi_cache_v2.json")

    private fun ensureOnlineCacheLoaded() {
        if (cacheLoaded) return
        synchronized(cacheLock) {
            if (cacheLoaded) return
            // Purge old caches that could contain crowdsourced MyMemory garbage or colliding 24-char keys
            runCatching {
                val legacy = File(context.filesDir, "online_hindi_cache.json")
                if (legacy.exists()) legacy.delete()
                val legacyCtx = File(context.filesDir, "context_hindi_cache_v1.json")
                if (legacyCtx.exists()) legacyCtx.delete()
            }
            var purgedAny = false
            runCatching {
                val f = cacheFile()
                if (f.exists()) {
                    val obj = JSONObject(f.readText(Charsets.UTF_8))
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next().lowercase()
                        val v = obj.optString(k, "").trim()
                        if (k.isNotBlank() &&
                            com.pustak.reader.data.learning.EnglishHelper.wordLevel(k) !=
                            com.pustak.reader.data.learning.EnglishHelper.WordLevel.EASY &&
                            isValidSingleWordHint(k, v, "hi")
                        ) {
                            onlineHindiCache[k] = v
                        } else {
                            purgedAny = true
                        }
                    }
                }
            }
            runCatching {
                val cf = contextCacheFile()
                if (cf.exists()) {
                    val obj = JSONObject(cf.readText(Charsets.UTF_8))
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val entryObj = obj.optJSONObject(k)
                        val meaning = entryObj?.optString("m", "")?.trim()
                            ?: obj.optString(k, "").trim()
                        val fullSent = entryObj?.optString("s", "")?.trim().orEmpty()
                        val wordPart = k.substringBefore('|')
                        if (k.contains('|') && isValidSingleWordHint(wordPart, meaning, "hi")) {
                            contextHindiCache[k] = CachedContextEntry(meaning = meaning, fullSentence = fullSent)
                        } else {
                            purgedAny = true
                        }
                    }
                }
            }
            cacheLoaded = true
            if (purgedAny) saveOnlineCache()
        }
    }

    private fun saveOnlineCache() {
        synchronized(cacheLock) {
            runCatching {
                val obj = JSONObject()
                onlineHindiCache.forEach { (k, v) -> obj.put(k, v) }
                val target = cacheFile()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(obj.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(obj.toString(), Charsets.UTF_8)
                    tmp.delete()
                }
            }
            runCatching {
                val cObj = JSONObject()
                contextHindiCache.forEach { (k, entry) ->
                    cObj.put(
                        k,
                        JSONObject().apply {
                            put("m", entry.meaning)
                            if (entry.fullSentence.isNotBlank()) put("s", entry.fullSentence)
                        }
                    )
                }
                val target = contextCacheFile()
                val tmp = File(target.parentFile, "${target.name}.tmp")
                tmp.writeText(cObj.toString(), Charsets.UTF_8)
                if (!tmp.renameTo(target)) {
                    target.writeText(cObj.toString(), Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    /**
     * Instant (0 network) combined map of offline dictionary + previously cached online Hindi meanings.
     */
    suspend fun getCachedHindiMap(): Map<String, String> = withContext(Dispatchers.IO) {
        val offline = ensureLoaded()
        ensureOnlineCacheLoaded()
        val combined = HashMap<String, String>(offline.size + onlineHindiCache.size)
        offline.forEach { (k, v) ->
            val shortHi = v.hindiMeaning.substringBefore('/').substringBefore(',').trim()
            if (shortHi.isNotBlank()) combined[k.lowercase()] = shortHi
        }
        onlineHindiCache.forEach { (k, v) ->
            if (!combined.containsKey(k)) combined[k] = v
        }
        combined
    }

    /**
     * Extracts genuinely hard words from chapter text based on [learnerLevelName]
     * (real vocabulary difficulty — NOT raw character count!), skips proper nouns
     * (words that only ever appear capitalized), and resolves each word's Hindi meaning
     * using its containing sentence via Google Translate neural MT marker extraction.
     */
    suspend fun extractAndFetchChapterHindiHints(
        chapterText: String,
        learnerLevelName: String,
        maxOnlineCalls: Int = 24
    ): Map<String, String> = withContext(Dispatchers.IO) {
        val offline = ensureLoaded()
        val combined = HashMap<String, String>(getCachedHindiMap())
        val lowercaseWords = Regex("\\b[a-z]{4,}\\b").findAll(chapterText).map { it.value }.toSet()

        val candidates = chapterText
            .lowercase()
            .split(Regex("[^a-z]+"))
            .filter {
                it.length >= 3 &&
                    it !in hintStopWords &&
                    com.pustak.reader.data.learning.EnglishHelper.shouldShowHintForLevel(it, learnerLevelName) &&
                    (it in lowercaseWords ||
                        offline.containsKey(it) ||
                        com.pustak.reader.data.learning.EnglishHelper.wordLevel(it) ==
                        com.pustak.reader.data.learning.EnglishHelper.WordLevel.HARD)
            }
            .distinct()
            .sortedByDescending {
                com.pustak.reader.data.learning.EnglishHelper.wordLevel(it) ==
                    com.pustak.reader.data.learning.EnglishHelper.WordLevel.HARD
            }

        // First override with any already-cached exact sentence-context meanings for this chapter
        val sentenceByWord = HashMap<String, String>(candidates.size)
        val toFetch = mutableListOf<String>()
        for (word in candidates) {
            val sent = com.pustak.reader.data.learning.EnglishHelper.extractContainingSentence(chapterText, word, maxLen = 220)
            sentenceByWord[word] = sent
            val cKey = contextCacheKey(word, sent)
            val cachedCtx = getContextCached(cKey)?.meaning
            if (!cachedCtx.isNullOrBlank() && isValidSingleWordHint(word, cachedCtx, "hi")) {
                combined[word] = cachedCtx
            } else if (!offline.containsKey(word) && toFetch.size < maxOnlineCalls) {
                toFetch.add(word)
            }
        }

        if (toFetch.isEmpty()) return@withContext combined

        val semaphore = Semaphore(4)
        var addedAny = false
        coroutineScope {
            toFetch.map { word ->
                async {
                    semaphore.withPermit {
                        val sent = sentenceByWord[word].orEmpty()
                        val res = translateWordInContext(word, sent, "hi", "Hindi")
                        val ctx = res.getOrNull()
                        val raw = ctx?.contextualMeaning?.substringBefore('/')?.substringBefore(',')?.trim().orEmpty()
                        if (isValidSingleWordHint(word, raw, "hi")) {
                            if (ctx?.usedSentenceContext == true) {
                                putContextCached(contextCacheKey(word, sent), raw, ctx.fullSentenceTranslation)
                            } else {
                                onlineHindiCache[word] = raw
                            }
                            synchronized(combined) { combined[word] = raw }
                            addedAny = true
                        }
                    }
                }
            }.awaitAll()
        }
        if (addedAny) saveOnlineCache()
        combined
    }

    /**
     * Builds Chapter Prep / Pre-Read Key Words for ANY novel using real vocabulary difficulty
     * (never showing easy words like "something" or "afternoon"), enriched with live online Hindi.
     */
    suspend fun buildOnlinePreReadKeywords(
        chapterText: String,
        learnerLevelName: String,
        limit: Int = 10
    ): List<DictionaryResult> = withContext(Dispatchers.IO) {
        val offline = ensureLoaded()
        val lowercaseWords = Regex("\\b[a-z]{4,}\\b").findAll(chapterText).map { it.value }.toSet()
        val hindiMap = extractAndFetchChapterHindiHints(
            chapterText = chapterText,
            learnerLevelName = learnerLevelName,
            maxOnlineCalls = 18
        )

        val uniqueWords = chapterText
            .lowercase()
            .split(Regex("[^a-z]+"))
            .filter {
                it.length >= 3 &&
                    it !in hintStopWords &&
                    com.pustak.reader.data.learning.EnglishHelper.shouldShowHintForLevel(it, learnerLevelName) &&
                    (it in lowercaseWords ||
                        offline.containsKey(it) ||
                        com.pustak.reader.data.learning.EnglishHelper.wordLevel(it) ==
                        com.pustak.reader.data.learning.EnglishHelper.WordLevel.HARD) &&
                    hindiMap.containsKey(it)
            }
            .distinct()
            .sortedByDescending {
                com.pustak.reader.data.learning.EnglishHelper.wordLevel(it) ==
                    com.pustak.reader.data.learning.EnglishHelper.WordLevel.HARD
            }
            .take(limit)

        uniqueWords.map { word ->
            offline[word] ?: DictionaryResult(
                word = word,
                phonetic = "",
                partOfSpeech = "",
                definition = "Tap lookup or speaker icon to hear and explore this word.",
                example = "",
                hindiMeaning = hindiMap[word].orEmpty(),
                sourceLabel = "Online Hindi"
            )
        }
    }
}

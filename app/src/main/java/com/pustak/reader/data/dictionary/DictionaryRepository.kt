package com.pustak.reader.data.dictionary

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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
            }
            try {
                if (conn.responseCode != 200) {
                    throw IllegalStateException("No online definition found for \"$cleaned\".")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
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

                // Also merge offline Hindi meaning if present
                val offlineHindi = ensureLoaded()[cleaned]?.hindiMeaning.orEmpty()

                DictionaryResult(
                    word = word,
                    phonetic = phonetic,
                    partOfSpeech = partOfSpeech,
                    definition = definition,
                    example = example,
                    hindiMeaning = offlineHindi,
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

        // Fallback to MyMemory public translation endpoint
        runCatching {
            val encodedText = URLEncoder.encode(cleaned.take(450), "UTF-8")
            val url = URL("https://api.mymemory.translated.net/get?q=$encodedText&langpair=en|$targetLangCode")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
            }
            try {
                if (conn.responseCode != 200) {
                    throw IllegalStateException("Translation service unavailable (HTTP ${conn.responseCode}).")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
                val json = JSONObject(body)
                val translated = json.optJSONObject("responseData")?.optString("translatedText", "").orEmpty()
                if (translated.isBlank()) {
                    throw IllegalStateException("No $targetLangName translation returned.")
                }
                translated
            } finally {
                conn.disconnect()
            }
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
                    val body = searchConn.inputStream.bufferedReader(Charsets.UTF_8).readText()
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
            setRequestProperty("User-Agent", "PustakReader/1.0 (Android Ebook Reader)")
        }
        return try {
            if (conn.responseCode != 200) return null
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).readText()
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
}

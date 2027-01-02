package com.pustak.reader.data.book

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class ClassicBookItem(
    val id: Int,
    val title: String,
    val author: String,
    val epubUrl: String,
    val downloadCount: Int,
    val coverUrl: String? = null,
    val sourceLabel: String = "Project Gutenberg"
)

enum class FreeCatalogSource(val label: String) {
    ARCHIVE_FREE("Archive Free"),
    STANDARD_EBOOKS("Standard Ebooks"),
    GUTENBERG("Gutenberg")
}

/**
 * Fetches free public-domain English books with reliable multi-source fallback:
 * 1) Project Gutenberg direct OPDS (fast, official) & Gutendex JSON API fallback
 * 2) Standard Ebooks OPDS (beautifully formatted, modern typography & covers)
 * Results are cached on disk for 24 hours for instant opening.
 */
object GutenbergRepository {

    private const val API_BASE = "https://gutendex.com/books/"
    private const val GUTENBERG_OPDS_BASE = "https://www.gutenberg.org/ebooks/search.opds/"
    private const val STANDARD_EBOOKS_OPDS_ALL = "https://standardebooks.org/feeds/opds/all"
    private const val STANDARD_EBOOKS_OPDS_NEW = "https://standardebooks.org/feeds/opds/new-releases"
    private const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L

    suspend fun searchClassics(
        query: String,
        topic: String = "",
        authorYearStart: Int? = null,
        authorYearEnd: Int? = null,
        context: Context? = null,
        forceRefresh: Boolean = false
    ): Result<List<ClassicBookItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedQuery = query.trim()
            val trimmedTopic = topic.trim()
            val cacheKey = "gutenberg_${trimmedQuery}_${trimmedTopic}_${authorYearStart ?: ""}_${authorYearEnd ?: ""}"
                .lowercase().replace(Regex("[^a-z0-9_]+"), "_").take(64)
            val cacheFile = context?.let {
                File(File(it.cacheDir, "free_catalog_cache").apply { mkdirs() }, "$cacheKey.json")
            }

            if (!forceRefresh && cacheFile != null && cacheFile.exists()) {
                val age = System.currentTimeMillis() - cacheFile.lastModified()
                if (age in 0..CACHE_TTL_MS) {
                    val cached = runCatching { readCacheJson(cacheFile.readText(Charsets.UTF_8)) }.getOrNull()
                    if (!cached.isNullOrEmpty()) return@runCatching cached
                }
            }

            var items: List<ClassicBookItem> = emptyList()
            var lastError: Throwable? = null

            // Primary fast source: direct Project Gutenberg OPDS when no author year filter is requested
            if (authorYearStart == null && authorYearEnd == null) {
                val opdsQuery = buildList {
                    if (trimmedQuery.isNotBlank()) add(trimmedQuery)
                    if (trimmedTopic.isNotBlank()) add(trimmedTopic)
                }.joinToString(" ").trim()
                val opdsUrl = if (opdsQuery.isNotBlank()) {
                    "${GUTENBERG_OPDS_BASE}?sort_order=downloads&query=${URLEncoder.encode(opdsQuery, "UTF-8")}"
                } else {
                    "${GUTENBERG_OPDS_BASE}?sort_order=downloads"
                }
                val opdsRes = OpdsRepository.fetchFeed(opdsUrl)
                opdsRes.onSuccess { feed ->
                    items = mapOpdsFeedToClassics(feed, defaultSource = "Project Gutenberg")
                }.onFailure {
                    lastError = it
                }
            }

            // Secondary source: Gutendex JSON API (also used for century/year filters)
            if (items.isEmpty()) {
                val gutendexRes = runCatching {
                    val params = buildList {
                        add("languages=en")
                        add("mime_type=application/epub+zip")
                        val encodedQuery = URLEncoder.encode(trimmedQuery, "UTF-8")
                        val encodedTopic = URLEncoder.encode(trimmedTopic, "UTF-8")
                        if (encodedQuery.isNotBlank()) {
                            add("search=$encodedQuery")
                        } else {
                            add("sort=popular")
                        }
                        if (encodedTopic.isNotBlank()) add("topic=$encodedTopic")
                        if (authorYearStart != null) add("author_year_start=$authorYearStart")
                        if (authorYearEnd != null) add("author_year_end=$authorYearEnd")
                    }.joinToString("&")
                    val urlStr = "${API_BASE}?$params"
                    val body = openFollowingRedirects(urlStr, accept = "application/json", connectMs = 8_000, readMs = 10_000) { conn ->
                        conn.useBodyOrThrow()
                    }
                    parseGutendexJson(body)
                }
                gutendexRes.onSuccess { items = it }.onFailure { lastError = it }
            }

            if (items.isEmpty() && lastError != null) {
                // If we have a stale cache, return it instead of a hard failure
                val stale = cacheFile?.takeIf { it.exists() }?.let {
                    runCatching { readCacheJson(it.readText(Charsets.UTF_8)) }.getOrNull()
                }
                if (!stale.isNullOrEmpty()) return@runCatching stale
                throw lastError!!
            }

            if (items.isNotEmpty() && cacheFile != null) {
                runCatching { cacheFile.writeText(writeCacheJson(items), Charsets.UTF_8) }
            }
            items
        }
    }

    suspend fun fetchStandardEbooks(
        query: String = "",
        context: Context? = null,
        forceRefresh: Boolean = false
    ): Result<List<ClassicBookItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = query.trim()
            val cacheFile = context?.let {
                File(File(it.cacheDir, "free_catalog_cache").apply { mkdirs() }, "standard_ebooks_all.json")
            }

            var allItems: List<ClassicBookItem> = emptyList()
            if (!forceRefresh && cacheFile != null && cacheFile.exists()) {
                val age = System.currentTimeMillis() - cacheFile.lastModified()
                if (age in 0..CACHE_TTL_MS) {
                    val cached = runCatching { readCacheJson(cacheFile.readText(Charsets.UTF_8)) }.getOrNull()
                    if (!cached.isNullOrEmpty()) allItems = cached
                }
            }

            if (allItems.isEmpty()) {
                val feed = OpdsRepository.fetchFeed(STANDARD_EBOOKS_OPDS_NEW).getOrElse {
                    OpdsRepository.fetchFeed(STANDARD_EBOOKS_OPDS_ALL).getOrThrow()
                }
                allItems = mapOpdsFeedToClassics(feed, defaultSource = "Standard Ebooks")
                if (allItems.isNotEmpty() && cacheFile != null) {
                    runCatching { cacheFile.writeText(writeCacheJson(allItems), Charsets.UTF_8) }
                }
            }

            if (trimmed.isBlank()) {
                allItems.take(40)
            } else {
                val needle = trimmed.lowercase()
                allItems.filter {
                    it.title.lowercase().contains(needle) || it.author.lowercase().contains(needle)
                }.take(40)
            }
        }
    }

    internal fun parseGutendexJson(body: String): List<ClassicBookItem> {
        val json = JSONObject(body)
        val results = json.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until results.length().coerceAtMost(24)) {
                val item = results.getJSONObject(i)
                val formats = item.optJSONObject("formats") ?: continue
                val rawUrl = formats.optString("application/epub+zip")
                val epubUrl = rawUrl
                    .replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
                    .takeIf { it.startsWith("https://", ignoreCase = true) } ?: continue

                val coverUrl = formats.optString("image/jpeg")
                    .replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
                    .takeIf { it.startsWith("https://", ignoreCase = true) }

                val authorsArr = item.optJSONArray("authors")
                val authorName = if (authorsArr != null && authorsArr.length() > 0) {
                    authorsArr.getJSONObject(0).optString("name", "Classic Author")
                } else "Classic Author"

                val title = item.optString("title", "Untitled Classic").trim()
                add(
                    ClassicBookItem(
                        id = item.optInt("id", i),
                        title = title,
                        author = authorName,
                        epubUrl = epubUrl,
                        downloadCount = item.optInt("download_count", 0),
                        coverUrl = coverUrl,
                        sourceLabel = "Project Gutenberg"
                    )
                )
            }
        }
    }

    internal fun mapOpdsFeedToClassics(feed: OpdsFeed, defaultSource: String): List<ClassicBookItem> {
        return feed.entries.mapNotNull { entry ->
            val epubLink = entry.acquisitionLinks.firstOrNull { it.formatLabel == "EPUB" }?.href
                ?.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }
                ?: return@mapNotNull null

            val numericId = Regex("/(\\d+)(?:[^0-9]|$)").find(entry.id)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("ebooks/(\\d+)").find(epubLink)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: kotlin.math.abs(epubLink.hashCode())

            val cover = entry.coverUrl
                ?.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
                ?.takeIf { it.startsWith("https://", ignoreCase = true) }

            ClassicBookItem(
                id = numericId,
                title = entry.title.trim(),
                author = entry.author.ifBlank { "Classic Author" },
                epubUrl = epubLink,
                downloadCount = 0,
                coverUrl = cover,
                sourceLabel = defaultSource
            )
        }.take(40)
    }

    private fun writeCacheJson(items: List<ClassicBookItem>): String {
        val arr = org.json.JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("author", item.author)
                    .put("epubUrl", item.epubUrl)
                    .put("downloadCount", item.downloadCount)
                    .put("coverUrl", item.coverUrl ?: "")
                    .put("sourceLabel", item.sourceLabel)
            )
        }
        return arr.toString()
    }

    private fun readCacheJson(text: String): List<ClassicBookItem> {
        val arr = org.json.JSONArray(text)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("epubUrl").takeIf { it.startsWith("https://", ignoreCase = true) } ?: continue
                add(
                    ClassicBookItem(
                        id = o.optInt("id", i),
                        title = o.optString("title", "Untitled"),
                        author = o.optString("author", "Classic Author"),
                        epubUrl = url,
                        downloadCount = o.optInt("downloadCount", 0),
                        coverUrl = o.optString("coverUrl").takeIf { it.startsWith("https://", ignoreCase = true) },
                        sourceLabel = o.optString("sourceLabel", "Project Gutenberg")
                    )
                )
            }
        }
    }

    suspend fun downloadEpubToCache(context: Context, book: ClassicBookItem): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeTitle = book.title.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(40)
                val outDir = File(context.cacheDir, "classics").apply { mkdirs() }
                val dest = File(outDir, "gutenberg_${book.id}_$safeTitle.epub")
                val part = File(outDir, "${dest.name}.part")
                val maxBytes = 50L * 1024L * 1024L

                try {
                    openFollowingRedirects(
                        book.epubUrl.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://"),
                        accept = "*/*",
                        connectMs = 15_000,
                        readMs = 25_000
                    ) { conn ->
                        if (conn.responseCode !in 200..299) {
                            throw IllegalStateException("Download failed (HTTP ${conn.responseCode})")
                        }
                        if (conn.contentLengthLong > maxBytes) {
                            throw IllegalStateException("Book file exceeds maximum allowed size (50 MB)")
                        }
                        conn.inputStream.use { input ->
                            part.outputStream().use { output ->
                                val buf = ByteArray(8192)
                                var total = 0L
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    total += n
                                    if (total > maxBytes) {
                                        throw IllegalStateException("Download exceeded 50 MB safety limit")
                                    }
                                    output.write(buf, 0, n)
                                }
                            }
                        }
                    }
                    if (part.length() < 1024L) {
                        throw IllegalStateException("Downloaded file is invalid or empty")
                    }
                    // Verify downloaded file is a valid ZIP/EPUB container before moving into place
                    java.util.zip.ZipFile(part).use { z ->
                        if (z.size() <= 0) throw IllegalStateException("Downloaded EPUB is empty")
                    }
                    if (dest.exists()) dest.delete()
                    if (!part.renameTo(dest)) {
                        part.copyTo(dest, overwrite = true)
                        part.delete()
                    }
                    dest
                } catch (e: Exception) {
                    part.delete()
                    throw e
                }
            }
        }

    private fun <T> openFollowingRedirects(
        startUrl: String,
        accept: String,
        connectMs: Int,
        readMs: Int,
        block: (HttpURLConnection) -> T
    ): T {
        var currentUrl = startUrl
        repeat(6) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("Refusing insecure non-HTTPS download URL")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = connectMs
                readTimeout = readMs
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "PustakReader-Android/1.9")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IllegalStateException("Redirect missing location header")
                val nextUrl = URL(parsed, location)
                if (!nextUrl.protocol.equals("https", ignoreCase = true)) {
                    throw IllegalStateException("Refusing insecure redirect to ${nextUrl.protocol}")
                }
                currentUrl = nextUrl.toString()
            } else {
                return try {
                    block(conn)
                } finally {
                    conn.disconnect()
                }
            }
        }
        throw IllegalStateException("Too many redirects while downloading book")
    }

    private fun HttpURLConnection.useBodyOrThrow(): String {
        val code = responseCode
        if (code !in 200..299) {
            throw IllegalStateException("Catalog request failed (HTTP $code)")
        }
        return inputStream.bufferedReader().use { it.readText() }
    }
}

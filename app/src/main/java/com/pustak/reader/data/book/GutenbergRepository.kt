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
    val downloadCount: Int
)

/**
 * Fetches free public-domain English classics (Project Gutenberg via Gutendex JSON API)
 * and downloads EPUB files directly into a temp cache file for instant import.
 */
object GutenbergRepository {

    private const val API_BASE = "https://gutendex.com/books/"

    suspend fun searchClassics(
        query: String,
        topic: String = "",
        authorYearStart: Int? = null,
        authorYearEnd: Int? = null
    ): Result<List<ClassicBookItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val params = buildList {
                add("languages=en")
                add("mime_type=application/epub+zip")
                val encodedQuery = URLEncoder.encode(query.trim(), "UTF-8")
                val encodedTopic = URLEncoder.encode(topic.trim(), "UTF-8")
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

            val body = openFollowingRedirects(urlStr, accept = "application/json", connectMs = 10_000, readMs = 12_000) { conn ->
                conn.useBodyOrThrow()
            }
            val json = JSONObject(body)
            val results = json.optJSONArray("results") ?: return@runCatching emptyList()

            buildList {
                for (i in 0 until results.length().coerceAtMost(20)) {
                    val item = results.getJSONObject(i)
                    val formats = item.optJSONObject("formats") ?: continue
                    val rawUrl = formats.optString("application/epub+zip")
                    val epubUrl = rawUrl
                        .replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
                        .takeIf { it.startsWith("https://", ignoreCase = true) } ?: continue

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
                            downloadCount = item.optInt("download_count", 0)
                        )
                    )
                }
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

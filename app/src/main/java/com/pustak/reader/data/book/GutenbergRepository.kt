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

    suspend fun searchClassics(query: String): Result<List<ClassicBookItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val urlStr = if (encoded.isBlank()) {
                "${API_BASE}?languages=en&mime_type=application/epub+zip&sort=popular"
            } else {
                "${API_BASE}?languages=en&mime_type=application/epub+zip&search=$encoded"
            }

            val body = openFollowingRedirects(urlStr, accept = "application/json", connectMs = 10_000, readMs = 12_000) { conn ->
                conn.useBodyOrThrow()
            }
            val json = JSONObject(body)
            val results = json.optJSONArray("results") ?: return@runCatching emptyList()

            buildList {
                for (i in 0 until results.length().coerceAtMost(20)) {
                    val item = results.getJSONObject(i)
                    val formats = item.optJSONObject("formats") ?: continue
                    val epubUrl = formats.optString("application/epub+zip")
                        .takeIf { it.startsWith("http") } ?: continue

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

                openFollowingRedirects(book.epubUrl, accept = "*/*", connectMs = 15_000, readMs = 25_000) { conn ->
                    if (conn.responseCode !in 200..299) {
                        throw IllegalStateException("Download failed (HTTP ${conn.responseCode})")
                    }
                    conn.inputStream.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                if (dest.length() < 1024L) {
                    dest.delete()
                    throw IllegalStateException("Downloaded file is invalid or empty")
                }
                dest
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
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = connectMs
                readTimeout = readMs
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "PustakReader-Android/1.7")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IllegalStateException("Redirect missing location header")
                currentUrl = URL(URL(currentUrl), location).toString()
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

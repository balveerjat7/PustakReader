package com.pustak.reader.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenLibraryDiscoverRepositoryTest {

    @Test
    fun parseBooksJson_parsesSubjectsAndTrendingWorksShape() {
        val json = """
            {
              "works": [
                {
                  "key": "/works/OL1W",
                  "title": "Pride and Prejudice",
                  "authors": [{"name": "Jane Austen"}],
                  "first_publish_year": 1813,
                  "cover_id": 8231990,
                  "edition_count": 420
                },
                {
                  "key": "/works/OL1W",
                  "title": "Pride and Prejudice",
                  "authors": [{"name": "Jane Austen"}]
                }
              ]
            }
        """.trimIndent()
        val items = OpenLibraryDiscoverRepository.parseBooksJson(json)
        assertEquals(1, items.size)
        assertEquals("/works/OL1W", items[0].workKey)
        assertEquals("Jane Austen", items[0].author)
        assertEquals(1813, items[0].firstPublishYear)
        assertEquals(8231990, items[0].coverId)
        assertEquals(420, items[0].editionCount)
        assertEquals("https://covers.openlibrary.org/b/id/8231990-M.jpg", items[0].coverUrl("M"))
    }

    @Test
    fun parseBooksJson_parsesSearchDocsShapeWithRating() {
        val json = """
            {
              "docs": [
                {
                  "key": "/works/OL2W",
                  "title": "1984",
                  "author_name": ["George Orwell"],
                  "first_publish_year": 1949,
                  "cover_i": 7222246,
                  "edition_count": 300,
                  "ratings_average": 4.35
                }
              ]
            }
        """.trimIndent()
        val items = OpenLibraryDiscoverRepository.parseBooksJson(json)
        assertEquals(1, items.size)
        assertEquals("George Orwell", items[0].author)
        assertEquals(1949, items[0].firstPublishYear)
        assertEquals(7222246, items[0].coverId)
        assertTrue((items[0].ratingAverage ?: 0f) > 4.3f)
    }

    @Test
    fun extractDescription_handlesStringObjectAndMissing() {
        assertEquals(
            "A timeless classic.",
            OpenLibraryDiscoverRepository.extractDescription("""{"description": "A timeless   classic."}""")
        )
        assertEquals(
            "Object description value.",
            OpenLibraryDiscoverRepository.extractDescription("""{"description": {"type": "/type/text", "value": "Object description value."}}""")
        )
        assertNull(OpenLibraryDiscoverRepository.extractDescription("""{"title": "No desc"}"""))
    }

    @Test
    fun parseArchiveDownloadOptions_skipsPrivateAndEncryptedFiles() {
        val json = """
            {
              "files": [
                {"name": "secret.epub", "private": "true"},
                {"name": "book_encrypted.pdf"},
                {"name": "public book.epub"},
                {"name": "public_book.pdf"}
              ]
            }
        """.trimIndent()
        val opts = OpenLibraryDiscoverRepository.parseArchiveDownloadOptions("item123", "Sample", "Author", json)
        assertEquals(2, opts.size)
        assertEquals("EPUB", opts[0].formatLabel)
        assertEquals("https://archive.org/download/item123/public%20book.epub", opts[0].downloadUrl)
        assertEquals("PDF", opts[1].formatLabel)
        assertEquals("https://archive.org/download/item123/public_book.pdf", opts[1].downloadUrl)
    }

    @Test
    fun formatBytes_formatsReadableUnits() {
        assertEquals("512 B", BookDownloadManager.formatBytes(512L))
        assertEquals("2 KB", BookDownloadManager.formatBytes(2048L))
        assertEquals("1.5 MB", BookDownloadManager.formatBytes((1.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun buildPaginatedEndpoint_handlesSearchSubjectsAndTrending() {
        val searchUrl = OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
            "/search.json?q=subject:classics&sort=rating&limit=30",
            page = 2,
            pageSize = 24
        )
        assertTrue(searchUrl.startsWith("/search.json?q=subject:classics&sort=rating&limit=24"))
        assertTrue(searchUrl.contains("fields="))
        assertTrue(searchUrl.endsWith("&page=2"))
        assertEquals(
            "/subjects/fiction.json?limit=24&offset=24",
            OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
                "/subjects/fiction.json?limit=30",
                page = 2,
                pageSize = 24
            )
        )
        assertEquals(
            "/trending/forever.json?limit=50",
            OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
                "/trending/forever.json?limit=30",
                page = 1,
                pageSize = 24
            )
        )
    }

    @Test
    fun buildPaginatedEndpoint_preservesRealQueryAndHandlesTrendingPage2() {
        val trendingDailyPage2 = OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
            "/trending/daily.json?limit=30",
            page = 2,
            pageSize = 24
        )
        assertTrue(trendingDailyPage2.startsWith("/search.json?"))
        assertTrue(trendingDailyPage2.contains("sort=currently_reading"))
        assertTrue(trendingDailyPage2.endsWith("&page=2"))

        val trendingForeverPage2 = OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
            "/trending/forever.json?limit=30",
            page = 2,
            pageSize = 24
        )
        assertTrue(trendingForeverPage2.contains("sort=readinglog"))
        assertTrue(trendingForeverPage2.contains("readinglog_count"))

        val trendingYearlyPage2 = OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
            "/trending/yearly.json?limit=30",
            page = 2,
            pageSize = 24
        )
        assertTrue(trendingYearlyPage2.contains("first_publish_year"))

        val classicsFree = OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
            "/search.json?q=subject:classics&sort=rating&limit=30",
            page = 1,
            pageSize = 24,
            freeOnly = true
        )
        assertTrue(classicsFree.contains("subject%3Aclassics"))
        assertTrue(classicsFree.contains("ebook_access%3Apublic"))
        assertTrue(classicsFree.contains("sort=rating"))

        val dailyFree = OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
            "/trending/daily.json?limit=30",
            page = 1,
            pageSize = 24,
            freeOnly = true
        )
        val weeklyFree = OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
            "/trending/weekly.json?limit=30",
            page = 1,
            pageSize = 24,
            freeOnly = true
        )
        assertTrue(dailyFree.contains("sort=currently_reading"))
        assertTrue(weeklyFree.contains("sort=want_to_read"))
        assertTrue(dailyFree != weeklyFree)

        val genreFreeYear = OpenLibraryDiscoverRepository.buildPaginatedEndpoint(
            "/subjects/fiction.json?limit=30",
            page = 1,
            pageSize = 24,
            freeOnly = true,
            yearStart = 1800,
            yearEnd = 1900
        )
        assertTrue(genreFreeYear.contains("subject%3Afiction"))
        assertTrue(genreFreeYear.contains("1800+TO+1900"))
        assertTrue(genreFreeYear.contains("ebook_access%3Apublic"))
    }
}

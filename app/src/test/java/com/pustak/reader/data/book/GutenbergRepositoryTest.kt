package com.pustak.reader.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GutenbergRepositoryTest {

    @Test
    fun mapOpdsFeedToClassics_extractsHttpsEpubAndCover() {
        val feed = OpdsFeed(
            title = "Standard Ebooks",
            entries = listOf(
                OpdsEntry(
                    id = "https://www.gutenberg.org/ebooks/1342",
                    title = "Pride and Prejudice",
                    author = "Jane Austen",
                    coverUrl = "http://www.gutenberg.org/cache/epub/1342/pg1342.cover.medium.jpg",
                    acquisitionLinks = listOf(
                        OpdsAcquisitionLink(
                            formatLabel = "EPUB",
                            href = "http://www.gutenberg.org/ebooks/1342.epub.images"
                        )
                    )
                ),
                OpdsEntry(
                    id = "nav-only",
                    title = "Categories",
                    navFeedUrl = "https://www.gutenberg.org/ebooks/categories"
                )
            )
        )

        val mapped = GutenbergRepository.mapOpdsFeedToClassics(feed, defaultSource = "Project Gutenberg")
        assertEquals(1, mapped.size)
        val item = mapped.first()
        assertEquals(1342, item.id)
        assertEquals("Pride and Prejudice", item.title)
        assertEquals("Jane Austen", item.author)
        assertTrue(item.epubUrl.startsWith("https://"))
        assertNotNull(item.coverUrl)
        assertTrue(item.coverUrl!!.startsWith("https://"))
        assertEquals("Project Gutenberg", item.sourceLabel)
    }

    @Test
    fun parseGutendexJson_extractsCoverAndHttpsUrl() {
        val json = """
            {
              "results": [
                {
                  "id": 84,
                  "title": "Frankenstein",
                  "download_count": 50000,
                  "authors": [{ "name": "Shelley, Mary Wollstonecraft" }],
                  "formats": {
                    "application/epub+zip": "https://www.gutenberg.org/ebooks/84.epub3.images",
                    "image/jpeg": "https://www.gutenberg.org/cache/epub/84/pg84.cover.medium.jpg"
                  }
                }
              ]
            }
        """.trimIndent()

        val items = GutenbergRepository.parseGutendexJson(json)
        assertEquals(1, items.size)
        assertEquals(84, items[0].id)
        assertEquals("Frankenstein", items[0].title)
        assertEquals(50000, items[0].downloadCount)
        assertEquals("https://www.gutenberg.org/cache/epub/84/pg84.cover.medium.jpg", items[0].coverUrl)
    }
}

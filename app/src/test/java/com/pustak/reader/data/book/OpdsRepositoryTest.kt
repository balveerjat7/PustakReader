package com.pustak.reader.data.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpdsRepositoryTest {

    @Test
    fun parseFeed_extractsNavigationAndAcquisitionEntries() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>My OPDS Library</title>
              <entry>
                <id>nav-1</id>
                <title>Classics Shelf</title>
                <summary>Curated classic novels</summary>
                <link rel="subsection" type="application/atom+xml;profile=opds-catalog" href="/feeds/classics" />
              </entry>
              <entry>
                <id>book-1</id>
                <title>The Time Machine</title>
                <author><name>H. G. Wells</name></author>
                <summary><![CDATA[<p>A scientist travels to the future.</p>]]></summary>
                <link rel="http://opds-spec.org/image" href="/covers/time.jpg" type="image/jpeg" />
                <link rel="http://opds-spec.org/acquisition" href="/books/time-machine.epub" type="application/epub+zip" />
                <link rel="http://opds-spec.org/acquisition" href="/books/time-machine.pdf" type="application/pdf" />
              </entry>
            </feed>
        """.trimIndent()

        val feed = OpdsRepository.parseFeed(xml, "https://books.example.com/opds")
        assertEquals("My OPDS Library", feed.title)
        assertEquals(2, feed.entries.size)

        val nav = feed.entries[0]
        assertTrue(nav.isNavigation)
        assertEquals("https://books.example.com/feeds/classics", nav.navFeedUrl)

        val book = feed.entries[1]
        assertFalse(book.isNavigation)
        assertEquals("H. G. Wells", book.author)
        assertEquals("A scientist travels to the future.", book.summary)
        assertEquals("https://books.example.com/covers/time.jpg", book.coverUrl)
        assertEquals(2, book.acquisitionLinks.size)
        assertEquals("EPUB", book.acquisitionLinks[0].formatLabel)
        assertEquals("https://books.example.com/books/time-machine.epub", book.acquisitionLinks[0].href)
        assertEquals("PDF", book.acquisitionLinks[1].formatLabel)
    }

    @Test
    fun resolveUrl_handlesRelativeAndAbsolute() {
        assertEquals(
            "https://example.org/opds/sub.xml",
            OpdsRepository.resolveUrl("https://example.org/opds/index.xml", "sub.xml")
        )
        assertEquals(
            "https://cdn.example.org/book.epub",
            OpdsRepository.resolveUrl("https://example.org/opds/", "https://cdn.example.org/book.epub")
        )
    }
}

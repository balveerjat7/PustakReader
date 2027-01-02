package com.pustak.reader.data.book

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

data class OpdsEntry(
    val id: String,
    val title: String,
    val author: String = "",
    val summary: String = "",
    val coverUrl: String? = null,
    val navFeedUrl: String? = null,
    val acquisitionLinks: List<OpdsAcquisitionLink> = emptyList()
) {
    val isNavigation: Boolean
        get() = acquisitionLinks.isEmpty() && !navFeedUrl.isNullOrBlank()
}

data class OpdsAcquisitionLink(
    val formatLabel: String, // "EPUB" or "PDF"
    val href: String
)

data class OpdsFeed(
    val title: String,
    val entries: List<OpdsEntry>
)

/**
 * Standard OPDS 1.2 (Atom XML) catalog browser for user-configured book servers
 * such as Calibre Content Server, Kavita, Komga, Standard Ebooks, or any self-hosted OPDS feed.
 */
object OpdsRepository {

    private const val MAX_FEED_BYTES = 5 * 1024 * 1024

    suspend fun fetchFeed(feedUrl: String): Result<OpdsFeed> = withContext(Dispatchers.IO) {
        runCatching {
            val xml = httpGetXml(feedUrl)
            parseFeed(xml, feedUrl)
        }
    }

    private fun httpGetXml(startUrl: String): String {
        var currentUrl = startUrl.trim()
        repeat(6) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IllegalStateException("Only HTTPS OPDS server URLs are allowed.")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/atom+xml, application/xml, text/xml, */*")
                setRequestProperty("User-Agent", "PustakReader-Android/1.13")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location header")
                val nextUrl = URL(parsed, loc)
                if (!nextUrl.protocol.equals("https", ignoreCase = true)) {
                    throw IllegalStateException("Refusing insecure redirect to ${nextUrl.protocol}")
                }
                currentUrl = nextUrl.toString()
            } else {
                try {
                    if (code !in 200..299) {
                        throw IllegalStateException("Server returned HTTP $code")
                    }
                    val bytes = conn.inputStream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_FEED_BYTES) {
                                throw IllegalStateException("OPDS feed exceeds 5 MB limit")
                            }
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    }
                    return String(bytes, Charsets.UTF_8)
                } finally {
                    conn.disconnect()
                }
            }
        }
        throw IllegalStateException("Too many redirects while loading OPDS feed")
    }

    internal fun parseFeed(xmlText: String, baseUrl: String): OpdsFeed {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isExpandEntityReferences = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xmlText)))
        val root = doc.documentElement
        val feedTitle = childText(root, "title").ifBlank { "OPDS Catalog" }

        val entries = mutableListOf<OpdsEntry>()
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            if (!localName(el).equals("entry", ignoreCase = true)) continue

            val title = childText(el, "title").trim()
            if (title.isBlank()) continue
            val id = childText(el, "id").ifBlank { "${baseUrl}#${title.hashCode()}" }
            val author = extractAuthor(el)
            val summary = childText(el, "summary").ifBlank { childText(el, "content") }
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            var coverUrl: String? = null
            var navFeedUrl: String? = null
            val acqLinks = mutableListOf<OpdsAcquisitionLink>()

            val entryChildren = el.childNodes
            for (j in 0 until entryChildren.length) {
                val c = entryChildren.item(j)
                if (c.nodeType != Node.ELEMENT_NODE) continue
                val linkEl = c as Element
                if (!localName(linkEl).equals("link", ignoreCase = true)) continue

                val rawHref = linkEl.getAttribute("href").trim()
                if (rawHref.isBlank()) continue
                val resolvedHref = resolveUrl(baseUrl, rawHref)
                val rel = linkEl.getAttribute("rel").lowercase(Locale.ROOT)
                val type = linkEl.getAttribute("type").lowercase(Locale.ROOT)

                when {
                    rel.contains("acquisition") && (type.contains("epub+zip") || resolvedHref.lowercase(Locale.ROOT).endsWith(".epub")) -> {
                        if (acqLinks.none { it.formatLabel == "EPUB" }) {
                            acqLinks.add(OpdsAcquisitionLink("EPUB", resolvedHref))
                        }
                    }
                    rel.contains("acquisition") && (type.contains("application/pdf") || resolvedHref.lowercase(Locale.ROOT).endsWith(".pdf")) -> {
                        if (acqLinks.none { it.formatLabel == "PDF" }) {
                            acqLinks.add(OpdsAcquisitionLink("PDF", resolvedHref))
                        }
                    }
                    rel.contains("image") && coverUrl == null -> {
                        coverUrl = resolvedHref
                    }
                    type.contains("application/atom+xml") &&
                        (rel.isBlank() || rel.contains("subsection") || rel.contains("navigation") || rel.contains("alternate")) -> {
                        if (navFeedUrl == null) navFeedUrl = resolvedHref
                    }
                }
            }

            if (acqLinks.isNotEmpty() || navFeedUrl != null) {
                entries.add(
                    OpdsEntry(
                        id = id,
                        title = title,
                        author = author,
                        summary = summary,
                        coverUrl = coverUrl,
                        navFeedUrl = navFeedUrl,
                        acquisitionLinks = acqLinks
                    )
                )
            }
        }

        return OpdsFeed(title = feedTitle, entries = entries)
    }

    internal fun resolveUrl(baseUrl: String, href: String): String {
        return runCatching {
            URL(URL(baseUrl), href).toString()
        }.getOrDefault(href)
    }

    private fun extractAuthor(entry: Element): String {
        val children = entry.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            if (localName(el).equals("author", ignoreCase = true)) {
                val name = childText(el, "name").trim()
                if (name.isNotBlank()) return name
            }
        }
        return ""
    }

    private fun childText(parent: Element, tagLocalName: String): String {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val el = node as Element
            if (localName(el).equals(tagLocalName, ignoreCase = true)) {
                return el.textContent?.trim().orEmpty()
            }
        }
        return ""
    }

    private fun localName(el: Element): String {
        return el.localName ?: el.tagName.substringAfter(':')
    }
}

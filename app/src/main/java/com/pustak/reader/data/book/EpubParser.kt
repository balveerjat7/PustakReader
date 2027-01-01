package com.pustak.reader.data.book

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.util.zip.ZipFile

data class EpubBookMetadata(
    val title: String,
    val author: String,
    val coverPath: String?,
    val chapters: List<EpubChapterRef>
)

data class EpubChapterRef(
    val index: Int,
    val title: String,
    val href: String
)

enum class BlockType {
    HEADING_1,
    HEADING_2,
    HEADING_3,
    PARAGRAPH,
    QUOTE,
    LIST_ITEM
}

data class ContentBlock(
    val index: Int,
    val type: BlockType,
    val text: String
)

object EpubParser {

    fun parseMetadata(epubFile: File, coversDir: File? = null): EpubBookMetadata {
        ZipFile(epubFile).use { zip ->
            val opfPath = findOpfPath(zip)
                ?: return fallbackMetadata(epubFile, zip)
            val opfDir = opfPath.substringBeforeLast('/', "")
            val opfEntry = zip.getEntry(opfPath)
                ?: return fallbackMetadata(epubFile, zip)
            val opfXml = zip.getInputStream(opfEntry).bufferedReader(Charsets.UTF_8).readText()

            var title = epubFile.nameWithoutExtension.replace('_', ' ').ifBlank { "Untitled Book" }
            var author = "Unknown Author"
            var coverItemId: String? = null
            val manifest = linkedMapOf<String, ManifestItem>()
            val spineIds = mutableListOf<String>()
            var ncxId: String? = null
            var navHref: String? = null

            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(StringReader(opfXml))

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val localName = parser.name.substringAfterLast(':').lowercase()
                        when (localName) {
                            "title" -> {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty()) title = text
                            }
                            "creator" -> {
                                val text = safeNextText(parser).trim()
                                if (text.isNotEmpty()) author = text
                            }
                            "meta" -> {
                                val name = parser.getAttributeValue(null, "name")?.lowercase()
                                val content = parser.getAttributeValue(null, "content")
                                if (name == "cover" && !content.isNullOrBlank()) {
                                    coverItemId = content
                                }
                            }
                            "item" -> {
                                val id = parser.getAttributeValue(null, "id")
                                val href = parser.getAttributeValue(null, "href")
                                val mediaType = parser.getAttributeValue(null, "media-type") ?: ""
                                val props = parser.getAttributeValue(null, "properties") ?: ""
                                if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                                    val resolved = resolvePath(opfDir, href)
                                    manifest[id] = ManifestItem(id, resolved, mediaType, props)
                                    if (props.contains("cover-image") && coverItemId == null) {
                                        coverItemId = id
                                    }
                                    if (props.contains("nav")) {
                                        navHref = resolved
                                    }
                                    if (mediaType.contains("dtbncx")) {
                                        ncxId = id
                                    }
                                }
                            }
                            "spine" -> {
                                val tocAttr = parser.getAttributeValue(null, "toc")
                                if (!tocAttr.isNullOrBlank() && ncxId == null) {
                                    ncxId = tocAttr
                                }
                            }
                            "itemref" -> {
                                val idref = parser.getAttributeValue(null, "idref")
                                if (!idref.isNullOrBlank()) spineIds.add(idref)
                            }
                        }
                    }
                }
                eventType = parser.next()
            }

            // Build TOC href -> title map from NCX or Nav XHTML
            val tocTitles = mutableMapOf<String, String>()
            if (ncxId != null) {
                manifest[ncxId]?.let { ncxItem ->
                    parseNcxToc(zip, ncxItem.href, tocTitles)
                }
            }
            if (tocTitles.isEmpty() && navHref != null) {
                parseNavToc(zip, navHref, tocTitles)
            }

            // Build ordered chapter list from spine
            val chapters = spineIds.mapNotNull { manifest[it] }
                .filter { item ->
                    val lower = item.href.lowercase()
                    item.mediaType.contains("html") || item.mediaType.contains("xml") ||
                        lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")
                }
                .mapIndexed { idx, item ->
                    val normalizedHref = item.href.substringBefore('#')
                    val fileName = normalizedHref.substringAfterLast('/')
                    val tocTitle = tocTitles[normalizedHref]
                        ?: tocTitles[fileName]
                        ?: tocTitles.entries.firstOrNull { normalizedHref.endsWith(it.key) }?.value
                    val chapterTitle = tocTitle?.takeIf { it.isNotBlank() }
                        ?: extractHeadingTitle(zip, item.href)
                        ?: "Chapter ${idx + 1}"
                    EpubChapterRef(index = idx, title = chapterTitle, href = item.href)
                }

            // Extract cover image if available
            var coverPath: String? = null
            if (coversDir != null && coverItemId != null) {
                manifest[coverItemId]?.let { coverItem ->
                    val entry = findZipEntry(zip, coverItem.href)
                    if (entry != null) {
                        if (!coversDir.exists()) coversDir.mkdirs()
                        val ext = coverItem.href.substringAfterLast('.', "jpg").take(4)
                        val outFile = File(coversDir, "${epubFile.nameWithoutExtension}_cover.$ext")
                        zip.getInputStream(entry).use { input ->
                            FileOutputStream(outFile).use { output -> input.copyTo(output) }
                        }
                        coverPath = outFile.absolutePath
                    }
                }
            }

            return EpubBookMetadata(
                title = decodeHtmlEntities(title),
                author = decodeHtmlEntities(author),
                coverPath = coverPath,
                chapters = chapters.ifEmpty { fallbackMetadata(epubFile, zip).chapters }
            )
        }
    }

    fun loadChapterBlocks(epubFile: File, chapterHref: String): List<ContentBlock> {
        ZipFile(epubFile).use { zip ->
            val entry = findZipEntry(zip, chapterHref.substringBefore('#')) ?: return listOf(
                ContentBlock(0, BlockType.PARAGRAPH, "Unable to load this chapter from the EPUB archive.")
            )
            val rawHtml = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
            return parseHtmlToBlocks(rawHtml)
        }
    }

    private fun parseHtmlToBlocks(rawHtml: String): List<ContentBlock> {
        // Strip head, script, style blocks completely
        var cleaned = rawHtml
            .replace(Regex("(?is)<head[^>]*>.*?</head>"), "")
            .replace(Regex("(?is)<script[^>]*>.*?</script>"), "")
            .replace(Regex("(?is)<style[^>]*>.*?</style>"), "")
            .replace(Regex("(?is)<!--.*?-->"), "")

        // Extract body if present
        val bodyMatch = Regex("(?is)<body[^>]*>(.*?)</body>").find(cleaned)
        if (bodyMatch != null) {
            cleaned = bodyMatch.groupValues[1]
        }

        val blocks = mutableListOf<ContentBlock>()
        val blockRegex = Regex(
            "(?is)<(h1|h2|h3|h4|p|blockquote|li)(?:\\s[^>]*)?>(.*?)</\\1>"
        )
        var idx = 0
        for (match in blockRegex.findAll(cleaned)) {
            val tag = match.groupValues[1].lowercase()
            val inner = match.groupValues[2]
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("<[^>]+>"), "")
            val text = decodeHtmlEntities(inner)
                .replace(Regex("[ \\t\\r]+"), " ")
                .replace(Regex("\\n\\s*\\n+"), "\n")
                .trim()
            if (text.isNotBlank()) {
                val type = when (tag) {
                    "h1" -> BlockType.HEADING_1
                    "h2" -> BlockType.HEADING_2
                    "h3", "h4" -> BlockType.HEADING_3
                    "blockquote" -> BlockType.QUOTE
                    "li" -> BlockType.LIST_ITEM
                    else -> BlockType.PARAGRAPH
                }
                blocks.add(ContentBlock(index = idx++, type = type, text = text))
            }
        }

        // Fallback if chapter has plain text without standard block tags
        if (blocks.isEmpty()) {
            val stripped = decodeHtmlEntities(
                cleaned
                    .replace(Regex("(?i)<br\\s*/?>"), "\n")
                    .replace(Regex("<[^>]+>"), " ")
            ).trim()
            stripped.split(Regex("\\n+"))
                .map { it.replace(Regex("\\s+"), " ").trim() }
                .filter { it.isNotBlank() }
                .forEach { para ->
                    blocks.add(ContentBlock(index = idx++, type = BlockType.PARAGRAPH, text = para))
                }
        }

        return blocks.ifEmpty {
            listOf(ContentBlock(0, BlockType.PARAGRAPH, "(This section contains no readable text.)"))
        }
    }

    private fun extractHeadingTitle(zip: ZipFile, href: String): String? {
        val entry = findZipEntry(zip, href.substringBefore('#')) ?: return null
        return runCatching {
            val html = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
            val match = Regex("(?is)<(h1|h2|h3|title)[^>]*>(.*?)</\\1>").find(html)
            match?.groupValues?.get(2)
                ?.replace(Regex("<[^>]+>"), "")
                ?.let { decodeHtmlEntities(it) }
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.takeIf { it.isNotBlank() && it.length <= 80 }
        }.getOrNull()
    }

    private fun findOpfPath(zip: ZipFile): String? {
        val containerEntry = zip.getEntry("META-INF/container.xml") ?: return null
        val xml = zip.getInputStream(containerEntry).bufferedReader(Charsets.UTF_8).readText()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name.substringAfterLast(':') == "rootfile") {
                val path = parser.getAttributeValue(null, "full-path")
                if (!path.isNullOrBlank()) return path
            }
            event = parser.next()
        }
        return null
    }

    private fun parseNcxToc(zip: ZipFile, ncxHref: String, outMap: MutableMap<String, String>) {
        val entry = findZipEntry(zip, ncxHref) ?: return
        val ncxDir = ncxHref.substringBeforeLast('/', "")
        val xml = runCatching {
            zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        }.getOrNull() ?: return

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))

        var currentLabel: String? = null
        var insideNavLabel = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.substringAfterLast(':').lowercase()
                    when (tag) {
                        "navlabel" -> insideNavLabel = true
                        "text" -> if (insideNavLabel) {
                            currentLabel = safeNextText(parser).trim()
                        }
                        "content" -> {
                            val src = parser.getAttributeValue(null, "src")
                            if (!src.isNullOrBlank() && !currentLabel.isNullOrBlank()) {
                                val resolved = resolvePath(ncxDir, src).substringBefore('#')
                                outMap.putIfAbsent(resolved, currentLabel)
                                outMap.putIfAbsent(resolved.substringAfterLast('/'), currentLabel)
                                currentLabel = null
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.substringAfterLast(':').lowercase() == "navlabel") {
                        insideNavLabel = false
                    }
                }
            }
            event = parser.next()
        }
    }

    private fun parseNavToc(zip: ZipFile, navHref: String, outMap: MutableMap<String, String>) {
        val entry = findZipEntry(zip, navHref) ?: return
        val navDir = navHref.substringBeforeLast('/', "")
        val html = runCatching {
            zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        }.getOrNull() ?: return

        val linkRegex = Regex("(?is)<a[^>]*href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>")
        for (match in linkRegex.findAll(html)) {
            val href = resolvePath(navDir, match.groupValues[1]).substringBefore('#')
            val label = decodeHtmlEntities(match.groupValues[2].replace(Regex("<[^>]+>"), ""))
                .replace(Regex("\\s+"), " ").trim()
            if (label.isNotBlank()) {
                outMap.putIfAbsent(href, label)
                outMap.putIfAbsent(href.substringAfterLast('/'), label)
            }
        }
    }

    private fun fallbackMetadata(epubFile: File, zip: ZipFile): EpubBookMetadata {
        val entries = zip.entries().asSequence()
            .filter { !it.isDirectory }
            .map { it.name }
            .filter {
                val l = it.lowercase()
                l.endsWith(".xhtml") || l.endsWith(".html") || l.endsWith(".htm")
            }
            .sorted()
            .toList()
        val chapters = entries.mapIndexed { idx, name ->
            EpubChapterRef(idx, name.substringAfterLast('/').substringBeforeLast('.'), name)
        }
        return EpubBookMetadata(
            title = epubFile.nameWithoutExtension.replace('_', ' ').ifBlank { "Untitled Book" },
            author = "Unknown Author",
            coverPath = null,
            chapters = chapters
        )
    }

    private fun findZipEntry(zip: ZipFile, path: String): java.util.zip.ZipEntry? {
        val decoded = runCatching { java.net.URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
        return zip.getEntry(path)
            ?: zip.getEntry(decoded)
            ?: zip.getEntry(path.removePrefix("/"))
            ?: zip.getEntry(decoded.removePrefix("/"))
            ?: zip.entries().asSequence().firstOrNull {
                it.name.equals(path, ignoreCase = true) ||
                    it.name.equals(decoded, ignoreCase = true) ||
                    it.name.endsWith("/$path", ignoreCase = true) ||
                    it.name.endsWith("/$decoded", ignoreCase = true)
            }
    }

    private fun resolvePath(baseDir: String, relative: String): String {
        val cleanRel = relative.removePrefix("./").replace("%20", " ")
        if (cleanRel.startsWith("/")) return cleanRel.removePrefix("/")
        val combined = if (baseDir.isBlank()) cleanRel else "$baseDir/$cleanRel"
        val segments = mutableListOf<String>()
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> continue
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments.add(part)
            }
        }
        return segments.joinToString("/")
    }

    private fun safeNextText(parser: XmlPullParser): String {
        return runCatching { parser.nextText() }.getOrDefault("")
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace(Regex("&#(\\d+);")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
            }
            .replace(Regex("&#x([0-9a-fA-F]+);")) { m ->
                m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
            }
    }

    private data class ManifestItem(
        val id: String,
        val href: String,
        val mediaType: String,
        val properties: String
    )
}

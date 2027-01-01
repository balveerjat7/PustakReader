package com.pustak.reader.data.book

import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates a compact, valid EPUB sample book on first launch so users can
 * immediately explore reading, themes, font sizing, TOC, bookmarks, highlights,
 * dictionary lookup, external dictionaries, and translation.
 */
object SampleBookGenerator {

    fun createSampleEpub(outputFile: File): File {
        outputFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputFile)).use { zip ->
            // mimetype MUST be first and stored uncompressed per EPUB spec
            val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                crc = CRC32().apply { update(mimeBytes) }.value
            }
            zip.putNextEntry(mimeEntry)
            zip.write(mimeBytes)
            zip.closeEntry()

            putTextEntry(zip, "META-INF/container.xml", CONTAINER_XML)
            putTextEntry(zip, "OEBPS/content.opf", CONTENT_OPF)
            putTextEntry(zip, "OEBPS/toc.ncx", TOC_NCX)
            putTextEntry(zip, "OEBPS/ch1.xhtml", CHAPTER_1)
            putTextEntry(zip, "OEBPS/ch2.xhtml", CHAPTER_2)
            putTextEntry(zip, "OEBPS/ch3.xhtml", CHAPTER_3)
        }
        return outputFile
    }

    private fun putTextEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private const val CONTAINER_XML = """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>"""

    private const val CONTENT_OPF = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="BookId">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:title>Lanterns of Curiosity</dc:title>
    <dc:creator>Pustak Classics</dc:creator>
    <dc:language>en</dc:language>
    <dc:identifier id="BookId">urn:uuid:pustak-sample-001</dc:identifier>
  </metadata>
  <manifest>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
    <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
    <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
    <item id="ch3" href="ch3.xhtml" media-type="application/xhtml+xml"/>
  </manifest>
  <spine toc="ncx">
    <itemref idref="ch1"/>
    <itemref idref="ch2"/>
    <itemref idref="ch3"/>
  </spine>
</package>"""

    private const val TOC_NCX = """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head><meta name="dtb:uid" content="urn:uuid:pustak-sample-001"/></head>
  <docTitle><text>Lanterns of Curiosity</text></docTitle>
  <navMap>
    <navPoint id="np1" playOrder="1">
      <navLabel><text>1. The Quiet Library</text></navLabel>
      <content src="ch1.xhtml"/>
    </navPoint>
    <navPoint id="np2" playOrder="2">
      <navLabel><text>2. Beyond the Horizon</text></navLabel>
      <content src="ch2.xhtml"/>
    </navPoint>
    <navPoint id="np3" playOrder="3">
      <navLabel><text>3. Notes in the Margin</text></navLabel>
      <content src="ch3.xhtml"/>
    </navPoint>
  </navMap>
</ncx>"""

    private const val CHAPTER_1 = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml">
<head><title>The Quiet Library</title></head>
<body>
  <h1>Chapter 1: The Quiet Library</h1>
  <p>Before dawn touched the courtyard, a soft breeze carried the scent of rain through the open shutters. On the wooden table sat a brass lantern, casting a luminous glow across an ancient manuscript.</p>
  <p>Every reader discovers that a quiet library is more than shelves of paper and ink. It is a serene companion for solitude, where curiosity becomes a compass and every chapter opens a new adventure.</p>
  <blockquote>"Tap any paragraph or word inside PustakReader to look up its definition offline, launch an external dictionary, translate into Hindi or other languages, highlight passages, or save a note."</blockquote>
  <p>The scholar turned the page slowly, appreciating the harmony between clear words and wide margins. Knowledge, she thought, grows richer whenever it is met with patience and careful perspective.</p>
</body>
</html>"""

    private const val CHAPTER_2 = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml">
<head><title>Beyond the Horizon</title></head>
<body>
  <h1>Chapter 2: Beyond the Horizon</h1>
  <p>When twilight settled over the hills, travelers gathered near the veranda to share a story from their journey. Some spoke of distant architecture carved from pale stone; others remembered a fleeting glimpse of the sea.</p>
  <p>Try words like ephemeral, eloquent, resilience, or philosophy right now by tapping them. You can also adjust the font size, switch between Light, Sepia, Dark, and Night themes, or open the Table of Contents from the toolbar.</p>
  <p>Imagination is never confined by walls. A single narrative can travel across centuries and languages, turning an ordinary evening into an enduring memory.</p>
</body>
</html>"""

    private const val CHAPTER_3 = """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml">
<head><title>Notes in the Margin</title></head>
<body>
  <h1>Chapter 3: Notes in the Margin</h1>
  <p>Wisdom rarely arrives all at once. It appears in small lines worth keeping: a favorite quote highlighted in warm amber, a bookmark placed at a turning point, or a word saved to your vocabulary list for tomorrow.</p>
  <p>Import your own EPUB or PDF books using the Add button on the Library screen. Everything stays safely on your device with fast local storage and zero sign-in required.</p>
  <p>Happy reading, and may fortune favor your curiosity.</p>
</body>
</html>"""
}

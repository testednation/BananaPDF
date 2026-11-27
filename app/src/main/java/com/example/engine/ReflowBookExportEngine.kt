package com.example.engine

import android.content.Context
import com.example.model.ReflowBookChapter
import com.example.model.ReflowDocumentBook
import com.example.model.ReflowParagraph
import com.example.model.ReflowParagraphKind
import com.example.model.ReflowReaderFont
import com.example.model.ReflowReaderPreferences
import com.example.model.ReflowReaderTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.ceil

/**
 * Extracts clean, reflowable prose from PDF documents (via PDFBox-Android text extraction
 * with automatic ML Kit OCR fallback for scanned/image-only pages) and converts the result
 * into readable plain text (.txt) or standards-compliant EPUB 3 (.epub) e-books.
 */
class ReflowBookExportEngine(
    private val context: Context,
    private val ocrEngine: OcrEngine = OcrEngine()
) {

    init {
        PDFBoxResourceLoader.init(context.applicationContext)
    }

    /**
     * Extracts and reflows paragraphs from [pdfFile] across [pageIndices].
     * Uses PDFBox-Android's layout-sorted [PDFTextStripper] first and automatically falls
     * back to on-device ML Kit OCR on pages that contain no embedded text layer.
     */
    suspend fun extractReflowBook(
        pdfFile: File,
        fallbackTitle: String,
        pageIndices: List<Int>,
        stripRunningHeaders: Boolean = true,
        allowOcrFallback: Boolean = true,
        onProgress: (Float) -> Unit = {}
    ): Result<ReflowDocumentBook> = withContext(Dispatchers.IO) {
        runCatching {
            if (!pdfFile.exists()) error("PDF file not found.")

            var bookTitle = fallbackTitle.removeSuffix(".pdf").ifBlank { "Reflowed Document" }
            var bookAuthor = "Banana PDF"
            val rawPageTexts = mutableListOf<Pair<Int, Pair<String, Boolean>>>()

            PdfPasswordSession.loadDocument(pdfFile).use { doc ->
                val info = doc.documentInformation
                info?.title?.trim()?.takeIf { it.isNotBlank() }?.let { bookTitle = it }
                info?.author?.trim()?.takeIf { it.isNotBlank() }?.let { bookAuthor = it }

                val validPages = pageIndices
                    .filter { it in 0 until doc.numberOfPages }
                    .distinct()
                    .ifEmpty { listOf(0).filter { it < doc.numberOfPages } }

                if (validPages.isEmpty()) error("PDF has no readable pages.")

                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                    lineSeparator = "\n"
                    paragraphEnd = "\n\n"
                }
                var renderer: PDFRenderer? = null

                validPages.forEachIndexed { idx, pageIndex ->
                    onProgress(((idx + 0.2f) / validPages.size.toFloat()).coerceIn(0.05f, 0.92f))
                    stripper.startPage = pageIndex + 1
                    stripper.endPage = pageIndex + 1
                    var extracted = runCatching { stripper.getText(doc) }.getOrDefault("").trim()
                    var usedOcr = false

                    if (extracted.replace(Regex("\\s+"), "").length < 18 && allowOcrFallback) {
                        val ocrText = runCatching {
                            val r = renderer ?: PDFRenderer(doc).also { renderer = it }
                            val bmp = r.renderImageWithDPI(pageIndex, 165f, ImageType.RGB)
                            try {
                                ocrEngine.recognizePage(pageIndex, bmp).fullText.trim()
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }.getOrDefault("")
                        if (ocrText.length > extracted.length) {
                            extracted = ocrText
                            usedOcr = true
                        }
                    }

                    rawPageTexts.add(pageIndex to (extracted to usedOcr))
                    onProgress(((idx + 1f) / validPages.size.toFloat()).coerceIn(0.1f, 0.96f))
                }
            }

            // Detect repeating running headers/footers across multi-page documents
            val repeatedEdges = if (stripRunningHeaders && rawPageTexts.size >= 3) {
                detectRepeatedHeaderFooterLines(rawPageTexts.map { it.second.first })
            } else {
                emptySet()
            }

            val chapters = rawPageTexts.mapIndexed { chapterIdx, (pageIndex, textAndOcr) ->
                val (rawText, usedOcr) = textAndOcr
                val paragraphs = reflowRawPageText(rawText, repeatedEdges, stripStandalonePageNumbers = stripRunningHeaders)
                val firstHeading = paragraphs.firstOrNull { it.kind == ReflowParagraphKind.HEADING }?.text
                val chapterTitle = firstHeading?.take(64) ?: "Page ${pageIndex + 1}"
                val words = paragraphs.sumOf { countWords(it.text) }
                ReflowBookChapter(
                    chapterIndex = chapterIdx,
                    sourcePageIndex = pageIndex,
                    title = chapterTitle,
                    paragraphs = paragraphs,
                    wordCount = words,
                    usedOcrFallback = usedOcr
                )
            }

            val totalWords = chapters.sumOf { it.wordCount }
            val estMinutes = ceil(totalWords / 220.0).toInt().coerceAtLeast(if (totalWords > 0) 1 else 0)
            val ocrCount = chapters.count { it.usedOcrFallback }

            onProgress(1f)
            ReflowDocumentBook(
                title = bookTitle,
                author = bookAuthor,
                chapters = chapters,
                totalWords = totalWords,
                estimatedMinutes = estMinutes,
                ocrFallbackPageCount = ocrCount
            )
        }
    }

    /**
     * Converts a [ReflowDocumentBook] into clean, readable UTF-8 plain text suitable for
     * `.txt` export, reading in any text editor, or clipboard copy.
     */
    fun buildPlainText(
        book: ReflowDocumentBook,
        includePageHeaders: Boolean = true
    ): String {
        val sb = StringBuilder()
        sb.appendLine(book.title)
        sb.appendLine("=".repeat(book.title.length.coerceIn(12, 60)))
        sb.appendLine()

        book.chapters.forEachIndexed { idx, chapter ->
            if (includePageHeaders && book.chapters.size > 1) {
                if (idx > 0) sb.appendLine()
                sb.appendLine("--- Page ${chapter.sourcePageIndex + 1} ---")
                sb.appendLine()
            }

            if (chapter.paragraphs.isEmpty()) {
                sb.appendLine("[No readable text on Page ${chapter.sourcePageIndex + 1}]")
                sb.appendLine()
            } else {
                for (p in chapter.paragraphs) {
                    when (p.kind) {
                        ReflowParagraphKind.HEADING -> {
                            sb.appendLine(p.text)
                            sb.appendLine()
                        }
                        ReflowParagraphKind.LIST_ITEM -> {
                            sb.appendLine("  • ${p.text.removePrefix("•").removePrefix("-").removePrefix("*").trim()}")
                        }
                        ReflowParagraphKind.BODY -> {
                            sb.appendLine(p.text)
                            sb.appendLine()
                        }
                    }
                }
            }
        }
        return sb.toString().replace(Regex("\n{3,}"), "\n\n").trim() + "\n"
    }

    /**
     * Writes a standards-compliant EPUB 3.0 archive (with uncompressed first `mimetype` entry,
     * `META-INF/container.xml`, `OEBPS/content.opf`, EPUB 3 `nav.xhtml`, EPUB 2 `toc.ncx`,
     * reader-themed stylesheet, and semantic XHTML chapters) to [outputFile].
     */
    suspend fun writeEpubFile(
        book: ReflowDocumentBook,
        readerPrefs: ReflowReaderPreferences,
        readerTheme: ReflowReaderTheme,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { fos ->
                writeEpubToStream(book, readerPrefs, readerTheme, fos)
            }
            outputFile
        }
    }

    /**
     * Writes a standards-compliant EPUB 3.0 archive directly to an [OutputStream]
     * (e.g., SAF ContentResolver OutputStream or FileOutputStream).
     */
    fun writeEpubToStream(
        book: ReflowDocumentBook,
        readerPrefs: ReflowReaderPreferences,
        readerTheme: ReflowReaderTheme,
        outputStream: OutputStream
    ) {
        val bookUuid = "urn:uuid:${UUID.randomUUID()}"
        val modifiedIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val effectiveChapters = if (book.chapters.isEmpty()) {
            listOf(
                ReflowBookChapter(
                    chapterIndex = 0,
                    sourcePageIndex = 0,
                    title = book.title,
                    paragraphs = listOf(ReflowParagraph(ReflowParagraphKind.BODY, "No readable text found.")),
                    wordCount = 4
                )
            )
        } else {
            book.chapters
        }

        ZipOutputStream(outputStream).use { zip ->
            // 1. EPUB Spec REQUIREMENT: `mimetype` MUST be the very first entry, STORED uncompressed
            val mimeBytes = "application/epub+zip".toByteArray(StandardCharsets.US_ASCII)
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                crc = CRC32().apply { update(mimeBytes) }.value
            }
            zip.putNextEntry(mimeEntry)
            zip.write(mimeBytes)
            zip.closeEntry()

            // 2. META-INF/container.xml
            writeUtf8ZipEntry(
                zip,
                "META-INF/container.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>
"""
            )

            // 3. Reader-friendly CSS stylesheet honoring user's chosen theme, font stack & line spacing
            writeUtf8ZipEntry(
                zip,
                "OEBPS/styles/reader.css",
                buildEpubCss(readerPrefs, readerTheme)
            )

            // 4. XHTML5 Chapters
            effectiveChapters.forEachIndexed { idx, chapter ->
                val fileName = chapterFileName(idx)
                writeUtf8ZipEntry(
                    zip,
                    "OEBPS/$fileName",
                    buildChapterXhtml(
                        bookTitle = book.title,
                        chapter = chapter,
                        showPageHeader = readerPrefs.includePageHeadersInExport && effectiveChapters.size > 1
                    )
                )
            }

            // 5. EPUB 3 Navigation Document (nav.xhtml)
            writeUtf8ZipEntry(
                zip,
                "OEBPS/nav.xhtml",
                buildNavXhtml(book.title, effectiveChapters)
            )

            // 6. EPUB 2 Backward-Compatible NCX Table of Contents (toc.ncx)
            writeUtf8ZipEntry(
                zip,
                "OEBPS/toc.ncx",
                buildTocNcx(bookUuid, book.title, effectiveChapters)
            )

            // 7. Package OPF Manifest & Spine (OEBPS/content.opf)
            writeUtf8ZipEntry(
                zip,
                "OEBPS/content.opf",
                buildContentOpf(
                    bookUuid = bookUuid,
                    title = book.title,
                    author = book.author,
                    modifiedIso = modifiedIso,
                    chapters = effectiveChapters
                )
            )
        }
    }

    private fun chapterFileName(idx: Int): String =
        String.format(Locale.US, "chapter_%03d.xhtml", idx + 1)

    private fun writeUtf8ZipEntry(zip: ZipOutputStream, path: String, content: String) {
        val bytes = content.toByteArray(StandardCharsets.UTF_8)
        zip.putNextEntry(ZipEntry(path))
        zip.write(bytes)
        zip.closeEntry()
    }

    private fun buildEpubCss(
        prefs: ReflowReaderPreferences,
        theme: ReflowReaderTheme
    ): String {
        val bgHex = argbToCssHex(theme.bgArgb)
        val fgHex = when (theme) {
            ReflowReaderTheme.NIGHT -> "#EAE8E1"
            ReflowReaderTheme.SEPIA -> "#3B2F23"
            ReflowReaderTheme.EINK -> "#000000"
            ReflowReaderTheme.PAPER -> "#181A1F"
        }
        val mutedHex = when (theme) {
            ReflowReaderTheme.NIGHT -> "#A0A7B4"
            ReflowReaderTheme.SEPIA -> "#6E5A44"
            else -> "#5A606B"
        }
        val lineHeight = String.format(Locale.US, "%.2f", prefs.lineHeightMultiplier.coerceIn(1.2f, 2.2f))
        val fontSizeRem = String.format(Locale.US, "%.2frem", (prefs.fontSizeSp / 16f).coerceIn(0.85f, 1.85f))

        return """body {
  background-color: $bgHex;
  color: $fgHex;
  font-family: ${prefs.font.cssStack};
  font-size: $fontSizeRem;
  line-height: $lineHeight;
  margin: 1.2em 1.1em;
  text-align: ${prefs.textAlign.cssValue};
  -webkit-hyphens: auto;
  hyphens: auto;
}
h1, h2 {
  line-height: 1.3;
  margin-top: 1.3em;
  margin-bottom: 0.6em;
  font-weight: 600;
  text-align: left;
  page-break-after: avoid;
}
.page-marker {
  font-size: 0.78em;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: $mutedHex;
  border-bottom: 1px solid $mutedHex;
  padding-bottom: 0.3em;
  margin-bottom: 1.1em;
}
p {
  margin-top: 0;
  margin-bottom: 0.85em;
}
ul {
  margin: 0.5em 0 0.9em 1.2em;
  padding: 0;
}
li {
  margin-bottom: 0.4em;
}
"""
    }

    private fun buildChapterXhtml(
        bookTitle: String,
        chapter: ReflowBookChapter,
        showPageHeader: Boolean
    ): String {
        val body = StringBuilder()
        if (showPageHeader) {
            body.appendLine("  <div class=\"page-marker\">Page ${chapter.sourcePageIndex + 1}</div>")
        }

        var inList = false
        for (p in chapter.paragraphs) {
            if (p.kind == ReflowParagraphKind.LIST_ITEM) {
                if (!inList) {
                    body.appendLine("  <ul>")
                    inList = true
                }
                val clean = p.text.removePrefix("•").removePrefix("-").removePrefix("*").trim()
                body.appendLine("    <li>${escapeXml(clean)}</li>")
            } else {
                if (inList) {
                    body.appendLine("  </ul>")
                    inList = false
                }
                when (p.kind) {
                    ReflowParagraphKind.HEADING -> {
                        body.appendLine("  <h2>${escapeXml(p.text)}</h2>")
                    }
                    ReflowParagraphKind.BODY -> {
                        body.appendLine("  <p>${escapeXml(p.text)}</p>")
                    }
                    ReflowParagraphKind.LIST_ITEM -> Unit
                }
            }
        }
        if (inList) {
            body.appendLine("  </ul>")
        }

        if (chapter.paragraphs.isEmpty()) {
            body.appendLine("  <p><em>No readable text extracted from Page ${chapter.sourcePageIndex + 1}.</em></p>")
        }

        return """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="en" lang="en">
<head>
  <meta charset="UTF-8"/>
  <title>${escapeXml(chapter.title)} — ${escapeXml(bookTitle)}</title>
  <link rel="stylesheet" type="text/css" href="styles/reader.css"/>
</head>
<body>
$body</body>
</html>
"""
    }

    private fun buildNavXhtml(title: String, chapters: List<ReflowBookChapter>): String {
        val items = chapters.mapIndexed { idx, ch ->
            "      <li><a href=\"${chapterFileName(idx)}\">${escapeXml(ch.title)}</a></li>"
        }.joinToString("\n")
        return """<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="en" lang="en">
<head>
  <meta charset="UTF-8"/>
  <title>Table of Contents — ${escapeXml(title)}</title>
  <link rel="stylesheet" type="text/css" href="styles/reader.css"/>
</head>
<body>
  <nav epub:type="toc" id="toc">
    <h1>Contents</h1>
    <ol>
$items
    </ol>
  </nav>
</body>
</html>
"""
    }

    private fun buildTocNcx(
        bookUuid: String,
        title: String,
        chapters: List<ReflowBookChapter>
    ): String {
        val navPoints = chapters.mapIndexed { idx, ch ->
            val order = idx + 1
            """    <navPoint id="navPoint-$order" playOrder="$order">
      <navLabel><text>${escapeXml(ch.title)}</text></navLabel>
      <content src="${chapterFileName(idx)}"/>
    </navPoint>"""
        }.joinToString("\n")
        return """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head>
    <meta name="dtb:uid" content="${escapeXml(bookUuid)}"/>
    <meta name="dtb:depth" content="1"/>
    <meta name="dtb:totalPageCount" content="${chapters.size}"/>
    <meta name="dtb:maxPageNumber" content="${chapters.size}"/>
  </head>
  <docTitle><text>${escapeXml(title)}</text></docTitle>
  <navMap>
$navPoints
  </navMap>
</ncx>
"""
    }

    private fun buildContentOpf(
        bookUuid: String,
        title: String,
        author: String,
        modifiedIso: String,
        chapters: List<ReflowBookChapter>
    ): String {
        val manifestChapters = chapters.mapIndexed { idx, _ ->
            "    <item id=\"ch_${idx + 1}\" href=\"${chapterFileName(idx)}\" media-type=\"application/xhtml+xml\"/>"
        }.joinToString("\n")
        val spineItems = chapters.mapIndexed { idx, _ ->
            "    <itemref idref=\"ch_${idx + 1}\"/>"
        }.joinToString("\n")

        return """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="pub-id">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="pub-id">${escapeXml(bookUuid)}</dc:identifier>
    <dc:title>${escapeXml(title)}</dc:title>
    <dc:creator>${escapeXml(author)}</dc:creator>
    <dc:language>en</dc:language>
    <meta property="dcterms:modified">$modifiedIso</meta>
  </metadata>
  <manifest>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
    <item id="css" href="styles/reader.css" media-type="text/css"/>
$manifestChapters
  </manifest>
  <spine toc="ncx">
$spineItems
  </spine>
</package>
"""
    }

    private fun argbToCssHex(argb: Int): String {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    // Strip XML-illegal control characters
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    companion object {
        private val PAGE_NUMBER_REGEX = Regex("^(?:page\\s+)?\\d{1,4}(?:\\s*/\\s*\\d{1,4})?$", RegexOption.IGNORE_CASE)
        private val LIST_ITEM_REGEX = Regex("^([•●▪◦\\-*]|\\d{1,3}[.)]|[a-zA-Z][)])\\s+.+")
        private val NUMBERED_HEADING_REGEX = Regex("^(?:chapter|section|part|appendix)\\s+[\\dIVXLC]+.*|^\\d+(\\.\\d+)*\\s+[A-Z].*", RegexOption.IGNORE_CASE)

        /**
         * Identifies lines appearing identically at the top or bottom of >= 50% of pages
         * so running headers/footers don't interrupt reflowed book paragraphs.
         */
        fun detectRepeatedHeaderFooterLines(pageTexts: List<String>): Set<String> {
            if (pageTexts.size < 3) return emptySet()
            val counts = mutableMapOf<String, Int>()
            for (text in pageTexts) {
                val nonEmpty = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (nonEmpty.size < 3) continue
                val candidates = setOf(nonEmpty.first(), nonEmpty.last())
                for (c in candidates) {
                    val normalized = c.replace(Regex("\\d+"), "#")
                    if (normalized.length in 2..90) {
                        counts[normalized] = (counts[normalized] ?: 0) + 1
                    }
                }
            }
            val threshold = (pageTexts.size * 0.5f).toInt().coerceAtLeast(2)
            return counts.filterValues { it >= threshold }.keys
        }

        /**
         * Reflows raw line-broken PDF text into clean paragraphs, rejoining hyphenated
         * line wraps and hard-wrapped column lines while preserving headings and list items.
         */
        fun reflowRawPageText(
            rawText: String,
            repeatedHeaderFooterPatterns: Set<String> = emptySet(),
            stripStandalonePageNumbers: Boolean = true
        ): List<ReflowParagraph> {
            if (rawText.isBlank()) return emptyList()

            val lines = rawText
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .lines()

            val paragraphs = mutableListOf<ReflowParagraph>()
            val buffer = StringBuilder()

            fun flushBody() {
                val text = buffer.toString().replace(Regex("\\s{2,}"), " ").trim()
                if (text.isNotEmpty()) {
                    paragraphs.add(ReflowParagraph(ReflowParagraphKind.BODY, text))
                }
                buffer.clear()
            }

            for (rawLine in lines) {
                val line = rawLine.trim()
                if (line.isEmpty()) {
                    flushBody()
                    continue
                }
                if (stripStandalonePageNumbers && PAGE_NUMBER_REGEX.matches(line)) {
                    continue
                }
                val normalizedEdge = line.replace(Regex("\\d+"), "#")
                if (normalizedEdge in repeatedHeaderFooterPatterns) {
                    continue
                }

                if (LIST_ITEM_REGEX.matches(line)) {
                    flushBody()
                    paragraphs.add(ReflowParagraph(ReflowParagraphKind.LIST_ITEM, line))
                    continue
                }

                if (isLikelyHeading(line) && buffer.isEmpty()) {
                    paragraphs.add(ReflowParagraph(ReflowParagraphKind.HEADING, line))
                    continue
                }

                if (buffer.isEmpty()) {
                    buffer.append(line)
                } else {
                    val prev = buffer.toString()
                    if (prev.endsWith("-") && prev.length >= 2 && prev[prev.length - 2].isLetter() && line.first().isLetter()) {
                        // Rejoin hyphenated word split across PDF line break
                        buffer.setLength(buffer.length - 1)
                        buffer.append(line)
                    } else if (shouldStartNewParagraph(prev, line)) {
                        flushBody()
                        if (isLikelyHeading(line)) {
                            paragraphs.add(ReflowParagraph(ReflowParagraphKind.HEADING, line))
                        } else {
                            buffer.append(line)
                        }
                    } else {
                        buffer.append(' ').append(line)
                    }
                }
            }
            flushBody()
            return paragraphs
        }

        private fun isLikelyHeading(line: String): Boolean {
            if (line.length > 76 || line.length < 3) return false
            if (line.endsWith(".") || line.endsWith(",") || line.endsWith(";")) return false
            if (NUMBERED_HEADING_REGEX.matches(line)) return true
            val letters = line.filter { it.isLetter() }
            if (letters.length >= 4 && letters.all { it.isUpperCase() }) return true
            return false
        }

        private fun shouldStartNewParagraph(prevBuffer: String, nextLine: String): Boolean {
            val endsSentence = prevBuffer.endsWith(".") || prevBuffer.endsWith("!") || prevBuffer.endsWith("?") || prevBuffer.endsWith(":")
            if (!endsSentence) return false
            // If previous segment was short and ended a sentence, and next line begins a new capitalized thought or heading
            if (isLikelyHeading(nextLine)) return true
            return false
        }

        private fun countWords(text: String): Int {
            return text.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        }
    }
}

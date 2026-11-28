package com.dcode9.openoffice.engine.word

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile

enum class TextAlignMode { START, CENTER, END, JUSTIFY }

data class WordRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val colorHex: String? = null,
    val highlightHex: String? = null,
    val fontSizeSp: Float? = null,
    val linkUrl: String? = null
)

sealed interface WordBlock {
    data class Paragraph(
        val runs: List<WordRun>,
        val headingLevel: Int = 0, // 0 = normal, 1..6 = H1..H6
        val alignment: TextAlignMode = TextAlignMode.START,
        val isBullet: Boolean = false,
        val indentLevel: Int = 0
    ) : WordBlock {
        val plainText: String by lazy { runs.joinToString("") { it.text } }
    }

    data class Table(
        val rows: List<List<String>>
    ) : WordBlock

    data class EmbeddedImage(
        val bitmap: Bitmap,
        val description: String = ""
    ) : WordBlock

    data object Divider : WordBlock
}

data class WordHeadingRef(
    val blockIndex: Int,
    val level: Int,
    val title: String
)

data class ParsedWordDocument(
    val title: String,
    val author: String?,
    val blocks: List<WordBlock>,
    val headings: List<WordHeadingRef>,
    val wordCount: Int
)

/**
 * High-speed streaming Word (.docx, .doc, .rtf, .txt) parser with zero heavy dependencies.
 */
object WordDocumentEngine {

    suspend fun parse(file: File, displayName: String): ParsedWordDocument = withContext(Dispatchers.IO) {
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        when {
            ext == "docx" || isZipFile(file) -> parseDocx(file, displayName)
            ext == "txt" -> parsePlainText(file, displayName)
            ext == "rtf" -> parseRtfFallback(file, displayName)
            else -> parseLegacyDocFallback(file, displayName)
        }
    }

    internal fun parseDocx(file: File, displayName: String): ParsedWordDocument {
        ZipFile(file).use { zip ->
            val rels = parseRelationships(zip, "word/_rels/document.xml.rels")
            val (coreTitle, author) = parseCoreProperties(zip)
            val docEntry = zip.getEntry("word/document.xml")
                ?: error("Invalid DOCX file: missing word/document.xml")

            val blocks = mutableListOf<WordBlock>()
            zip.getInputStream(docEntry).use { stream ->
                parseDocumentXml(stream, zip, rels, blocks)
            }

            val headings = blocks.mapIndexedNotNull { idx, block ->
                if (block is WordBlock.Paragraph && block.headingLevel in 1..6 && block.plainText.isNotBlank()) {
                    WordHeadingRef(idx, block.headingLevel, block.plainText.trim())
                } else null
            }

            val wordCount = blocks.sumOf { block ->
                when (block) {
                    is WordBlock.Paragraph -> block.plainText.split(Regex("\\s+")).count { it.isNotBlank() }
                    is WordBlock.Table -> block.rows.sumOf { row -> row.sumOf { cell -> cell.split(Regex("\\s+")).count { it.isNotBlank() } } }
                    else -> 0
                }
            }

            return ParsedWordDocument(
                title = coreTitle?.takeIf { it.isNotBlank() } ?: displayName,
                author = author?.takeIf { it.isNotBlank() },
                blocks = blocks,
                headings = headings,
                wordCount = wordCount
            )
        }
    }

    private fun parseDocumentXml(
        stream: InputStream,
        zip: ZipFile,
        rels: Map<String, String>,
        outBlocks: MutableList<WordBlock>
    ) {
        val parser = createXmlParser(stream)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "p" -> {
                        parseParagraph(parser, zip, rels, outBlocks)
                    }
                    "tbl" -> {
                        val table = parseTable(parser)
                        if (table.rows.isNotEmpty()) outBlocks.add(table)
                    }
                }
            }
            event = parser.next()
        }
    }

    private fun parseParagraph(
        parser: XmlPullParser,
        zip: ZipFile,
        rels: Map<String, String>,
        outBlocks: MutableList<WordBlock>
    ) {
        val runs = mutableListOf<WordRun>()
        var headingLevel = 0
        var alignment = TextAlignMode.START
        var isBullet = false
        var indentLevel = 0
        var activeLinkUrl: String? = null
        var hasBottomBorder = false

        var bold = false
        var italic = false
        var underline = false
        var strike = false
        var colorHex: String? = null
        var highlightHex: String? = null
        var fontSizeSp: Float? = null
        var inRun = false

        val startDepth = parser.depth
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.name == "p" && parser.depth == startDepth) &&
            event != XmlPullParser.END_DOCUMENT
        ) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "pStyle" -> {
                            val styleVal = attr(parser, "val").orEmpty()
                            headingLevel = detectHeadingLevel(styleVal)
                            if (styleVal.contains("List", ignoreCase = true)) isBullet = true
                        }
                        "jc" -> {
                            alignment = when (attr(parser, "val")?.lowercase(Locale.ROOT)) {
                                "center" -> TextAlignMode.CENTER
                                "right", "end" -> TextAlignMode.END
                                "both", "distribute" -> TextAlignMode.JUSTIFY
                                else -> TextAlignMode.START
                            }
                        }
                        "numPr" -> isBullet = true
                        "ilvl" -> indentLevel = attr(parser, "val")?.toIntOrNull() ?: 0
                        "pBdr" -> hasBottomBorder = true
                        "hyperlink" -> {
                            val rId = attr(parser, "id")
                            activeLinkUrl = rId?.let { rels[it] }
                        }
                        "r" -> {
                            inRun = true
                            bold = false
                            italic = false
                            underline = false
                            strike = false
                            colorHex = null
                            highlightHex = null
                            fontSizeSp = null
                        }
                        "b" -> if (inRun && attr(parser, "val") != "0" && attr(parser, "val") != "false") bold = true
                        "i" -> if (inRun && attr(parser, "val") != "0" && attr(parser, "val") != "false") italic = true
                        "u" -> if (inRun && attr(parser, "val") != "none") underline = true
                        "strike", "dstrike" -> if (inRun && attr(parser, "val") != "0") strike = true
                        "color" -> if (inRun) {
                            val c = attr(parser, "val")
                            if (c != null && c.length == 6 && !c.equals("auto", true)) colorHex = c
                        }
                        "highlight" -> if (inRun) {
                            highlightHex = mapHighlightColor(attr(parser, "val"))
                        }
                        "sz" -> if (inRun) {
                            // OOXML half-points -> sp
                            attr(parser, "val")?.toFloatOrNull()?.let { fontSizeSp = (it / 2f).coerceIn(10f, 38f) }
                        }
                        "t" -> if (inRun) {
                            val text = parser.nextText()
                            if (text.isNotEmpty()) {
                                runs.add(
                                    WordRun(
                                        text = text,
                                        bold = bold,
                                        italic = italic,
                                        underline = underline,
                                        strikethrough = strike,
                                        colorHex = colorHex,
                                        highlightHex = highlightHex,
                                        fontSizeSp = fontSizeSp,
                                        linkUrl = activeLinkUrl
                                    )
                                )
                            }
                        }
                        "tab" -> if (inRun) runs.add(WordRun("    "))
                        "br" -> if (inRun) runs.add(WordRun("\n"))
                        "blip" -> {
                            val embedId = attr(parser, "embed")
                            val target = embedId?.let { rels[it] }
                            if (target != null) {
                                decodeZipBitmap(zip, resolveWordPath(target))?.let { bmp ->
                                    outBlocks.add(WordBlock.EmbeddedImage(bmp))
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "r" -> inRun = false
                        "hyperlink" -> activeLinkUrl = null
                    }
                }
            }
            event = parser.next()
        }

        if (runs.isNotEmpty()) {
            outBlocks.add(
                WordBlock.Paragraph(
                    runs = runs,
                    headingLevel = headingLevel,
                    alignment = alignment,
                    isBullet = isBullet,
                    indentLevel = indentLevel
                )
            )
        } else if (hasBottomBorder) {
            outBlocks.add(WordBlock.Divider)
        }
    }

    private fun parseTable(parser: XmlPullParser): WordBlock.Table {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val cellText = StringBuilder()
        var inCell = false
        val startDepth = parser.depth
        var event = parser.next()

        while (!(event == XmlPullParser.END_TAG && parser.name == "tbl" && parser.depth == startDepth) &&
            event != XmlPullParser.END_DOCUMENT
        ) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "tr" -> currentRow = mutableListOf()
                        "tc" -> {
                            inCell = true
                            cellText.setLength(0)
                        }
                        "t" -> if (inCell) cellText.append(parser.nextText())
                        "br" -> if (inCell) cellText.append('\n')
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "p" -> if (inCell && cellText.isNotEmpty() && !cellText.endsWith("\n")) {
                            cellText.append('\n')
                        }
                        "tc" -> {
                            inCell = false
                            currentRow.add(cellText.toString().trim())
                        }
                        "tr" -> if (currentRow.isNotEmpty()) rows.add(currentRow)
                    }
                }
            }
            event = parser.next()
        }
        return WordBlock.Table(rows)
    }

    private fun parsePlainText(file: File, displayName: String): ParsedWordDocument {
        val text = file.readText(Charsets.UTF_8)
        val paragraphs = text.split(Regex("\\r?\\n")).map { line ->
            WordBlock.Paragraph(runs = listOf(WordRun(line)))
        }
        val words = text.split(Regex("\\s+")).count { it.isNotBlank() }
        return ParsedWordDocument(displayName, null, paragraphs, emptyList(), words)
    }

    private fun parseRtfFallback(file: File, displayName: String): ParsedWordDocument {
        val raw = file.readText(Charsets.ISO_8859_1)
        val cleaned = raw
            .replace(Regex("\\\\par\\b"), "\n")
            .replace(Regex("\\\\'[0-9a-fA-F]{2}"), "")
            .replace(Regex("\\\\[a-zA-Z]+-?\\d* ?"), "")
            .replace("{", "")
            .replace("}", "")
            .trim()
        val blocks = cleaned.split("\n").filter { it.isNotBlank() }.map {
            WordBlock.Paragraph(listOf(WordRun(it.trim())))
        }
        return ParsedWordDocument(
            title = displayName,
            author = null,
            blocks = blocks,
            headings = emptyList(),
            wordCount = cleaned.split(Regex("\\s+")).count { it.isNotBlank() }
        )
    }

    private fun parseLegacyDocFallback(file: File, displayName: String): ParsedWordDocument {
        // Extracts readable UTF-16LE / ASCII text runs from legacy binary .doc OLE2 containers
        val bytes = file.readBytes()
        val extracted = StringBuilder()
        val current = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            val ch = (hi shl 8) or lo
            if ((ch in 32..126) || ch == 10 || ch == 13 || ch == 9) {
                current.append(if (ch == 13) '\n' else ch.toChar())
            } else {
                if (current.length >= 16) {
                    extracted.append(current).append("\n\n")
                }
                current.setLength(0)
            }
            i += 2
        }
        if (current.length >= 16) extracted.append(current)

        val blocks = extracted.toString()
            .split(Regex("\\n{2,}"))
            .map { it.trim() }
            .filter { it.length >= 3 }
            .map { WordBlock.Paragraph(listOf(WordRun(it))) }
            .ifEmpty {
                listOf(
                    WordBlock.Paragraph(
                        listOf(
                            WordRun("Legacy .doc binary format preview: no plain text stream could be extracted. Convert to .docx for full fidelity.")
                        )
                    )
                )
            }

        return ParsedWordDocument(
            title = displayName,
            author = null,
            blocks = blocks,
            headings = emptyList(),
            wordCount = blocks.sumOf { it.plainText.split(Regex("\\s+")).count { w -> w.isNotBlank() } }
        )
    }

    private fun parseRelationships(zip: ZipFile, path: String): Map<String, String> {
        val entry = zip.getEntry(path) ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        zip.getInputStream(entry).use { stream ->
            val parser = createXmlParser(stream)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = attr(parser, "Id")
                    val target = attr(parser, "Target")
                    if (id != null && target != null) map[id] = target
                }
                event = parser.next()
            }
        }
        return map
    }

    private fun parseCoreProperties(zip: ZipFile): Pair<String?, String?> {
        val entry = zip.getEntry("docProps/core.xml") ?: return null to null
        var title: String? = null
        var creator: String? = null
        runCatching {
            zip.getInputStream(entry).use { stream ->
                val parser = createXmlParser(stream)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "title" -> title = parser.nextText()
                            "creator" -> creator = parser.nextText()
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return title to creator
    }

    private fun decodeZipBitmap(zip: ZipFile, path: String): Bitmap? {
        val entry = zip.getEntry(path) ?: return null
        return runCatching {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val maxDim = 1440
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    private fun resolveWordPath(target: String): String {
        val clean = target.removePrefix("/")
        return if (clean.startsWith("word/")) clean else "word/$clean"
    }

    private fun detectHeadingLevel(style: String): Int {
        val lower = style.lowercase(Locale.ROOT)
        return when {
            lower == "title" -> 1
            lower == "subtitle" -> 2
            lower.startsWith("heading") -> lower.removePrefix("heading").trim().toIntOrNull()?.coerceIn(1, 6) ?: 0
            else -> 0
        }
    }

    private fun mapHighlightColor(name: String?): String? = when (name?.lowercase(Locale.ROOT)) {
        "yellow" -> "FEF08A"
        "green" -> "BBF7D0"
        "cyan" -> "A5F3FC"
        "magenta" -> "F5D0FE"
        "red" -> "FECACA"
        "blue" -> "BFDBFE"
        "lightgray", "lightGray" -> "E5E7EB"
        else -> null
    }

    private fun isZipFile(file: File): Boolean = runCatching {
        file.inputStream().use {
            val sig = ByteArray(4)
            it.read(sig) == 4 && sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte()
        }
    }.getOrDefault(false)

    private fun createXmlParser(stream: InputStream): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newPullParser().apply { setInput(stream, "UTF-8") }
    }

    private fun attr(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            if (parser.getAttributeName(i) == localName) return parser.getAttributeValue(i)
        }
        return null
    }
}

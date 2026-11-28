package com.dcode9.openoffice.engine.word

import android.graphics.Bitmap
import com.dcode9.openoffice.nativecore.RustCoreBridge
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
        val headingLevel: Int = 0,
        val alignment: TextAlignMode = TextAlignMode.START,
        val isBullet: Boolean = false,
        val indentLevel: Int = 0
    ) : WordBlock {
        val plainText: String by lazy { runs.joinToString("") { it.text } }
    }

    data class Table(val rows: List<List<String>>) : WordBlock
    data class EmbeddedImage(val bitmap: Bitmap, val description: String = "") : WordBlock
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
    val wordCount: Int,
    val supportsPrintLayout: Boolean = false
)

/**
 * Dual-pipeline Word engine:
 * - Print Layout (.docx): High-fidelity offline `docx-preview` (Apache-2.0) + `jszip` (MIT).
 * - Reflow Mode + Outline + Stats: Native Rust `openoffice-core` (`zip` + `quick-xml`) via JNI.
 */
object WordDocumentEngine {

    suspend fun parse(file: File, displayName: String): ParsedWordDocument = withContext(Dispatchers.IO) {
        val isDocx = displayName.substringAfterLast('.', "").equals("docx", ignoreCase = true) || isZipFile(file)
        if (RustCoreBridge.isNativeLoaded) {
            val json = RustCoreBridge.parseWord(file.absolutePath)
            if (json != null) {
                return@withContext parseRustJson(json, displayName, isDocx)
            }
        }
        parseJvmFallback(file, displayName, isDocx)
    }

    private fun parseRustJson(json: org.json.JSONObject, displayName: String, isDocx: Boolean): ParsedWordDocument {
        val title = json.optString("title", displayName).ifBlank { displayName }
        val author = if (json.has("author") && !json.isNull("author")) json.optString("author") else null
        val wordCount = json.optInt("word_count", 0)

        val headingsArr = json.optJSONArray("headings")
        val headings = buildList {
            if (headingsArr != null) {
                for (i in 0 until headingsArr.length()) {
                    val h = headingsArr.optJSONObject(i) ?: continue
                    add(
                        WordHeadingRef(
                            blockIndex = h.optInt("block_index", 0),
                            level = h.optInt("level", 1),
                            title = h.optString("title", "")
                        )
                    )
                }
            }
        }

        val blocksArr = json.optJSONArray("blocks")
        val blocks = buildList {
            if (blocksArr != null) {
                for (i in 0 until blocksArr.length()) {
                    val b = blocksArr.optJSONObject(i) ?: continue
                    when (b.optString("kind")) {
                        "p" -> {
                            val runsArr = b.optJSONArray("runs")
                            val runs = buildList {
                                if (runsArr != null) {
                                    for (r in 0 until runsArr.length()) {
                                        val ro = runsArr.optJSONObject(r) ?: continue
                                        add(
                                            WordRun(
                                                text = ro.optString("text", ""),
                                                bold = ro.optBoolean("bold", false),
                                                italic = ro.optBoolean("italic", false),
                                                underline = ro.optBoolean("underline", false),
                                                strikethrough = ro.optBoolean("strike", false),
                                                colorHex = if (ro.has("color") && !ro.isNull("color")) ro.optString("color") else null
                                            )
                                        )
                                    }
                                }
                            }
                            val align = when (b.optString("align", "start")) {
                                "center" -> TextAlignMode.CENTER
                                "end" -> TextAlignMode.END
                                "justify" -> TextAlignMode.JUSTIFY
                                else -> TextAlignMode.START
                            }
                            add(
                                WordBlock.Paragraph(
                                    runs = runs,
                                    headingLevel = b.optInt("heading", 0),
                                    alignment = align,
                                    isBullet = b.optBoolean("bullet", false),
                                    indentLevel = b.optInt("indent", 0)
                                )
                            )
                        }
                        "tbl" -> {
                            val rowsArr = b.optJSONArray("rows")
                            val rows = buildList {
                                if (rowsArr != null) {
                                    for (r in 0 until rowsArr.length()) {
                                        val rowArr = rowsArr.optJSONArray(r) ?: continue
                                        add(List(rowArr.length()) { c -> rowArr.optString(c, "") })
                                    }
                                }
                            }
                            if (rows.isNotEmpty()) add(WordBlock.Table(rows))
                        }
                    }
                }
            }
        }

        return ParsedWordDocument(title, author, blocks, headings, wordCount, supportsPrintLayout = isDocx)
    }

    private fun parseJvmFallback(file: File, displayName: String, isDocx: Boolean): ParsedWordDocument {
        if (!isDocx) {
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
            val blocks = raw.lines().filter { it.isNotBlank() }.map { WordBlock.Paragraph(listOf(WordRun(it))) }
            return ParsedWordDocument(displayName, null, blocks, emptyList(), raw.split(Regex("\\s+")).count { it.isNotBlank() }, false)
        }
        ZipFile(file).use { zip ->
            val docEntry = zip.getEntry("word/document.xml") ?: error("Missing word/document.xml")
            val blocks = mutableListOf<WordBlock>()
            zip.getInputStream(docEntry).use { parseDocXmlFallback(it, blocks) }
            val headings = blocks.mapIndexedNotNull { idx, b ->
                if (b is WordBlock.Paragraph && b.headingLevel in 1..6) WordHeadingRef(idx, b.headingLevel, b.plainText.trim()) else null
            }
            val words = blocks.sumOf { b ->
                when (b) {
                    is WordBlock.Paragraph -> b.plainText.split(Regex("\\s+")).count { it.isNotBlank() }
                    is WordBlock.Table -> b.rows.sumOf { row -> row.sumOf { it.split(Regex("\\s+")).count { w -> w.isNotBlank() } } }
                    else -> 0
                }
            }
            return ParsedWordDocument(displayName, null, blocks, headings, words, supportsPrintLayout = true)
        }
    }

    private fun parseDocXmlFallback(stream: InputStream, out: MutableList<WordBlock>) {
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser().apply { setInput(stream, "UTF-8") }
        var event = parser.eventType
        var inTbl = false
        var tblRows = mutableListOf<List<String>>()
        var curRow = mutableListOf<String>()
        var inTc = false
        val tcSb = StringBuilder()
        var inP = false
        val runs = mutableListOf<WordRun>()
        var heading = 0
        var bold = false
        var inR = false

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "tbl" -> { inTbl = true; tblRows = mutableListOf() }
                    "tr" -> if (inTbl) curRow = mutableListOf()
                    "tc" -> if (inTbl) { inTc = true; tcSb.setLength(0) }
                    "p" -> if (!inTbl) { inP = true; runs.clear(); heading = 0 }
                    "pStyle" -> if (inP) {
                        val v = attr(parser, "val").orEmpty().lowercase(Locale.ROOT)
                        if (v.startsWith("heading")) heading = v.removePrefix("heading").trim().toIntOrNull() ?: 0
                    }
                    "r" -> if (inP) { inR = true; bold = false }
                    "b" -> if (inR) bold = true
                    "t" -> {
                        val txt = parser.nextText()
                        if (inTc) tcSb.append(txt) else if (inP && inR) runs.add(WordRun(txt, bold = bold))
                    }
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "r" -> inR = false
                    "p" -> if (inP) { inP = false; if (runs.isNotEmpty()) out.add(WordBlock.Paragraph(runs.toList(), headingLevel = heading)) }
                    "tc" -> if (inTc) { inTc = false; curRow.add(tcSb.toString().trim()) }
                    "tr" -> if (inTbl && curRow.isNotEmpty()) tblRows.add(curRow)
                    "tbl" -> if (inTbl) { inTbl = false; if (tblRows.isNotEmpty()) out.add(WordBlock.Table(tblRows)) }
                }
            }
            event = parser.next()
        }
    }

    private fun isZipFile(file: File): Boolean = runCatching {
        file.inputStream().use { val sig = ByteArray(4); it.read(sig) == 4 && sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte() }
    }.getOrDefault(false)

    private fun attr(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) if (parser.getAttributeName(i) == localName) return parser.getAttributeValue(i)
        return null
    }
}

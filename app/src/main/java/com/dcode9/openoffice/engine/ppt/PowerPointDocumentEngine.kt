package com.dcode9.openoffice.engine.ppt

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

data class SlideTextParagraph(
    val text: String,
    val isBold: Boolean = false,
    val fontSizeSp: Float = 16f,
    val colorHex: String? = null,
    val indentLevel: Int = 0
)

sealed interface SlideElement {
    val xFraction: Float
    val yFraction: Float
    val wFraction: Float
    val hFraction: Float

    data class TextBox(
        override val xFraction: Float,
        override val yFraction: Float,
        override val wFraction: Float,
        override val hFraction: Float,
        val isTitle: Boolean,
        val paragraphs: List<SlideTextParagraph>
    ) : SlideElement

    data class ImageBox(
        override val xFraction: Float,
        override val yFraction: Float,
        override val wFraction: Float,
        override val hFraction: Float,
        val bitmap: Bitmap
    ) : SlideElement

    data class TableBox(
        override val xFraction: Float,
        override val yFraction: Float,
        override val wFraction: Float,
        override val hFraction: Float,
        val rows: List<List<String>>
    ) : SlideElement
}

data class ParsedSlide(
    val number: Int,
    val backgroundHex: String?,
    val elements: List<SlideElement>,
    val speakerNotes: String?
) {
    val titlePreview: String
        get() = elements.filterIsInstance<SlideElement.TextBox>()
            .firstOrNull { it.isTitle }
            ?.paragraphs?.firstOrNull()?.text
            ?: elements.filterIsInstance<SlideElement.TextBox>()
                .firstOrNull()?.paragraphs?.firstOrNull()?.text
            ?: "Slide $number"
}

data class ParsedPresentation(
    val title: String,
    val aspectRatio: Float, // e.g., 16/9 = 1.777f
    val slides: List<ParsedSlide>
)

/**
 * High-performance streaming PowerPoint (.pptx & legacy .ppt) parser.
 * Preserves slide aspect ratios, proportional element positioning, images, tables, and speaker notes.
 */
object PowerPointDocumentEngine {

    private const val DEFAULT_SLIDE_CX = 12192000L // 16:9 widescreen in EMUs
    private const val DEFAULT_SLIDE_CY = 6858000L

    suspend fun parse(file: File, displayName: String): ParsedPresentation = withContext(Dispatchers.IO) {
        if (isZipFile(file)) {
            parsePptx(file, displayName)
        } else {
            parseLegacyPptFallback(file, displayName)
        }
    }

    internal fun parsePptx(file: File, displayName: String): ParsedPresentation {
        ZipFile(file).use { zip ->
            val presRels = parseRelationships(zip, "ppt/_rels/presentation.xml.rels")
            val (slideCx, slideCy, slidePaths) = parsePresentationXml(zip, presRels)
            val aspectRatio = (slideCx.toFloat() / slideCy.coerceAtLeast(1L).toFloat()).coerceIn(1.0f, 2.4f)

            val orderedPaths = slidePaths.ifEmpty {
                zip.entries().asSequence()
                    .map { it.name }
                    .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
                    .sortedBy { it.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: 9999 }
                    .toList()
            }

            val slides = orderedPaths.mapIndexed { idx, slidePath ->
                parseSlide(zip, slidePath, idx + 1, slideCx, slideCy)
            }

            return ParsedPresentation(
                title = displayName,
                aspectRatio = aspectRatio,
                slides = slides
            )
        }
    }

    private fun parsePresentationXml(zip: ZipFile, rels: Map<String, String>): Triple<Long, Long, List<String>> {
        val entry = zip.getEntry("ppt/presentation.xml")
            ?: return Triple(DEFAULT_SLIDE_CX, DEFAULT_SLIDE_CY, emptyList())

        var cx = DEFAULT_SLIDE_CX
        var cy = DEFAULT_SLIDE_CY
        val paths = mutableListOf<String>()

        zip.getInputStream(entry).use { stream ->
            val parser = createXmlParser(stream)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "sldSz" -> {
                            cx = attr(parser, "cx")?.toLongOrNull() ?: cx
                            cy = attr(parser, "cy")?.toLongOrNull() ?: cy
                        }
                        "sldId" -> {
                            val rId = attr(parser, "id")
                            val target = rId?.let { rels[it] }
                            if (target != null) {
                                val clean = target.removePrefix("/")
                                paths.add(if (clean.startsWith("ppt/")) clean else "ppt/$clean")
                            }
                        }
                    }
                }
                event = parser.next()
            }
        }
        return Triple(cx, cy, paths)
    }

    private fun parseSlide(
        zip: ZipFile,
        slidePath: String,
        slideNumber: Int,
        slideCx: Long,
        slideCy: Long
    ): ParsedSlide {
        val entry = zip.getEntry(slidePath)
            ?: return ParsedSlide(slideNumber, null, emptyList(), null)

        val fileName = slidePath.substringAfterLast('/')
        val slideRels = parseRelationships(zip, "ppt/slides/_rels/$fileName.rels")
        val notesTarget = slideRels.values.firstOrNull { it.contains("notesSlide", ignoreCase = true) }
        val notesText = notesTarget?.let { parseNotes(zip, resolveRelativePptPath("ppt/slides", it)) }

        var bgHex: String? = null
        val elements = mutableListOf<SlideElement>()

        zip.getInputStream(entry).use { stream ->
            val parser = createXmlParser(stream)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "bg" -> bgHex = parseBackgroundHex(parser)
                        "sp" -> parseShapeTextBox(parser, slideCx, slideCy)?.let { elements.add(it) }
                        "pic" -> parsePicture(parser, zip, slideRels, slideCx, slideCy)?.let { elements.add(it) }
                        "graphicFrame" -> parseGraphicTable(parser, slideCx, slideCy)?.let { elements.add(it) }
                    }
                }
                event = parser.next()
            }
        }

        return ParsedSlide(
            number = slideNumber,
            backgroundHex = bgHex,
            elements = elements,
            speakerNotes = notesText?.takeIf { it.isNotBlank() }
        )
    }

    private fun parseBackgroundHex(parser: XmlPullParser): String? {
        val startDepth = parser.depth
        var hex: String? = null
        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.name == "bg" && parser.depth == startDepth) &&
            event != XmlPullParser.END_DOCUMENT
        ) {
            if (event == XmlPullParser.START_TAG && parser.name == "srgbClr" && hex == null) {
                hex = attr(parser, "val")
            }
            event = parser.next()
        }
        return hex
    }

    private fun parseShapeTextBox(
        parser: XmlPullParser,
        slideCx: Long,
        slideCy: Long
    ): SlideElement.TextBox? {
        val startDepth = parser.depth
        var isTitle = false
        var x = 0f
        var y = 0f
        var w = 0f
        var h = 0f
        val paragraphs = mutableListOf<SlideTextParagraph>()

        var inParagraph = false
        var paraText = StringBuilder()
        var paraBold = false
        var paraSize = 18f
        var paraColor: String? = null
        var paraLevel = 0
        var inRPr = false

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.name == "sp" && parser.depth == startDepth) &&
            event != XmlPullParser.END_DOCUMENT
        ) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "ph" -> {
                            val type = attr(parser, "type").orEmpty()
                            if (type == "title" || type == "ctrTitle") isTitle = true
                        }
                        "off" -> {
                            x = (attr(parser, "x")?.toLongOrNull() ?: 0L).toFloat() / slideCx.toFloat()
                            y = (attr(parser, "y")?.toLongOrNull() ?: 0L).toFloat() / slideCy.toFloat()
                        }
                        "ext" -> {
                            w = (attr(parser, "cx")?.toLongOrNull() ?: 0L).toFloat() / slideCx.toFloat()
                            h = (attr(parser, "cy")?.toLongOrNull() ?: 0L).toFloat() / slideCy.toFloat()
                        }
                        "p" -> {
                            inParagraph = true
                            paraText = StringBuilder()
                            paraBold = isTitle
                            paraSize = if (isTitle) 24f else 15f
                            paraColor = null
                            paraLevel = 0
                        }
                        "pPr" -> if (inParagraph) {
                            paraLevel = attr(parser, "lvl")?.toIntOrNull() ?: 0
                        }
                        "rPr" -> if (inParagraph) {
                            inRPr = true
                            if (attr(parser, "b") == "1") paraBold = true
                            attr(parser, "sz")?.toFloatOrNull()?.let {
                                // hundredths of a point -> scaled sp
                                paraSize = (it / 100f * 0.72f).coerceIn(11f, 34f)
                            }
                        }
                        "srgbClr" -> if (inRPr && paraColor == null) {
                            paraColor = attr(parser, "val")
                        }
                        "t" -> if (inParagraph) {
                            paraText.append(parser.nextText())
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "rPr" -> inRPr = false
                        "p" -> if (inParagraph) {
                            inParagraph = false
                            val text = paraText.toString().trim()
                            if (text.isNotEmpty()) {
                                paragraphs.add(
                                    SlideTextParagraph(
                                        text = text,
                                        isBold = paraBold,
                                        fontSizeSp = paraSize,
                                        colorHex = paraColor,
                                        indentLevel = paraLevel
                                    )
                                )
                            }
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (paragraphs.isEmpty()) return null
        return SlideElement.TextBox(
            xFraction = x.coerceIn(0f, 0.95f),
            yFraction = y.coerceIn(0f, 0.95f),
            wFraction = w.coerceIn(0f, 1f),
            hFraction = h.coerceIn(0f, 1f),
            isTitle = isTitle,
            paragraphs = paragraphs
        )
    }

    private fun parsePicture(
        parser: XmlPullParser,
        zip: ZipFile,
        rels: Map<String, String>,
        slideCx: Long,
        slideCy: Long
    ): SlideElement.ImageBox? {
        val startDepth = parser.depth
        var embedId: String? = null
        var x = 0f
        var y = 0f
        var w = 0f
        var h = 0f

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.name == "pic" && parser.depth == startDepth) &&
            event != XmlPullParser.END_DOCUMENT
        ) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "blip" -> embedId = attr(parser, "embed")
                    "off" -> {
                        x = (attr(parser, "x")?.toLongOrNull() ?: 0L).toFloat() / slideCx.toFloat()
                        y = (attr(parser, "y")?.toLongOrNull() ?: 0L).toFloat() / slideCy.toFloat()
                    }
                    "ext" -> {
                        w = (attr(parser, "cx")?.toLongOrNull() ?: 0L).toFloat() / slideCx.toFloat()
                        h = (attr(parser, "cy")?.toLongOrNull() ?: 0L).toFloat() / slideCy.toFloat()
                    }
                }
            }
            event = parser.next()
        }

        val target = embedId?.let { rels[it] } ?: return null
        val path = resolveRelativePptPath("ppt/slides", target)
        val bmp = decodeZipBitmap(zip, path) ?: return null
        return SlideElement.ImageBox(
            xFraction = x.coerceIn(0f, 0.95f),
            yFraction = y.coerceIn(0f, 0.95f),
            wFraction = w.coerceIn(0.05f, 1f),
            hFraction = h.coerceIn(0.05f, 1f),
            bitmap = bmp
        )
    }

    private fun parseGraphicTable(
        parser: XmlPullParser,
        slideCx: Long,
        slideCy: Long
    ): SlideElement.TableBox? {
        val startDepth = parser.depth
        var x = 0.05f
        var y = 0.25f
        var w = 0.9f
        var h = 0.5f
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val cellText = StringBuilder()
        var inCell = false

        var event = parser.next()
        while (!(event == XmlPullParser.END_TAG && parser.name == "graphicFrame" && parser.depth == startDepth) &&
            event != XmlPullParser.END_DOCUMENT
        ) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "off" -> {
                            x = (attr(parser, "x")?.toLongOrNull() ?: 0L).toFloat() / slideCx.toFloat()
                            y = (attr(parser, "y")?.toLongOrNull() ?: 0L).toFloat() / slideCy.toFloat()
                        }
                        "ext" -> {
                            w = (attr(parser, "cx")?.toLongOrNull() ?: 0L).toFloat() / slideCx.toFloat()
                            h = (attr(parser, "cy")?.toLongOrNull() ?: 0L).toFloat() / slideCy.toFloat()
                        }
                        "tr" -> currentRow = mutableListOf()
                        "tc" -> {
                            inCell = true
                            cellText.setLength(0)
                        }
                        "t" -> if (inCell) cellText.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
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
        if (rows.isEmpty()) return null
        return SlideElement.TableBox(x, y, w, h, rows)
    }

    private fun parseNotes(zip: ZipFile, path: String): String? {
        val entry = zip.getEntry(path) ?: return null
        val sb = StringBuilder()
        runCatching {
            zip.getInputStream(entry).use { stream ->
                val parser = createXmlParser(stream)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "t") {
                        sb.append(parser.nextText()).append(' ')
                    } else if (event == XmlPullParser.END_TAG && parser.name == "p") {
                        sb.append('\n')
                    }
                    event = parser.next()
                }
            }
        }
        return sb.toString().trim()
    }

    private fun parseLegacyPptFallback(file: File, displayName: String): ParsedPresentation {
        val bytes = file.readBytes()
        val lines = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt() and 0xFF
            val ch = (hi shl 8) or lo
            if (ch in 32..126) {
                sb.append(ch.toChar())
            } else {
                if (sb.length >= 12) lines.add(sb.toString().trim())
                sb.setLength(0)
            }
            i += 2
        }
        val chunks = lines.distinct().chunked(5).ifEmpty {
            listOf(listOf("Legacy .ppt binary preview: convert to .pptx for full layout fidelity."))
        }
        val slides = chunks.mapIndexed { idx, items ->
            ParsedSlide(
                number = idx + 1,
                backgroundHex = "F8FAFC",
                elements = listOf(
                    SlideElement.TextBox(
                        xFraction = 0.06f,
                        yFraction = 0.1f,
                        wFraction = 0.88f,
                        hFraction = 0.8f,
                        isTitle = idx == 0,
                        paragraphs = items.map { SlideTextParagraph(it) }
                    )
                ),
                speakerNotes = null
            )
        }
        return ParsedPresentation(displayName, 16f / 9f, slides)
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

    private fun resolveRelativePptPath(baseDir: String, target: String): String {
        val parts = (baseDir.split("/") + target.split("/")).filter { it.isNotEmpty() && it != "." }
        val stack = ArrayDeque<String>()
        for (p in parts) {
            if (p == "..") {
                if (stack.isNotEmpty()) stack.removeLast()
            } else {
                stack.addLast(p)
            }
        }
        return stack.joinToString("/")
    }

    private fun decodeZipBitmap(zip: ZipFile, path: String): Bitmap? {
        val entry = zip.getEntry(path) ?: return null
        return runCatching {
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1280 || bounds.outHeight / sample > 1280) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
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

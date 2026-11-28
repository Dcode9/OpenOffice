package com.dcode9.openoffice.engine.excel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile
import kotlin.math.max

data class ExcelCell(
    val row: Int,
    val col: Int,
    val address: String,
    val displayValue: String,
    val formula: String? = null,
    val isNumeric: Boolean = false,
    val isHeaderRow: Boolean = false
)

data class ExcelSheetData(
    val name: String,
    val rowCount: Int,
    val colCount: Int,
    val cells: Map<Long, ExcelCell>,
    val columnWidthsChars: List<Int>
) {
    fun cellAt(row: Int, col: Int): ExcelCell? = cells[packCellKey(row, col)]
}

data class ExcelSheetMeta(
    val name: String,
    val zipPath: String
)

data class ParsedExcelWorkbook(
    val file: File,
    val title: String,
    val sheetNames: List<String>,
    private val sheetMetas: List<ExcelSheetMeta>,
    private val sharedStrings: List<String>,
    private val preloadedSheets: Map<Int, ExcelSheetData> = emptyMap()
) {
    private val cache = preloadedSheets.toMutableMap()

    suspend fun loadSheet(index: Int): ExcelSheetData = withContext(Dispatchers.IO) {
        cache[index]?.let { return@withContext it }
        val meta = sheetMetas.getOrNull(index) ?: return@withContext ExcelSheetData("Empty", 0, 0, emptyMap(), emptyList())
        val parsed = ZipFile(file).use { zip ->
            ExcelDocumentEngine.parseWorksheet(zip, meta, sharedStrings)
        }
        cache[index] = parsed
        parsed
    }
}

fun packCellKey(row: Int, col: Int): Long = (row.toLong() shl 32) or (col.toLong() and 0xFFFFFFFFL)

fun columnIndexToLetters(colIndex: Int): String {
    var n = colIndex
    val sb = StringBuilder()
    while (n >= 0) {
        sb.append(('A'.code + (n % 26)).toChar())
        n = (n / 26) - 1
    }
    return sb.reverse().toString()
}

/**
 * Lazy-loading streaming Excel (.xlsx, .csv, .tsv, .xls) engine.
 * Parses sheet list immediately and loads individual worksheets on demand for instant startup.
 */
object ExcelDocumentEngine {

    suspend fun open(file: File, displayName: String): ParsedExcelWorkbook = withContext(Dispatchers.IO) {
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        when {
            ext == "csv" -> parseDelimited(file, displayName, ',')
            ext == "tsv" -> parseDelimited(file, displayName, '\t')
            ext == "xlsx" || isZipFile(file) -> openXlsx(file, displayName)
            else -> parseLegacyXlsFallback(file, displayName)
        }
    }

    internal fun openXlsx(file: File, displayName: String): ParsedExcelWorkbook {
        ZipFile(file).use { zip ->
            val rels = parseRelationships(zip, "xl/_rels/workbook.xml.rels")
            val sharedStrings = parseSharedStrings(zip)
            val sheetMetas = parseWorkbookSheets(zip, rels)

            // Preload first sheet immediately for instant display
            val firstSheet = sheetMetas.firstOrNull()?.let { parseWorksheet(zip, it, sharedStrings) }
            val preloaded = if (firstSheet != null) mapOf(0 to firstSheet) else emptyMap()

            return ParsedExcelWorkbook(
                file = file,
                title = displayName,
                sheetNames = sheetMetas.map { it.name }.ifEmpty { listOf("Sheet1") },
                sheetMetas = sheetMetas,
                sharedStrings = sharedStrings,
                preloadedSheets = preloaded
            )
        }
    }

    internal fun parseWorksheet(
        zip: ZipFile,
        meta: ExcelSheetMeta,
        sharedStrings: List<String>
    ): ExcelSheetData {
        val entry = zip.getEntry(meta.zipPath)
            ?: return ExcelSheetData(meta.name, 0, 0, emptyMap(), emptyList())

        val cells = HashMap<Long, ExcelCell>(512)
        val colWidths = HashMap<Int, Int>()
        var maxRow = 0
        var maxCol = 0

        zip.getInputStream(entry).use { stream ->
            val parser = createXmlParser(stream)
            var event = parser.eventType
            var currentRow = 0
            var currentCol = 0
            var currentAddr = ""
            var cellType = ""
            var rawVal: String? = null
            var formula: String? = null
            var inlineText: StringBuilder? = null
            var inCell = false

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name) {
                            "row" -> {
                                val r = attr(parser, "r")?.toIntOrNull()
                                currentRow = if (r != null) r - 1 else currentRow
                                currentCol = 0
                            }
                            "c" -> {
                                inCell = true
                                currentAddr = attr(parser, "r").orEmpty()
                                cellType = attr(parser, "t").orEmpty()
                                rawVal = null
                                formula = null
                                inlineText = null
                                if (currentAddr.isNotEmpty()) {
                                    val (parsedRow, parsedCol) = parseCellRef(currentAddr)
                                    if (parsedRow >= 0) currentRow = parsedRow
                                    if (parsedCol >= 0) currentCol = parsedCol
                                }
                            }
                            "v" -> if (inCell) rawVal = parser.nextText()
                            "f" -> if (inCell) formula = parser.nextText()
                            "is" -> if (inCell) inlineText = StringBuilder()
                            "t" -> if (inCell && inlineText != null) inlineText.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "c" && inCell) {
                            inCell = false
                            val (display, isNum) = resolveCellValue(cellType, rawVal, inlineText?.toString(), sharedStrings)
                            if (display.isNotEmpty() || formula != null) {
                                val addr = currentAddr.ifEmpty { "${columnIndexToLetters(currentCol)}${currentRow + 1}" }
                                cells[packCellKey(currentRow, currentCol)] = ExcelCell(
                                    row = currentRow,
                                    col = currentCol,
                                    address = addr,
                                    displayValue = display,
                                    formula = formula,
                                    isNumeric = isNum,
                                    isHeaderRow = currentRow == 0
                                )
                                maxRow = max(maxRow, currentRow + 1)
                                maxCol = max(maxCol, currentCol + 1)
                                val width = display.length.coerceIn(6, 28)
                                colWidths[currentCol] = max(colWidths[currentCol] ?: 8, width)
                            }
                            currentCol++
                        } else if (parser.name == "row") {
                            currentRow++
                        }
                    }
                }
                event = parser.next()
            }
        }

        val widthsList = List(maxCol) { col -> colWidths[col] ?: 10 }
        return ExcelSheetData(
            name = meta.name,
            rowCount = maxRow,
            colCount = maxCol,
            cells = cells,
            columnWidthsChars = widthsList
        )
    }

    private fun resolveCellValue(
        type: String,
        rawVal: String?,
        inlineText: String?,
        sharedStrings: List<String>
    ): Pair<String, Boolean> {
        return when (type) {
            "s" -> {
                val idx = rawVal?.toIntOrNull()
                val text = if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else rawVal.orEmpty()
                text to false
            }
            "inlineStr" -> inlineText.orEmpty() to false
            "str" -> rawVal.orEmpty() to false
            "b" -> (if (rawVal == "1") "TRUE" else "FALSE") to false
            "e" -> rawVal.orEmpty() to false
            else -> {
                val numStr = rawVal.orEmpty()
                val formatted = formatNumericString(numStr)
                formatted to (numStr.toDoubleOrNull() != null)
            }
        }
    }

    private fun formatNumericString(raw: String): String {
        val d = raw.toDoubleOrNull() ?: return raw
        return if (d == d.toLong().toDouble() && kotlin.math.abs(d) < 1e12) {
            d.toLong().toString()
        } else {
            String.format(Locale.US, "%.2f", d).trimEnd('0').trimEnd('.')
        }
    }

    private fun parseDelimited(file: File, displayName: String, delimiter: Char): ParsedExcelWorkbook {
        val cells = HashMap<Long, ExcelCell>()
        val colWidths = HashMap<Int, Int>()
        var rowIdx = 0
        var maxCol = 0

        file.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.take(5000).forEach { line ->
                val fields = splitCsvLine(line, delimiter)
                fields.forEachIndexed { colIdx, raw ->
                    val clean = raw.trim()
                    if (clean.isNotEmpty()) {
                        val isNum = clean.replace(",", "").toDoubleOrNull() != null
                        cells[packCellKey(rowIdx, colIdx)] = ExcelCell(
                            row = rowIdx,
                            col = colIdx,
                            address = "${columnIndexToLetters(colIdx)}${rowIdx + 1}",
                            displayValue = clean,
                            isNumeric = isNum,
                            isHeaderRow = rowIdx == 0
                        )
                        colWidths[colIdx] = max(colWidths[colIdx] ?: 8, clean.length.coerceIn(6, 28))
                    }
                }
                maxCol = max(maxCol, fields.size)
                rowIdx++
            }
        }

        val sheet = ExcelSheetData(
            name = displayName.substringBeforeLast('.'),
            rowCount = rowIdx,
            colCount = maxCol,
            cells = cells,
            columnWidthsChars = List(maxCol) { colWidths[it] ?: 10 }
        )
        return ParsedExcelWorkbook(
            file = file,
            title = displayName,
            sheetNames = listOf(sheet.name),
            sheetMetas = emptyList(),
            sharedStrings = emptyList(),
            preloadedSheets = mapOf(0 to sheet)
        )
    }

    private fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                c == delimiter && !inQuotes -> {
                    result.add(sb.toString())
                    sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        result.add(sb.toString())
        return result
    }

    private fun parseLegacyXlsFallback(file: File, displayName: String): ParsedExcelWorkbook {
        val bytes = file.readBytes()
        val strings = mutableListOf<String>()
        val current = StringBuilder()
        for (b in bytes) {
            val ch = b.toInt() and 0xFF
            if (ch in 32..126) {
                current.append(ch.toChar())
            } else {
                if (current.length >= 4) strings.add(current.toString().trim())
                current.setLength(0)
            }
        }
        val unique = strings.distinct().take(400)
        val cells = HashMap<Long, ExcelCell>()
        unique.forEachIndexed { idx, value ->
            cells[packCellKey(idx, 0)] = ExcelCell(idx, 0, "A${idx + 1}", value, isHeaderRow = idx == 0)
        }
        val sheet = ExcelSheetData(
            name = "Legacy Preview",
            rowCount = unique.size,
            colCount = 1,
            cells = cells,
            columnWidthsChars = listOf(28)
        )
        return ParsedExcelWorkbook(file, displayName, listOf(sheet.name), emptyList(), emptyList(), mapOf(0 to sheet))
    }

    private fun parseWorkbookSheets(zip: ZipFile, rels: Map<String, String>): List<ExcelSheetMeta> {
        val entry = zip.getEntry("xl/workbook.xml") ?: return emptyList()
        val metas = mutableListOf<ExcelSheetMeta>()
        zip.getInputStream(entry).use { stream ->
            val parser = createXmlParser(stream)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                    val name = attr(parser, "name") ?: "Sheet${metas.size + 1}"
                    val rId = attr(parser, "id")
                    val target = rId?.let { rels[it] }
                    if (target != null) {
                        val clean = target.removePrefix("/")
                        val path = if (clean.startsWith("xl/")) clean else "xl/$clean"
                        metas.add(ExcelSheetMeta(name, path))
                    }
                }
                event = parser.next()
            }
        }
        return metas
    }

    private fun parseSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val strings = mutableListOf<String>()
        zip.getInputStream(entry).use { stream ->
            val parser = createXmlParser(stream)
            var event = parser.eventType
            var inSi = false
            val sb = StringBuilder()
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name == "si") {
                            inSi = true
                            sb.setLength(0)
                        } else if (parser.name == "t" && inSi) {
                            sb.append(parser.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "si" && inSi) {
                            inSi = false
                            strings.add(sb.toString())
                        }
                    }
                }
                event = parser.next()
            }
        }
        return strings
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

    private fun parseCellRef(ref: String): Pair<Int, Int> {
        var col = 0
        var i = 0
        while (i < ref.length && ref[i].isLetter()) {
            col = col * 26 + (ref[i].uppercaseChar() - 'A' + 1)
            i++
        }
        val row = ref.substring(i).toIntOrNull()?.minus(1) ?: -1
        return row to (col - 1)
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

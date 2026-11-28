package com.dcode9.openoffice.engine.excel

import com.dcode9.openoffice.nativecore.RustCoreBridge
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
    val isHeaderRow: Boolean = false,
    val isBold: Boolean = false,
    val bgHex: String? = null,
    val fgHex: String? = null
)

data class ExcelMergeSpan(
    val r1: Int,
    val c1: Int,
    val r2: Int,
    val c2: Int
)

data class ExcelSheetData(
    val name: String,
    val rowCount: Int,
    val colCount: Int,
    val cells: Map<Long, ExcelCell>,
    val columnWidthsChars: List<Int>,
    val merges: List<ExcelMergeSpan> = emptyList(),
    val truncated: Boolean = false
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
    val engineLabel: String = "Rust calamine",
    private val useRustNative: Boolean = false,
    private val sheetMetas: List<ExcelSheetMeta> = emptyList(),
    private val sharedStrings: List<String> = emptyList(),
    private val preloadedSheets: Map<Int, ExcelSheetData> = emptyMap()
) {
    private val cache = preloadedSheets.toMutableMap()

    suspend fun loadSheet(index: Int): ExcelSheetData = withContext(Dispatchers.IO) {
        cache[index]?.let { return@withContext it }
        val parsed = if (useRustNative) {
            ExcelDocumentEngine.loadSheetViaRust(file, index)
        } else {
            val meta = sheetMetas.getOrNull(index)
            if (meta != null) {
                ZipFile(file).use { zip -> ExcelDocumentEngine.parseWorksheet(zip, meta, sharedStrings) }
            } else {
                ExcelSheetData("Empty", 0, 0, emptyMap(), emptyList())
            }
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
 * Primary engine: Rust `calamine` (XLSX/XLSM/XLSB/XLS/ODS) + `csv` + `styles.xml`/`mergeCells` via JNI.
 * Fallback engine: Streaming Kotlin XML parser used for host JVM unit tests.
 */
object ExcelDocumentEngine {

    suspend fun open(file: File, displayName: String): ParsedExcelWorkbook = withContext(Dispatchers.IO) {
        if (RustCoreBridge.isNativeLoaded) {
            val meta = RustCoreBridge.inspectExcel(file.absolutePath)
            if (meta != null) {
                val namesArr = meta.optJSONArray("sheet_names")
                val names = buildList {
                    if (namesArr != null) {
                        for (i in 0 until namesArr.length()) add(namesArr.optString(i, "Sheet${i + 1}"))
                    }
                }.ifEmpty { listOf("Sheet1") }
                val first = loadSheetViaRust(file, 0)
                return@withContext ParsedExcelWorkbook(
                    file = file,
                    title = displayName,
                    sheetNames = names,
                    engineLabel = "Rust calamine (${meta.optString("format", "XLSX")})",
                    useRustNative = true,
                    preloadedSheets = mapOf(0 to first)
                )
            }
        }
        openFallbackJvm(file, displayName)
    }

    internal suspend fun loadSheetViaRust(file: File, index: Int): ExcelSheetData {
        val json = RustCoreBridge.loadExcelSheet(file.absolutePath, index, 4000)
            ?: return ExcelSheetData("Empty", 0, 0, emptyMap(), emptyList())
        val name = json.optString("name", "Sheet${index + 1}")
        val rowCount = json.optInt("row_count", 0)
        val colCount = json.optInt("col_count", 0)
        val truncated = json.optBoolean("truncated", false)

        val widthsArr = json.optJSONArray("col_widths")
        val widths = List(colCount) { idx -> widthsArr?.optInt(idx, 10) ?: 10 }

        val cellsArr = json.optJSONArray("cells")
        val cells = HashMap<Long, ExcelCell>(cellsArr?.length() ?: 64)
        if (cellsArr != null) {
            for (i in 0 until cellsArr.length()) {
                val cObj = cellsArr.optJSONObject(i) ?: continue
                val r = cObj.optInt("r", 0)
                val c = cObj.optInt("c", 0)
                val v = cObj.optString("v", "")
                val f = if (cObj.has("f") && !cObj.isNull("f")) cObj.optString("f") else null
                val num = cObj.optBoolean("num", false)
                val bold = cObj.optBoolean("b", false)
                val bg = if (cObj.has("bg") && !cObj.isNull("bg")) cObj.optString("bg") else null
                val fg = if (cObj.has("fg") && !cObj.isNull("fg")) cObj.optString("fg") else null
                cells[packCellKey(r, c)] = ExcelCell(
                    row = r,
                    col = c,
                    address = "${columnIndexToLetters(c)}${r + 1}",
                    displayValue = v,
                    formula = f,
                    isNumeric = num,
                    isHeaderRow = r == 0,
                    isBold = bold || r == 0,
                    bgHex = bg,
                    fgHex = fg
                )
            }
        }

        val mergesArr = json.optJSONArray("merges")
        val merges = buildList {
            if (mergesArr != null) {
                for (i in 0 until mergesArr.length()) {
                    val m = mergesArr.optJSONObject(i) ?: continue
                    add(
                        ExcelMergeSpan(
                            r1 = m.optInt("r1", 0),
                            c1 = m.optInt("c1", 0),
                            r2 = m.optInt("r2", 0),
                            c2 = m.optInt("c2", 0)
                        )
                    )
                }
            }
        }

        return ExcelSheetData(name, rowCount, colCount, cells, widths, merges, truncated)
    }

    private fun openFallbackJvm(file: File, displayName: String): ParsedExcelWorkbook {
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext == "csv" -> parseDelimited(file, displayName, ',')
            ext == "tsv" -> parseDelimited(file, displayName, '\t')
            else -> openXlsxJvm(file, displayName)
        }
    }

    private fun openXlsxJvm(file: File, displayName: String): ParsedExcelWorkbook {
        ZipFile(file).use { zip ->
            val rels = parseRelationships(zip, "xl/_rels/workbook.xml.rels")
            val sharedStrings = parseSharedStrings(zip)
            val sheetMetas = parseWorkbookSheets(zip, rels)
            val firstSheet = sheetMetas.firstOrNull()?.let { parseWorksheet(zip, it, sharedStrings) }
            val preloaded = if (firstSheet != null) mapOf(0 to firstSheet) else emptyMap()
            return ParsedExcelWorkbook(
                file = file,
                title = displayName,
                sheetNames = sheetMetas.map { it.name }.ifEmpty { listOf("Sheet1") },
                engineLabel = "JVM OOXML",
                useRustNative = false,
                sheetMetas = sheetMetas,
                sharedStrings = sharedStrings,
                preloadedSheets = preloaded
            )
        }
    }

    internal fun parseWorksheet(zip: ZipFile, meta: ExcelSheetMeta, sharedStrings: List<String>): ExcelSheetData {
        val entry = zip.getEntry(meta.zipPath) ?: return ExcelSheetData(meta.name, 0, 0, emptyMap(), emptyList())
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
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "row" -> {
                            currentRow = attr(parser, "r")?.toIntOrNull()?.minus(1) ?: currentRow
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
                                val (pr, pc) = parseCellRef(currentAddr)
                                if (pr >= 0) currentRow = pr
                                if (pc >= 0) currentCol = pc
                            }
                        }
                        "v" -> if (inCell) rawVal = parser.nextText()
                        "f" -> if (inCell) formula = parser.nextText()
                        "is" -> if (inCell) inlineText = StringBuilder()
                        "t" -> if (inCell && inlineText != null) inlineText.append(parser.nextText())
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "c" && inCell) {
                        inCell = false
                        val display = when (cellType) {
                            "s" -> rawVal?.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: rawVal.orEmpty()
                            "inlineStr" -> inlineText?.toString().orEmpty()
                            else -> rawVal.orEmpty()
                        }
                        if (display.isNotEmpty() || formula != null) {
                            val addr = currentAddr.ifEmpty { "${columnIndexToLetters(currentCol)}${currentRow + 1}" }
                            cells[packCellKey(currentRow, currentCol)] = ExcelCell(
                                row = currentRow,
                                col = currentCol,
                                address = addr,
                                displayValue = display,
                                formula = formula,
                                isNumeric = cellType.isEmpty() && display.toDoubleOrNull() != null,
                                isHeaderRow = currentRow == 0,
                                isBold = currentRow == 0
                            )
                            maxRow = max(maxRow, currentRow + 1)
                            maxCol = max(maxCol, currentCol + 1)
                            colWidths[currentCol] = max(colWidths[currentCol] ?: 8, display.length.coerceIn(6, 28))
                        }
                        currentCol++
                    } else if (parser.name == "row") {
                        currentRow++
                    }
                }
                event = parser.next()
            }
        }
        return ExcelSheetData(meta.name, maxRow, maxCol, cells, List(maxCol) { colWidths[it] ?: 10 })
    }

    private fun parseDelimited(file: File, displayName: String, delimiter: Char): ParsedExcelWorkbook {
        val cells = HashMap<Long, ExcelCell>()
        val colWidths = HashMap<Int, Int>()
        var rowIdx = 0
        var maxCol = 0
        file.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.take(4000).forEach { line ->
                val parts = line.split(delimiter)
                parts.forEachIndexed { colIdx, raw ->
                    val clean = raw.trim().trim('"')
                    if (clean.isNotEmpty()) {
                        cells[packCellKey(rowIdx, colIdx)] = ExcelCell(
                            rowIdx, colIdx, "${columnIndexToLetters(colIdx)}${rowIdx + 1}", clean,
                            isNumeric = clean.toDoubleOrNull() != null, isHeaderRow = rowIdx == 0, isBold = rowIdx == 0
                        )
                        colWidths[colIdx] = max(colWidths[colIdx] ?: 8, clean.length.coerceIn(6, 28))
                    }
                }
                maxCol = max(maxCol, parts.size)
                rowIdx++
            }
        }
        val sheet = ExcelSheetData(displayName.substringBeforeLast('.'), rowIdx, maxCol, cells, List(maxCol) { colWidths[it] ?: 10 })
        return ParsedExcelWorkbook(file, displayName, listOf(sheet.name), "CSV", false, preloadedSheets = mapOf(0 to sheet))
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
                    val target = attr(parser, "id")?.let { rels[it] }
                    if (target != null) {
                        val clean = target.removePrefix("/")
                        metas.add(ExcelSheetMeta(name, if (clean.startsWith("xl/")) clean else "xl/$clean"))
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
                    XmlPullParser.START_TAG -> if (parser.name == "si") { inSi = true; sb.setLength(0) } else if (parser.name == "t" && inSi) sb.append(parser.nextText())
                    XmlPullParser.END_TAG -> if (parser.name == "si" && inSi) { inSi = false; strings.add(sb.toString()) }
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
                    val id = attr(parser, "Id"); val target = attr(parser, "Target")
                    if (id != null && target != null) map[id] = target
                }
                event = parser.next()
            }
        }
        return map
    }

    private fun parseCellRef(ref: String): Pair<Int, Int> {
        var col = 0; var i = 0
        while (i < ref.length && ref[i].isLetter()) { col = col * 26 + (ref[i].uppercaseChar() - 'A' + 1); i++ }
        return (ref.substring(i).toIntOrNull()?.minus(1) ?: -1) to (col - 1)
    }

    private fun createXmlParser(stream: InputStream): XmlPullParser =
        XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser().apply { setInput(stream, "UTF-8") }

    private fun attr(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) if (parser.getAttributeName(i) == localName) return parser.getAttributeValue(i)
        return null
    }
}

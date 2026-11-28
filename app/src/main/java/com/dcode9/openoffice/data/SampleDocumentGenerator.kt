package com.dcode9.openoffice.data

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates real, standards-compliant PDF, DOCX, XLSX, and PPTX sample files
 * inside cache/samples so users can immediately test all 4 native viewers.
 */
object SampleDocumentGenerator {

    suspend fun generateAllSamples(context: Context): List<DocumentRecord> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "samples").apply { mkdirs() }
        val files = listOf(
            createSamplePdf(File(dir, "OpenOffice_Quick_Guide.pdf")) to DocumentType.PDF,
            createSampleDocx(File(dir, "Product_Specification.docx")) to DocumentType.WORD,
            createSampleXlsx(File(dir, "Q4_Financial_Model.xlsx")) to DocumentType.EXCEL,
            createSamplePptx(File(dir, "OpenOffice_Launch_Deck.pptx")) to DocumentType.POWERPOINT
        )

        files.map { (file, type) ->
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            DocumentRecord(
                uriString = uri.toString(),
                displayName = file.name,
                type = type,
                sizeBytes = file.length(),
                lastOpenedMillis = System.currentTimeMillis(),
                mimeType = type.mimeTypes.first()
            )
        }
    }

    private fun createSamplePdf(outFile: File): File {
        val pdf = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842

        // Page 1
        val p1 = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
        val c1 = p1.canvas
        val bgPaint = Paint().apply { color = Color.parseColor("#ECFDF5") }
        c1.drawRect(0f, 0f, pageWidth.toFloat(), 170f, bgPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#065F46")
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#047857")
            textSize = 14f
        }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111827")
            textSize = 17f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#374151")
            textSize = 12.5f
        }

        c1.drawText("OpenOffice for Android", 44f, 78f, titlePaint)
        c1.drawText("All-in-One Native Document Suite • Material 3 Expressive", 44f, 110f, subtitlePaint)
        c1.drawText("Sample PDF • Page 1 of 2", 44f, 140f, bodyPaint)

        var y = 220f
        c1.drawText("Engineered for Speed & Efficiency", 44f, y, headingPaint)
        y += 28f
        val bullets = listOf(
            "• Native Android PdfRenderer with LRU bitmap caching & smooth 4x pinch zoom",
            "• Zero-bloat streaming OOXML parsers for Word (.docx), Excel (.xlsx), and Slides (.pptx)",
            "• Material 3 Expressive spring physics, dynamic color, and floating pill toolbars",
            "• Offline-first & private: documents never leave your device"
        )
        bullets.forEach { line ->
            c1.drawText(line, 44f, y, bodyPaint)
            y += 24f
        }

        y += 24f
        c1.drawText("Try Gestures & Controls", 44f, y, headingPaint)
        y += 28f
        c1.drawText("Pinch or double-tap anywhere on this page to zoom in smoothly.", 44f, y, bodyPaint)
        y += 22f
        c1.drawText("Use the floating toolbar below to toggle Night Invert or jump between pages.", 44f, y, bodyPaint)
        pdf.finishPage(p1)

        // Page 2
        val p2 = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 2).create())
        val c2 = p2.canvas
        c2.drawText("Supported Formats Overview", 44f, 80f, titlePaint)
        c2.drawText("Page 2 of 2", 44f, 112f, subtitlePaint)
        val rows = listOf(
            "PDF (.pdf) — Hardware-accelerated native rendering with LRU memory safety",
            "Word (.docx / .doc) — Headings, styled text, tables, lists, images & search",
            "Excel (.xlsx / .xls / .csv) — Multi-sheet tabs, sticky headers & formula bar",
            "PowerPoint (.pptx / .ppt) — Aspect-ratio slides, speaker notes & presenter mode"
        )
        var y2 = 175f
        rows.forEach { line ->
            c2.drawText(line, 44f, y2, bodyPaint)
            y2 += 30f
        }
        pdf.finishPage(p2)

        FileOutputStream(outFile).use { pdf.writeTo(it) }
        pdf.close()
        return outFile
    }

    private fun createSampleDocx(outFile: File): File {
        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
              <w:body>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading1"/></w:pPr>
                  <w:r><w:t>OpenOffice Mobile Architecture</w:t></w:r>
                </w:p>
                <w:p>
                  <w:r><w:t>Welcome to the native </w:t></w:r>
                  <w:r><w:rPr><w:b/><w:color w:val="059669"/></w:rPr><w:t>OpenOffice Android Viewer</w:t></w:r>
                  <w:r><w:t>. This sample </w:t></w:r>
                  <w:r><w:rPr><w:i/></w:rPr><w:t>.docx</w:t></w:r>
                  <w:r><w:t> document demonstrates rich typography, headings, bullet lists, and structured tables parsed directly with a streaming XML engine.</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading2"/></w:pPr>
                  <w:r><w:t>Core Performance Principles</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>Streaming OOXML Parsing: </w:t></w:r>
                  <w:r><w:t>Reads ZIP entries incrementally without inflating giant DOM trees in memory.</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>Material 3 Expressive: </w:t></w:r>
                  <w:r><w:t>Spring-driven motion, dynamic color, and responsive floating toolbars.</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:numPr><w:ilvl w:val="0"/><w:numId w:val="1"/></w:numPr></w:pPr>
                  <w:r><w:rPr><w:b/></w:rPr><w:t>Instant In-Document Search: </w:t></w:r>
                  <w:r><w:t>Try tapping the Search button in the floating toolbar and searching for "Expressive".</w:t></w:r>
                </w:p>
                <w:p>
                  <w:pPr><w:pStyle w:val="Heading2"/></w:pPr>
                  <w:r><w:t>Format Benchmarks</w:t></w:r>
                </w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Format</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Engine</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Key Feature</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>PDF</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Native PdfRenderer</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>LRU Cache + 4x Zoom</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>Word</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Streaming XmlPullParser</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Rich Text + Tables + TOC</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>Excel</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Lazy Sheet Loader</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>2D Grid + Formula Bar</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>PowerPoint</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Canvas + Pager Engine</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>Speaker Notes + Presenter</w:t></w:r></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()

        writeZip(
            outFile,
            mapOf(
                "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""",
                "word/document.xml" to documentXml
            )
        )
        return outFile
    }

    private fun createSampleXlsx(outFile: File): File {
        val workbookXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <sheets>
                <sheet name="Revenue Q4" sheetId="1" r:id="rId1"/>
                <sheet name="Regional Split" sheetId="2" r:id="rId2"/>
              </sheets>
            </workbook>
        """.trimIndent()

        val relsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
              <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
            </Relationships>
        """.trimIndent()

        val sharedStrings = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="14" uniqueCount="14">
              <si><t>Product Line</t></si>
              <si><t>Oct ($)</t></si>
              <si><t>Nov ($)</t></si>
              <si><t>Dec ($)</t></si>
              <si><t>Q4 Total</t></si>
              <si><t>OpenOffice Mobile</t></si>
              <si><t>Cloud Sync Pro</t></si>
              <si><t>Enterprise Suite</t></si>
              <si><t>Grand Total</t></si>
              <si><t>Region</t></si>
              <si><t>Active Users</t></si>
              <si><t>Growth %</t></si>
              <si><t>Asia-Pacific</t></si>
              <si><t>North America</t></si>
            </sst>
        """.trimIndent()

        val sheet1 = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="s"><v>2</v></c><c r="D1" t="s"><v>3</v></c><c r="E1" t="s"><v>4</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>5</v></c><c r="B2"><v>42500</v></c><c r="C2"><v>48900</v></c><c r="D2"><v>56200</v></c><c r="E2"><f>SUM(B2:D2)</f><v>147600</v></c>
                </row>
                <row r="3">
                  <c r="A3" t="s"><v>6</v></c><c r="B3"><v>28400</v></c><c r="C3"><v>31200</v></c><c r="D3"><v>35800</v></c><c r="E3"><f>SUM(B3:D3)</f><v>95400</v></c>
                </row>
                <row r="4">
                  <c r="A4" t="s"><v>7</v></c><c r="B4"><v>64000</v></c><c r="C4"><v>67500</v></c><c r="D4"><v>74200</v></c><c r="E4"><f>SUM(B4:D4)</f><v>205700</v></c>
                </row>
                <row r="5">
                  <c r="A5" t="s"><v>8</v></c><c r="B5"><f>SUM(B2:B4)</f><v>134900</v></c><c r="C5"><f>SUM(C2:C4)</f><v>147600</v></c><c r="D5"><f>SUM(D2:D4)</f><v>166200</v></c><c r="E5"><f>SUM(E2:E4)</f><v>448700</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        val sheet2 = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
              <sheetData>
                <row r="1">
                  <c r="A1" t="s"><v>9</v></c><c r="B1" t="s"><v>10</v></c><c r="C1" t="s"><v>11</v></c>
                </row>
                <row r="2">
                  <c r="A2" t="s"><v>12</v></c><c r="B2"><v>184200</v></c><c r="C2"><v>28.4</v></c>
                </row>
                <row r="3">
                  <c r="A3" t="s"><v>13</v></c><c r="B3"><v>142900</v></c><c r="C3"><v>19.7</v></c>
                </row>
              </sheetData>
            </worksheet>
        """.trimIndent()

        writeZip(
            outFile,
            mapOf(
                "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="xml" ContentType="application/xml"/><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/></Types>""",
                "xl/workbook.xml" to workbookXml,
                "xl/_rels/workbook.xml.rels" to relsXml,
                "xl/sharedStrings.xml" to sharedStrings,
                "xl/worksheets/sheet1.xml" to sheet1,
                "xl/worksheets/sheet2.xml" to sheet2
            )
        )
        return outFile
    }

    private fun createSamplePptx(outFile: File): File {
        val presentationXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <p:sldIdLst>
                <p:sldId id="256" r:id="rId1"/>
                <p:sldId id="257" r:id="rId2"/>
                <p:sldId id="258" r:id="rId3"/>
              </p:sldIdLst>
              <p:sldSz cx="12192000" cy="6858000" type="screen16x9"/>
            </p:presentation>
        """.trimIndent()

        val presRels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide1.xml"/>
              <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide2.xml"/>
              <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide3.xml"/>
            </Relationships>
        """.trimIndent()

        fun buildSlide(bgHex: String, title: String, bullets: List<String>, textHex: String = "111827"): String {
            val bulletParas = bullets.joinToString("\n") { b ->
                """<a:p><a:pPr lvl="0"/><a:r><a:rPr lang="en-US" sz="2000"><a:solidFill><a:srgbClr val="$textHex"/></a:solidFill></a:rPr><a:t>$b</a:t></a:r></a:p>"""
            }
            return """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                  <p:cSld>
                    <p:bg><p:bgPr><a:solidFill><a:srgbClr val="$bgHex"/></a:solidFill></p:bgPr></p:bg>
                    <p:spTree>
                      <p:sp>
                        <p:nvSpPr><p:cNvPr id="2" name="Title 1"/><p:cNvSpPr/><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                        <p:spPr><a:xfrm><a:off x="685800" y="685800"/><a:ext cx="10820400" cy="1371600"/></a:xfrm></p:spPr>
                        <p:txBody>
                          <a:p><a:r><a:rPr lang="en-US" sz="3600" b="1"><a:solidFill><a:srgbClr val="$textHex"/></a:solidFill></a:rPr><a:t>$title</a:t></a:r></a:p>
                        </p:txBody>
                      </p:sp>
                      <p:sp>
                        <p:nvSpPr><p:cNvPr id="3" name="Body 1"/><p:cNvSpPr/><p:nvPr><p:ph type="body"/></p:nvPr></p:nvSpPr>
                        <p:spPr><a:xfrm><a:off x="685800" y="2286000"/><a:ext cx="10820400" cy="3886200"/></a:xfrm></p:spPr>
                        <p:txBody>$bulletParas</p:txBody>
                      </p:sp>
                    </p:spTree>
                  </p:cSld>
                </p:sld>
            """.trimIndent()
        }

        val notes1 = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:notes xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
              <p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Welcome everyone! OpenOffice brings Word, Excel, PowerPoint, and PDF into one fast, native Material 3 Expressive Android app.</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld>
            </p:notes>
        """.trimIndent()

        val slide1Rels = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/notesSlide" Target="../notesSlides/notesSlide1.xml"/>
            </Relationships>
        """.trimIndent()

        writeZip(
            outFile,
            mapOf(
                "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="xml" ContentType="application/xml"/><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/></Types>""",
                "ppt/presentation.xml" to presentationXml,
                "ppt/_rels/presentation.xml.rels" to presRels,
                "ppt/slides/slide1.xml" to buildSlide(
                    bgHex = "064E3B",
                    title = "OpenOffice for Android",
                    bullets = listOf(
                        "One native app for PDF, Word, Excel, and PowerPoint",
                        "Built with Jetpack Compose & Material 3 Expressive",
                        "Swipe left or tap Presenter Mode to explore"
                    ),
                    textHex = "ECFDF5"
                ),
                "ppt/slides/_rels/slide1.xml.rels" to slide1Rels,
                "ppt/notesSlides/notesSlide1.xml" to notes1,
                "ppt/slides/slide2.xml" to buildSlide(
                    bgHex = "F8FAFC",
                    title = "Designed for Speed",
                    bullets = listOf(
                        "Zero-bloat streaming OOXML XML pull parser",
                        "Hardware-accelerated native Android PdfRenderer",
                        "Bounded LRU bitmap cache keeps memory low even on large files"
                    )
                ),
                "ppt/slides/slide3.xml" to buildSlide(
                    bgHex = "FFFBEB",
                    title = "Ready to Present",
                    bullets = listOf(
                        "Full 16:9 proportional slide layout & embedded images",
                        "Expandable Speaker Notes panel for every slide",
                        "Open any Office or PDF file directly from Downloads, WhatsApp, or Drive"
                    )
                )
            )
        )
        return outFile
    }

    private fun writeZip(outFile: File, entries: Map<String, String>) {
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            entries.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
    }
}

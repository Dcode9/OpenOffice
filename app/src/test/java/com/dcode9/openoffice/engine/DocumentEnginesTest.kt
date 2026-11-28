package com.dcode9.openoffice.engine

import com.dcode9.openoffice.data.DocumentType
import com.dcode9.openoffice.engine.excel.ExcelDocumentEngine
import com.dcode9.openoffice.engine.excel.columnIndexToLetters
import com.dcode9.openoffice.engine.ppt.PowerPointDocumentEngine
import com.dcode9.openoffice.engine.ppt.SlideElement
import com.dcode9.openoffice.engine.word.WordBlock
import com.dcode9.openoffice.engine.word.WordDocumentEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentEnginesTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun detectDocumentTypesCorrectly() {
        assertEquals(DocumentType.PDF, DocumentType.detect("report.pdf"))
        assertEquals(DocumentType.WORD, DocumentType.detect("spec.docx"))
        assertEquals(DocumentType.WORD, DocumentType.detect("legacy.doc"))
        assertEquals(DocumentType.EXCEL, DocumentType.detect("budget.xlsx"))
        assertEquals(DocumentType.EXCEL, DocumentType.detect("export.csv"))
        assertEquals(DocumentType.POWERPOINT, DocumentType.detect("deck.pptx"))
        assertEquals("A", columnIndexToLetters(0))
        assertEquals("Z", columnIndexToLetters(25))
        assertEquals("AA", columnIndexToLetters(26))
    }

    @Test
    fun parsesDocxHeadingsParagraphsAndTables() = runTest {
        val file = tempFolder.newFile("sample.docx")
        writeZip(
            file,
            mapOf(
                "word/document.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                      <w:body>
                        <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Hello OpenOffice</w:t></w:r></w:p>
                        <w:p><w:r><w:rPr><w:b/></w:rPr><w:t>Fast</w:t></w:r><w:r><w:t> viewer</w:t></w:r></w:p>
                        <w:tbl><w:tr><w:tc><w:p><w:r><w:t>Col A</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Col B</w:t></w:r></w:p></w:tc></w:tr></w:tbl>
                      </w:body>
                    </w:document>
                """.trimIndent()
            )
        )

        val parsed = WordDocumentEngine.parse(file, "sample.docx")
        assertEquals(1, parsed.headings.size)
        assertEquals("Hello OpenOffice", parsed.headings.first().title)
        assertTrue(parsed.blocks.any { it is WordBlock.Table })
        assertTrue(parsed.wordCount >= 6)
    }

    @Test
    fun parsesXlsxSharedStringsAndFormulas() = runTest {
        val file = tempFolder.newFile("budget.xlsx")
        writeZip(
            file,
            mapOf(
                "xl/workbook.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <sheets><sheet name="Summary" sheetId="1" r:id="rId1"/></sheets>
                    </workbook>
                """.trimIndent(),
                "xl/_rels/workbook.xml.rels" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="worksheets/sheet1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "xl/sharedStrings.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <si><t>Item</t></si>
                      <si><t>Total</t></si>
                    </sst>
                """.trimIndent(),
                "xl/worksheets/sheet1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                      <sheetData>
                        <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c></row>
                        <row r="2"><c r="A2" t="inlineStr"><is><t>Sales</t></is></c><c r="B2"><f>100+250</f><v>350</v></c></row>
                      </sheetData>
                    </worksheet>
                """.trimIndent()
            )
        )

        val wb = ExcelDocumentEngine.open(file, "budget.xlsx")
        assertEquals(listOf("Summary"), wb.sheetNames)
        val sheet = wb.loadSheet(0)
        assertEquals("Item", sheet.cellAt(0, 0)?.displayValue)
        assertEquals("350", sheet.cellAt(1, 1)?.displayValue)
        assertEquals("100+250", sheet.cellAt(1, 1)?.formula)
    }

    @Test
    fun parsesPptxSlidesAndSpeakerNotes() = runTest {
        val file = tempFolder.newFile("deck.pptx")
        writeZip(
            file,
            mapOf(
                "ppt/presentation.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                      <p:sldIdLst><p:sldId id="256" r:id="rId1"/></p:sldIdLst>
                      <p:sldSz cx="12192000" cy="6858000"/>
                    </p:presentation>
                """.trimIndent(),
                "ppt/_rels/presentation.xml.rels" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="slides/slide1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/slides/slide1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld>
                        <p:spTree>
                          <p:sp>
                            <p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>
                            <p:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="6000000" cy="1000000"/></a:xfrm></p:spPr>
                            <p:txBody><a:p><a:r><a:t>Keynote Slide</a:t></a:r></a:p></p:txBody>
                          </p:sp>
                        </p:spTree>
                      </p:cSld>
                    </p:sld>
                """.trimIndent(),
                "ppt/slides/_rels/slide1.xml.rels" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                      <Relationship Id="rId1" Target="../notesSlides/notesSlide1.xml"/>
                    </Relationships>
                """.trimIndent(),
                "ppt/notesSlides/notesSlide1.xml" to """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <p:notes xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
                      <p:cSld><p:spTree><p:sp><p:txBody><a:p><a:r><a:t>Speak slowly here.</a:t></a:r></a:p></p:txBody></p:sp></p:spTree></p:cSld>
                    </p:notes>
                """.trimIndent()
            )
        )

        val pres = PowerPointDocumentEngine.parse(file, "deck.pptx")
        assertEquals(1, pres.slides.size)
        val slide = pres.slides.first()
        assertEquals("Keynote Slide", slide.titlePreview)
        assertNotNull(slide.speakerNotes)
        assertTrue(slide.speakerNotes!!.contains("Speak slowly"))
        assertTrue(slide.elements.first() is SlideElement.TextBox)
    }

    private fun writeZip(file: File, entries: Map<String, String>) {
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
    }
}

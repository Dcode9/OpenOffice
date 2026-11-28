package com.dcode9.openoffice.engine.ppt

import com.dcode9.openoffice.nativecore.RustCoreBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

data class ParsedSlide(
    val number: Int,
    val titlePreview: String,
    val backgroundHex: String,
    val html: String,
    val speakerNotes: String?
)

data class ParsedPresentation(
    val title: String,
    val aspectRatio: Float,
    val slides: List<ParsedSlide>,
    val engineLabel: String = "Rust OOXML + HTML5"
)

/**
 * Primary engine: Rust `openoffice-core` resolving themes (`schemeClr`), slide masters,
 * positioned shapes, tables, embedded images, and speaker notes into responsive HTML5/SVG slides.
 */
object PowerPointDocumentEngine {

    suspend fun parse(file: File, displayName: String): ParsedPresentation = withContext(Dispatchers.IO) {
        if (RustCoreBridge.isNativeLoaded) {
            val json = RustCoreBridge.parsePptx(file.absolutePath)
            if (json != null) {
                val aspectRatio = json.optDouble("aspect_ratio", 16.0 / 9.0).toFloat().coerceIn(1f, 2.4f)
                val arr = json.optJSONArray("slides")
                val slides = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val s = arr.optJSONObject(i) ?: continue
                            add(
                                ParsedSlide(
                                    number = s.optInt("number", i + 1),
                                    titlePreview = s.optString("title", "Slide ${i + 1}"),
                                    backgroundHex = s.optString("bg_hex", "FFFFFF"),
                                    html = s.optString("html", ""),
                                    speakerNotes = if (s.has("notes") && !s.isNull("notes")) s.optString("notes") else null
                                )
                            )
                        }
                    }
                }
                return@withContext ParsedPresentation(displayName, aspectRatio, slides, "Rust OOXML + HTML5")
            }
        }
        parseJvmFallback(file, displayName)
    }

    private fun parseJvmFallback(file: File, displayName: String): ParsedPresentation {
        ZipFile(file).use { zip ->
            val slideEntries = zip.entries().asSequence()
                .map { it.name }
                .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
                .sortedBy { it.removePrefix("ppt/slides/slide").removeSuffix(".xml").toIntOrNull() ?: 999 }
                .toList()

            val slides = slideEntries.mapIndexed { idx, path ->
                val texts = extractTexts(zip.getInputStream(zip.getEntry(path)))
                val title = texts.firstOrNull() ?: "Slide ${idx + 1}"
                val notesPath = "ppt/notesSlides/notesSlide${idx + 1}.xml"
                val notes = zip.getEntry(notesPath)?.let { extractTexts(zip.getInputStream(it)).joinToString(" ").trim() }
                    ?.takeIf { it.isNotBlank() }
                val body = texts.joinToString("") { "<p>$it</p>" }
                val html = "<!doctype html><html><body style=\"font-family:sans-serif;padding:24px;\">$body</body></html>"
                ParsedSlide(idx + 1, title, "FFFFFF", html, notes)
            }
            return ParsedPresentation(displayName, 16f / 9f, slides, "JVM Fallback")
        }
    }

    private fun extractTexts(stream: InputStream): List<String> {
        val out = mutableListOf<String>()
        stream.use {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser().apply { setInput(it, "UTF-8") }
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "t") {
                    val t = parser.nextText().trim()
                    if (t.isNotEmpty()) out.add(t)
                }
                event = parser.next()
            }
        }
        return out
    }
}

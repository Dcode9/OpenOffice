package com.dcode9.openoffice.ui.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dcode9.openoffice.engine.word.ParsedWordDocument
import com.dcode9.openoffice.engine.word.TextAlignMode
import com.dcode9.openoffice.engine.word.WordBlock

enum class WordPaperMode(val label: String) {
    SYSTEM("System"),
    SEPIA("Sepia"),
    DARK("Night")
}

@Composable
fun WordViewerContent(
    document: ParsedWordDocument,
    fontScale: Float,
    paperMode: WordPaperMode,
    searchQuery: String,
    jumpToBlockIndex: Int?,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    LaunchedEffect(jumpToBlockIndex) {
        if (jumpToBlockIndex != null && jumpToBlockIndex in document.blocks.indices) {
            listState.animateScrollToItem(jumpToBlockIndex)
        }
    }

    val progress by remember {
        derivedStateOf {
            if (document.blocks.size <= 1) 1f
            else (listState.firstVisibleItemIndex + 1).toFloat() / document.blocks.size.toFloat()
        }
    }

    val paperBg = when (paperMode) {
        WordPaperMode.SYSTEM -> MaterialTheme.colorScheme.surfaceContainerLowest
        WordPaperMode.SEPIA -> Color(0xFFFBF5E6)
        WordPaperMode.DARK -> Color(0xFF111514)
    }
    val paperText = when (paperMode) {
        WordPaperMode.SYSTEM -> MaterialTheme.colorScheme.onSurface
        WordPaperMode.SEPIA -> Color(0xFF3E2F1C)
        WordPaperMode.DARK -> Color(0xFFE5ECE9)
    }

    Column(modifier = modifier.fillMaxSize()) {
        LinearWavyProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        SelectionContainer {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .background(paperBg),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(document.blocks) { _, block ->
                    when (block) {
                        is WordBlock.Paragraph -> WordParagraphView(
                            block = block,
                            fontScale = fontScale,
                            defaultTextColor = paperText,
                            searchQuery = searchQuery
                        )
                        is WordBlock.Table -> WordTableView(
                            table = block,
                            fontScale = fontScale,
                            textColor = paperText
                        )
                        is WordBlock.EmbeddedImage -> {
                            Image(
                                bitmap = block.bitmap.asImageBitmap(),
                                contentDescription = block.description.ifBlank { "Embedded document image" },
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .clip(RoundedCornerShape(14.dp))
                            )
                        }
                        WordBlock.Divider -> {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = paperText.copy(alpha = 0.16f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WordParagraphView(
    block: WordBlock.Paragraph,
    fontScale: Float,
    defaultTextColor: Color,
    searchQuery: String
) {
    val baseSize = when (block.headingLevel) {
        1 -> 26f
        2 -> 21f
        3 -> 18f
        4 -> 16.5f
        else -> 15.5f
    } * fontScale

    val isHeading = block.headingLevel in 1..6
    val primaryColor = MaterialTheme.colorScheme.primary
    val highlightMatchBg = Color(0xFFFDE047)

    val annotated = remember(block, fontScale, defaultTextColor, searchQuery) {
        buildAnnotatedString {
            if (block.isBullet) {
                append("•  ")
            }
            block.runs.forEach { run ->
                val start = length
                append(run.text)
                val end = length
                val parsedColor = run.colorHex?.let { parseHexColorOrNull(it) }
                val parsedBg = run.highlightHex?.let { parseHexColorOrNull(it) }
                val decorations = buildList {
                    if (run.underline || run.linkUrl != null) add(TextDecoration.Underline)
                    if (run.strikethrough) add(TextDecoration.LineThrough)
                }
                addStyle(
                    style = SpanStyle(
                        fontWeight = if (run.bold || isHeading) FontWeight.Bold else FontWeight.Normal,
                        fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                        textDecoration = if (decorations.isEmpty()) TextDecoration.None else TextDecoration.combine(decorations),
                        color = when {
                            run.linkUrl != null -> primaryColor
                            parsedColor != null -> parsedColor
                            else -> defaultTextColor
                        },
                        background = parsedBg ?: Color.Unspecified,
                        fontSize = ((run.fontSizeSp ?: (baseSize / fontScale)) * fontScale).sp
                    ),
                    start = start,
                    end = end
                )
            }

            if (searchQuery.isNotBlank()) {
                val full = toString()
                val needle = searchQuery.trim()
                var idx = full.indexOf(needle, ignoreCase = true)
                while (idx >= 0) {
                    addStyle(
                        SpanStyle(background = highlightMatchBg, color = Color(0xFF111827), fontWeight = FontWeight.Bold),
                        start = idx,
                        end = idx + needle.length
                    )
                    idx = full.indexOf(needle, startIndex = idx + needle.length, ignoreCase = true)
                }
            }
        }
    }

    val align = when (block.alignment) {
        TextAlignMode.CENTER -> TextAlign.Center
        TextAlignMode.END -> TextAlign.End
        TextAlignMode.JUSTIFY -> TextAlign.Justify
        TextAlignMode.START -> TextAlign.Start
    }

    val startPadding = ((if (block.isBullet) 12 else 0) + block.indentLevel * 16).dp
    Text(
        text = annotated,
        fontSize = baseSize.sp,
        lineHeight = (baseSize * 1.48f).sp,
        textAlign = align,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = startPadding,
                top = if (isHeading) 10.dp else 0.dp,
                bottom = if (isHeading) 2.dp else 0.dp
            )
    )
}

@Composable
private fun WordTableView(
    table: WordBlock.Table,
    fontScale: Float,
    textColor: Color
) {
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val headerBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Column {
                table.rows.forEachIndexed { rowIdx, row ->
                    val isHeader = rowIdx == 0
                    Row(
                        modifier = Modifier
                            .background(if (isHeader) headerBg else Color.Transparent)
                            .border(0.5.dp, borderColor)
                    ) {
                        row.forEach { cell ->
                            Text(
                                text = cell,
                                fontSize = (13.5f * fontScale).sp,
                                fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                color = textColor,
                                modifier = Modifier
                                    .widthIn(min = 104.dp, max = 240.dp)
                                    .border(0.5.dp, borderColor)
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun parseHexColorOrNull(hex: String): Color? = runCatching {
    val clean = hex.removePrefix("#")
    if (clean.length == 6) Color(android.graphics.Color.parseColor("#$clean")) else null
}.getOrNull()

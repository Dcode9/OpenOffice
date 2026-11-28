package com.dcode9.openoffice.ui.viewer

import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dcode9.openoffice.engine.excel.ExcelCell
import com.dcode9.openoffice.engine.excel.ExcelSheetData
import com.dcode9.openoffice.engine.excel.ParsedExcelWorkbook
import com.dcode9.openoffice.engine.excel.columnIndexToLetters
import kotlin.math.max
import kotlin.math.min

/**
 * 120 FPS single-node hardware-accelerated Compose Canvas 2D spreadsheet viewer.
 * Supports true diagonal 2D panning, pinch-to-zoom, frozen header row, merged cells,
 * cell background/font colors from Rust `calamine` + `styles.xml`, and tap-to-inspect Formula Bar.
 */
@Composable
fun ExcelViewerContent(
    workbook: ParsedExcelWorkbook,
    zoomScale: Float,
    searchQuery: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    var activeSheetIndex by remember { mutableIntStateOf(0) }
    var sheetData by remember { mutableStateOf<ExcelSheetData?>(null) }
    var isLoadingSheet by remember { mutableStateOf(true) }
    var selectedCell by remember { mutableStateOf<ExcelCell?>(null) }
    var freezeTopRow by remember { mutableStateOf(true) }

    // 2D Viewport state
    var scrollX by remember { mutableFloatStateOf(0f) }
    var scrollY by remember { mutableFloatStateOf(0f) }
    var scale by remember(zoomScale) { mutableFloatStateOf(zoomScale) }

    LaunchedEffect(workbook, activeSheetIndex) {
        isLoadingSheet = true
        sheetData = workbook.loadSheet(activeSheetIndex)
        selectedCell = null
        scrollX = 0f
        scrollY = 0f
        isLoadingSheet = false
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val zebraColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val headerBgColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val firstRowTint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    val gridLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val onHeaderColor = MaterialTheme.colorScheme.onSurfaceVariant
    val primaryColor = MaterialTheme.colorScheme.primary
    val searchHighlightColor = Color(0xFFFDE047)

    Column(modifier = modifier.fillMaxSize()) {
        // Progressively Disclosed Cell Inspector Bar
        AnimatedVisibility(visible = selectedCell != null) {
            selectedCell?.let { cell ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = cell.address,
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cell.displayValue.ifEmpty { "(Empty)" },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!cell.formula.isNullOrBlank()) {
                                Text(
                                    text = "=${cell.formula}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(onClick = {
                            val toCopy = cell.displayValue.ifEmpty { cell.formula.orEmpty() }
                            clipboard.setText(AnnotatedString(toCopy))
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            Toast.makeText(context, "Copied ${cell.address}", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy cell value", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Sheet Tabs + Freeze Top Row toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            workbook.sheetNames.forEachIndexed { idx, name ->
                FilterChip(
                    selected = activeSheetIndex == idx,
                    onClick = { activeSheetIndex = idx },
                    label = { Text(name, maxLines = 1) },
                    shape = RoundedCornerShape(14.dp)
                )
            }
            FilterChip(
                selected = freezeTopRow,
                onClick = {
                    freezeTopRow = !freezeTopRow
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                leadingIcon = {
                    Icon(
                        imageVector = if (freezeTopRow) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text("Freeze Row 1", maxLines = 1) },
                shape = RoundedCornerShape(14.dp)
            )
        }

        val currentSheet = sheetData
        if (isLoadingSheet || currentSheet == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ContainedLoadingIndicator()
            }
        } else if (currentSheet.rowCount == 0 || currentSheet.colCount == 0) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("This worksheet is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            val dpPx = density.density
            val colLeftsBase = remember(currentSheet) {
                FloatArray(currentSheet.colCount + 1).also { arr ->
                    var acc = 0f
                    for (c in 0 until currentSheet.colCount) {
                        arr[c] = acc
                        val chars = currentSheet.columnWidthsChars.getOrElse(c) { 10 }
                        acc += ((chars * 8.5f + 28f).coerceIn(76f, 240f) * dpPx)
                    }
                    arr[currentSheet.colCount] = acc
                }
            }
            val baseRowH = 38f * dpPx
            val baseRowNumW = 46f * dpPx
            val baseColHeaderH = 32f * dpPx

            val textPaint = remember {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.SANS_SERIF
                }
            }
            val headerPaint = remember {
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    textAlign = Paint.Align.CENTER
                }
            }

            // Build quick lookup for merged cells so covered cells don't overdraw
            val mergeOwners = remember(currentSheet.merges) {
                HashMap<Long, Int>().apply {
                    currentSheet.merges.forEachIndexed { idx, m ->
                        for (r in m.r1..m.r2) {
                            for (c in m.c1..m.c2) {
                                put(com.dcode9.openoffice.engine.excel.packCellKey(r, c), idx)
                            }
                        }
                    }
                }
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(currentSheet, freezeTopRow) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(0.65f, 2.2f)
                            scale = nextScale
                            val totalW = colLeftsBase[currentSheet.colCount] * nextScale
                            val totalH = currentSheet.rowCount * baseRowH * nextScale
                            val maxScrollX = max(0f, totalW - (size.width - baseRowNumW * nextScale) + 60f * dpPx)
                            val maxScrollY = max(0f, totalH - (size.height - baseColHeaderH * nextScale) + 120f * dpPx)
                            scrollX = (scrollX - pan.x).coerceIn(0f, maxScrollX)
                            scrollY = (scrollY - pan.y).coerceIn(0f, maxScrollY)
                        }
                    }
                    .pointerInput(currentSheet, freezeTopRow) {
                        detectTapGestures { pos ->
                            val rowNumW = baseRowNumW * scale
                            val colHeaderH = baseColHeaderH * scale
                            val rowH = baseRowH * scale
                            if (pos.x < rowNumW || pos.y < colHeaderH) return@detectTapGestures

                            val tappedRow = if (freezeTopRow && pos.y < colHeaderH + rowH) {
                                0
                            } else {
                                ((pos.y - colHeaderH + scrollY) / rowH).toInt()
                            }
                            if (tappedRow !in 0 until currentSheet.rowCount) return@detectTapGestures

                            val worldX = (pos.x - rowNumW + scrollX) / scale
                            var tappedCol = -1
                            for (c in 0 until currentSheet.colCount) {
                                if (worldX >= colLeftsBase[c] && worldX < colLeftsBase[c + 1]) {
                                    tappedCol = c
                                    break
                                }
                            }
                            if (tappedCol in 0 until currentSheet.colCount) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedCell = currentSheet.cellAt(tappedRow, tappedCol) ?: ExcelCell(
                                    row = tappedRow,
                                    col = tappedCol,
                                    address = "${columnIndexToLetters(tappedCol)}${tappedRow + 1}",
                                    displayValue = ""
                                )
                            }
                        }
                    }
            ) {
                val rowNumW = baseRowNumW * scale
                val colHeaderH = baseColHeaderH * scale
                val rowH = baseRowH * scale
                val padX = 8f * dpPx * scale
                textPaint.textSize = 13f * dpPx * scale
                headerPaint.textSize = 11.5f * dpPx * scale

                // Background
                drawRect(surfaceColor)

                // Visible column range
                val visLeftWorld = scrollX / scale
                val visRightWorld = (scrollX + size.width - rowNumW) / scale
                var firstCol = 0
                while (firstCol < currentSheet.colCount && colLeftsBase[firstCol + 1] < visLeftWorld) firstCol++
                var lastCol = firstCol
                while (lastCol < currentSheet.colCount - 1 && colLeftsBase[lastCol + 1] < visRightWorld) lastCol++

                // Visible row range
                val firstRow = max(if (freezeTopRow) 1 else 0, (scrollY / rowH).toInt())
                val lastRow = min(currentSheet.rowCount - 1, ((scrollY + size.height - colHeaderH) / rowH).toInt() + 1)

                // Helper to draw a single data row at screenY
                fun drawDataRow(r: Int, screenY: Float) {
                    val baseBg = when {
                        r == 0 -> firstRowTint
                        r % 2 == 1 -> zebraColor
                        else -> surfaceColor
                    }
                    for (c in firstCol..lastCol) {
                        val mergeIdx = mergeOwners[com.dcode9.openoffice.engine.excel.packCellKey(r, c)]
                        val merge = mergeIdx?.let { currentSheet.merges[it] }
                        if (merge != null && (r != merge.r1 || c != merge.c1)) continue

                        val cellLeft = rowNumW + colLeftsBase[c] * scale - scrollX
                        val endCol = merge?.c2 ?: c
                        val endRow = merge?.r2 ?: r
                        val cellW = (colLeftsBase[endCol + 1] - colLeftsBase[c]) * scale
                        val cellH = (endRow - r + 1) * rowH

                        val cell = currentSheet.cellAt(r, c)
                        val isMatch = searchQuery.isNotBlank() &&
                            cell?.displayValue?.contains(searchQuery.trim(), ignoreCase = true) == true
                        val customBg = cell?.bgHex?.let { parseHexColorOrNull(it) }
                        val fill = when {
                            isMatch -> searchHighlightColor
                            customBg != null -> customBg
                            else -> baseBg
                        }

                        drawRect(fill, topLeft = Offset(cellLeft, screenY), size = Size(cellW, cellH))
                        drawRect(
                            color = gridLineColor,
                            topLeft = Offset(cellLeft, screenY),
                            size = Size(cellW, cellH),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
                        )

                        if (selectedCell?.row == r && selectedCell?.col == c) {
                            drawRect(
                                color = primaryColor,
                                topLeft = Offset(cellLeft + 1f, screenY + 1f),
                                size = Size(cellW - 2f, cellH - 2f),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f * dpPx)
                            )
                        }

                        val text = cell?.displayValue.orEmpty()
                        if (text.isNotEmpty()) {
                            val fgColor = when {
                                isMatch -> Color(0xFF111827)
                                cell?.fgHex != null -> parseHexColorOrNull(cell.fgHex) ?: onSurfaceColor
                                else -> onSurfaceColor
                            }
                            textPaint.color = fgColor.toArgb()
                            textPaint.isFakeBoldText = cell?.isBold == true || r == 0
                            textPaint.textAlign = if (cell?.isNumeric == true) Paint.Align.RIGHT else Paint.Align.LEFT

                            clipRect(cellLeft + 2f, screenY + 2f, cellLeft + cellW - 2f, screenY + cellH - 2f) {
                                drawIntoCanvas { canvas ->
                                    val tx = if (cell?.isNumeric == true) cellLeft + cellW - padX else cellLeft + padX
                                    val ty = screenY + cellH / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
                                    canvas.nativeCanvas.drawText(text, tx, ty, textPaint)
                                }
                            }
                        }
                    }
                }

                // 1. Scrollable Data Body
                val bodyTop = if (freezeTopRow) colHeaderH + rowH else colHeaderH
                clipRect(rowNumW, bodyTop, size.width, size.height) {
                    for (r in firstRow..lastRow) {
                        val sy = colHeaderH + r * rowH - scrollY
                        drawDataRow(r, sy)
                    }
                }

                // 2. Frozen Top Row (if enabled)
                if (freezeTopRow && currentSheet.rowCount > 0) {
                    clipRect(rowNumW, colHeaderH, size.width, colHeaderH + rowH) {
                        drawDataRow(0, colHeaderH)
                    }
                    drawLine(
                        color = primaryColor.copy(alpha = 0.45f),
                        start = Offset(0f, colHeaderH + rowH),
                        end = Offset(size.width, colHeaderH + rowH),
                        strokeWidth = 2f * dpPx
                    )
                }

                // 3. Sticky Row Numbers Column
                headerPaint.color = onHeaderColor.toArgb()
                clipRect(0f, bodyTop, rowNumW, size.height) {
                    for (r in firstRow..lastRow) {
                        val sy = colHeaderH + r * rowH - scrollY
                        drawRect(headerBgColor, topLeft = Offset(0f, sy), size = Size(rowNumW, rowH))
                        drawRect(
                            gridLineColor,
                            topLeft = Offset(0f, sy),
                            size = Size(rowNumW, rowH),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1f)
                        )
                        drawIntoCanvas { canvas ->
                            val ty = sy + rowH / 2f - (headerPaint.descent() + headerPaint.ascent()) / 2f
                            canvas.nativeCanvas.drawText("${r + 1}", rowNumW / 2f, ty, headerPaint)
                        }
                    }
                }
                if (freezeTopRow && currentSheet.rowCount > 0) {
                    drawRect(headerBgColor, topLeft = Offset(0f, colHeaderH), size = Size(rowNumW, rowH))
                    drawRect(
                        gridLineColor,
                        topLeft = Offset(0f, colHeaderH),
                        size = Size(rowNumW, rowH),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1f)
                    )
                    drawIntoCanvas { canvas ->
                        val ty = colHeaderH + rowH / 2f - (headerPaint.descent() + headerPaint.ascent()) / 2f
                        canvas.nativeCanvas.drawText("1", rowNumW / 2f, ty, headerPaint)
                    }
                }

                // 4. Sticky Column Letters Header Row (A, B, C…)
                clipRect(rowNumW, 0f, size.width, colHeaderH) {
                    for (c in firstCol..lastCol) {
                        val sx = rowNumW + colLeftsBase[c] * scale - scrollX
                        val cw = (colLeftsBase[c + 1] - colLeftsBase[c]) * scale
                        drawRect(headerBgColor, topLeft = Offset(sx, 0f), size = Size(cw, colHeaderH))
                        drawRect(
                            gridLineColor,
                            topLeft = Offset(sx, 0f),
                            size = Size(cw, colHeaderH),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(1f)
                        )
                        drawIntoCanvas { canvas ->
                            val ty = colHeaderH / 2f - (headerPaint.descent() + headerPaint.ascent()) / 2f
                            canvas.nativeCanvas.drawText(columnIndexToLetters(c), sx + cw / 2f, ty, headerPaint)
                        }
                    }
                }

                // 5. Top-left Corner Cell (#)
                drawRect(headerBgColor, topLeft = Offset.Zero, size = Size(rowNumW, colHeaderH))
                drawRect(
                    gridLineColor,
                    topLeft = Offset.Zero,
                    size = Size(rowNumW, colHeaderH),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1f)
                )
                drawIntoCanvas { canvas ->
                    val ty = colHeaderH / 2f - (headerPaint.descent() + headerPaint.ascent()) / 2f
                    canvas.nativeCanvas.drawText("#", rowNumW / 2f, ty, headerPaint)
                }
            }
        }
    }
}

package com.dcode9.openoffice.ui.viewer

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dcode9.openoffice.engine.excel.ExcelCell
import com.dcode9.openoffice.engine.excel.ExcelSheetData
import com.dcode9.openoffice.engine.excel.ParsedExcelWorkbook
import com.dcode9.openoffice.engine.excel.columnIndexToLetters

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

    var activeSheetIndex by remember { mutableIntStateOf(0) }
    var sheetData by remember { mutableStateOf<ExcelSheetData?>(null) }
    var isLoadingSheet by remember { mutableStateOf(true) }
    var selectedCell by remember { mutableStateOf<ExcelCell?>(null) }
    var freezeTopRow by remember { mutableStateOf(true) }
    val sharedHScroll = rememberScrollState()

    LaunchedEffect(workbook, activeSheetIndex) {
        isLoadingSheet = true
        sheetData = workbook.loadSheet(activeSheetIndex)
        selectedCell = null
        isLoadingSheet = false
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Progressively Disclosed Cell Inspector Bar (appears cleanly when a cell is tapped)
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

        // Sheet Switcher + Freeze Top Row toggle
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
            val rowNumWidth = (44 * zoomScale).dp
            val rowHeight = (36 * zoomScale).dp
            val colWidthsDp = remember(currentSheet, zoomScale) {
                currentSheet.columnWidthsChars.map { chars ->
                    ((chars * 8.5f + 26f).coerceIn(76f, 240f) * zoomScale).dp
                }
            }
            val gridLine = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            val headerSurface = MaterialTheme.colorScheme.surfaceContainerHighest
            val firstRowBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            val selectedBorder = MaterialTheme.colorScheme.primary
            val searchHighlight = Color(0xFFFDE047)

            // Sticky Column Header Row (A, B, C…)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerSurface)
            ) {
                Box(
                    modifier = Modifier
                        .width(rowNumWidth)
                        .height(30.dp)
                        .border(0.5.dp, gridLine),
                    contentAlignment = Alignment.Center
                ) {
                    Text("#", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(modifier = Modifier.horizontalScroll(sharedHScroll)) {
                    for (col in 0 until currentSheet.colCount) {
                        Box(
                            modifier = Modifier
                                .width(colWidthsDp[col])
                                .height(30.dp)
                                .border(0.5.dp, gridLine),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = columnIndexToLetters(col),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Optional Frozen Row 1
            if (freezeTopRow && currentSheet.rowCount > 0) {
                SpreadsheetDataRow(
                    rowIdx = 0,
                    sheet = currentSheet,
                    rowNumWidth = rowNumWidth,
                    rowHeight = rowHeight,
                    colWidthsDp = colWidthsDp,
                    sharedHScroll = sharedHScroll,
                    zoomScale = zoomScale,
                    selectedCell = selectedCell,
                    searchQuery = searchQuery,
                    headerSurface = headerSurface,
                    rowBg = firstRowBg,
                    gridLine = gridLine,
                    selectedBorder = selectedBorder,
                    searchHighlight = searchHighlight,
                    onCellTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        selectedCell = it
                    }
                )
            }

            val startRow = if (freezeTopRow) 1 else 0
            val remainingRows = (currentSheet.rowCount - startRow).coerceAtLeast(0)

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 112.dp)
            ) {
                items(remainingRows, key = { it + startRow }) { offset ->
                    val rowIdx = offset + startRow
                    val rowBg = when {
                        rowIdx == 0 -> firstRowBg
                        rowIdx % 2 == 1 -> MaterialTheme.colorScheme.surfaceContainerLowest
                        else -> MaterialTheme.colorScheme.surface
                    }
                    SpreadsheetDataRow(
                        rowIdx = rowIdx,
                        sheet = currentSheet,
                        rowNumWidth = rowNumWidth,
                        rowHeight = rowHeight,
                        colWidthsDp = colWidthsDp,
                        sharedHScroll = sharedHScroll,
                        zoomScale = zoomScale,
                        selectedCell = selectedCell,
                        searchQuery = searchQuery,
                        headerSurface = headerSurface,
                        rowBg = rowBg,
                        gridLine = gridLine,
                        selectedBorder = selectedBorder,
                        searchHighlight = searchHighlight,
                        onCellTap = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedCell = it
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SpreadsheetDataRow(
    rowIdx: Int,
    sheet: ExcelSheetData,
    rowNumWidth: Dp,
    rowHeight: Dp,
    colWidthsDp: List<Dp>,
    sharedHScroll: androidx.compose.foundation.ScrollState,
    zoomScale: Float,
    selectedCell: ExcelCell?,
    searchQuery: String,
    headerSurface: Color,
    rowBg: Color,
    gridLine: Color,
    selectedBorder: Color,
    searchHighlight: Color,
    onCellTap: (ExcelCell) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .width(rowNumWidth)
                .height(rowHeight)
                .background(headerSurface)
                .border(0.5.dp, gridLine),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "${rowIdx + 1}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(modifier = Modifier.horizontalScroll(sharedHScroll)) {
            for (col in 0 until sheet.colCount) {
                val cell = sheet.cellAt(rowIdx, col)
                val isSelected = selectedCell?.row == rowIdx && selectedCell?.col == col
                val matchesSearch = searchQuery.isNotBlank() &&
                    cell?.displayValue?.contains(searchQuery.trim(), ignoreCase = true) == true

                Box(
                    modifier = Modifier
                        .width(colWidthsDp[col])
                        .height(rowHeight)
                        .background(if (matchesSearch) searchHighlight else rowBg)
                        .border(
                            width = if (isSelected) 2.dp else 0.5.dp,
                            color = if (isSelected) selectedBorder else gridLine
                        )
                        .clickable {
                            onCellTap(
                                cell ?: ExcelCell(
                                    row = rowIdx,
                                    col = col,
                                    address = "${columnIndexToLetters(col)}${rowIdx + 1}",
                                    displayValue = ""
                                )
                            )
                        }
                        .padding(horizontal = 8.dp),
                    contentAlignment = if (cell?.isNumeric == true) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Text(
                        text = cell?.displayValue.orEmpty(),
                        fontSize = (13f * zoomScale).sp,
                        fontWeight = if (rowIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (matchesSearch) Color(0xFF111827) else MaterialTheme.colorScheme.onSurface,
                        textAlign = if (cell?.isNumeric == true) TextAlign.End else TextAlign.Start,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

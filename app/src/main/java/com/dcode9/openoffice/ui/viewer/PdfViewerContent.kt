package com.dcode9.openoffice.ui.viewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dcode9.openoffice.engine.pdf.PdfDocumentEngine
import com.dcode9.openoffice.engine.pdf.PdfSearchHit
import kotlinx.coroutines.launch

enum class PdfSurfaceTheme { LIGHT, SEPIA, NIGHT }

private val NightInvertMatrix = ColorMatrix(
    floatArrayOf(
        -0.92f, 0f, 0f, 0f, 238f,
        0f, -0.92f, 0f, 0f, 238f,
        0f, 0f, -0.92f, 0f, 238f,
        0f, 0f, 0f, 1f, 0f
    )
)

private val SepiaPaperMatrix = ColorMatrix(
    floatArrayOf(
        0.96f, 0f, 0f, 0f, 6f,
        0f, 0.91f, 0f, 0f, 2f,
        0f, 0f, 0.78f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f
    )
)

@Composable
fun PdfViewerContent(
    engine: PdfDocumentEngine,
    initialPage: Int,
    zoomScale: Float,
    surfaceTheme: PdfSurfaceTheme,
    twoPageSpread: Boolean,
    searchQuery: String,
    jumpToPageRequest: Int?,
    onPageChanged: (Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleChrome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val itemCount = if (twoPageSpread) (engine.pageCount + 1) / 2 else engine.pageCount
    val initialItem = if (twoPageSpread) initialPage / 2 else initialPage
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialItem.coerceIn(0, (itemCount - 1).coerceAtLeast(0)))
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var liveScale by remember(zoomScale) { mutableFloatStateOf(zoomScale) }
    var searchHits by remember { mutableStateOf<List<PdfSearchHit>>(emptyList()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(zoomScale) {
        if (zoomScale <= 1.02f) panOffset = Offset.Zero
    }

    LaunchedEffect(searchQuery, engine) {
        searchHits = if (searchQuery.trim().length >= 2) engine.searchText(searchQuery) else emptyList()
    }

    LaunchedEffect(jumpToPageRequest, twoPageSpread) {
        if (jumpToPageRequest != null && jumpToPageRequest in 0 until engine.pageCount) {
            val targetIdx = if (twoPageSpread) jumpToPageRequest / 2 else jumpToPageRequest
            listState.animateScrollToItem(targetIdx.coerceIn(0, (itemCount - 1).coerceAtLeast(0)))
        }
    }

    val currentPage by remember(twoPageSpread) {
        derivedStateOf {
            val idx = listState.firstVisibleItemIndex
            if (twoPageSpread) (idx * 2).coerceAtMost((engine.pageCount - 1).coerceAtLeast(0)) else idx
        }
    }
    LaunchedEffect(currentPage) { onPageChanged(currentPage) }

    val progress = if (engine.pageCount <= 1) 1f else (currentPage + 1).toFloat() / engine.pageCount.toFloat()

    Column(modifier = modifier.fillMaxSize()) {
        LinearWavyProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        if (searchQuery.trim().length >= 2) {
            if (!engine.hasExtractableText && searchHits.isEmpty()) {
                Text(
                    text = "Scanned/image-only PDF — no searchable text layer detected.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            } else if (searchHits.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(searchHits) { hit ->
                        SuggestionChip(
                            onClick = {
                                val target = if (twoPageSpread) hit.pageIndex / 2 else hit.pageIndex
                                scope.launch { listState.animateScrollToItem(target) }
                            },
                            label = {
                                Text(
                                    text = "P.${hit.pageIndex + 1}: ${hit.snippet}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(180.dp)
                                )
                            }
                        )
                    }
                }
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onToggleChrome() },
                        onDoubleTap = {
                            val next = if (liveScale > 1.3f) 1f else 2.2f
                            liveScale = next
                            panOffset = Offset.Zero
                            onZoomChange(next)
                        }
                    )
                }
                // Multi-touch-safe gesture detector: NEVER blocks 1-finger LazyColumn scrolling at 1x!
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pointerCount = event.changes.count { it.pressed }
                            if (pointerCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val nextScale = (liveScale * zoomChange).coerceIn(1f, 4.0f)
                                    liveScale = nextScale
                                    onZoomChange(nextScale)
                                    if (nextScale > 1.02f) {
                                        val maxPanX = (size.width * (nextScale - 1f)) / 2f
                                        panOffset = Offset(
                                            x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                            y = panOffset.y
                                        )
                                    } else {
                                        panOffset = Offset.Zero
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            } else if (liveScale > 1.02f) {
                                // Only intercept horizontal pan when zoomed in; let vertical scroll flow
                                val panChange = event.calculatePan()
                                if (kotlin.math.abs(panChange.x) > kotlin.math.abs(panChange.y) * 0.8f) {
                                    val maxPanX = (size.width * (liveScale - 1f)) / 2f
                                    panOffset = Offset(
                                        x = (panOffset.x + panChange.x).coerceIn(-maxPanX, maxPanX),
                                        y = panOffset.y
                                    )
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }
        ) {
            val density = LocalDensity.current
            val perPageDp = if (twoPageSpread) (maxWidth - 36.dp) / 2 else (maxWidth - 24.dp)
            val baseRenderPx = with(density) { perPageDp.toPx().toInt() }.coerceIn(600, 1440)
            val qualityWidthPx = (baseRenderPx * if (liveScale > 1.6f) 1.75f else 1.25f).toInt().coerceIn(720, 2400)

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = liveScale
                        scaleY = liveScale
                        translationX = panOffset.x
                    },
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(itemCount, key = { it }) { slotIdx ->
                    if (twoPageSpread) {
                        val leftIdx = slotIdx * 2
                        val rightIdx = leftIdx + 1
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PdfPageCard(
                                engine = engine,
                                pageIndex = leftIdx,
                                aspectRatio = engine.pageMetrics[leftIdx].aspectRatio,
                                renderWidthPx = qualityWidthPx,
                                surfaceTheme = surfaceTheme,
                                modifier = Modifier.weight(1f)
                            )
                            if (rightIdx < engine.pageCount) {
                                PdfPageCard(
                                    engine = engine,
                                    pageIndex = rightIdx,
                                    aspectRatio = engine.pageMetrics[rightIdx].aspectRatio,
                                    renderWidthPx = qualityWidthPx,
                                    surfaceTheme = surfaceTheme,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        PdfPageCard(
                            engine = engine,
                            pageIndex = slotIdx,
                            aspectRatio = engine.pageMetrics[slotIdx].aspectRatio,
                            renderWidthPx = qualityWidthPx,
                            surfaceTheme = surfaceTheme,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 12.dp, end = 18.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                tonalElevation = 2.dp
            ) {
                Text(
                    text = "${currentPage + 1} / ${engine.pageCount}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    engine: PdfDocumentEngine,
    pageIndex: Int,
    aspectRatio: Float,
    renderWidthPx: Int,
    surfaceTheme: PdfSurfaceTheme,
    modifier: Modifier = Modifier
) {
    var bitmap by remember(pageIndex, renderWidthPx) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(engine, pageIndex, renderWidthPx) {
        bitmap = engine.renderPage(pageIndex, renderWidthPx)
    }

    val filter = when (surfaceTheme) {
        PdfSurfaceTheme.NIGHT -> ColorFilter.colorMatrix(NightInvertMatrix)
        PdfSurfaceTheme.SEPIA -> ColorFilter.colorMatrix(SepiaPaperMatrix)
        PdfSurfaceTheme.LIGHT -> null
    }

    Surface(
        modifier = modifier.aspectRatio(aspectRatio.coerceIn(0.45f, 2.2f)),
        shape = RoundedCornerShape(14.dp),
        color = when (surfaceTheme) {
            PdfSurfaceTheme.NIGHT -> Color(0xFF141414)
            PdfSurfaceTheme.SEPIA -> Color(0xFFF6EEDB)
            PdfSurfaceTheme.LIGHT -> Color.White
        },
        shadowElevation = 2.dp
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                colorFilter = filter,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                ContainedLoadingIndicator()
            }
        }
    }
}

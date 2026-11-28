package com.dcode9.openoffice.ui.viewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import com.dcode9.openoffice.engine.pdf.PdfDocumentEngine

private val NightInvertMatrix = ColorMatrix(
    floatArrayOf(
        -0.92f, 0f, 0f, 0f, 238f,
        0f, -0.92f, 0f, 0f, 238f,
        0f, 0f, -0.92f, 0f, 238f,
        0f, 0f, 0f, 1f, 0f
    )
)

@Composable
fun PdfViewerContent(
    engine: PdfDocumentEngine,
    initialPage: Int,
    zoomScale: Float,
    nightInvert: Boolean,
    jumpToPageRequest: Int?,
    onPageChanged: (Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onToggleChrome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage.coerceIn(0, (engine.pageCount - 1).coerceAtLeast(0)))
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var liveScale by remember(zoomScale) { mutableFloatStateOf(zoomScale) }

    LaunchedEffect(jumpToPageRequest) {
        if (jumpToPageRequest != null && jumpToPageRequest in 0 until engine.pageCount) {
            listState.animateScrollToItem(jumpToPageRequest)
        }
    }

    val currentPage by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }
    LaunchedEffect(currentPage) {
        onPageChanged(currentPage)
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (liveScale * zoomChange).coerceIn(1f, 3.5f)
        liveScale = nextScale
        onZoomChange(nextScale)
        panOffset = if (nextScale > 1.02f) {
            Offset(
                x = (panOffset.x + panChange.x).coerceIn(-600f * nextScale, 600f * nextScale),
                y = (panOffset.y + panChange.y).coerceIn(-300f * nextScale, 300f * nextScale)
            )
        } else {
            Offset.Zero
        }
    }

    val progress = if (engine.pageCount <= 1) 1f else (currentPage + 1).toFloat() / engine.pageCount.toFloat()

    Column(modifier = modifier.fillMaxSize()) {
        LinearWavyProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { onToggleChrome() },
                        onDoubleTap = {
                            val next = if (liveScale > 1.4f) 1f else 2.2f
                            liveScale = next
                            panOffset = Offset.Zero
                            onZoomChange(next)
                        }
                    )
                }
                .transformable(state = transformState, lockRotationOnZoomPan = true)
        ) {
            val density = LocalDensity.current
            val baseRenderPx = with(density) { (maxWidth - 24.dp).toPx().toInt() }.coerceIn(600, 1440)
            val qualityWidthPx = (baseRenderPx * if (liveScale > 1.7f) 1.6f else 1.15f).toInt().coerceIn(720, 2200)

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = liveScale
                        scaleY = liveScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    },
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(engine.pageCount, key = { it }) { pageIdx ->
                    val metric = engine.pageMetrics[pageIdx]
                    PdfPageCard(
                        engine = engine,
                        pageIndex = pageIdx,
                        aspectRatio = metric.aspectRatio,
                        renderWidthPx = qualityWidthPx,
                        nightInvert = nightInvert
                    )
                }
            }

            // Floating page indicator badge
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
    nightInvert: Boolean
) {
    var bitmap by remember(pageIndex, renderWidthPx) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(engine, pageIndex, renderWidthPx) {
        bitmap = engine.renderPage(pageIndex, renderWidthPx)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio.coerceIn(0.45f, 2.2f)),
        shape = RoundedCornerShape(14.dp),
        color = if (nightInvert) Color(0xFF141414) else Color.White,
        shadowElevation = 2.dp
    ) {
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillWidth,
                colorFilter = if (nightInvert) ColorFilter.colorMatrix(NightInvertMatrix) else null,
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

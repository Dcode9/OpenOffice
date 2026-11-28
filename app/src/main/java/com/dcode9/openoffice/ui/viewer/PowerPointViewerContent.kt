package com.dcode9.openoffice.ui.viewer

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.dcode9.openoffice.engine.ppt.ParsedPresentation
import com.dcode9.openoffice.engine.ppt.ParsedSlide
import com.dcode9.openoffice.ui.adaptive.AdaptiveWindowInfo
import kotlinx.coroutines.launch

@Composable
fun PowerPointViewerContent(
    presentation: ParsedPresentation,
    initialSlide: Int,
    presenterMode: Boolean,
    windowInfo: AdaptiveWindowInfo,
    onSlideChanged: (Int) -> Unit,
    onTogglePresenterMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (presentation.slides.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No slides found in this presentation", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = initialSlide.coerceIn(0, presentation.slides.lastIndex),
        pageCount = { presentation.slides.size }
    )
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        onSlideChanged(pagerState.currentPage)
    }

    val progress = (pagerState.currentPage + 1).toFloat() / presentation.slides.size.toFloat()
    val currentSlide = presentation.slides[pagerState.currentPage]

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (presenterMode) Color(0xFF080808) else MaterialTheme.colorScheme.surface)
    ) {
        if (!presenterMode) {
            LinearWavyProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        if (!presenterMode && windowInfo.canSplitSlideAndNotes) {
            // Adaptive Landscape / Foldable / Tablet Side-by-Side Layout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(0.68f)
                        .fillMaxHeight(),
                    pageSpacing = 12.dp
                ) { pageIdx ->
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SlideWebCanvas(
                            slide = presentation.slides[pageIdx],
                            aspectRatio = presentation.aspectRatio,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Right side panel: Speaker Notes + Vertical Slide Navigator
                Column(
                    modifier = Modifier
                        .weight(0.32f)
                        .fillMaxHeight()
                        .padding(end = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!currentSlide.speakerNotes.isNullOrBlank()) {
                        SpeakerNotesCard(slide = currentSlide)
                    }
                    Text(
                        text = "Slides (${pagerState.currentPage + 1}/${presentation.slides.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        itemsIndexed(presentation.slides) { idx, slide ->
                            SlideThumbnailCard(
                                slide = slide,
                                aspectRatio = presentation.aspectRatio,
                                selected = idx == pagerState.currentPage,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { scope.launch { pagerState.animateScrollToPage(idx) } }
                            )
                        }
                    }
                }
            }
        } else {
            // Portrait Phone / Fullscreen Presenter Mode
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = if (presenterMode) 8.dp else 16.dp),
                pageSpacing = 14.dp
            ) { pageIdx ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(enabled = presenterMode) {
                            val next = (pageIdx + 1) % presentation.slides.size
                            scope.launch { pagerState.animateScrollToPage(next) }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    SlideWebCanvas(
                        slide = presentation.slides[pageIdx],
                        aspectRatio = presentation.aspectRatio,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (!presenterMode) {
                if (!currentSlide.speakerNotes.isNullOrBlank()) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        SpeakerNotesCard(slide = currentSlide)
                    }
                }
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 96.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(presentation.slides) { idx, slide ->
                        SlideThumbnailCard(
                            slide = slide,
                            aspectRatio = presentation.aspectRatio,
                            selected = idx == pagerState.currentPage,
                            modifier = Modifier.width(106.dp),
                            onClick = { scope.launch { pagerState.animateScrollToPage(idx) } }
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Slide ${pagerState.currentPage + 1} / ${presentation.slides.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.78f)
                    )
                    Text(
                        text = "Swipe or tap to advance • Exit",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onTogglePresenterMode() }
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SlideWebCanvas(
    slide: ParsedSlide,
    aspectRatio: Float,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.aspectRatio(aspectRatio),
        shape = RoundedCornerShape(18.dp),
        color = parseHexColorOrNull(slide.backgroundHex) ?: Color.White,
        shadowElevation = 4.dp
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(18.dp)),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    settings.apply {
                        javaScriptEnabled = true
                        allowFileAccess = false
                        allowContentAccess = false
                        blockNetworkLoads = true
                        builtInZoomControls = true
                        displayZoomControls = false
                    }
                    loadDataWithBaseURL("https://appassets.androidplatform.net/", slide.html, "text/html", "UTF-8", null)
                }
            },
            update = { wv ->
                if (wv.tag != slide.number) {
                    wv.tag = slide.number
                    wv.loadDataWithBaseURL("https://appassets.androidplatform.net/", slide.html, "text/html", "UTF-8", null)
                }
            }
        )
    }
}

@Composable
private fun SpeakerNotesCard(slide: ParsedSlide) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Notes,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Speaker Notes • Slide ${slide.number}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = slide.speakerNotes.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SlideThumbnailCard(
    slide: ParsedSlide,
    aspectRatio: Float,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = parseHexColorOrNull(slide.backgroundHex) ?: Color.White
    val fgColor = if (bgColor.luminance() < 0.45f) Color.White else Color(0xFF111827)

    Surface(
        modifier = modifier
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(12.dp))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick),
        color = bgColor,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = slide.titlePreview,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = fgColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${slide.number}",
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = fgColor.copy(alpha = 0.72f)
            )
        }
    }
}

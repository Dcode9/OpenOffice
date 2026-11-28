package com.dcode9.openoffice.ui.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notes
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dcode9.openoffice.engine.ppt.ParsedPresentation
import com.dcode9.openoffice.engine.ppt.ParsedSlide
import com.dcode9.openoffice.engine.ppt.SlideElement
import kotlinx.coroutines.launch

@Composable
fun PowerPointViewerContent(
    presentation: ParsedPresentation,
    initialSlide: Int,
    presenterMode: Boolean,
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
            .background(if (presenterMode) Color(0xFF0A0A0A) else MaterialTheme.colorScheme.surface)
    ) {
        if (!presenterMode) {
            LinearWavyProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        // Slide HorizontalPager
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = if (presenterMode) 8.dp else 16.dp),
            pageSpacing = 14.dp
        ) { pageIdx ->
            val slide = presentation.slides[pageIdx]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable {
                        if (presenterMode) {
                            val next = (pageIdx + 1) % presentation.slides.size
                            scope.launch { pagerState.animateScrollToPage(next) }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                SlideCanvasCard(
                    slide = slide,
                    aspectRatio = presentation.aspectRatio,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (!presenterMode) {
            // Speaker Notes Card (if available)
            if (!currentSlide.speakerNotes.isNullOrBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Notes,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Speaker Notes • Slide ${currentSlide.number}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = currentSlide.speakerNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Slide Thumbnail Strip
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 96.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(presentation.slides) { idx, slide ->
                    val selected = idx == pagerState.currentPage
                    val bgColor = slide.backgroundHex?.let { parseHexColorOrNull(it) } ?: Color.White
                    val fgColor = if (bgColor.luminance() < 0.45f) Color.White else Color(0xFF111827)

                    Surface(
                        modifier = Modifier
                            .width(104.dp)
                            .aspectRatio(presentation.aspectRatio)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                scope.launch { pagerState.animateScrollToPage(idx) }
                            },
                        color = bgColor,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(6.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = slide.titlePreview,
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = fgColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${slide.number}",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = fgColor.copy(alpha = 0.7f)
                            )
                        }
                    }
                }
            }
        } else {
            // Minimal presenter footer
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
                    color = Color.White.copy(alpha = 0.75f)
                )
                Text(
                    text = "Tap slide to advance • Exit",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { onTogglePresenterMode() }
                )
            }
        }
    }
}

@Composable
private fun SlideCanvasCard(
    slide: ParsedSlide,
    aspectRatio: Float,
    modifier: Modifier = Modifier
) {
    val bgColor = slide.backgroundHex?.let { parseHexColorOrNull(it) } ?: Color.White
    val defaultInk = if (bgColor.luminance() < 0.45f) Color(0xFFF8FAFC) else Color(0xFF111827)
    val hasPositionedElements = slide.elements.any { it.wFraction > 0.05f && it.hFraction > 0.05f }

    Surface(
        modifier = modifier.aspectRatio(aspectRatio),
        shape = RoundedCornerShape(18.dp),
        color = bgColor,
        shadowElevation = 4.dp
    ) {
        if (hasPositionedElements) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val canvasW = maxWidth
                val canvasH = maxHeight
                val scaleFactor = (canvasW.value / 420f).coerceIn(0.65f, 1.45f)

                slide.elements.forEach { el ->
                    val boxW = if (el.wFraction > 0.05f) canvasW * el.wFraction else canvasW * 0.88f
                    val boxH = if (el.hFraction > 0.05f) canvasH * el.hFraction else canvasH * 0.25f
                    val offX = canvasW * el.xFraction
                    val offY = canvasH * el.yFraction

                    Box(
                        modifier = Modifier
                            .offset(x = offX, y = offY)
                            .width(boxW)
                            .height(boxH)
                            .padding(2.dp)
                    ) {
                        when (el) {
                            is SlideElement.TextBox -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    el.paragraphs.forEach { para ->
                                        val ink = para.colorHex?.let { parseHexColorOrNull(it) } ?: defaultInk
                                        val prefix = if (!el.isTitle && el.paragraphs.size > 1) "• " else ""
                                        Text(
                                            text = "$prefix${para.text}",
                                            fontSize = (para.fontSizeSp * scaleFactor).coerceIn(9f, 28f).sp,
                                            lineHeight = (para.fontSizeSp * scaleFactor * 1.3f).coerceIn(12f, 34f).sp,
                                            fontWeight = if (para.isBold || el.isTitle) FontWeight.Bold else FontWeight.Normal,
                                            color = ink,
                                            modifier = Modifier.padding(start = (para.indentLevel * 10).dp)
                                        )
                                    }
                                }
                            }
                            is SlideElement.ImageBox -> {
                                Image(
                                    bitmap = el.bitmap.asImageBitmap(),
                                    contentDescription = "Slide image",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                )
                            }
                            is SlideElement.TableBox -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .border(0.5.dp, defaultInk.copy(alpha = 0.25f))
                                ) {
                                    el.rows.forEachIndexed { rIdx, row ->
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            row.forEach { cell ->
                                                Text(
                                                    text = cell,
                                                    fontSize = (10f * scaleFactor).sp,
                                                    fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal,
                                                    color = defaultInk,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .border(0.5.dp, defaultInk.copy(alpha = 0.2f))
                                                        .padding(3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Clean auto-flow fallback when slide XML lacks explicit xfrm bounds
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                slide.elements.forEach { el ->
                    when (el) {
                        is SlideElement.TextBox -> el.paragraphs.forEach { p ->
                            Text(
                                text = p.text,
                                fontSize = if (el.isTitle) 20.sp else 14.sp,
                                fontWeight = if (el.isTitle || p.isBold) FontWeight.Bold else FontWeight.Normal,
                                color = p.colorHex?.let { parseHexColorOrNull(it) } ?: defaultInk
                            )
                        }
                        is SlideElement.ImageBox -> Image(
                            bitmap = el.bitmap.asImageBitmap(),
                            contentDescription = "Slide image",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                        )
                        is SlideElement.TableBox -> Text(
                            text = el.rows.joinToString("\n") { it.joinToString(" | ") },
                            fontSize = 12.sp,
                            color = defaultInk
                        )
                    }
                }
            }
        }
    }
}

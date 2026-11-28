package com.dcode9.openoffice.ui.viewer

import android.webkit.JavascriptInterface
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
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
import java.io.File

/**
 * High-fidelity PowerPoint (.pptx) viewer powered by offline MIT `@fefeding/ppt-parser`
 * inside a hardened WebViewAssetLoader stage, paired with Rust-extracted speaker notes,
 * slide thumbnail strip, adaptive side-by-side layout, and fullscreen Presenter Mode.
 */
@Composable
fun PowerPointViewerContent(
    presentation: ParsedPresentation,
    sourceFile: File,
    initialSlide: Int,
    presenterMode: Boolean,
    windowInfo: AdaptiveWindowInfo,
    onSlideChanged: (Int) -> Unit,
    onTogglePresenterMode: () -> Unit,
    onWebViewReady: (WebView?) -> Unit,
    modifier: Modifier = Modifier
) {
    var currentSlideIndex by remember(sourceFile.absolutePath) {
        mutableIntStateOf(initialSlide.coerceIn(0, (presentation.slides.size - 1).coerceAtLeast(0)))
    }
    var totalSlides by remember(sourceFile.absolutePath) {
        mutableIntStateOf(presentation.slides.size.coerceAtLeast(1))
    }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(currentSlideIndex) {
        onSlideChanged(currentSlideIndex)
    }

    fun jumpToSlide(idx: Int) {
        val clamped = idx.coerceIn(0, (totalSlides - 1).coerceAtLeast(0))
        currentSlideIndex = clamped
        webViewRef?.evaluateJavascript("window.goToSlide && window.goToSlide($clamped);", null)
    }

    val progress = (currentSlideIndex + 1).toFloat() / totalSlides.coerceAtLeast(1).toFloat()
    val currentSlideMeta = presentation.slides.getOrNull(currentSlideIndex)

    val slideStage: @Composable (Modifier) -> Unit = { stageModifier ->
        Box(modifier = stageModifier, contentAlignment = Alignment.Center) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    OfflineWebViewSecurity.createOfflineWebView(
                        context = ctx,
                        docPathName = "current.pptx",
                        docMimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                        docFile = sourceFile,
                        allowZoomControls = true
                    ).apply {
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        addJavascriptInterface(
                            object {
                                @JavascriptInterface
                                fun onSlideChanged(index: Int, total: Int) {
                                    post {
                                        currentSlideIndex = index
                                        if (total > 0) totalSlides = total
                                    }
                                }
                            },
                            "AndroidPptx"
                        )
                        loadUrl("https://${OfflineWebViewSecurity.ASSET_HOST}/assets/pptx/viewer.html?slide=$currentSlideIndex")
                        webViewRef = this
                        onWebViewReady(this)
                    }
                }
            )
        }
    }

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
                Column(
                    modifier = Modifier
                        .weight(0.68f)
                        .fillMaxHeight()
                ) {
                    slideStage(Modifier.fillMaxWidth().weight(1f))
                    SlideNavBar(
                        current = currentSlideIndex,
                        total = totalSlides,
                        onPrev = { jumpToSlide(currentSlideIndex - 1) },
                        onNext = { jumpToSlide(currentSlideIndex + 1) }
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.32f)
                        .fillMaxHeight()
                        .padding(end = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!currentSlideMeta?.speakerNotes.isNullOrBlank()) {
                        SpeakerNotesCard(slide = currentSlideMeta!!)
                    }
                    Text(
                        text = "Slides (${currentSlideIndex + 1}/$totalSlides)",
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
                                selected = idx == currentSlideIndex,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { jumpToSlide(idx) }
                            )
                        }
                    }
                }
            }
        } else {
            // Portrait Phone or Fullscreen Presenter Mode
            slideStage(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = if (presenterMode) 4.dp else 10.dp)
            )

            if (!presenterMode) {
                SlideNavBar(
                    current = currentSlideIndex,
                    total = totalSlides,
                    onPrev = { jumpToSlide(currentSlideIndex - 1) },
                    onNext = { jumpToSlide(currentSlideIndex + 1) }
                )

                if (!currentSlideMeta?.speakerNotes.isNullOrBlank()) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        SpeakerNotesCard(slide = currentSlideMeta!!)
                    }
                }

                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 96.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(presentation.slides) { idx, slide ->
                        SlideThumbnailCard(
                            slide = slide,
                            aspectRatio = presentation.aspectRatio,
                            selected = idx == currentSlideIndex,
                            modifier = Modifier.width(106.dp),
                            onClick = { jumpToSlide(idx) }
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(
                            onClick = { jumpToSlide(currentSlideIndex - 1) },
                            enabled = currentSlideIndex > 0
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous slide")
                        }
                        Text(
                            text = "${currentSlideIndex + 1} / $totalSlides",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        FilledTonalIconButton(
                            onClick = { jumpToSlide(currentSlideIndex + 1) },
                            enabled = currentSlideIndex < totalSlides - 1
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next slide")
                        }
                    }
                    Text(
                        text = "Exit Presenter",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onTogglePresenterMode() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SlideNavBar(
    current: Int,
    total: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledTonalIconButton(onClick = onPrev, enabled = current > 0) {
            Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous slide")
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = "Slide ${current + 1} of $total",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.width(16.dp))
        FilledTonalIconButton(onClick = onNext, enabled = current < total - 1) {
            Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next slide")
        }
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

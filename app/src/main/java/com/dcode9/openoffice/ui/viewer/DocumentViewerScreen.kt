package com.dcode9.openoffice.ui.viewer

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dcode9.openoffice.data.DocumentFileHelper
import com.dcode9.openoffice.data.DocumentRecord
import com.dcode9.openoffice.data.DocumentType
import com.dcode9.openoffice.data.formatFileSize
import com.dcode9.openoffice.engine.excel.ExcelDocumentEngine
import com.dcode9.openoffice.engine.excel.ParsedExcelWorkbook
import com.dcode9.openoffice.engine.pdf.PdfDocumentEngine
import com.dcode9.openoffice.engine.ppt.ParsedPresentation
import com.dcode9.openoffice.engine.ppt.PowerPointDocumentEngine
import com.dcode9.openoffice.engine.word.ParsedWordDocument
import com.dcode9.openoffice.engine.word.WordDocumentEngine
import java.io.File

private sealed interface LoadedViewerState {
    data object Loading : LoadedViewerState
    data class Error(val message: String) : LoadedViewerState
    data class PdfReady(val engine: PdfDocumentEngine, val file: File) : LoadedViewerState
    data class WordReady(val doc: ParsedWordDocument, val file: File) : LoadedViewerState
    data class ExcelReady(val workbook: ParsedExcelWorkbook, val file: File) : LoadedViewerState
    data class PptReady(val presentation: ParsedPresentation, val file: File) : LoadedViewerState
}

@Composable
fun DocumentViewerScreen(
    record: DocumentRecord,
    defaultPdfNightInvert: Boolean,
    onBack: () -> Unit,
    onPositionChanged: (Int) -> Unit
) {
    val context = LocalContext.current
    var viewerState by remember(record.uriString) { mutableStateOf<LoadedViewerState>(LoadedViewerState.Loading) }
    var chromeVisible by remember { mutableStateOf(true) }
    var zoomScale by remember(record.uriString) { mutableFloatStateOf(1f) }
    var pdfNightInvert by remember(record.uriString) { mutableStateOf(defaultPdfNightInvert) }
    var wordPaperMode by remember { mutableStateOf(WordPaperMode.SYSTEM) }
    var presenterMode by remember { mutableStateOf(false) }

    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showOutlineSheet by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }
    var jumpToBlock by remember { mutableStateOf<Int?>(null) }
    var jumpToPdfPage by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(record.uriString) {
        viewerState = LoadedViewerState.Loading
        viewerState = runCatching {
            val uri = Uri.parse(record.uriString)
            val localFile = DocumentFileHelper.materializeToLocalFile(context, uri, record.displayName)
            when (record.type) {
                DocumentType.PDF -> LoadedViewerState.PdfReady(PdfDocumentEngine.open(localFile), localFile)
                DocumentType.WORD -> LoadedViewerState.WordReady(WordDocumentEngine.parse(localFile, record.displayName), localFile)
                DocumentType.EXCEL -> LoadedViewerState.ExcelReady(ExcelDocumentEngine.open(localFile, record.displayName), localFile)
                DocumentType.POWERPOINT -> LoadedViewerState.PptReady(PowerPointDocumentEngine.parse(localFile, record.displayName), localFile)
            }
        }.getOrElse { err ->
            LoadedViewerState.Error(err.message ?: "Unable to open ${record.displayName}")
        }
    }

    DisposableEffect(viewerState) {
        onDispose {
            (viewerState as? LoadedViewerState.PdfReady)?.engine?.close()
        }
    }

    val activeFile: File? = when (val st = viewerState) {
        is LoadedViewerState.PdfReady -> st.file
        is LoadedViewerState.WordReady -> st.file
        is LoadedViewerState.ExcelReady -> st.file
        is LoadedViewerState.PptReady -> st.file
        else -> null
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            if (!presenterMode && chromeVisible) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = record.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${record.type.shortLabel} • ${formatFileSize(record.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = {
                        if (activeFile != null) {
                            IconButton(onClick = { DocumentFileHelper.shareDocument(context, activeFile, record) }) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share document")
                            }
                        }
                        IconButton(onClick = { showInfoSheet = true }) {
                            Icon(Icons.Rounded.Info, contentDescription = "Document details")
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // In-document search bar (Word & Excel)
                AnimatedVisibility(visible = searchOpen && !presenterMode) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        placeholder = { Text("Search inside ${record.type.shortLabel}...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            IconButton(onClick = {
                                searchQuery = ""
                                searchOpen = false
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close search")
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp)
                    )
                }

                when (val st = viewerState) {
                    LoadedViewerState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                ContainedLoadingIndicator()
                                Spacer(Modifier.height(14.dp))
                                Text(
                                    text = "Opening ${record.displayName}...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    is LoadedViewerState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(28.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "Could not open file",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = st.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    Button(onClick = onBack) { Text("Go back") }
                                }
                            }
                        }
                    }

                    is LoadedViewerState.PdfReady -> {
                        PdfViewerContent(
                            engine = st.engine,
                            initialPage = record.lastPosition,
                            zoomScale = zoomScale,
                            nightInvert = pdfNightInvert,
                            jumpToPageRequest = jumpToPdfPage,
                            onPageChanged = onPositionChanged,
                            onZoomChange = { zoomScale = it },
                            onToggleChrome = { chromeVisible = !chromeVisible }
                        )
                    }

                    is LoadedViewerState.WordReady -> {
                        WordViewerContent(
                            document = st.doc,
                            fontScale = zoomScale,
                            paperMode = wordPaperMode,
                            searchQuery = searchQuery,
                            jumpToBlockIndex = jumpToBlock
                        )
                    }

                    is LoadedViewerState.ExcelReady -> {
                        ExcelViewerContent(
                            workbook = st.workbook,
                            zoomScale = zoomScale,
                            searchQuery = searchQuery
                        )
                    }

                    is LoadedViewerState.PptReady -> {
                        PowerPointViewerContent(
                            presentation = st.presentation,
                            initialSlide = record.lastPosition,
                            presenterMode = presenterMode,
                            onSlideChanged = onPositionChanged,
                            onTogglePresenterMode = { presenterMode = !presenterMode }
                        )
                    }
                }
            }

            // Material 3 Expressive HorizontalFloatingToolbar
            val canShowToolbar = !presenterMode && chromeVisible &&
                viewerState !is LoadedViewerState.Loading &&
                viewerState !is LoadedViewerState.Error

            AnimatedVisibility(
                visible = canShowToolbar,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                    colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
                ) {
                    when (viewerState) {
                        is LoadedViewerState.PdfReady -> {
                            IconButton(onClick = { zoomScale = (zoomScale - 0.3f).coerceAtLeast(1f) }) {
                                Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out")
                            }
                            IconButton(onClick = { zoomScale = (zoomScale + 0.3f).coerceAtMost(3.5f) }) {
                                Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in")
                            }
                            IconButton(onClick = { pdfNightInvert = !pdfNightInvert }) {
                                Icon(
                                    imageVector = if (pdfNightInvert) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "Toggle PDF Night Invert"
                                )
                            }
                            IconButton(onClick = { showOutlineSheet = true }) {
                                Icon(Icons.Rounded.FormatListBulleted, contentDescription = "Jump to page")
                            }
                        }

                        is LoadedViewerState.WordReady -> {
                            IconButton(onClick = { zoomScale = (zoomScale - 0.15f).coerceAtLeast(0.75f) }) {
                                Icon(Icons.Rounded.ZoomOut, contentDescription = "Smaller text")
                            }
                            IconButton(onClick = { zoomScale = (zoomScale + 0.15f).coerceAtMost(1.8f) }) {
                                Icon(Icons.Rounded.ZoomIn, contentDescription = "Larger text")
                            }
                            IconButton(onClick = { searchOpen = !searchOpen }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search text")
                            }
                            IconButton(onClick = {
                                wordPaperMode = when (wordPaperMode) {
                                    WordPaperMode.SYSTEM -> WordPaperMode.SEPIA
                                    WordPaperMode.SEPIA -> WordPaperMode.DARK
                                    WordPaperMode.DARK -> WordPaperMode.SYSTEM
                                }
                            }) {
                                Icon(
                                    imageVector = if (wordPaperMode == WordPaperMode.DARK) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = "Cycle paper theme"
                                )
                            }
                            if ((viewerState as LoadedViewerState.WordReady).doc.headings.isNotEmpty()) {
                                IconButton(onClick = { showOutlineSheet = true }) {
                                    Icon(Icons.Rounded.FormatListBulleted, contentDescription = "Headings")
                                }
                            }
                        }

                        is LoadedViewerState.ExcelReady -> {
                            IconButton(onClick = { zoomScale = (zoomScale - 0.15f).coerceAtLeast(0.7f) }) {
                                Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out grid")
                            }
                            IconButton(onClick = { zoomScale = (zoomScale + 0.15f).coerceAtMost(1.6f) }) {
                                Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in grid")
                            }
                            IconButton(onClick = { searchOpen = !searchOpen }) {
                                Icon(Icons.Rounded.Search, contentDescription = "Search cells")
                            }
                        }

                        is LoadedViewerState.PptReady -> {
                            IconButton(onClick = { presenterMode = true }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Fullscreen Presenter Mode")
                            }
                            IconButton(onClick = { showInfoSheet = true }) {
                                Icon(Icons.Rounded.Info, contentDescription = "Deck details")
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
    }

    // Headings / Page Jump Bottom Sheet
    if (showOutlineSheet) {
        ModalBottomSheet(
            onDismissRequest = { showOutlineSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                when (val st = viewerState) {
                    is LoadedViewerState.WordReady -> {
                        Text("Document Outline", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(st.doc.headings) { h ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            jumpToBlock = h.blockIndex
                                            showOutlineSheet = false
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Text(
                                        text = h.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (h.level == 1) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(
                                            start = (14 + (h.level - 1) * 12).dp,
                                            end = 14.dp,
                                            top = 12.dp,
                                            bottom = 12.dp
                                        )
                                    )
                                }
                            }
                        }
                    }

                    is LoadedViewerState.PdfReady -> {
                        Text("Jump to Page", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(st.engine.pageCount) { idx ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            jumpToPdfPage = idx
                                            showOutlineSheet = false
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow
                                ) {
                                    Text(
                                        text = "Page ${idx + 1}",
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    )
                                }
                            }
                        }
                    }

                    else -> {}
                }
            }
        }
    }

    // Document Info Bottom Sheet
    if (showInfoSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInfoSheet = false },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Document Info", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                InfoRow("File Name", record.displayName)
                InfoRow("Format", record.type.displayName)
                InfoRow("Size", formatFileSize(record.sizeBytes))
                when (val st = viewerState) {
                    is LoadedViewerState.PdfReady -> InfoRow("Pages", "${st.engine.pageCount}")
                    is LoadedViewerState.WordReady -> {
                        InfoRow("Word Count", "${st.doc.wordCount} words")
                        st.doc.author?.let { InfoRow("Author", it) }
                    }
                    is LoadedViewerState.ExcelReady -> InfoRow("Worksheets", "${st.workbook.sheetNames.size} (${st.workbook.sheetNames.joinToString(", ")})")
                    is LoadedViewerState.PptReady -> InfoRow("Slides", "${st.presentation.slides.size}")
                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

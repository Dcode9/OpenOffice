package com.dcode9.openoffice.ui.viewer

import android.net.Uri
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ViewAgenda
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.VerticalFloatingToolbar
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dcode9.openoffice.data.DocumentFileHelper
import com.dcode9.openoffice.data.DocumentPrintHelper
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
import com.dcode9.openoffice.nativecore.RustCoreBridge
import com.dcode9.openoffice.ui.adaptive.AdaptiveWindowInfo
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
    val haptics = LocalHapticFeedback.current

    var viewerState by remember(record.uriString) { mutableStateOf<LoadedViewerState>(LoadedViewerState.Loading) }
    var chromeVisible by remember { mutableStateOf(true) }
    var zoomScale by remember(record.uriString) { mutableFloatStateOf(1f) }
    var pdfSurfaceTheme by remember(record.uriString) {
        mutableStateOf(if (defaultPdfNightInvert) PdfSurfaceTheme.NIGHT else PdfSurfaceTheme.LIGHT)
    }
    var pdfTwoPageSpread by remember { mutableStateOf(false) }
    var wordPrintLayout by remember(record.uriString) { mutableStateOf(true) }
    var wordPaperMode by remember { mutableStateOf(WordPaperMode.SYSTEM) }
    var presenterMode by remember { mutableStateOf(false) }
    var activePrintWebView by remember { mutableStateOf<WebView?>(null) }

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

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val windowInfo = AdaptiveWindowInfo(maxWidth, maxHeight)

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
                                val modeTag = when (val st = viewerState) {
                                    is LoadedViewerState.WordReady -> if (wordPrintLayout && st.doc.supportsPrintLayout) " • Print Layout" else " • Reflow"
                                    is LoadedViewerState.ExcelReady -> " • ${st.workbook.engineLabel}"
                                    else -> ""
                                }
                                Text(
                                    text = "${record.type.shortLabel} • ${formatFileSize(record.sizeBytes)}$modeTag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            if (viewerState is LoadedViewerState.PdfReady || activePrintWebView != null) {
                                IconButton(onClick = {
                                    when (val st = viewerState) {
                                        is LoadedViewerState.PdfReady -> DocumentPrintHelper.printPdfFile(context, st.file, record.displayName)
                                        else -> activePrintWebView?.let { DocumentPrintHelper.printWebView(context, it, record.displayName) }
                                    }
                                }) {
                                    Icon(Icons.Rounded.Print, contentDescription = "Print document")
                                }
                            }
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
                Row(modifier = Modifier.fillMaxSize()) {
                    // Persistent Collapsible Outline Rail on Expanded Tablets (>= 840dp)
                    val showTabletOutline = windowInfo.isExpanded && !presenterMode && showOutlineSheet &&
                        (viewerState is LoadedViewerState.PdfReady || viewerState is LoadedViewerState.WordReady)
                    if (showTabletOutline) {
                        Surface(
                            modifier = Modifier
                                .width(270.dp)
                                .fillMaxHeight(),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            OutlineListContent(
                                viewerState = viewerState,
                                onJumpPdf = { jumpToPdfPage = it },
                                onJumpWord = {
                                    wordPrintLayout = false
                                    jumpToBlock = it
                                }
                            )
                        }
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        AnimatedVisibility(visible = searchOpen && !presenterMode) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                placeholder = { Text("Search inside ${record.type.shortLabel}…") },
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
                                            text = "Opening ${record.displayName}…",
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
                                            Text("Could not open file", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onErrorContainer)
                                            Spacer(Modifier.height(8.dp))
                                            Text(st.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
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
                                    surfaceTheme = pdfSurfaceTheme,
                                    twoPageSpread = pdfTwoPageSpread && windowInfo.isExpanded,
                                    searchQuery = searchQuery,
                                    jumpToPageRequest = jumpToPdfPage,
                                    onPageChanged = onPositionChanged,
                                    onZoomChange = { zoomScale = it },
                                    onToggleChrome = { chromeVisible = !chromeVisible }
                                )
                            }

                            is LoadedViewerState.WordReady -> {
                                WordViewerContent(
                                    document = st.doc,
                                    sourceFile = st.file,
                                    printLayoutMode = wordPrintLayout,
                                    fontScale = zoomScale,
                                    paperMode = wordPaperMode,
                                    searchQuery = searchQuery,
                                    jumpToBlockIndex = jumpToBlock,
                                    onWebViewReady = { activePrintWebView = it }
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
                                    sourceFile = st.file,
                                    initialSlide = record.lastPosition,
                                    presenterMode = presenterMode,
                                    windowInfo = windowInfo,
                                    onSlideChanged = onPositionChanged,
                                    onTogglePresenterMode = { presenterMode = !presenterMode },
                                    onWebViewReady = { activePrintWebView = it }
                                )
                            }
                        }
                    }
                }

                // Adaptive Floating Toolbar: Horizontal (Portrait Phone) vs Vertical (Landscape / Foldable / Tablet)
                val canShowToolbar = !presenterMode && chromeVisible &&
                    viewerState !is LoadedViewerState.Loading &&
                    viewerState !is LoadedViewerState.Error

                if (windowInfo.preferVerticalToolbar) {
                    AnimatedVisibility(
                        visible = canShowToolbar,
                        enter = slideInHorizontally { it } + fadeIn(),
                        exit = slideOutHorizontally { it } + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .displayCutoutPadding()
                            .padding(end = 12.dp)
                    ) {
                        VerticalFloatingToolbar(
                            expanded = true,
                            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
                        ) {
                            ViewerToolbarActions(
                                viewerState = viewerState,
                                isExpandedScreen = windowInfo.isExpanded,
                                pdfSurfaceTheme = pdfSurfaceTheme,
                                pdfTwoPageSpread = pdfTwoPageSpread,
                                wordPrintLayout = wordPrintLayout,
                                wordPaperMode = wordPaperMode,
                                onZoomOut = { zoomScale = (zoomScale - 0.2f).coerceAtLeast(0.75f) },
                                onZoomIn = { zoomScale = (zoomScale + 0.2f).coerceAtMost(3.2f) },
                                onToggleSearch = { searchOpen = !searchOpen },
                                onCyclePdfTheme = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    pdfSurfaceTheme = when (pdfSurfaceTheme) {
                                        PdfSurfaceTheme.LIGHT -> PdfSurfaceTheme.SEPIA
                                        PdfSurfaceTheme.SEPIA -> PdfSurfaceTheme.NIGHT
                                        PdfSurfaceTheme.NIGHT -> PdfSurfaceTheme.LIGHT
                                    }
                                },
                                onTogglePdfSpread = { pdfTwoPageSpread = !pdfTwoPageSpread },
                                onToggleWordLayout = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    wordPrintLayout = !wordPrintLayout
                                },
                                onCycleWordPaper = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    wordPaperMode = when (wordPaperMode) {
                                        WordPaperMode.SYSTEM -> WordPaperMode.SEPIA
                                        WordPaperMode.SEPIA -> WordPaperMode.DARK
                                        WordPaperMode.DARK -> WordPaperMode.SYSTEM
                                    }
                                },
                                onToggleOutline = { showOutlineSheet = !showOutlineSheet },
                                onStartPresenter = { presenterMode = true }
                            )
                        }
                    }
                } else {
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
                            ViewerToolbarActions(
                                viewerState = viewerState,
                                isExpandedScreen = false,
                                pdfSurfaceTheme = pdfSurfaceTheme,
                                pdfTwoPageSpread = pdfTwoPageSpread,
                                wordPrintLayout = wordPrintLayout,
                                wordPaperMode = wordPaperMode,
                                onZoomOut = { zoomScale = (zoomScale - 0.2f).coerceAtLeast(0.75f) },
                                onZoomIn = { zoomScale = (zoomScale + 0.2f).coerceAtMost(3.2f) },
                                onToggleSearch = { searchOpen = !searchOpen },
                                onCyclePdfTheme = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    pdfSurfaceTheme = when (pdfSurfaceTheme) {
                                        PdfSurfaceTheme.LIGHT -> PdfSurfaceTheme.SEPIA
                                        PdfSurfaceTheme.SEPIA -> PdfSurfaceTheme.NIGHT
                                        PdfSurfaceTheme.NIGHT -> PdfSurfaceTheme.LIGHT
                                    }
                                },
                                onTogglePdfSpread = { pdfTwoPageSpread = !pdfTwoPageSpread },
                                onToggleWordLayout = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    wordPrintLayout = !wordPrintLayout
                                },
                                onCycleWordPaper = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    wordPaperMode = when (wordPaperMode) {
                                        WordPaperMode.SYSTEM -> WordPaperMode.SEPIA
                                        WordPaperMode.SEPIA -> WordPaperMode.DARK
                                        WordPaperMode.DARK -> WordPaperMode.SYSTEM
                                    }
                                },
                                onToggleOutline = { showOutlineSheet = !showOutlineSheet },
                                onStartPresenter = { presenterMode = true }
                            )
                        }
                    }
                }
            }
        }

        // Modal Outline Sheet on Compact / Medium screens
        if (showOutlineSheet && !windowInfo.isExpanded) {
            ModalBottomSheet(
                onDismissRequest = { showOutlineSheet = false },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            ) {
                OutlineListContent(
                    viewerState = viewerState,
                    onJumpPdf = {
                        jumpToPdfPage = it
                        showOutlineSheet = false
                    },
                    onJumpWord = {
                        wordPrintLayout = false
                        jumpToBlock = it
                        showOutlineSheet = false
                    }
                )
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
                InfoRow("Engine", RustCoreBridge.engineInfo())
                when (val st = viewerState) {
                    is LoadedViewerState.PdfReady -> {
                        InfoRow("Pages", "${st.engine.pageCount}")
                        st.engine.author?.let { InfoRow("Author", it) }
                        if (st.engine.outline.isNotEmpty()) InfoRow("TOC Bookmarks", "${st.engine.outline.size}")
                    }
                    is LoadedViewerState.WordReady -> {
                        InfoRow("Word Count", "${st.doc.wordCount} words")
                        st.doc.author?.let { InfoRow("Author", it) }
                        InfoRow("Print Layout", if (st.doc.supportsPrintLayout) "docx-preview (Offline)" else "Reflow only")
                    }
                    is LoadedViewerState.ExcelReady -> {
                        InfoRow("Engine", st.workbook.engineLabel)
                        InfoRow("Worksheets", "${st.workbook.sheetNames.size} (${st.workbook.sheetNames.joinToString(", ")})")
                    }
                    is LoadedViewerState.PptReady -> {
                        InfoRow("Slides", "${st.presentation.slides.size}")
                        InfoRow("Renderer", st.presentation.engineLabel)
                    }
                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun ViewerToolbarActions(
    viewerState: LoadedViewerState,
    isExpandedScreen: Boolean,
    pdfSurfaceTheme: PdfSurfaceTheme,
    pdfTwoPageSpread: Boolean,
    wordPrintLayout: Boolean,
    wordPaperMode: WordPaperMode,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onToggleSearch: () -> Unit,
    onCyclePdfTheme: () -> Unit,
    onTogglePdfSpread: () -> Unit,
    onToggleWordLayout: () -> Unit,
    onCycleWordPaper: () -> Unit,
    onToggleOutline: () -> Unit,
    onStartPresenter: () -> Unit
) {
    when (viewerState) {
        is LoadedViewerState.PdfReady -> {
            IconButton(onClick = onZoomOut) { Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out") }
            IconButton(onClick = onZoomIn) { Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in") }
            IconButton(onClick = onToggleSearch) { Icon(Icons.Rounded.Search, contentDescription = "Search PDF text") }
            IconButton(onClick = onCyclePdfTheme) {
                Icon(
                    imageVector = if (pdfSurfaceTheme == PdfSurfaceTheme.NIGHT) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "Cycle Light/Sepia/Night"
                )
            }
            if (isExpandedScreen) {
                IconButton(onClick = onTogglePdfSpread) {
                    Icon(
                        imageVector = if (pdfTwoPageSpread) Icons.Rounded.ViewAgenda else Icons.Rounded.AutoStories,
                        contentDescription = "Toggle 2-page spread"
                    )
                }
            }
            IconButton(onClick = onToggleOutline) {
                Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "TOC & Pages")
            }
        }

        is LoadedViewerState.WordReady -> {
            if (viewerState.doc.supportsPrintLayout) {
                IconButton(onClick = onToggleWordLayout) {
                    Icon(
                        imageVector = if (wordPrintLayout) Icons.Rounded.ViewAgenda else Icons.Rounded.Description,
                        contentDescription = if (wordPrintLayout) "Switch to Reflow Reading" else "Switch to Print Layout"
                    )
                }
            }
            IconButton(onClick = onZoomOut) { Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out") }
            IconButton(onClick = onZoomIn) { Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in") }
            IconButton(onClick = onToggleSearch) { Icon(Icons.Rounded.Search, contentDescription = "Search text") }
            IconButton(onClick = onCycleWordPaper) {
                Icon(
                    imageVector = if (wordPaperMode == WordPaperMode.DARK) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "Cycle reading theme"
                )
            }
            if (viewerState.doc.headings.isNotEmpty()) {
                IconButton(onClick = onToggleOutline) {
                    Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "Headings")
                }
            }
        }

        is LoadedViewerState.ExcelReady -> {
            IconButton(onClick = onZoomOut) { Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out grid") }
            IconButton(onClick = onZoomIn) { Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in grid") }
            IconButton(onClick = onToggleSearch) { Icon(Icons.Rounded.Search, contentDescription = "Search cells") }
        }

        is LoadedViewerState.PptReady -> {
            IconButton(onClick = onStartPresenter) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Fullscreen Presenter Mode")
            }
        }

        else -> {}
    }
}

@Composable
private fun OutlineListContent(
    viewerState: LoadedViewerState,
    onJumpPdf: (Int) -> Unit,
    onJumpWord: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
    ) {
        when (viewerState) {
            is LoadedViewerState.WordReady -> {
                Text("Document Outline", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(viewerState.doc.headings) { h ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onJumpWord(h.blockIndex) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Text(
                                text = h.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (h.level == 1) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(
                                    start = (12 + (h.level - 1) * 10).dp,
                                    end = 12.dp,
                                    top = 10.dp,
                                    bottom = 10.dp
                                )
                            )
                        }
                    }
                }
            }

            is LoadedViewerState.PdfReady -> {
                val hasToc = viewerState.engine.outline.isNotEmpty()
                Text(
                    text = if (hasToc) "Table of Contents" else "Jump to Page",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hasToc) {
                        items(viewerState.engine.outline) { item ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpPdf(item.pageIndex) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(
                                        start = (12 + item.level * 10).dp,
                                        end = 12.dp,
                                        top = 10.dp,
                                        bottom = 10.dp
                                    ),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "P.${item.pageIndex + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    } else {
                        items(viewerState.engine.pageCount) { idx ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpPdf(idx) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Text(
                                    text = "Page ${idx + 1}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            else -> {}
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

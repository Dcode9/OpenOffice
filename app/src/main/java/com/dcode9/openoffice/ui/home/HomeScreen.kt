package com.dcode9.openoffice.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dcode9.openoffice.data.AppPreferences
import com.dcode9.openoffice.data.DocumentRecord
import com.dcode9.openoffice.data.DocumentType
import com.dcode9.openoffice.data.formatFileSize
import com.dcode9.openoffice.data.formatRelativeTime
import com.dcode9.openoffice.nativecore.RustCoreBridge
import com.dcode9.openoffice.ui.adaptive.AdaptiveWindowInfo
import com.dcode9.openoffice.ui.theme.formatVisualStyle

@Composable
fun HomeScreen(
    recentDocuments: List<DocumentRecord>,
    preferences: AppPreferences,
    isGeneratingSamples: Boolean,
    onOpenFilePicker: (DocumentType?) -> Unit,
    onOpenDocument: (DocumentRecord) -> Unit,
    onTogglePin: (DocumentRecord) -> Unit,
    onRemoveRecent: (DocumentRecord) -> Unit,
    onGenerateSamples: () -> Unit,
    onUpdateDynamicColor: (Boolean) -> Unit,
    onUpdateDarkMode: (String) -> Unit,
    onUpdatePdfInvert: (Boolean) -> Unit,
    onClearRecents: () -> Unit
) {
    val isDark = when (preferences.darkMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val haptics = LocalHapticFeedback.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var selectedFilter by remember { mutableStateOf<DocumentType?>(null) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var fabMenuExpanded by remember { mutableStateOf(false) }
    var previewSelectedDoc by remember(recentDocuments) { mutableStateOf(recentDocuments.firstOrNull()) }

    val pinnedDocs = remember(recentDocuments, selectedFilter, searchQuery) {
        recentDocuments.filter { doc ->
            doc.isPinned &&
                (selectedFilter == null || doc.type == selectedFilter) &&
                (searchQuery.isBlank() || doc.displayName.contains(searchQuery.trim(), ignoreCase = true))
        }
    }

    val filteredDocs = remember(recentDocuments, selectedFilter, searchQuery) {
        recentDocuments.filter { doc ->
            val matchesType = selectedFilter == null || doc.type == selectedFilter
            val matchesQuery = searchQuery.isBlank() ||
                doc.displayName.contains(searchQuery.trim(), ignoreCase = true)
            matchesType && matchesQuery
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val windowInfo = AdaptiveWindowInfo(maxWidth, maxHeight)

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                LargeFlexibleTopAppBar(
                    title = {
                        Text(
                            text = "OpenOffice",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    subtitle = {
                        Text(
                            text = if (recentDocuments.isEmpty()) {
                                "Word • Excel • PowerPoint • PDF"
                            } else {
                                "${recentDocuments.size} documents • Rust native engine"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    actions = {
                        IconButton(onClick = {
                            searchVisible = !searchVisible
                            if (!searchVisible) searchQuery = ""
                        }) {
                            Icon(
                                imageVector = if (searchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                                contentDescription = "Search documents"
                            )
                        }
                        IconButton(onClick = { showSettingsSheet = true }) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Appearance & Settings"
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior
                )
            },
            floatingActionButton = {
                // Material 3 Expressive FloatingActionButtonMenu for direct format opening
                FloatingActionButtonMenu(
                    expanded = fabMenuExpanded,
                    button = {
                        ToggleFloatingActionButton(
                            checked = fabMenuExpanded,
                            onCheckedChange = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                fabMenuExpanded = it
                            }
                        ) {
                            Icon(
                                imageVector = if (fabMenuExpanded) Icons.Rounded.Close else Icons.Rounded.Add,
                                contentDescription = if (fabMenuExpanded) "Close open menu" else "Open document"
                            )
                        }
                    }
                ) {
                    val menuItems: List<Triple<String, ImageVector, DocumentType?>> = listOf(
                        Triple("Any File", Icons.Rounded.FolderOpen, null),
                        Triple("PDF", Icons.Rounded.PictureAsPdf, DocumentType.PDF),
                        Triple("Word", Icons.Rounded.Description, DocumentType.WORD),
                        Triple("Excel / ODS", Icons.Rounded.TableChart, DocumentType.EXCEL),
                        Triple("PowerPoint", Icons.Rounded.Slideshow, DocumentType.POWERPOINT)
                    )
                    menuItems.forEach { (label, icon, type) ->
                        FloatingActionButtonMenuItem(
                            onClick = {
                                fabMenuExpanded = false
                                onOpenFilePicker(type)
                            },
                            icon = { Icon(icon, contentDescription = null) },
                            text = { Text(label) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            if (windowInfo.isExpanded && recentDocuments.isNotEmpty()) {
                // Tablet / Foldable / DeX Two-Pane Master-Detail Layout
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    HomeDocumentList(
                        modifier = Modifier
                            .weight(0.56f)
                            .fillMaxHeight(),
                        searchVisible = searchVisible,
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        selectedFilter = selectedFilter,
                        onFilterSelect = { selectedFilter = it },
                        pinnedDocs = pinnedDocs,
                        filteredDocs = filteredDocs,
                        hasAnyDocs = recentDocuments.isNotEmpty(),
                        isGeneratingSamples = isGeneratingSamples,
                        isDark = isDark,
                        selectedDocUri = previewSelectedDoc?.uriString,
                        onOpenFilePicker = onOpenFilePicker,
                        onSelectDoc = { previewSelectedDoc = it },
                        onOpenDocument = onOpenDocument,
                        onTogglePin = onTogglePin,
                        onRemoveRecent = onRemoveRecent,
                        onGenerateSamples = onGenerateSamples
                    )
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Box(
                        modifier = Modifier
                            .weight(0.44f)
                            .fillMaxHeight()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val activePreview = previewSelectedDoc ?: filteredDocs.firstOrNull()
                        if (activePreview != null) {
                            TabletDocumentDetailCard(
                                record = activePreview,
                                isDark = isDark,
                                onOpen = { onOpenDocument(activePreview) },
                                onTogglePin = { onTogglePin(activePreview) }
                            )
                        }
                    }
                }
            } else {
                HomeDocumentList(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    searchVisible = searchVisible,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    selectedFilter = selectedFilter,
                    onFilterSelect = { selectedFilter = it },
                    pinnedDocs = pinnedDocs,
                    filteredDocs = filteredDocs,
                    hasAnyDocs = recentDocuments.isNotEmpty(),
                    isGeneratingSamples = isGeneratingSamples,
                    isDark = isDark,
                    selectedDocUri = null,
                    onOpenFilePicker = onOpenFilePicker,
                    onSelectDoc = onOpenDocument,
                    onOpenDocument = onOpenDocument,
                    onTogglePin = onTogglePin,
                    onRemoveRecent = onRemoveRecent,
                    onGenerateSamples = onGenerateSamples
                )
            }
        }
    }

    if (showSettingsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
        ) {
            SettingsSheetContent(
                preferences = preferences,
                onUpdateDynamicColor = onUpdateDynamicColor,
                onUpdateDarkMode = onUpdateDarkMode,
                onUpdatePdfInvert = onUpdatePdfInvert,
                onGenerateSamples = {
                    showSettingsSheet = false
                    onGenerateSamples()
                },
                onClearRecents = {
                    onClearRecents()
                    showSettingsSheet = false
                }
            )
        }
    }
}

@Composable
private fun HomeDocumentList(
    modifier: Modifier,
    searchVisible: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    selectedFilter: DocumentType?,
    onFilterSelect: (DocumentType?) -> Unit,
    pinnedDocs: List<DocumentRecord>,
    filteredDocs: List<DocumentRecord>,
    hasAnyDocs: Boolean,
    isGeneratingSamples: Boolean,
    isDark: Boolean,
    selectedDocUri: String?,
    onOpenFilePicker: (DocumentType?) -> Unit,
    onSelectDoc: (DocumentRecord) -> Unit,
    onOpenDocument: (DocumentRecord) -> Unit,
    onTogglePin: (DocumentRecord) -> Unit,
    onRemoveRecent: (DocumentRecord) -> Unit,
    onGenerateSamples: () -> Unit
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "search_bar") {
            AnimatedVisibility(
                visible = searchVisible,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search documents by filename…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    )
                )
            }
        }

        // Material 3 Expressive Connected Button Group filter
        item(key = "filter_group") {
            val filterOptions: List<Pair<String, DocumentType?>> = listOf(
                "All" to null,
                "PDF" to DocumentType.PDF,
                "Word" to DocumentType.WORD,
                "Excel" to DocumentType.EXCEL,
                "Slides" to DocumentType.POWERPOINT
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            ) {
                filterOptions.forEachIndexed { index, (label, type) ->
                    ToggleButton(
                        checked = selectedFilter == type,
                        onCheckedChange = { onFilterSelect(type) },
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            filterOptions.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        }
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }
        }

        // Pinned / Favorites Horizontal Shelf
        if (pinnedDocs.isNotEmpty()) {
            item(key = "pinned_header") {
                Text(
                    text = "Pinned",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            item(key = "pinned_shelf") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(pinnedDocs, key = { "pin_${it.uriString}" }) { doc ->
                        PinnedCard(doc = doc, isDark = isDark, onClick = { onOpenDocument(doc) })
                    }
                }
            }
        }

        // Recents Header
        item(key = "recents_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (selectedFilter == null) "Recent Documents" else "${selectedFilter.shortLabel} Documents",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (filteredDocs.isNotEmpty()) {
                    Text(
                        text = "${filteredDocs.size} files",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (filteredDocs.isEmpty()) {
            item(key = "empty_state") {
                EmptyDocumentsHero(
                    hasAnyDocs = hasAnyDocs,
                    isGeneratingSamples = isGeneratingSamples,
                    onOpenFilePicker = { onOpenFilePicker(selectedFilter) },
                    onGenerateSamples = onGenerateSamples
                )
            }
        } else {
            items(filteredDocs, key = { it.uriString }) { doc ->
                DocumentRowCard(
                    record = doc,
                    isDark = isDark,
                    isSelected = selectedDocUri == doc.uriString,
                    onClick = { onSelectDoc(doc) },
                    onTogglePin = { onTogglePin(doc) },
                    onRemove = { onRemoveRecent(doc) }
                )
            }
        }
    }
}

@Composable
private fun PinnedCard(
    doc: DocumentRecord,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val style = formatVisualStyle(doc.type, isDark)
    Surface(
        modifier = Modifier
            .width(164.dp)
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(style.shape)
                    .background(style.containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = documentTypeIcon(doc.type),
                    contentDescription = null,
                    tint = style.accentColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = doc.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${doc.type.shortLabel} • ${formatFileSize(doc.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TabletDocumentDetailCard(
    record: DocumentRecord,
    isDark: Boolean,
    onOpen: () -> Unit,
    onTogglePin: () -> Unit
) {
    val style = formatVisualStyle(record.type, isDark)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(style.shape)
                    .background(style.containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = documentTypeIcon(record.type),
                    contentDescription = null,
                    tint = style.accentColor,
                    modifier = Modifier.size(34.dp)
                )
            }
            Text(
                text = record.displayName,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${record.type.displayName} • ${formatFileSize(record.sizeBytes)} • ${formatRelativeTime(record.lastOpenedMillis)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onOpen) {
                    Text("Open Document")
                }
                FilledTonalButton(onClick = onTogglePin) {
                    Text(if (record.isPinned) "Unpin" else "Pin")
                }
            }
        }
    }
}

@Composable
private fun DocumentRowCard(
    record: DocumentRecord,
    isDark: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRemove: () -> Unit
) {
    val style = formatVisualStyle(record.type, isDark)
    val resumeTag = when {
        record.lastPosition > 0 && record.type == DocumentType.PDF -> " • Page ${record.lastPosition + 1}"
        record.lastPosition > 0 && record.type == DocumentType.POWERPOINT -> " • Slide ${record.lastPosition + 1}"
        else -> ""
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        else MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(style.shape)
                    .background(style.containerColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = documentTypeIcon(record.type),
                    contentDescription = record.type.shortLabel,
                    tint = style.accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${record.type.shortLabel} • ${formatFileSize(record.sizeBytes)} • ${formatRelativeTime(record.lastOpenedMillis)}$resumeTag",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePin) {
                Icon(
                    imageVector = if (record.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (record.isPinned) "Unpin" else "Pin",
                    tint = if (record.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove from recents",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EmptyDocumentsHero(
    hasAnyDocs: Boolean,
    isGeneratingSamples: Boolean,
    onOpenFilePicker: () -> Unit,
    onGenerateSamples: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                if (isGeneratingSamples) {
                    ContainedLoadingIndicator()
                } else {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                text = if (hasAnyDocs) "No matching documents" else "Open any Office or PDF file",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (hasAnyDocs) {
                    "Try clearing the search query or switching the format filter."
                } else {
                    "Powered by a native Rust core & open-source offline renderers for .docx, .xlsx, .xls, .ods, .csv, .pptx, and .pdf."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onOpenFilePicker) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Browse files")
                }
                if (!hasAnyDocs) {
                    FilledTonalButton(
                        onClick = onGenerateSamples,
                        enabled = !isGeneratingSamples
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Try samples")
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSheetContent(
    preferences: AppPreferences,
    onUpdateDynamicColor: (Boolean) -> Unit,
    onUpdateDarkMode: (String) -> Unit,
    onUpdatePdfInvert: (Boolean) -> Unit,
    onGenerateSamples: () -> Unit,
    onClearRecents: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Appearance & Engine", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            text = RustCoreBridge.engineInfo(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Theme", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val modes = listOf("system" to "System", "light" to "Light", "dark" to "Dark")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
            ) {
                modes.forEachIndexed { idx, (key, label) ->
                    ToggleButton(
                        checked = preferences.darkMode == key,
                        onCheckedChange = { onUpdateDarkMode(key) },
                        modifier = Modifier.weight(1f),
                        shapes = when (idx) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        }
                    ) {
                        Text(label)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Material You Dynamic Color", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Adapt palette from your Android wallpaper",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = preferences.useDynamicColor, onCheckedChange = onUpdateDynamicColor)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("PDF Night Reading Invert", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Start PDFs in eye-comfort dark mode",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = preferences.pdfNightInvert, onCheckedChange = onUpdatePdfInvert)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(onClick = onGenerateSamples, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Load Samples")
            }
            FilledTonalButton(onClick = onClearRecents, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Clear Recents")
            }
        }
    }
}

fun documentTypeIcon(type: DocumentType): ImageVector = when (type) {
    DocumentType.PDF -> Icons.Rounded.PictureAsPdf
    DocumentType.WORD -> Icons.Rounded.Description
    DocumentType.EXCEL -> Icons.Rounded.TableChart
    DocumentType.POWERPOINT -> Icons.Rounded.Slideshow
}

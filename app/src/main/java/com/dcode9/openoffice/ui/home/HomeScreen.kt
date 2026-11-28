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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dcode9.openoffice.data.AppPreferences
import com.dcode9.openoffice.data.DocumentRecord
import com.dcode9.openoffice.data.DocumentType
import com.dcode9.openoffice.data.formatFileSize
import com.dcode9.openoffice.data.formatRelativeTime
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
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    var selectedFilter by remember { mutableStateOf<DocumentType?>(null) }
    var searchVisible by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val filteredDocs = remember(recentDocuments, selectedFilter, searchQuery) {
        recentDocuments.filter { doc ->
            val matchesType = selectedFilter == null || doc.type == selectedFilter
            val matchesQuery = searchQuery.isBlank() ||
                doc.displayName.contains(searchQuery.trim(), ignoreCase = true)
            matchesType && matchesQuery
        }
    }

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
                        text = "Word • Excel • PowerPoint • PDF",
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
            ExtendedFloatingActionButton(
                onClick = { onOpenFilePicker(selectedFilter) },
                shape = RoundedCornerShape(22.dp),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                icon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                text = { Text("Open file", fontWeight = FontWeight.SemiBold) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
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
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Filter recent files by name...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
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

            // Quick Format Launch Cards (2x2 expressive grid)
            item(key = "format_cards") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FormatQuickCard(
                            type = DocumentType.PDF,
                            count = recentDocuments.count { it.type == DocumentType.PDF },
                            isDark = isDark,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenFilePicker(DocumentType.PDF) }
                        )
                        FormatQuickCard(
                            type = DocumentType.WORD,
                            count = recentDocuments.count { it.type == DocumentType.WORD },
                            isDark = isDark,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenFilePicker(DocumentType.WORD) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FormatQuickCard(
                            type = DocumentType.EXCEL,
                            count = recentDocuments.count { it.type == DocumentType.EXCEL },
                            isDark = isDark,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenFilePicker(DocumentType.EXCEL) }
                        )
                        FormatQuickCard(
                            type = DocumentType.POWERPOINT,
                            count = recentDocuments.count { it.type == DocumentType.POWERPOINT },
                            isDark = isDark,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenFilePicker(DocumentType.POWERPOINT) }
                        )
                    }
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
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    filterOptions.forEachIndexed { index, (label, type) ->
                        val checked = selectedFilter == type
                        ToggleButton(
                            checked = checked,
                            onCheckedChange = { selectedFilter = type },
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

            // Section Header
            item(key = "recents_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (selectedFilter == null) "Recent Documents" else "${selectedFilter!!.shortLabel} Documents",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (recentDocuments.isEmpty() && !isGeneratingSamples) {
                        Text(
                            text = "Offline & Instant",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (recentDocuments.isNotEmpty()) {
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
                        hasAnyDocs = recentDocuments.isNotEmpty(),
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
                        onClick = { onOpenDocument(doc) },
                        onTogglePin = { onTogglePin(doc) },
                        onRemove = { onRemoveRecent(doc) }
                    )
                }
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
private fun FormatQuickCard(
    type: DocumentType,
    count: Int,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val style = formatVisualStyle(type, isDark)
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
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
                    imageVector = documentTypeIcon(type),
                    contentDescription = type.displayName,
                    tint = style.accentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = type.shortLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = if (count > 0) "$count recent" else "Tap to open",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DocumentRowCard(
    record: DocumentRecord,
    isDark: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRemove: () -> Unit
) {
    val style = formatVisualStyle(record.type, isDark)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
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
                    text = "${record.type.shortLabel} • ${formatFileSize(record.sizeBytes)} • ${formatRelativeTime(record.lastOpenedMillis)}",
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
                    "View .docx, .xlsx, .pptx, .csv, and .pdf files offline at native speed—or load a ready-made sample pack."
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

        // Theme Mode connected button group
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

        // Dynamic Color Switch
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

        // PDF Night Invert Switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("PDF Night Reading Invert", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Invert bright white PDF pages for dark reading",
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
            FilledTonalButton(
                onClick = onGenerateSamples,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Load Samples")
            }
            FilledTonalButton(
                onClick = onClearRecents,
                modifier = Modifier.weight(1f)
            ) {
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

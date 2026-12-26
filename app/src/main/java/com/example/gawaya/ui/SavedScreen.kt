package com.example.gawaya.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.gawaya.data.ArabicNormalizer
import com.example.gawaya.data.CollectionEntity
import com.example.gawaya.data.DailyHelpers
import com.example.gawaya.data.DateBucket
import com.example.gawaya.data.ItemType
import com.example.gawaya.data.SavedItemEntity
import com.example.gawaya.data.SortOrder
import com.example.gawaya.data.SearchPeriod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface FeedRow {
    data class Header(val bucket: DateBucket) : FeedRow
    data class Entry(val item: SavedItemEntity) : FeedRow
}

@Composable
fun SavedScreen(
    mainItems: List<SavedItemEntity>,
    sortOrder: SortOrder = SortOrder.NEWEST,
    onSortOrderChange: (SortOrder) -> Unit = {},
    searchResults: List<SavedItemEntity>,
    isSearching: Boolean,
    searchQuery: String,
    selectedType: ItemType?,
    selectedPeriod: SearchPeriod,
    selectedCollectionId: Long?,
    recentSearches: List<String>,
    filterRowExpanded: Boolean,
    selectedIds: Set<Long>,
    collections: List<CollectionEntity>,
    showSearchHint: Boolean,
    showMultiSelectHint: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onCommitSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onTypeSelected: (ItemType?) -> Unit,
    onPeriodSelected: (SearchPeriod) -> Unit,
    onCollectionFilterSelected: (Long?) -> Unit,
    onToggleFilterRow: () -> Unit,
    onClearSearch: () -> Unit,
    onItemClick: (Long) -> Unit,
    onItemLongClick: (Long) -> Unit,
    onClearSelection: () -> Unit,
    onAssignCollection: (Long?) -> Unit,
    onArchiveSelection: () -> Unit,
    onVaultSelection: () -> Unit,
    onDeleteSelection: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenQuickSave: () -> Unit,
    onDismissSearchHint: () -> Unit,
    onDismissMultiSelectHint: () -> Unit,
    onOpenVoiceNote: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportDoneMsg = stringResource(R.string.export_md_done)
    val exportErrorMsg = stringResource(R.string.export_md_error)
    val defaultHeading = searchQuery.trim().ifBlank { stringResource(R.string.tab_saved) }
    val exportMdLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) {
            val snapshot = searchResults.toList()
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val md = DailyHelpers.exportItemsToMarkdown(defaultHeading, snapshot)
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(md.toByteArray(Charsets.UTF_8))
                        } ?: error("Null output stream")
                    }.isSuccess
                }
                Toast.makeText(
                    context,
                    if (ok) exportDoneMsg else exportErrorMsg,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val selectionMode = selectedIds.isNotEmpty()
    val hasActiveFilter = selectedType != null || selectedPeriod != SearchPeriod.ANY || selectedCollectionId != null
    val showFilters = filterRowExpanded || searchQuery.isNotBlank() || hasActiveFilter
    var showCollectionPicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Pre-group main feed by date bucket for smooth 5,000-item scrolling.
    // Pinned items always come first under their own header, then the rest by the chosen order.
    val groupedRows = remember(mainItems, sortOrder) {
        if (mainItems.isEmpty()) {
            emptyList()
        } else {
            val now = System.currentTimeMillis()
            val out = ArrayList<FeedRow>(mainItems.size + 6)
            val pinned = mainItems.filter { it.isPinned }
            if (pinned.isNotEmpty()) {
                out.add(FeedRow.Header(DateBucket.PINNED))
                pinned.forEach { out.add(FeedRow.Entry(it)) }
            }
            val rest = mainItems.filterNot { it.isPinned }
            if (sortOrder == SortOrder.TITLE) {
                // Alphabetical order has no meaningful day sections, so no date headers.
                rest.sortedWith(
                    compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.ifBlank { it.content } }
                ).forEach { out.add(FeedRow.Entry(it)) }
            } else {
                val ordered = if (sortOrder == SortOrder.OLDEST) rest.sortedBy { it.createdAt } else rest
                var lastBucket: DateBucket? = null
                for (item in ordered) {
                    val bucket = dateBucketFor(item.createdAt, now)
                    if (bucket != lastBucket) {
                        out.add(FeedRow.Header(bucket))
                        lastBucket = bucket
                    }
                    out.add(FeedRow.Entry(item))
                }
            }
            out
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (selectionMode) {
            // Multi-select top bar matching exact GawayaTabTopBar height so layout never shifts
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClearSelection) {
                    Icon(
                        imageVector = GawayaIcons.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.selected_count, selectedIds.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { showCollectionPicker = true },
                    modifier = Modifier.testTag("bulk_collection_button")
                ) {
                    Icon(
                        imageVector = GawayaIcons.FolderOpen,
                        contentDescription = stringResource(R.string.action_collection),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onArchiveSelection,
                    modifier = Modifier.testTag("bulk_archive_button")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Archive,
                        contentDescription = stringResource(R.string.action_archive),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onVaultSelection,
                    modifier = Modifier.testTag("bulk_vault_button")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Lock,
                        contentDescription = stringResource(R.string.action_move_to_vault),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.testTag("bulk_delete_button")
                ) {
                    Icon(
                        imageVector = GawayaIcons.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        } else {
            // Top bar: app name "جوايا" on start/right, settings icon on end/left
            GawayaTabTopBar(
                title = stringResource(R.string.app_name),
                trailingContent = {
                    IconButton(
                        onClick = onOpenVoiceNote,
                        modifier = Modifier.testTag("open_voice_note_button")
                    ) {
                        Icon(
                            imageVector = GawayaIcons.Mic,
                            contentDescription = stringResource(R.string.voice_btn_label),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("open_settings_button")
                    ) {
                        Icon(
                            imageVector = GawayaIcons.Settings,
                            contentDescription = stringResource(R.string.action_settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }

        // Always-visible persistent search field (constant 52.dp height so clear button never shifts layout)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .background(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .border(
                        width = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = GawayaIcons.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (searchQuery.isNotBlank()) onCommitSearch(searchQuery)
                            }
                        ),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_input")
                    )
                }
                if (searchQuery.isNotEmpty() || hasActiveFilter) {
                    IconButton(
                        onClick = onClearSearch,
                        modifier = Modifier.testTag("clear_search_button")
                    ) {
                        Icon(
                            imageVector = GawayaIcons.Close,
                            contentDescription = stringResource(R.string.action_clear_filter),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .widthIn(min = 52.dp)
                    .heightIn(min = 52.dp)
                    .background(
                        color = if (filterRowExpanded || hasActiveFilter) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(12.dp)
                    )
                    .border(
                        width = 0.75.dp,
                        color = if (filterRowExpanded || hasActiveFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onToggleFilterRow() }
                    .padding(horizontal = 12.dp)
                    .testTag("toggle_filter_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = GawayaIcons.Tune,
                    contentDescription = stringResource(R.string.action_filter),
                    tint = if (filterRowExpanded || hasActiveFilter) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Hidden by default: type, period, and collection filters work simultaneously
        AnimatedVisibility(visible = showFilters) {
            Column(modifier = Modifier.padding(top = 8.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChipItem(
                        label = stringResource(R.string.filter_all),
                        selected = selectedType == null,
                        onClick = { onTypeSelected(null) }
                    )
                    ItemType.entries.forEach { t ->
                        FilterChipItem(
                            label = stringResource(t.labelRes()),
                            selected = selectedType == t,
                            onClick = { onTypeSelected(if (selectedType == t) null else t) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        SearchPeriod.ANY to R.string.period_any,
                        SearchPeriod.WEEK to R.string.period_week,
                        SearchPeriod.MONTH to R.string.period_month,
                        SearchPeriod.YEAR to R.string.period_year
                    ).forEach { (period, labelRes) ->
                        FilterChipItem(
                            label = stringResource(labelRes),
                            selected = selectedPeriod == period,
                            onClick = { onPeriodSelected(period) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SortOrder.entries.forEach { order ->
                        FilterChipItem(
                            label = stringResource(order.labelRes()),
                            selected = sortOrder == order,
                            onClick = { onSortOrderChange(order) }
                        )
                    }
                }
                if (collections.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChipItem(
                            label = stringResource(R.string.filter_all),
                            selected = selectedCollectionId == null,
                            onClick = { onCollectionFilterSelected(null) }
                        )
                        collections.forEach { col ->
                            FilterChipItem(
                                label = col.name,
                                selected = selectedCollectionId == col.id,
                                onClick = {
                                    onCollectionFilterSelected(if (selectedCollectionId == col.id) null else col.id)
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        val imeInsets = WindowInsets.ime.asPaddingValues()
        val bottomScrollPadding = imeInsets.calculateBottomPadding() + 88.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomScrollPadding)
        ) {
            if (!isSearching && recentSearches.isNotEmpty()) {
                item(key = "recent_searches", contentType = "recent") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = GawayaIcons.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.search_recent_header),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { heading() }
                            )
                            TextButton(
                                onClick = onClearRecentSearches,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("clear_recent_searches_btn")
                            ) {
                                Text(
                                    text = stringResource(R.string.search_clear_recent),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            recentSearches.forEach { recent ->
                                FilterChipItem(
                                    label = recent,
                                    selected = false,
                                    onClick = {
                                        onSearchQueryChange(recent)
                                        onCommitSearch(recent)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (showSearchHint && mainItems.isNotEmpty() && !isSearching) {
                item(key = "hint_search", contentType = "hint") {
                    OneTimeHintBanner(
                        text = stringResource(R.string.hint_search),
                        onDismiss = onDismissSearchHint
                    )
                }
            } else if (showMultiSelectHint && mainItems.size >= 2 && !isSearching && !selectionMode) {
                item(key = "hint_multiselect", contentType = "hint") {
                    OneTimeHintBanner(
                        text = stringResource(R.string.hint_multiselect),
                        onDismiss = onDismissMultiSelectHint
                    )
                }
            }

            if (isSearching) {
                if (searchResults.isEmpty()) {
                    item(key = "empty_search", contentType = "empty") {
                        EmptyStateView(
                            message = stringResource(R.string.empty_search),
                            actionLabel = stringResource(R.string.empty_search_action),
                            onAction = onClearSearch
                        )
                    }
                } else {
                    item(key = "export_search_md", contentType = "export") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = {
                                    exportMdLauncher.launch(DailyHelpers.sanitizeMarkdownFileName(defaultHeading))
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("export_search_md_btn")
                            ) {
                                Icon(
                                    imageVector = GawayaIcons.FileDownload,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_export_md),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    items(
                        items = searchResults,
                        key = { it.id },
                        contentType = { "row" }
                    ) { item ->
                        val sourceLabel = if (searchQuery.isNotBlank()) {
                            stringResource(ArabicNormalizer.detectMatchSource(item, searchQuery).labelRes())
                        } else null
                        SavedItemRow(
                            item = item,
                            isSelected = item.id in selectedIds,
                            selectionMode = selectionMode,
                            highlightQuery = searchQuery,
                            matchSourceLabel = sourceLabel,
                            onClick = {
                                if (searchQuery.isNotBlank()) onCommitSearch(searchQuery)
                                if (selectionMode) onItemLongClick(item.id)
                                else onItemClick(item.id)
                            },
                            onLongClick = { onItemLongClick(item.id) }
                        )
                    }
                }
            } else {
                if (groupedRows.isEmpty()) {
                    item(key = "empty_main", contentType = "empty") {
                        EmptyStateView(
                            message = stringResource(R.string.empty_saved),
                            actionLabel = stringResource(R.string.empty_saved_action),
                            onAction = onOpenQuickSave
                        )
                    }
                } else {
                    items(
                        items = groupedRows,
                        key = { row ->
                            when (row) {
                                is FeedRow.Header -> "hdr_${row.bucket.name}"
                                is FeedRow.Entry -> row.item.id
                            }
                        },
                        contentType = { row ->
                            when (row) {
                                is FeedRow.Header -> "header"
                                is FeedRow.Entry -> "row"
                            }
                        }
                    ) { row ->
                        when (row) {
                            is FeedRow.Header -> DateSectionHeader(label = stringResource(row.bucket.labelRes()))
                            is FeedRow.Entry -> {
                                val item = row.item
                                SavedItemRow(
                                    item = item,
                                    isSelected = item.id in selectedIds,
                                    selectionMode = selectionMode,
                                    onClick = {
                                        if (selectionMode) onItemLongClick(item.id)
                                        else onItemClick(item.id)
                                    },
                                    onLongClick = { onItemLongClick(item.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            title = {
                Text(
                    text = stringResource(R.string.delete_confirm_title_bulk, selectedIds.size),
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.delete_confirm_body_bulk),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                GawayaDialogConfirmButton(
                    text = stringResource(R.string.action_delete),
                    isDanger = true,
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteSelection()
                    },
                    modifier = Modifier.testTag("bulk_delete_confirm_button")
                )
            },
            dismissButton = {
                GawayaDialogDismissButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.testTag("bulk_delete_cancel_button")
                )
            }
        )
    }

    if (showCollectionPicker) {
        CollectionPickerDialog(
            collections = collections,
            currentCollectionId = null,
            onSelect = { colId ->
                showCollectionPicker = false
                onAssignCollection(colId)
            },
            onDismiss = { showCollectionPicker = false }
        )
    }
}

@Composable
private fun FilterChipItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .background(
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp)
            )
            .border(
                width = if (selected) 1.dp else 0.75.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

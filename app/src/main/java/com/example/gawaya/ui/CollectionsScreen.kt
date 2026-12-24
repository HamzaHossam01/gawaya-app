package com.example.gawaya.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.gawaya.data.CollectionWithCount
import com.example.gawaya.data.DailyHelpers
import com.example.gawaya.data.ItemType
import com.example.gawaya.data.SavedItemEntity
import com.example.gawaya.data.SmartCollection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CollectionsScreen(
    smartCounts: SmartCollectionCounts,
    collections: List<CollectionWithCount>,
    onOpenSmart: (SmartCollection) -> Unit,
    onOpenCollection: (Long, String) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDeleteCollection: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    showCollectionsHint: Boolean = false,
    onDismissCollectionsHint: () -> Unit = {}
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<CollectionWithCount?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        GawayaTabTopBar(
            title = stringResource(R.string.tab_collections),
            trailingContent = {
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("collections_settings_button")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        val imeInsets = WindowInsets.ime.asPaddingValues()
        val bottomScrollPadding = imeInsets.calculateBottomPadding() + 88.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomScrollPadding)
        ) {
            if (showCollectionsHint) {
                item(key = "hint_collections") {
                    OneTimeHintBanner(
                        text = stringResource(R.string.hint_collections),
                        onDismiss = onDismissCollectionsHint
                    )
                }
            }
            item {
                SectionLabel(stringResource(R.string.collections_auto_header))
            }
            item {
                CollectionRow(
                    icon = GawayaIcons.Inbox,
                    label = stringResource(R.string.collections_uncategorized),
                    count = smartCounts.uncategorized,
                    onClick = { onOpenSmart(SmartCollection.UNCATEGORIZED) }
                )
                CollectionRow(
                    icon = GawayaIcons.Schedule,
                    label = stringResource(R.string.collections_last_week),
                    count = smartCounts.lastWeek,
                    onClick = { onOpenSmart(SmartCollection.LAST_WEEK) }
                )
                CollectionRow(
                    icon = GawayaIcons.Image,
                    label = stringResource(R.string.collections_images),
                    count = smartCounts.images,
                    onClick = { onOpenSmart(SmartCollection.IMAGES) }
                )
                CollectionRow(
                    icon = GawayaIcons.Link,
                    label = stringResource(R.string.collections_links),
                    count = smartCounts.links,
                    onClick = { onOpenSmart(SmartCollection.LINKS) }
                )
                CollectionRow(
                    icon = GawayaIcons.Archive,
                    label = stringResource(R.string.collections_archive),
                    count = smartCounts.archive,
                    onClick = { onOpenSmart(SmartCollection.ARCHIVE) }
                )
                CollectionRow(
                    icon = GawayaIcons.DeleteOutline,
                    label = stringResource(R.string.collections_trash),
                    count = smartCounts.trash,
                    onClick = { onOpenSmart(SmartCollection.TRASH) }
                )
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.collections_custom_header),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.2.sp
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                    )
                    TextButton(
                        onClick = { showCreateDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("create_collection_button")
                    ) {
                        Icon(
                            imageVector = GawayaIcons.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.collections_new),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }

            if (collections.isEmpty()) {
                item {
                    EmptyStateView(
                        message = stringResource(R.string.empty_custom_collections),
                        actionLabel = stringResource(R.string.collections_new),
                        onAction = { showCreateDialog = true }
                    )
                }
            } else {
                items(collections, key = { it.id }) { col ->
                    CollectionRow(
                        icon = GawayaIcons.FolderOpen,
                        label = col.name,
                        count = col.itemCount,
                        onClick = { onOpenCollection(col.id, col.name) },
                        onDelete = { pendingDelete = col }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        val activeLang = LocalAppLanguage.current
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = {
                ProvideLocalizedDialogContent(activeLang) {
                    Text(stringResource(R.string.collections_new), style = MaterialTheme.typography.titleMedium)
                }
            },
            text = {
                ProvideLocalizedDialogContent(activeLang) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.collections_name_hint)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_collection_name_input")
                    )
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(activeLang) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.action_create),
                        onClick = {
                            if (name.trim().isNotEmpty()) {
                                onCreateCollection(name.trim())
                                showCreateDialog = false
                            }
                        },
                        modifier = Modifier.testTag("confirm_create_collection")
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(activeLang) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { showCreateDialog = false }
                    )
                }
            }
        )
    }

    pendingDelete?.let { col ->
        val activeLang = LocalAppLanguage.current
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = {
                ProvideLocalizedDialogContent(activeLang) {
                    Text(stringResource(R.string.collections_delete_title))
                }
            },
            text = {
                ProvideLocalizedDialogContent(activeLang) {
                    Text(stringResource(R.string.collections_delete_msg))
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(activeLang) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.action_delete),
                        isDanger = true,
                        onClick = {
                            onDeleteCollection(col.id)
                            pendingDelete = null
                        }
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(activeLang) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { pendingDelete = null }
                    )
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .semantics { heading() }
            .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun CollectionRow(
    icon: ImageVector,
    label: String,
    count: Int,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = 20.dp, end = if (onDelete != null) 8.dp else 20.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (count > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = CircleShape,
                        border = BorderStroke(
                            width = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.collections_count, count),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                .widthIn(min = 10.dp)
                        )
                    }
                }
            }
            if (onDelete != null) {
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = GawayaIcons.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 52.dp, end = 20.dp),
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

@Composable
fun CollectionItemsScreen(
    title: String,
    items: List<SavedItemEntity>,
    isTrash: Boolean,
    isArchive: Boolean,
    onBack: () -> Unit,
    onItemClick: (Long) -> Unit,
    onRestore: (Long) -> Unit,
    onHardDelete: (Long) -> Unit,
    onEmptyTrash: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportDoneMsg = stringResource(R.string.export_md_done)
    val exportErrorMsg = stringResource(R.string.export_md_error)
    val exportMdLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) {
            val snapshot = items.toList()
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        val md = DailyHelpers.exportItemsToMarkdown(title, snapshot)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        GawayaSubTopBar(
            title = title,
            onBack = onBack,
            trailingContent = {
                if (!isTrash && items.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            exportMdLauncher.launch(DailyHelpers.sanitizeMarkdownFileName(title))
                        },
                        modifier = Modifier.testTag("export_collection_md_btn")
                    ) {
                        Icon(
                            imageVector = GawayaIcons.FileDownload,
                            contentDescription = stringResource(R.string.action_export_md),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isTrash && items.isNotEmpty()) {
                    TextButton(
                        onClick = onEmptyTrash,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_empty_trash),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        )
        if (isTrash) {
            Text(
                text = stringResource(R.string.settings_trash_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
            )
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        val navInsets = WindowInsets.navigationBars.asPaddingValues()
        val imeInsets = WindowInsets.ime.asPaddingValues()
        val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
        val bottomScrollPadding = navInsets.calculateBottomPadding() +
            imeInsets.calculateBottomPadding() +
            cutoutInsets.calculateBottomPadding() +
            24.dp

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = bottomScrollPadding)
        ) {
            if (items.isEmpty()) {
                item {
                    val emptyMsg = when {
                        isTrash -> R.string.empty_trash
                        isArchive -> R.string.empty_archive
                        else -> R.string.empty_collection
                    }
                    val actionLabel = if (!isTrash && !isArchive) {
                        stringResource(R.string.empty_collection_action)
                    } else null
                    EmptyStateView(
                        message = stringResource(emptyMsg),
                        actionLabel = actionLabel,
                        onAction = if (actionLabel != null) onBack else null
                    )
                }
            } else if (isTrash) {
                items(items, key = { it.id }) { item ->
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = itemTypeIcon(ItemType.fromString(item.type)),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatRelativeTime(context, item.deletedAt ?: item.updatedAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRestore(item.id) }) {
                                Icon(
                                    imageVector = GawayaIcons.RestoreFromTrash,
                                    contentDescription = stringResource(R.string.action_restore),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onHardDelete(item.id) }) {
                                Icon(
                                    imageVector = GawayaIcons.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 52.dp, end = 20.dp),
                            thickness = 0.75.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                }
            } else {
                items(items, key = { it.id }) { item ->
                    SavedItemRow(
                        item = item,
                        isSelected = false,
                        selectionMode = false,
                        onClick = { onItemClick(item.id) },
                        onLongClick = { onItemClick(item.id) }
                    )
                }
            }
        }
    }
}

package com.example.gawaya.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.R
import com.example.gawaya.data.CollectionEntity
import com.example.gawaya.data.ItemType
import com.example.gawaya.data.MediaStorage
import com.example.gawaya.data.ReminderType
import com.example.gawaya.data.RepeatInterval
import com.example.gawaya.data.SavedItemEntity
import com.example.gawaya.reminders.SmartReminderHelper
import java.io.File

@Composable
fun ItemDetailScreen(
    item: SavedItemEntity,
    collections: List<CollectionEntity>,
    mediaStorage: MediaStorage,
    isArabic: Boolean,
    onBack: () -> Unit,
    onEdit: (String, String, String) -> Unit,
    onAssignCollection: (Long?) -> Unit,
    onSetReminder: (Long?, RepeatInterval) -> Unit,
    onToggleArchive: () -> Unit,
    onToggleVault: () -> Unit,
    onTogglePin: () -> Unit = {},
    onMoveToPersonalFolder: () -> Unit = {},
    onDelete: () -> Unit,
    showDetailHint: Boolean = false,
    onDismissDetailHint: () -> Unit = {},
    onSetLocationReminder: (lat: Double, lon: Double, radiusMeters: Int, label: String) -> Unit = { _, _, _, _ -> },
    onSetAppOpenReminder: () -> Unit = {},
    onClearReminder: () -> Unit = { onSetReminder(null, RepeatInterval.NONE) }
) {
    val context = LocalContext.current
    val itemType = ItemType.fromString(item.type)
    val mediaFile: File? = remember(item.mediaPath) { mediaStorage.getFile(item.mediaPath) }

    var showEditDialog by remember { mutableStateOf(false) }
    var showCollectionDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val collectionName = collections.firstOrNull { it.id == item.collectionId }?.name
    val copiedMsg = stringResource(R.string.detail_copied)

    val latestShowDetailHint by rememberUpdatedState(showDetailHint)
    val latestOnDismissDetailHint by rememberUpdatedState(onDismissDetailHint)
    DisposableEffect(Unit) {
        onDispose {
            if (latestShowDetailHint) {
                latestOnDismissDetailHint()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        GawayaSubTopBar(
            title = context.itemTypeLabel(itemType),
            onBack = onBack,
            backButtonTag = "detail_back_button",
            quietTitle = true,
            trailingContent = {
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier.testTag("detail_pin_button")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Bookmarks,
                        contentDescription = stringResource(
                            if (item.isPinned) R.string.action_unpin else R.string.action_pin
                        ),
                        tint = if (item.isPinned) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                IconButton(
                    onClick = {
                        if (item.isArchived) {
                            onToggleArchive()
                        } else {
                            showArchiveConfirm = true
                        }
                    },
                    modifier = Modifier.testTag("detail_archive_button")
                ) {
                    Icon(
                        imageVector = if (item.isArchived) GawayaIcons.Unarchive else GawayaIcons.Archive,
                        contentDescription = stringResource(
                            if (item.isArchived) R.string.action_unarchive else R.string.action_archive
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onToggleVault) {
                    Icon(
                        imageVector = if (item.isVault) GawayaIcons.LockOpen else GawayaIcons.Lock,
                        contentDescription = stringResource(
                            if (item.isVault) R.string.action_remove_from_vault else R.string.action_move_to_vault
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        // Content area
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            if (showDetailHint) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.hint_detail),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 4.dp)
                    )
                    IconButton(
                        onClick = onDismissDetailHint,
                        modifier = Modifier.testTag("dismiss_hint_button")
                    ) {
                        Icon(
                            imageVector = GawayaIcons.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            if (itemType == ItemType.IMAGE && mediaFile != null) {
                var zoomScale by remember { mutableFloatStateOf(1f) }
                var zoomOffset by remember { mutableStateOf(Offset.Zero) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 420.dp)
                        .clipToBounds()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (zoomScale > 1f) {
                                        zoomScale = 1f
                                        zoomOffset = Offset.Zero
                                    } else {
                                        zoomScale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (zoomScale * zoom).coerceIn(1f, 4f)
                                if (newScale > 1f) {
                                    val maxX = (size.width * (newScale - 1f)) / 2f
                                    val maxY = (size.height * (newScale - 1f)) / 2f
                                    zoomOffset = Offset(
                                        x = (zoomOffset.x + pan.x).coerceIn(-maxX, maxX),
                                        y = (zoomOffset.y + pan.y).coerceIn(-maxY, maxY)
                                    )
                                } else {
                                    zoomOffset = Offset.Zero
                                }
                                zoomScale = newScale
                            }
                        }
                        .testTag("detail_zoomable_image"),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = mediaFile,
                        contentDescription = item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = zoomOffset.x
                                translationY = zoomOffset.y
                            }
                    )
                }
                Text(
                    text = stringResource(R.string.detail_zoom_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp)
                )
            }
            if (itemType == ItemType.IMAGE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onToggleVault,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("detail_vault_action")
                    ) {
                        Text(
                            text = stringResource(
                                if (item.isVault) R.string.action_remove_from_vault else R.string.action_to_secret_vault
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.size(10.dp))
                    OutlinedButton(
                        onClick = onMoveToPersonalFolder,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("detail_folder_action")
                    ) {
                        Text(
                            text = stringResource(R.string.action_to_personal_folder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(8.dp))

                val metaParts = buildList {
                    add(formatRelativeTime(context, item.createdAt))
                    if (collectionName != null) add(collectionName)
                    if (item.isArchived) add(stringResource(R.string.detail_archived_badge))
                    if (item.isVault) add(stringResource(R.string.detail_private_badge))
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (itemType == ItemType.LINK && !item.url.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = item.domain.ifBlank { item.url },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    SelectionContainer {
                        Text(
                            text = item.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { openExternalUrl(context, item.url) },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = GawayaIcons.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_open),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if ((itemType == ItemType.VIDEO || itemType == ItemType.FILE) && mediaFile != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.detail_file_size, formatBytes(item.mediaSizeBytes, isArabic)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { openMediaFile(context, mediaFile, item.mimeType ?: "*/*") },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(
                            imageVector = GawayaIcons.OpenInNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_open),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                // A quick-saved note often has its first line as both title and body.
                // Showing the same sentence twice looks broken, so the body is skipped when
                // it only repeats the title.
                if (item.content.isNotBlank() &&
                    !(itemType == ItemType.LINK && item.content.trim() == item.url?.trim()) &&
                    item.content.trim() != item.title.trim()
                ) {
                    Spacer(modifier = Modifier.height(20.dp))
                    SelectionContainer {
                        Text(
                            text = item.content,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                if (item.ocrText.isNotBlank()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.detail_ocr_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SelectionContainer {
                        Text(
                            text = item.ocrText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                if (item.tags.isNotBlank()) {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = "${stringResource(R.string.detail_tags_label)}: ${item.tags}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                val rType = ReminderType.fromString(item.reminderType)
                val activeTime = rType == ReminderType.TIME && item.reminderAt != null && item.reminderAt > System.currentTimeMillis()
                val activeLoc = rType == ReminderType.LOCATION && item.reminderLat != null && item.reminderLon != null && !item.reminderTriggered
                val activeOpen = rType == ReminderType.ON_APP_OPEN && !item.reminderTriggered
                if (activeTime || activeLoc || activeOpen) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val reminderText = when {
                        activeTime -> "${stringResource(R.string.detail_reminder_label)} (${stringResource(R.string.reminder_type_time)}): ${formatDateTime(item.reminderAt!!)}"
                        activeLoc -> {
                            val lbl = item.reminderLocationLabel.orEmpty()
                            val rad = item.reminderRadiusMeters ?: SmartReminderHelper.DEFAULT_RADIUS_METERS
                            val detail = if (lbl.isNotBlank()) "$lbl · ${stringResource(R.string.reminder_radius_fmt, rad)}"
                            else stringResource(R.string.reminder_radius_fmt, rad)
                            "${stringResource(R.string.detail_reminder_label)} (${stringResource(R.string.reminder_type_location)}): $detail"
                        }
                        else -> "${stringResource(R.string.detail_reminder_label)}: ${stringResource(R.string.reminder_type_app_open_full)}"
                    }
                    Text(
                        text = reminderText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Bottom actions required by spec: Copy, Share, Edit, Collection, Reminder, Delete
        val navInsets = WindowInsets.navigationBars.asPaddingValues()
        val cutoutInsets = WindowInsets.displayCutout.asPaddingValues()
        val bottomBarPadding = navInsets.calculateBottomPadding() + cutoutInsets.calculateBottomPadding()

        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(bottom = bottomBarPadding)
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .widthIn(min = maxWidth)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DetailAction(
                    icon = GawayaIcons.ContentCopy,
                    label = stringResource(R.string.action_copy),
                    onClick = {
                        val clipText = item.url ?: item.content.ifBlank { item.ocrText.ifBlank { item.title } }
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("gawaya", clipText))
                        Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                    }
                )
                DetailAction(
                    icon = GawayaIcons.Share,
                    label = stringResource(R.string.action_share),
                    onClick = { shareItem(context, item, mediaFile) }
                )
                DetailAction(
                    icon = GawayaIcons.Edit,
                    label = stringResource(R.string.action_edit),
                    onClick = { showEditDialog = true }
                )
                DetailAction(
                    icon = GawayaIcons.FolderOpen,
                    label = stringResource(R.string.action_collection),
                    onClick = { showCollectionDialog = true }
                )
                DetailAction(
                    icon = GawayaIcons.Alarm,
                    label = stringResource(R.string.action_reminder),
                    onClick = { showReminderDialog = true }
                )
                DetailAction(
                    icon = GawayaIcons.DeleteOutline,
                    label = stringResource(R.string.action_delete),
                    isDanger = true,
                    onClick = { showDeleteConfirm = true }
                )
            }
        }
    }

    if (showEditDialog) {
        var editTitle by remember { mutableStateOf(item.title) }
        var editContent by remember { mutableStateOf(item.content) }
        var editTags by remember { mutableStateOf(item.tags) }
        val activeLang = LocalAppLanguage.current
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = {
                ProvideLocalizedDialogContent(activeLang) {
                    Text(stringResource(R.string.detail_edit_title))
                }
            },
            text = {
                ProvideLocalizedDialogContent(activeLang) {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = editTitle,
                            onValueChange = { editTitle = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.quick_save_title_hint)) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editContent,
                            onValueChange = { editContent = it },
                            minLines = 3,
                            maxLines = 6,
                            label = { Text(stringResource(R.string.type_note)) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editTags,
                            onValueChange = { editTags = it },
                            singleLine = true,
                            label = { Text(stringResource(R.string.quick_save_tags_hint)) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(activeLang) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.action_save),
                        onClick = {
                            onEdit(editTitle, editContent, editTags)
                            showEditDialog = false
                        }
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(activeLang) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { showEditDialog = false }
                    )
                }
            }
        )
    }

    if (showCollectionDialog) {
        CollectionPickerDialog(
            collections = collections,
            currentCollectionId = item.collectionId,
            onSelect = {
                onAssignCollection(it)
                showCollectionDialog = false
            },
            onDismiss = { showCollectionDialog = false }
        )
    }

    if (showReminderDialog) {
        val rType = ReminderType.fromString(item.reminderType)
        val hasAny = (rType == ReminderType.TIME && item.reminderAt != null) ||
            (rType == ReminderType.LOCATION && item.reminderLat != null && !item.reminderTriggered) ||
            (rType == ReminderType.ON_APP_OPEN && !item.reminderTriggered)
        SmartReminderPickerDialog(
            currentType = rType,
            currentReminderAt = item.reminderAt,
            currentRepeat = RepeatInterval.fromString(item.reminderRepeat),
            currentLat = item.reminderLat,
            currentLon = item.reminderLon,
            currentRadiusMeters = item.reminderRadiusMeters,
            currentLocationLabel = item.reminderLocationLabel,
            hasExistingReminder = hasAny,
            onSetTime = { trigger, repeat ->
                onSetReminder(trigger, repeat)
                showReminderDialog = false
            },
            onSetLocation = { lat, lon, radius, label ->
                onSetLocationReminder(lat, lon, radius, label)
                showReminderDialog = false
            },
            onSetAppOpen = {
                onSetAppOpenReminder()
                showReminderDialog = false
            },
            onClear = {
                onClearReminder()
                showReminderDialog = false
            },
            onDismiss = { showReminderDialog = false }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            title = {
                Text(
                    text = stringResource(R.string.delete_confirm_title),
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.delete_confirm_body_item, item.title),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            },
            confirmButton = {
                GawayaDialogConfirmButton(
                    text = stringResource(R.string.action_delete),
                    isDanger = true,
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    modifier = Modifier.testTag("detail_delete_confirm_button")
                )
            },
            dismissButton = {
                GawayaDialogDismissButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.testTag("detail_delete_cancel_button")
                )
            }
        )
    }

    if (showArchiveConfirm) {
        AlertDialog(
            onDismissRequest = { showArchiveConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            title = {
                Text(
                    text = stringResource(R.string.archive_confirm_title),
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.archive_confirm_body),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                GawayaDialogConfirmButton(
                    text = stringResource(R.string.action_archive),
                    onClick = {
                        showArchiveConfirm = false
                        onToggleArchive()
                    },
                    modifier = Modifier.testTag("archive_confirm_button")
                )
            },
            dismissButton = {
                GawayaDialogDismissButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { showArchiveConfirm = false },
                    modifier = Modifier.testTag("archive_cancel_button")
                )
            }
        )
    }
}

@Composable
private fun DetailAction(
    icon: ImageVector,
    label: String,
    isDanger: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 52.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.detail_open_error), Toast.LENGTH_SHORT).show()
    }
}

private fun openMediaFile(context: Context, file: File, mimeType: String) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.detail_open_error), Toast.LENGTH_SHORT).show()
    }
}

private fun shareItem(context: Context, item: SavedItemEntity, mediaFile: File?) {
    runCatching {
        val intent = if (mediaFile != null) {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", mediaFile)
            Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType ?: "*/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                if (item.content.isNotBlank()) putExtra(Intent.EXTRA_TEXT, item.content)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, item.url ?: item.content.ifBlank { item.title })
            }
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share)))
    }.onFailure {
        Toast.makeText(context, context.getString(R.string.detail_open_error), Toast.LENGTH_SHORT).show()
    }
}

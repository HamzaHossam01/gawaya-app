package com.example.gawaya.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.util.LruCache
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.gawaya.data.CollectionEntity
import com.example.gawaya.data.DailyHelpers
import com.example.gawaya.data.ItemType
import com.example.gawaya.data.RepeatInterval
import com.example.gawaya.data.SavedItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

private object ThumbFileCache {
    private val cache = LruCache<String, File>(512)
    private val missing = LruCache<String, Boolean>(512)

    fun getCached(key: String): File? = cache.get(key)
    fun isKnownMissing(key: String): Boolean = missing.get(key) == true

    suspend fun resolve(context: android.content.Context, key: String): File? {
        cache.get(key)?.let { return it }
        if (missing.get(key) == true) return null
        return withContext(Dispatchers.IO) {
            val safe = File(key).name
            val candidate = File(context.filesDir, "thumbs/$safe.jpg")
            if (candidate.exists()) {
                missing.remove(key)
                cache.put(key, candidate)
                candidate
            } else {
                missing.put(key, true)
                null
            }
        }
    }
}

/**
 * Unified top bar for primary tab screens (Saved, Collections, Vault).
 * Keeps identical 60.dp minimum height and 20.dp start / 8.dp end optical inset.
 */
@Composable
fun GawayaTabTopBar(
    title: String,
    modifier: Modifier = Modifier,
    trailingContent: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        trailingContent()
    }
}

/**
 * Unified top bar for sub-screens with a back button (Detail, Settings, Collection items).
 */
@Composable
fun GawayaSubTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backButtonTag: String? = null,
    quietTitle: Boolean = false,
    trailingContent: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = if (backButtonTag != null) Modifier.testTag(backButtonTag) else Modifier
        ) {
            Icon(
                imageVector = GawayaIcons.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = title,
            style = if (quietTitle) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall,
            color = if (quietTitle) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
                .semantics { heading() }
        )
        trailingContent()
    }
}

/**
 * Full-width unified segmented control track: every option takes equal weight(1f),
 * shares identical height (IntrinsicSize.Min, min 48.dp) and corner radius,
 * centers its label on one line with ellipsis if long, and mirrors cleanly in RTL/LTR.
 */
@Composable
fun <T> GawayaSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    optionTestTag: (T) -> String = { "" }
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val tag = optionTestTag(value)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                        )
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = { onSelect(value) }
                        )
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Unified segmented / choice option button used across dialogs and controls.
 */
@Composable
fun GawayaSegmentOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            width = if (selected) 1.dp else 0.75.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground
        ),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GawayaDialogConfirmButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDanger: Boolean = false
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
fun GawayaDialogDismissButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Single unified filled primary button across the entire app.
 * Uses heightIn(min = 48.dp) so large system font sizes never clip text.
 */
@Composable
fun GawayaPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isDanger: Boolean = false
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/**
 * Unified outlined secondary button matching the primary button radius and touch target.
 */
@Composable
fun GawayaSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
fun itemTypeIcon(type: ItemType): ImageVector = when (type) {
    ItemType.NOTE -> GawayaIcons.Description
    ItemType.LINK -> GawayaIcons.Link
    ItemType.IMAGE -> GawayaIcons.Image
    ItemType.VIDEO -> GawayaIcons.Videocam
    ItemType.FILE -> GawayaIcons.InsertDriveFile
}

/**
 * Thin vertical row representing a saved item — strictly NO cards, NO borders, NO shadows.
 * Separated by a hairline divider (#E3DDCE light / #2B2D22 dark).
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SavedItemRow(
    item: SavedItemEntity,
    isSelected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlightQuery: String = "",
    matchSourceLabel: String? = null
) {
    val context = LocalContext.current
    val itemType = ItemType.fromString(item.type)
    val rowBg = if (isSelected) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.background
    }
    val typeLabel = context.itemTypeLabel(itemType)
    val metaSource = when {
        itemType == ItemType.LINK && item.domain.isNotBlank() -> item.domain
        item.fileName.isNotBlank() && itemType != ItemType.NOTE && item.title != item.fileName -> item.fileName
        else -> typeLabel
    }
    val timeLabel = formatRelativeTime(context, item.createdAt)
    val archivedBadge = stringResource(R.string.detail_archived_badge)
    val metaLine = buildString {
        if (!matchSourceLabel.isNullOrBlank()) {
            append(matchSourceLabel)
            append(" · ")
        }
        append(metaSource)
        append(" · ")
        append(timeLabel)
        if (item.isArchived) {
            append(" · ")
            append(archivedBadge)
        }
    }
    val displayTitle = item.title.ifBlank { item.content.take(80).ifBlank { typeLabel } }
    val highlightBg = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val highlightFg = MaterialTheme.colorScheme.onBackground
    val annotatedTitle = remember(displayTitle, highlightQuery, highlightBg, highlightFg) {
        highlightQueryText(displayTitle, highlightQuery, highlightBg, highlightFg)
    }
    val linkKind = remember(item.url, item.domain, itemType) {
        if (itemType == ItemType.LINK) DailyHelpers.classifyLink(item.url, item.domain) else null
    }
    val linkKindLabel = linkKind?.let { stringResource(it.labelRes()) }
    val matchOcrLabel = stringResource(R.string.match_image_ocr)
    val isOcrMatch = matchSourceLabel != null && matchSourceLabel == matchOcrLabel
    val copiedMsg = stringResource(R.string.detail_copied)
    val ocrPreview = remember(item.ocrText, highlightQuery, isOcrMatch, highlightBg, highlightFg) {
        if (isOcrMatch && highlightQuery.isNotBlank() && item.ocrText.isNotBlank()) {
            val snippet = DailyHelpers.extractOcrSnippet(item.ocrText, highlightQuery)
            highlightQueryText(snippet, highlightQuery, highlightBg, highlightFg)
        } else null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(rowBg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("saved_item_row_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (selectionMode) {
                        if (isSelected) GawayaIcons.CheckCircle else GawayaIcons.RadioButtonUnchecked
                    } else {
                        itemTypeIcon(itemType)
                    },
                    contentDescription = typeLabel,
                    tint = if (selectionMode && isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            val mediaPath = item.mediaPath
            // Vault items get no thumbnail at all: inside the vault there is zero preview.
            val cacheKey = if (itemType == ItemType.IMAGE && !item.isVault && !mediaPath.isNullOrBlank()) mediaPath else null
            val initialThumb = remember(cacheKey) {
                cacheKey?.let { ThumbFileCache.getCached(it) }
            }
            val thumbFile by produceState(initialValue = initialThumb, key1 = cacheKey) {
                value = if (cacheKey == null || ThumbFileCache.isKnownMissing(cacheKey)) {
                    null
                } else {
                    ThumbFileCache.resolve(context, cacheKey)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = annotatedTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (ocrPreview != null && !item.isVault) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = ocrPreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(ClipboardManager::class.java)
                            cm?.setPrimaryClip(ClipData.newPlainText("ocr", item.ocrText))
                            Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                        },
                        contentPadding = PaddingValues(start = 0.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("copy_ocr_btn_${item.id}")
                    ) {
                        Icon(
                            imageVector = GawayaIcons.ContentCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.ocr_copy_text),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (linkKindLabel != null) {
                        Text(
                            text = linkKindLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .background(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(4.dp)
                                )
                                .border(
                                    width = 0.75.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(4.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                .testTag("link_kind_badge_${item.id}")
                        )
                    }
                    Text(
                        text = metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val rType = com.example.gawaya.data.ReminderType.fromString(item.reminderType)
                    val hasActiveTime = rType == com.example.gawaya.data.ReminderType.TIME &&
                        item.reminderAt != null && item.reminderAt > System.currentTimeMillis()
                    val hasActiveLoc = rType == com.example.gawaya.data.ReminderType.LOCATION &&
                        item.reminderLat != null && item.reminderLon != null && !item.reminderTriggered
                    val hasActiveOpen = rType == com.example.gawaya.data.ReminderType.ON_APP_OPEN &&
                        !item.reminderTriggered
                    if (hasActiveTime || hasActiveLoc || hasActiveOpen) {
                        val reminderIcon = when (rType) {
                            com.example.gawaya.data.ReminderType.LOCATION -> GawayaIcons.LocationOn
                            com.example.gawaya.data.ReminderType.ON_APP_OPEN -> GawayaIcons.Schedule
                            com.example.gawaya.data.ReminderType.TIME -> GawayaIcons.Alarm
                        }
                        val reminderDesc = stringResource(
                            when (rType) {
                                com.example.gawaya.data.ReminderType.LOCATION -> R.string.reminder_type_location
                                com.example.gawaya.data.ReminderType.ON_APP_OPEN -> R.string.reminder_type_app_open_full
                                com.example.gawaya.data.ReminderType.TIME -> R.string.reminder_type_time
                            }
                        )
                        Icon(
                            imageVector = reminderIcon,
                            contentDescription = reminderDesc,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            if (thumbFile != null) {
                Spacer(modifier = Modifier.width(12.dp))
                AsyncImage(
                    model = remember(thumbFile) {
                        ImageRequest.Builder(context)
                            .data(thumbFile)
                            .size(128)
                            .build()
                    },
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(6.dp))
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

/**
 * Quiet date section header for grouping main feed items (Today, Yesterday, Last week, Older).
 */
@Composable
fun DateSectionHeader(
    label: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = label,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)
    )
}

/**
 * First-time single-line dismissible hint banner.
 */
@Composable
fun OneTimeHintBanner(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.dp,
    dismissButtonTag: String = "dismiss_hint_button"
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 6.dp)
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp)
            )
            .border(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(8.dp)
            )
            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 6.dp)
        )
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(dismissButtonTag)
        ) {
            Icon(
                imageVector = GawayaIcons.Close,
                contentDescription = stringResource(R.string.action_close),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Minimal empty state: one line of text and one optional button. No large illustrations.
 */
@Composable
fun EmptyStateView(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            GawayaPrimaryButton(
                text = actionLabel,
                onClick = onAction,
                modifier = Modifier.testTag("empty_state_action")
            )
        }
    }
}

@Composable
fun CollectionPickerDialog(
    collections: List<CollectionEntity>,
    currentCollectionId: Long?,
    onSelect: (Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val activeLang = LocalAppLanguage.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        title = {
            ProvideLocalizedDialogContent(activeLang) {
                Text(
                    text = stringResource(R.string.action_collection),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        },
        text = {
            ProvideLocalizedDialogContent(activeLang) {
                LazyColumn {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelect(null) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = currentCollectionId == null,
                                onClick = { onSelect(null) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.no_collection),
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    items(collections, key = { it.id }) { col ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelect(col.id) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = currentCollectionId == col.id,
                                onClick = { onSelect(col.id) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = col.name,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideLocalizedDialogContent(activeLang) {
                GawayaDialogDismissButton(
                    text = stringResource(R.string.action_close),
                    onClick = onDismiss
                )
            }
        }
    )
}

@Composable
fun ReminderPickerDialog(
    currentReminderAt: Long?,
    currentRepeat: RepeatInterval,
    onSet: (Long?, RepeatInterval) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedRepeat by remember { mutableStateOf(currentRepeat) }
    val repeatOptions = listOf(
        RepeatInterval.NONE to R.string.repeat_none,
        RepeatInterval.DAILY to R.string.repeat_daily,
        RepeatInterval.WEEKLY to R.string.repeat_weekly,
        RepeatInterval.MONTHLY to R.string.repeat_monthly
    )

    val oneHour = remember { System.currentTimeMillis() + 3_600_000L }
    val tomorrowMorning = remember {
        Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val nextWeek = remember {
        Calendar.getInstance().apply {
            add(Calendar.WEEK_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val activeLang = LocalAppLanguage.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        title = {
            ProvideLocalizedDialogContent(activeLang) {
                Text(
                    text = stringResource(R.string.reminder_title),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            ProvideLocalizedDialogContent(activeLang) {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.reminder_repeat_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    GawayaSegmentedControl(
                        options = repeatOptions.take(2).map { (interval, res) -> interval to stringResource(res) },
                        selected = selectedRepeat,
                        onSelect = { selectedRepeat = it }
                    )
                    GawayaSegmentedControl(
                        options = repeatOptions.drop(2).map { (interval, res) -> interval to stringResource(res) },
                        selected = selectedRepeat,
                        onSelect = { selectedRepeat = it }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    listOf(
                        oneHour to R.string.reminder_in_1_hour,
                        tomorrowMorning to R.string.reminder_tomorrow_morning,
                        nextWeek to R.string.reminder_next_week
                    ).forEach { (timestamp, labelRes) ->
                        OutlinedButton(
                            onClick = { onSet(timestamp, selectedRepeat) },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (currentReminderAt != null) {
                        TextButton(
                            onClick = { onSet(null, RepeatInterval.NONE) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_clear_reminder),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideLocalizedDialogContent(activeLang) {
                GawayaDialogDismissButton(
                    text = stringResource(R.string.action_close),
                    onClick = onDismiss
                )
            }
        }
    )
}

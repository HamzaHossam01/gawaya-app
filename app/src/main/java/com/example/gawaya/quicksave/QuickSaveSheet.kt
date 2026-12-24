package com.example.gawaya.quicksave

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import com.example.gawaya.ui.GawayaIcons
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.gawaya.data.ArabicNormalizer
import com.example.gawaya.data.CollectionEntity
import com.example.gawaya.data.RepeatInterval
import com.example.gawaya.ui.CollectionPickerDialog
import com.example.gawaya.ui.GawayaPrimaryButton
import com.example.gawaya.ui.GawayaSecondaryButton
import com.example.gawaya.ui.OneTimeHintBanner
import com.example.gawaya.ui.ReminderPickerDialog
import com.example.gawaya.ui.formatDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class QuickSavePayload(
    val content: String,
    val title: String,
    val tagsRaw: String,
    val collectionId: Long?,
    val isVault: Boolean,
    val reminderAt: Long?,
    val reminderRepeat: RepeatInterval,
    val mediaUris: List<Uri>,
    val cameraFile: File?
)

@Composable
fun QuickSaveSheetContent(
    collections: List<CollectionEntity>,
    initialText: String = "",
    initialTitle: String = "",
    initialUris: List<Uri> = emptyList(),
    defaultVault: Boolean = false,
    showMediaActions: Boolean = true,
    onCreateCameraTarget: (() -> Pair<File, Uri>)? = null,
    onCheckDuplicateLink: (suspend (String) -> Long?)? = null,
    onSave: (QuickSavePayload) -> Unit,
    onCancel: () -> Unit,
    showQuickSaveHint: Boolean = false,
    onDismissQuickSaveHint: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var content by remember { mutableStateOf(initialText) }
    var title by remember { mutableStateOf(initialTitle) }
    var tagsRaw by remember { mutableStateOf("") }
    var selectedCollectionId by remember { mutableStateOf<Long?>(null) }
    var isVault by remember { mutableStateOf(defaultVault) }
    var reminderAt by remember { mutableStateOf<Long?>(null) }
    var reminderRepeat by remember { mutableStateOf(RepeatInterval.NONE) }
    var attachedUris by remember { mutableStateOf(initialUris) }
    var cameraTempFile by remember { mutableStateOf<File?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    var showCollectionDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }

    var isDuplicateLink by remember { mutableStateOf(false) }
    LaunchedEffect(content) {
        val checker = onCheckDuplicateLink ?: return@LaunchedEffect
        if (!ArabicNormalizer.isLikelyUrl(content)) {
            isDuplicateLink = false
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(250L)
        isDuplicateLink = checker(content) != null
    }

    // One-time foreground clipboard link suggestion (NO background monitoring!)
    var suggestedUrl by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (initialText.isBlank() && initialUris.isEmpty()) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            val url = ArabicNormalizer.extractFirstUrl(clipText)
            if (!url.isNullOrBlank()) {
                suggestedUrl = url
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            attachedUris = attachedUris + uris
            errorMsg = null
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            attachedUris = attachedUris + uris
            errorMsg = null
        }
    }

    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && pendingCameraFile != null) {
            cameraTempFile = pendingCameraFile
            errorMsg = null
        }
        pendingCameraFile = null
    }

    val cameraPermDeniedMsg = stringResource(R.string.error_camera_permission)
    val cameraUnavailableMsg = stringResource(R.string.error_camera_unavailable)
    val notifPermMsg = stringResource(R.string.reminder_permission_needed)

    val launchCameraSafely: () -> Unit = {
        val creator = onCreateCameraTarget
        if (creator == null) {
            Toast.makeText(context, cameraUnavailableMsg, Toast.LENGTH_SHORT).show()
        } else {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { creator.invoke() }
                }.onSuccess { (file, uri) ->
                    pendingCameraFile = file
                    runCatching {
                        cameraLauncher.launch(uri)
                    }.onFailure {
                        pendingCameraFile = null
                        Toast.makeText(context, cameraUnavailableMsg, Toast.LENGTH_SHORT).show()
                    }
                }.onFailure {
                    pendingCameraFile = null
                    Toast.makeText(context, cameraUnavailableMsg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCameraSafely()
        else Toast.makeText(context, cameraPermDeniedMsg, Toast.LENGTH_SHORT).show()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            Toast.makeText(context, notifPermMsg, Toast.LENGTH_SHORT).show()
        }
    }

    val selectedColName = collections.firstOrNull { it.id == selectedCollectionId }?.name

    val emptyErrorMsg = stringResource(R.string.quick_save_empty_error)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val cutoutBottom = WindowInsets.displayCutout.asPaddingValues().calculateBottomPadding()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val nonImeBottomPadding = (navBottom + cutoutBottom - imeBottom).coerceAtLeast(0.dp)
    val sheetBgColor = MaterialTheme.colorScheme.surfaceVariant
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(sheetBgColor)
            .imePadding()
    ) {
        // Scrollable viewport sits strictly ABOVE the sticky bar so BringIntoView/focus/scroll
        // always lands clear of the bar, with a soft 12.dp bottom fade when more content lies below.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(
                        start = 20.dp,
                        end = 20.dp,
                        top = 16.dp,
                        bottom = 24.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
        Text(
            text = stringResource(R.string.quick_save_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() }
        )

        if (attachedUris.isNotEmpty()) {
            Text(
                text = stringResource(R.string.quick_save_multiple_count, attachedUris.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        } else if (cameraTempFile != null) {
            Text(
                text = stringResource(R.string.quick_save_multiple_count, 1),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Content text / link field
        OutlinedTextField(
            value = content,
            onValueChange = {
                content = it
                errorMsg = null
            },
            minLines = 3,
            maxLines = 6,
            placeholder = { Text(stringResource(R.string.quick_save_content_hint)) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_save_content_input")
        )

        if (isDuplicateLink) {
            Text(
                text = stringResource(R.string.quick_save_duplicate_link),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("quick_save_duplicate_warning")
            )
        }

        // Optional title
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.quick_save_title_hint)) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_save_title_input")
        )

        // Optional tags
        OutlinedTextField(
            value = tagsRaw,
            onValueChange = { tagsRaw = it },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.quick_save_tags_hint)) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_save_tags_input")
        )

        // Clipboard link paste suggestion chip (only inside Quick Save)
        suggestedUrl?.let { url ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(
                        color = MaterialTheme.colorScheme.background,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .border(
                        width = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .clickable {
                        content = url
                        suggestedUrl = null
                        errorMsg = null
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = GawayaIcons.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_paste_link, ArabicNormalizer.extractDomain(url).ifBlank { url }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Media attachment row (batch gallery photos, camera, file)
        if (showMediaActions) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("quick_save_photos_btn")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Image,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_import_photos),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (onCreateCameraTarget != null) {
                    OutlinedButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                launchCameraSafely()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .widthIn(min = 48.dp)
                            .heightIn(min = 48.dp)
                            .testTag("quick_save_camera_btn")
                    ) {
                        Icon(
                            imageVector = GawayaIcons.CameraAlt,
                            contentDescription = stringResource(R.string.action_take_photo),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                OutlinedButton(
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .widthIn(min = 48.dp)
                        .heightIn(min = 48.dp)
                        .testTag("quick_save_file_btn")
                ) {
                    Icon(
                        imageVector = GawayaIcons.AttachFile,
                        contentDescription = stringResource(R.string.action_pick_file),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Collection & Reminder quick buttons
        val hasCol = selectedCollectionId != null
        val hasRem = reminderAt != null
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = { showCollectionDialog = true },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    width = if (hasCol) 1.dp else 0.75.dp,
                    color = if (hasCol) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = GawayaIcons.FolderOpen,
                    contentDescription = null,
                    tint = if (hasCol) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = selectedColName ?: stringResource(R.string.action_collection),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasCol) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = { showReminderDialog = true },
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    width = if (hasRem) 1.dp else 0.75.dp,
                    color = if (hasRem) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = GawayaIcons.Alarm,
                    contentDescription = null,
                    tint = if (hasRem) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = reminderAt?.let { formatDateTime(it) } ?: stringResource(R.string.action_reminder),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasRem) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Vault toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { isVault = !isVault }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = isVault, onCheckedChange = { isVault = it })
            Icon(
                imageVector = GawayaIcons.Lock,
                contentDescription = null,
                tint = if (isVault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.quick_save_private),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        if (showQuickSaveHint) {
            OneTimeHintBanner(
                text = stringResource(R.string.hint_quicksave),
                onDismiss = onDismissQuickSaveHint,
                horizontalPadding = 0.dp
            )
        }

        if (!errorMsg.isNullOrBlank()) {
            Text(
                text = errorMsg!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        } // end scrollable form body

            if (scrollState.canScrollForward) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(1f)
                        .fillMaxWidth()
                        .height(40.dp)
                        .background(
                            Brush.verticalGradient(
                                0.0f to sheetBgColor.copy(alpha = 0f),
                                0.55f to sheetBgColor.copy(alpha = 0.65f),
                                0.85f to sheetBgColor.copy(alpha = 0.96f),
                                1.0f to sheetBgColor
                            )
                        )
                        .testTag("quick_save_scroll_fade")
                )
            }
        }

        // Sticky bottom action bar pinned directly below the scroll viewport (above the IME).
        Surface(
            color = sheetBgColor,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("quick_save_sticky_bar")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 20.dp,
                            end = 20.dp,
                            top = 12.dp,
                            bottom = 12.dp + nonImeBottomPadding
                        ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GawayaSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancel,
                        modifier = Modifier.weight(1f)
                    )
                    GawayaPrimaryButton(
                        text = stringResource(R.string.action_save),
                        onClick = {
                            val hasSomething = content.isNotBlank() || attachedUris.isNotEmpty() || cameraTempFile != null
                            if (!hasSomething) {
                                errorMsg = emptyErrorMsg
                                return@GawayaPrimaryButton
                            }
                            onSave(
                                QuickSavePayload(
                                    content = content,
                                    title = title,
                                    tagsRaw = tagsRaw,
                                    collectionId = selectedCollectionId,
                                    isVault = isVault,
                                    reminderAt = reminderAt,
                                    reminderRepeat = reminderRepeat,
                                    mediaUris = attachedUris,
                                    cameraFile = cameraTempFile
                                )
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_save_submit_button")
                    )
                }
            }
        }
    }

    if (showCollectionDialog) {
        CollectionPickerDialog(
            collections = collections,
            currentCollectionId = selectedCollectionId,
            onSelect = {
                selectedCollectionId = it
                showCollectionDialog = false
            },
            onDismiss = { showCollectionDialog = false }
        )
    }

    if (showReminderDialog) {
        ReminderPickerDialog(
            currentReminderAt = reminderAt,
            currentRepeat = reminderRepeat,
            onSet = { t, r ->
                if (t != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                reminderAt = t
                reminderRepeat = r
                showReminderDialog = false
            },
            onDismiss = { showReminderDialog = false }
        )
    }
}

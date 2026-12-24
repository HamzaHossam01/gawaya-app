package com.example.gawaya.ui

import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.gawaya.cards.CardBarcodeGenerator
import com.example.gawaya.data.CardBarcodeFormat
import com.example.gawaya.data.CardEntity
import com.example.gawaya.data.CardType
import com.example.gawaya.data.MediaStorage
import kotlinx.coroutines.launch

@Composable
fun CardsScreen(
    cards: List<CardEntity>,
    mediaStorage: MediaStorage,
    onImportImage: suspend (Uri) -> String,
    onSaveCard: (
        existingId: Long,
        name: String,
        cardType: CardType,
        codeText: String,
        barcodeFormat: CardBarcodeFormat,
        frontImagePath: String?,
        backImagePath: String?
    ) -> Unit,
    onDeleteCard: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    var editingCard by remember { mutableStateOf<CardEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var viewingCard by remember { mutableStateOf<CardEntity?>(null) }
    var fullscreenBarcodeCard by remember { mutableStateOf<CardEntity?>(null) }

    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val listBottomPadding = maxOf(88.dp, imeBottom + 88.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        GawayaTabTopBar(
            title = stringResource(R.string.cards_title),
            trailingContent = {
                IconButton(
                    onClick = {
                        editingCard = null
                        showEditor = true
                    },
                    modifier = Modifier.testTag("cards_add_top_btn")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Add,
                        contentDescription = stringResource(R.string.cards_add_btn),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("cards_open_settings_btn")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )

        if (cards.isEmpty()) {
            EmptyStateView(
                message = "${stringResource(R.string.cards_empty_title)}\n${stringResource(R.string.cards_empty_desc)}",
                actionLabel = stringResource(R.string.cards_add_btn),
                onAction = {
                    editingCard = null
                    showEditor = true
                },
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("cards_list"),
                contentPadding = PaddingValues(bottom = listBottomPadding)
            ) {
                items(cards, key = { it.id }) { card ->
                    CardWalletRow(
                        card = card,
                        mediaStorage = mediaStorage,
                        onClick = { viewingCard = card }
                    )
                }
            }
        }
    }

    if (showEditor) {
        CardEditorDialog(
            initial = editingCard,
            mediaStorage = mediaStorage,
            onImportImage = onImportImage,
            onSave = { id, name, type, code, format, front, back ->
                onSaveCard(id, name, type, code, format, front, back)
                showEditor = false
                editingCard = null
            },
            onDismiss = {
                showEditor = false
                editingCard = null
            }
        )
    }

    viewingCard?.let { activeCard ->
        // Keep synced if edited
        val latest = cards.firstOrNull { it.id == activeCard.id } ?: activeCard
        CardDetailDialog(
            card = latest,
            mediaStorage = mediaStorage,
            onExpandBarcode = { fullscreenBarcodeCard = latest },
            onEdit = {
                viewingCard = null
                editingCard = latest
                showEditor = true
            },
            onDelete = {
                onDeleteCard(latest.id)
                viewingCard = null
            },
            onDismiss = { viewingCard = null }
        )
    }

    fullscreenBarcodeCard?.let { card ->
        FullscreenBarcodeOverlay(
            card = card,
            onDismiss = { fullscreenBarcodeCard = null }
        )
    }
}

@Composable
private fun CardWalletRow(
    card: CardEntity,
    mediaStorage: MediaStorage,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val cardType = CardType.fromString(card.cardType)
    val format = CardBarcodeFormat.fromString(card.barcodeFormat)
    val frontFile = remember(card.frontImagePath) { mediaStorage.getFile(card.frontImagePath) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .testTag("card_row_${card.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 38.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (frontFile != null) {
                    AsyncImage(
                        model = remember(frontFile) {
                            ImageRequest.Builder(context).data(frontFile).size(160).build()
                        },
                        contentDescription = card.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (format == CardBarcodeFormat.QR_CODE) GawayaIcons.QrCode else GawayaIcons.CreditCard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(cardTypeLabelRes(cardType)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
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
                    )
                    Text(
                        text = stringResource(
                            if (format == CardBarcodeFormat.CODE_128) R.string.card_format_code128
                            else R.string.card_format_qr
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = GawayaIcons.QrCode,
                contentDescription = stringResource(R.string.card_expand_barcode),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 90.dp, end = 20.dp),
            thickness = 0.75.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

@Composable
private fun CardDetailDialog(
    card: CardEntity,
    mediaStorage: MediaStorage,
    onExpandBarcode: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeLang = LocalAppLanguage.current
    val cardType = CardType.fromString(card.cardType)
    val format = CardBarcodeFormat.fromString(card.barcodeFormat)
    val barcodeBitmap = remember(card.codeText, format) {
        CardBarcodeGenerator.generateBitmap(card.codeText, format)
    }
    val frontFile = remember(card.frontImagePath) { mediaStorage.getFile(card.frontImagePath) }
    val backFile = remember(card.backImagePath) { mediaStorage.getFile(card.backImagePath) }
    var confirmDelete by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ProvideLocalizedDialogContent(activeLang) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 24.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = card.name,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(cardTypeLabelRes(cardType)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = onEdit, modifier = Modifier.testTag("card_edit_btn")) {
                            Icon(
                                imageVector = GawayaIcons.Edit,
                                contentDescription = stringResource(R.string.cards_edit_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = GawayaIcons.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Pure-white scannable container with quiet zone padding
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { if (barcodeBitmap != null) onExpandBarcode() }
                            .testTag("card_barcode_container")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (barcodeBitmap != null) {
                                Image(
                                    bitmap = barcodeBitmap.asImageBitmap(),
                                    contentDescription = card.codeText,
                                    filterQuality = FilterQuality.None,
                                    contentScale = ContentScale.FillWidth,
                                    modifier = if (format == CardBarcodeFormat.QR_CODE) {
                                        Modifier.size(220.dp)
                                    } else {
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 100.dp, max = 140.dp)
                                    }
                                )
                            } else {
                                Text(
                                    text = stringResource(R.string.card_barcode_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Black,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = card.codeText,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = Color.Black,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    if (barcodeBitmap != null) {
                        GawayaPrimaryButton(
                            text = stringResource(R.string.card_expand_barcode),
                            onClick = onExpandBarcode,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("card_expand_brightness_btn")
                        )
                    }

                    if (frontFile != null || backFile != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (frontFile != null) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.card_front_photo),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(frontFile).build(),
                                        contentDescription = stringResource(R.string.card_front_photo),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(120.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    )
                                }
                            }
                            if (backFile != null) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.card_back_photo),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(backFile).build(),
                                        contentDescription = stringResource(R.string.card_back_photo),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(120.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    )
                                }
                            }
                        }
                    }

                    TextButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("card_delete_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.card_delete_btn),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = {
                ProvideLocalizedDialogContent(activeLang) {
                    Text(stringResource(R.string.card_delete_btn))
                }
            },
            text = {
                ProvideLocalizedDialogContent(activeLang) {
                    Text(stringResource(R.string.card_delete_confirm))
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(activeLang) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.action_delete),
                        isDanger = true,
                        onClick = {
                            confirmDelete = false
                            onDelete()
                        }
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(activeLang) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { confirmDelete = false }
                    )
                }
            }
        )
    }
}

/**
 * Full-screen white scanner surface that pushes screen brightness to maximum (1.0f)
 * while visible and restores the window's previous brightness immediately on close.
 */
@Composable
private fun FullscreenBarcodeOverlay(
    card: CardEntity,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val format = CardBarcodeFormat.fromString(card.barcodeFormat)
    val bitmap = remember(card.codeText, format) {
        CardBarcodeGenerator.generateBitmap(
            content = card.codeText,
            format = format,
            widthPx = if (format == CardBarcodeFormat.QR_CODE) 1024 else 1400,
            heightPx = if (format == CardBarcodeFormat.QR_CODE) 1024 else 420,
            quietZonePx = 48
        )
    }

    DisposableEffect(activity) {
        val window = activity?.window
        val originalBrightness = window?.attributes?.screenBrightness
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = 1f
            window.attributes = lp
        }
        onDispose {
            if (window != null && originalBrightness != null) {
                val lp = window.attributes
                lp.screenBrightness = originalBrightness
                window.attributes = lp
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
                .clickable { onDismiss() }
                .padding(horizontal = 20.dp, vertical = 32.dp)
                .testTag("card_fullscreen_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = GawayaIcons.BrightnessHigh,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = card.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.Black,
                        textAlign = TextAlign.Center
                    )
                }

                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = card.codeText,
                        filterQuality = FilterQuality.None,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                }

                Text(
                    text = card.codeText,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.Black,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.card_fullscreen_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF444444),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun CardEditorDialog(
    initial: CardEntity?,
    mediaStorage: MediaStorage,
    onImportImage: suspend (Uri) -> String,
    onSave: (
        existingId: Long,
        name: String,
        cardType: CardType,
        codeText: String,
        barcodeFormat: CardBarcodeFormat,
        frontImagePath: String?,
        backImagePath: String?
    ) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeLang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var codeText by remember { mutableStateOf(initial?.codeText.orEmpty()) }
    var cardType by remember {
        mutableStateOf(initial?.let { CardType.fromString(it.cardType) } ?: CardType.MEMBERSHIP)
    }
    var barcodeFormat by remember {
        mutableStateOf(initial?.let { CardBarcodeFormat.fromString(it.barcodeFormat) } ?: CardBarcodeFormat.QR_CODE)
    }
    var frontPath by remember { mutableStateOf(initial?.frontImagePath) }
    var backPath by remember { mutableStateOf(initial?.backImagePath) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val validationError = stringResource(R.string.card_validation_error)
    val asciiWarning = stringResource(R.string.card_code128_ascii_warning)
    val fileSaveErrorMsg = stringResource(R.string.error_file_save_failed)

    val frontPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { onImportImage(uri) }
                    .onSuccess { frontPath = it }
                    .onFailure { Toast.makeText(context, fileSaveErrorMsg, Toast.LENGTH_SHORT).show() }
            }
        }
    }
    val backPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { onImportImage(uri) }
                    .onSuccess { backPath = it }
                    .onFailure { Toast.makeText(context, fileSaveErrorMsg, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    val code128Unsupported = barcodeFormat == CardBarcodeFormat.CODE_128 &&
        codeText.isNotBlank() && !CardBarcodeGenerator.isCode128Supported(codeText)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        title = {
            ProvideLocalizedDialogContent(activeLang) {
                Text(
                    text = stringResource(
                        if (initial == null) R.string.cards_new_title else R.string.cards_edit_title
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            ProvideLocalizedDialogContent(activeLang) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            errorMsg = null
                        },
                        singleLine = true,
                        label = { Text(stringResource(R.string.card_name_label)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_name_input")
                    )

                    Text(
                        text = stringResource(R.string.card_type_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    GawayaSegmentedControl(
                        options = listOf(
                            CardType.BANK to stringResource(R.string.card_type_bank),
                            CardType.TRANSIT to stringResource(R.string.card_type_transit)
                        ),
                        selected = cardType,
                        onSelect = { cardType = it },
                        optionTestTag = { "card_type_${it.name.lowercase()}" }
                    )
                    GawayaSegmentedControl(
                        options = listOf(
                            CardType.MEMBERSHIP to stringResource(R.string.card_type_membership),
                            CardType.GIFT to stringResource(R.string.card_type_gift)
                        ),
                        selected = cardType,
                        onSelect = { cardType = it },
                        optionTestTag = { "card_type_${it.name.lowercase()}" }
                    )

                    OutlinedTextField(
                        value = codeText,
                        onValueChange = {
                            codeText = it
                            errorMsg = null
                        },
                        singleLine = true,
                        label = { Text(stringResource(R.string.card_code_label)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("card_code_input")
                    )

                    Text(
                        text = stringResource(R.string.card_format_label),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    GawayaSegmentedControl(
                        options = listOf(
                            CardBarcodeFormat.CODE_128 to stringResource(R.string.card_format_code128),
                            CardBarcodeFormat.QR_CODE to stringResource(R.string.card_format_qr)
                        ),
                        selected = barcodeFormat,
                        onSelect = { barcodeFormat = it },
                        optionTestTag = { "card_format_${it.name.lowercase()}" }
                    )

                    if (code128Unsupported) {
                        Text(
                            text = asciiWarning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CardPhotoPickerSlot(
                            label = stringResource(R.string.card_front_photo),
                            storedPath = frontPath,
                            mediaStorage = mediaStorage,
                            onPick = {
                                frontPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onRemove = { frontPath = null },
                            modifier = Modifier.weight(1f)
                        )
                        CardPhotoPickerSlot(
                            label = stringResource(R.string.card_back_photo),
                            storedPath = backPath,
                            mediaStorage = mediaStorage,
                            onPick = {
                                backPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onRemove = { backPath = null },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (errorMsg != null) {
                        Text(
                            text = errorMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            ProvideLocalizedDialogContent(activeLang) {
                GawayaDialogConfirmButton(
                    text = stringResource(R.string.card_save_btn),
                    onClick = {
                        if (name.isBlank() || codeText.isBlank()) {
                            errorMsg = validationError
                            return@GawayaDialogConfirmButton
                        }
                        if (code128Unsupported) {
                            errorMsg = asciiWarning
                            return@GawayaDialogConfirmButton
                        }
                        onSave(
                            initial?.id ?: 0L,
                            name,
                            cardType,
                            codeText,
                            barcodeFormat,
                            frontPath,
                            backPath
                        )
                    },
                    modifier = Modifier.testTag("card_save_confirm_btn")
                )
            }
        },
        dismissButton = {
            ProvideLocalizedDialogContent(activeLang) {
                GawayaDialogDismissButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss
                )
            }
        }
    )
}

@Composable
private fun CardPhotoPickerSlot(
    label: String,
    storedPath: String?,
    mediaStorage: MediaStorage,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val file = remember(storedPath) { mediaStorage.getFile(storedPath) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.background)
                .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .clickable { onPick() },
            contentAlignment = Alignment.Center
        ) {
            if (file != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(file).size(240).build(),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = stringResource(R.string.card_pick_photo),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(4.dp)
                )
            }
        }
        if (file != null) {
            OutlinedButton(
                onClick = onRemove,
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Text(
                    text = stringResource(R.string.card_remove_photo),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1
                )
            }
        }
    }
}

private fun cardTypeLabelRes(type: CardType): Int = when (type) {
    CardType.BANK -> R.string.card_type_bank
    CardType.TRANSIT -> R.string.card_type_transit
    CardType.MEMBERSHIP -> R.string.card_type_membership
    CardType.GIFT -> R.string.card_type_gift
}

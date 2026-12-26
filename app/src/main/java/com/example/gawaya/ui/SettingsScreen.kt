package com.example.gawaya.ui

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon as AndroidIcon
import android.net.Uri
import android.os.Build
import android.provider.Settings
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.R
import com.example.gawaya.ai.AiDownloader
import com.example.gawaya.ai.AiModels
import com.example.gawaya.bubble.FloatingBubbleService
import com.example.gawaya.data.AppLanguage
import com.example.gawaya.data.BackupManager
import com.example.gawaya.data.AppPrefs
import com.example.gawaya.data.ImportPreview
import com.example.gawaya.data.ImportResult
import com.example.gawaya.data.StorageStats
import com.example.gawaya.data.ThemeMode
import com.example.gawaya.data.VaultLockDelay
import com.example.gawaya.reminders.WeeklySummaryScheduler
import com.example.gawaya.tile.GawayaTileService
import com.example.ui.theme.AmiriWordmark
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun SettingsScreen(
    prefs: AppPrefs,
    storageStats: StorageStats,
    activeReminderCount: Int,
    trashCount: Int,
    onBack: () -> Unit,
    onReplayTutorial: () -> Unit = {},
    onThemeChange: (ThemeMode) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onVaultLockDelayChange: (VaultLockDelay) -> Unit,
    onBubbleToggle: (Boolean) -> Unit,
    onQuickTileToggle: (Boolean) -> Unit,
    onWeeklySummaryToggle: (Boolean) -> Unit,
    onAutoBackupFolderPicked: (String?) -> Unit,
    onBackupNow: ((BackupManager.ManualBackupResult) -> Unit) -> Unit = { cb ->
        cb(BackupManager.ManualBackupResult.FAILED)
    },
    onExportBackup: suspend (Uri, String?) -> Unit,
    onCheckEncrypted: suspend (Uri) -> Boolean,
    onPreviewImport: suspend (Uri, String?) -> ImportPreview,
    onImportBackup: suspend (Uri, String?) -> ImportResult,
    onOpenTrash: () -> Unit,
    onEraseAll: (() -> Unit) -> Unit,
    onDismissBubbleHint: () -> Unit,
    onDismissBackupHint: () -> Unit,
    onRefreshStorage: () -> Unit,
    showQsTileHint: Boolean = "hint_qs_tile" !in prefs.dismissedHints,
    onDismissQsTileHint: () -> Unit = {},
    onSeedDebugSampleData: () -> Unit = {},
    onOpenManageReminders: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isArabic = prefs.language == AppLanguage.AR

    LaunchedEffect(Unit) { onRefreshStorage() }

    var showBubbleDialog by remember { mutableStateOf(false) }
    var showExportPasswordDialog by remember { mutableStateOf(false) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingImportPassword by remember { mutableStateOf<String?>(null) }
    var pendingImportPreview by remember { mutableStateOf<ImportPreview?>(null) }
    var showImportPasswordDialog by remember { mutableStateOf(false) }
    var showImportConfirmDialog by remember { mutableStateOf(false) }
    var showEraseDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showAiSetup by remember { mutableStateOf(false) }
    var backupNowRunning by remember { mutableStateOf(false) }
    var notificationsAllowed by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }
    var pendingWeeklySummaryEnable by remember { mutableStateOf(false) }

    val notifNeededMsg = stringResource(R.string.reminder_permission_needed)
    val qsTileLabel = stringResource(R.string.qs_tile_label)

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsAllowed = granted
        if (pendingWeeklySummaryEnable) {
            pendingWeeklySummaryEnable = false
            if (granted) {
                onWeeklySummaryToggle(true)
                WeeklySummaryScheduler.schedule(context)
            } else {
                Toast.makeText(context, notifNeededMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportDoneMsg = stringResource(R.string.backup_export_done)
    val backupErrorMsg = stringResource(R.string.backup_error)
    val backupTooLargeMsg = stringResource(R.string.error_backup_too_large)
    val storageFullMsg = stringResource(R.string.error_storage_full)
    val wrongPasswordMsg = stringResource(R.string.backup_wrong_password)
    val corruptFileMsg = stringResource(R.string.import_corrupt_file)
    val eraseDoneMsg = stringResource(R.string.settings_erase_done)
    val resources = androidx.compose.ui.platform.LocalResources.current

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            val pw = pendingExportPassword
            pendingExportPassword = null
            scope.launch {
                val res = try {
                    onExportBackup(uri, pw)
                    exportDoneMsg
                } catch (_: OutOfMemoryError) {
                    backupTooLargeMsg
                } catch (_: com.example.gawaya.data.StorageFullException) {
                    storageFullMsg
                } catch (_: Throwable) {
                    backupErrorMsg
                }
                Toast.makeText(context, res, Toast.LENGTH_LONG).show()
            }
        } else {
            pendingExportPassword = null
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val encrypted = try {
                    onCheckEncrypted(uri)
                } catch (_: OutOfMemoryError) {
                    Toast.makeText(context, backupTooLargeMsg, Toast.LENGTH_LONG).show()
                    return@launch
                } catch (_: Throwable) {
                    false
                }
                if (encrypted) {
                    pendingImportUri = uri
                    pendingImportPassword = null
                    showImportPasswordDialog = true
                } else {
                    try {
                        val preview = onPreviewImport(uri, null)
                        pendingImportUri = uri
                        pendingImportPassword = null
                        pendingImportPreview = preview
                        showImportConfirmDialog = true
                    } catch (_: OutOfMemoryError) {
                        Toast.makeText(context, backupTooLargeMsg, Toast.LENGTH_LONG).show()
                    } catch (_: Throwable) {
                        Toast.makeText(context, corruptFileMsg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val autoBackupFolderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            onAutoBackupFolderPicked(uri.toString())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        GawayaSubTopBar(
            title = stringResource(R.string.settings_title),
            onBack = onBack,
            backButtonTag = "settings_back_button"
        )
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
            // Appearance
            item {
                                    SettingsGroupTitle(stringResource(R.string.settings_group_look))
                GawayaSegmentedControl(
                    options = listOf(
                        ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                        ThemeMode.LIGHT to stringResource(R.string.theme_light),
                        ThemeMode.DARK to stringResource(R.string.theme_dark)
                    ),
                    selected = prefs.themeMode,
                    onSelect = onThemeChange,
                    optionTestTag = { "theme_${it.name.lowercase()}" },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                SettingsDivider()
            }

            // Language
            item {
                SettingsSectionTitle(stringResource(R.string.settings_language))
                GawayaSegmentedControl(
                    options = listOf(
                        AppLanguage.AR to stringResource(R.string.onboarding_lang_ar),
                        AppLanguage.EN to stringResource(R.string.onboarding_lang_en)
                    ),
                    selected = prefs.language,
                    onSelect = onLanguageChange,
                    optionTestTag = { "lang_${it.code}" },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                SettingsDivider()
            }

            // On-device AI: always-visible entry point with live state
            item {
                SettingsSectionTitle(stringResource(R.string.settings_ai_section))
                val aiBytesMap by AiDownloader.bytes.collectAsState()
                val aiRunning by AiDownloader.running.collectAsState()
                val aiSpecs = AiModels.all()
                val aiReadyCount = aiSpecs.count { AiModels.isReady(context, it) }
                val aiTotal = AiModels.totalDownloadBytes()
                val aiFetched = aiBytesMap.values.sum()
                val aiPercent = if (aiTotal > 0L) {
                    ((aiFetched * 100L) / aiTotal).toInt().coerceIn(0, 100)
                } else {
                    0
                }
                SettingsActionRow(
                    title = stringResource(R.string.settings_ai_title),
                    subtitle = when {
                        aiReadyCount == aiSpecs.size -> stringResource(R.string.settings_ai_state_ready)
                        aiRunning -> stringResource(R.string.settings_ai_state_downloading, aiPercent)
                        else -> stringResource(R.string.settings_ai_state_off, formatBytes(aiTotal, isArabic))
                    },
                    onClick = { showAiSetup = true },
                    testTag = "settings_ai_btn"
                )
                SettingsDivider()
            }

            // Vault auto-lock delay
            item {
                                    SettingsGroupTitle(stringResource(R.string.settings_group_privacy))
                GawayaSegmentedControl(
                    options = listOf(
                        VaultLockDelay.IMMEDIATE to stringResource(R.string.vault_lock_immediate),
                        VaultLockDelay.THIRTY_SECONDS to stringResource(R.string.vault_lock_30s),
                        VaultLockDelay.ONE_MINUTE to stringResource(R.string.vault_lock_1m)
                    ),
                    selected = prefs.vaultLockDelay,
                    onSelect = onVaultLockDelayChange,
                    optionTestTag = { "vault_lock_${it.name.lowercase()}" },
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                Text(
                    text = stringResource(R.string.settings_vault_lock_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 10.dp)
                )
                SettingsDivider()
            }

            // Backup & Export

            // Floating Bubble
            item {
                                    SettingsGroupTitle(stringResource(R.string.settings_group_capture))
                if ("hint_bubble" !in prefs.dismissedHints) {
                    OneTimeHintBanner(
                        text = stringResource(R.string.hint_bubble),
                        onDismiss = onDismissBubbleHint,
                        dismissButtonTag = "dismiss_bubble_hint_btn"
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.bubble_title),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.bubble_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = prefs.bubbleEnabled && Settings.canDrawOverlays(context),
                        onCheckedChange = { wantEnable ->
                            if (wantEnable) {
                                if (Settings.canDrawOverlays(context)) {
                                    onBubbleToggle(true)
                                    FloatingBubbleService.start(context)
                                } else {
                                    showBubbleDialog = true
                                }
                            } else {
                                onBubbleToggle(false)
                                FloatingBubbleService.stop(context)
                            }
                        },
                        modifier = Modifier.testTag("bubble_switch")
                    )
                }
                SettingsDivider()
            }

            // Quick Settings Tile (off by default)
            item {
                SettingsSectionTitle(stringResource(R.string.settings_qs_tile_title))
                if (showQsTileHint) {
                    OneTimeHintBanner(
                        text = stringResource(R.string.hint_qs_tile),
                        onDismiss = onDismissQsTileHint,
                        dismissButtonTag = "dismiss_qs_tile_hint_btn"
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_qs_tile_title),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.settings_qs_tile_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = prefs.quickTileEnabled,
                        onCheckedChange = { enable ->
                            onQuickTileToggle(enable)
                            GawayaTileService.requestTileRefresh(context)
                        },
                        modifier = Modifier.testTag("quick_tile_switch")
                    )
                }
                if (prefs.quickTileEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            GawayaSecondaryButton(
                                text = stringResource(R.string.settings_qs_tile_add_btn),
                                onClick = {
                                    runCatching {
                                        val sbm = context.getSystemService(StatusBarManager::class.java)
                                        sbm?.requestAddTileService(
                                            ComponentName(context, GawayaTileService::class.java),
                                            qsTileLabel,
                                            AndroidIcon.createWithResource(context, R.drawable.ic_gawaya_mark),
                                            ContextCompat.getMainExecutor(context)
                                        ) {}
                                    }
                                },
                                modifier = Modifier.testTag("add_qs_tile_btn")
                            )
                        }
                        Text(
                            text = stringResource(R.string.settings_qs_tile_add_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SettingsDivider()
            }

            // Reminders
            item {
                                    SettingsGroupTitle(stringResource(R.string.settings_group_reminders))
                SettingsActionRow(
                    title = stringResource(R.string.reminder_manage_title),
                    subtitle = stringResource(R.string.reminder_manage_desc),
                    testTag = "settings_manage_reminders_btn",
                    onClick = onOpenManageReminders
                )
                SettingsActionRow(
                    title = stringResource(
                        if (notificationsAllowed) R.string.settings_reminders_enabled
                        else R.string.settings_reminders_disabled
                    ),
                    subtitle = stringResource(R.string.settings_reminders_active_count, activeReminderCount),
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    }
                )
                if (!notificationsAllowed) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_notif_warning),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        GawayaSecondaryButton(
                            text = stringResource(R.string.settings_open_notif_settings),
                            onClick = {
                                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                }
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.testTag("open_notif_settings_btn")
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_weekly_summary_title),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = stringResource(R.string.settings_weekly_summary_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = prefs.weeklySummaryEnabled,
                        onCheckedChange = { enable ->
                            if (enable) {
                                val needsPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                                    PackageManager.PERMISSION_GRANTED
                                if (needsPerm) {
                                    pendingWeeklySummaryEnable = true
                                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onWeeklySummaryToggle(true)
                                    WeeklySummaryScheduler.schedule(context)
                                }
                            } else {
                                onWeeklySummaryToggle(false)
                                WeeklySummaryScheduler.cancel(context)
                            }
                        },
                        modifier = Modifier.testTag("weekly_summary_switch")
                    )
                }
                SettingsDivider()
            }

            // Storage & Recycle Bin
            item {
                                    SettingsGroupTitle(stringResource(R.string.settings_group_data))
                if ("hint_backup" !in prefs.dismissedHints) {
                    OneTimeHintBanner(
                        text = stringResource(R.string.hint_backup),
                        onDismiss = onDismissBackupHint,
                        dismissButtonTag = "dismiss_backup_hint_btn"
                    )
                }
                SettingsActionRow(
                    title = stringResource(R.string.settings_export),
                    onClick = { showExportPasswordDialog = true },
                    testTag = "settings_export_btn"
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_import),
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    testTag = "settings_import_btn"
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_backup_now),
                    subtitle = if (backupNowRunning) {
                        stringResource(R.string.settings_backup_now_running)
                    } else {
                        stringResource(R.string.settings_backup_now_desc)
                    },
                    onClick = {
                        if (prefs.autoBackupFolderUri == null) {
                            autoBackupFolderLauncher.launch(null)
                        } else if (!backupNowRunning) {
                            backupNowRunning = true
                            onBackupNow { result ->
                                backupNowRunning = false
                                val msgRes = when (result) {
                                    BackupManager.ManualBackupResult.OK -> R.string.settings_backup_now_done
                                    BackupManager.ManualBackupResult.NO_FOLDER -> R.string.settings_backup_now_no_folder
                                    BackupManager.ManualBackupResult.FOLDER_BROKEN -> R.string.settings_auto_backup_needs_permission
                                    BackupManager.ManualBackupResult.FAILED -> R.string.settings_backup_now_failed
                                }
                                Toast.makeText(context, resources.getString(msgRes), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    testTag = "settings_backup_now_btn"
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_auto_backup),
                    subtitle = when {
                        prefs.autoBackupFolderUri == null -> stringResource(R.string.settings_auto_backup_off)
                        prefs.autoBackupBroken -> stringResource(R.string.settings_auto_backup_needs_permission)
                        else -> prefs.lastAutoBackupDate?.let {
                            stringResource(R.string.settings_auto_backup_last, it)
                        } ?: stringResource(R.string.settings_auto_backup_desc)
                    },
                    onClick = {
                        if (prefs.autoBackupFolderUri != null) {
                            onAutoBackupFolderPicked(null)
                        } else {
                            autoBackupFolderLauncher.launch(null)
                        }
                    }
                )
                SettingsDivider()
            }
            item {
                SettingsSectionTitle(stringResource(R.string.settings_storage))
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Text(
                        text = formatBytes(storageStats.totalBytes, isArabic),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(
                            R.string.settings_storage_breakdown,
                            formatBytes(storageStats.databaseBytes, isArabic),
                            formatBytes(storageStats.mediaBytes, isArabic)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SettingsActionRow(
                    title = stringResource(R.string.settings_trash, trashCount),
                    subtitle = stringResource(R.string.settings_trash_note),
                    onClick = onOpenTrash
                )
                SettingsDivider()
            }

            // Danger: Erase everything & About
            item {
                SettingsActionRow(
                    title = stringResource(R.string.settings_erase_all),
                    isDanger = true,
                    onClick = { showEraseDialog = true },
                    testTag = "settings_erase_all_btn"
                )
                SettingsDivider()
                SettingsActionRow(
                    title = stringResource(R.string.settings_tutorial_title),
                    subtitle = stringResource(R.string.settings_tutorial_desc),
                    onClick = onReplayTutorial,
                    testTag = "settings_tutorial_btn"
                )
                SettingsActionRow(
                    title = stringResource(R.string.settings_about),
                    onClick = { showAboutDialog = true },
                    testTag = "settings_about_btn"
                )
            }

            // Debug-only sample data seeder (never rendered or built in release)
            if (BuildConfig.DEBUG) {
                item {
                    SettingsDivider()
                    SettingsSectionTitle(stringResource(R.string.settings_debug_section))
                    SettingsActionRow(
                        title = stringResource(R.string.settings_seed_debug_title),
                        subtitle = stringResource(R.string.settings_seed_debug_desc),
                        testTag = "settings_seed_debug_data_btn",
                        onClick = {
                            onSeedDebugSampleData()
                            Toast.makeText(
                                context,
                                resources.getString(R.string.settings_seed_debug_done),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                }
            }
        }
    }

    if (showAiSetup) {
        AiSetupDialog(isArabic = isArabic, onDismiss = { showAiSetup = false })
    }

    if (showBubbleDialog) {
        AlertDialog(
            onDismissRequest = { showBubbleDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = { ProvideLocalizedDialogContent(prefs.language) { Text(stringResource(R.string.bubble_permission_title)) } },
            text = { ProvideLocalizedDialogContent(prefs.language) { Text(stringResource(R.string.bubble_permission_msg)) } },
            confirmButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.bubble_permission_grant),
                        onClick = {
                            showBubbleDialog = false
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}")
                            )
                            runCatching { context.startActivity(intent) }
                        }
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { showBubbleDialog = false }
                    )
                }
            }
        )
    }

    if (showExportPasswordDialog) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                password = ""
                pendingExportPassword = null
                showExportPasswordDialog = false
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = { ProvideLocalizedDialogContent(prefs.language) { Text(stringResource(R.string.backup_encrypt_title)) } },
            text = {
                ProvideLocalizedDialogContent(prefs.language) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = { Text(stringResource(R.string.backup_encrypt_hint)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.backup_continue),
                        onClick = {
                            pendingExportPassword = password.ifBlank { null }
                            password = ""
                            showExportPasswordDialog = false
                            exportLauncher.launch("gawaya_${LocalDate.now()}.gawaya")
                        }
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = {
                            password = ""
                            pendingExportPassword = null
                            showExportPasswordDialog = false
                        }
                    )
                }
            }
        )
    }

    if (showImportPasswordDialog && pendingImportUri != null) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                password = ""
                showImportPasswordDialog = false
                pendingImportUri = null
                pendingImportPassword = null
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = { ProvideLocalizedDialogContent(prefs.language) { Text(stringResource(R.string.backup_decrypt_title)) } },
            text = {
                ProvideLocalizedDialogContent(prefs.language) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        placeholder = { Text(stringResource(R.string.backup_decrypt_hint)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.backup_continue),
                        onClick = {
                            val uri = pendingImportUri ?: return@GawayaDialogConfirmButton
                            val enteredPassword = password
                            password = ""
                            showImportPasswordDialog = false
                            scope.launch {
                                runCatching { onPreviewImport(uri, enteredPassword) }
                                    .onSuccess { preview ->
                                        pendingImportPassword = enteredPassword
                                        pendingImportPreview = preview
                                        showImportConfirmDialog = true
                                    }
                                    .onFailure {
                                        pendingImportUri = null
                                        pendingImportPassword = null
                                        Toast.makeText(
                                            context,
                                            wrongPasswordMsg,
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                            }
                        }
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = {
                            password = ""
                            showImportPasswordDialog = false
                            pendingImportUri = null
                            pendingImportPassword = null
                        }
                    )
                }
            }
        )
    }

    if (showImportConfirmDialog && pendingImportUri != null && pendingImportPreview != null) {
        val preview = pendingImportPreview!!
        AlertDialog(
            onDismissRequest = {
                showImportConfirmDialog = false
                pendingImportUri = null
                pendingImportPassword = null
                pendingImportPreview = null
            },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = { ProvideLocalizedDialogContent(prefs.language) { Text(stringResource(R.string.import_preview_title)) } },
            text = {
                ProvideLocalizedDialogContent(prefs.language) {
                    Text(stringResource(R.string.import_preview_msg, preview.newCount, preview.duplicateCount))
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.import_preview_confirm),
                        onClick = {
                            val uri = pendingImportUri ?: return@GawayaDialogConfirmButton
                            val pw = pendingImportPassword
                            showImportConfirmDialog = false
                            pendingImportUri = null
                            pendingImportPassword = null
                            pendingImportPreview = null
                            scope.launch {
                                try {
                                    val res = onImportBackup(uri, pw)
                                    Toast.makeText(
                                        context,
                                        resources.getString(R.string.backup_import_done, res.added, res.skippedDuplicates),
                                        Toast.LENGTH_LONG
                                    ).show()
                                } catch (_: OutOfMemoryError) {
                                    Toast.makeText(context, backupTooLargeMsg, Toast.LENGTH_LONG).show()
                                } catch (_: com.example.gawaya.data.StorageFullException) {
                                    Toast.makeText(context, storageFullMsg, Toast.LENGTH_LONG).show()
                                } catch (_: Throwable) {
                                    Toast.makeText(context, corruptFileMsg, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        modifier = Modifier.testTag("confirm_import_button")
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = {
                            showImportConfirmDialog = false
                            pendingImportUri = null
                            pendingImportPassword = null
                            pendingImportPreview = null
                        }
                    )
                }
            }
        )
    }

    if (showEraseDialog) {
        val confirmWord = stringResource(R.string.settings_erase_confirm_word)
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showEraseDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = { ProvideLocalizedDialogContent(prefs.language) { Text(stringResource(R.string.settings_erase_title)) } },
            text = {
                ProvideLocalizedDialogContent(prefs.language) {
                    Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(stringResource(R.string.settings_erase_msg, confirmWord))
                        OutlinedTextField(
                            value = typed,
                            onValueChange = { typed = it },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogConfirmButton(
                        text = stringResource(R.string.action_delete),
                        enabled = typed.trim() == confirmWord,
                        isDanger = true,
                        onClick = {
                            showEraseDialog = false
                            onEraseAll {
                                Toast.makeText(context, eraseDoneMsg, Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            },
            dismissButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { showEraseDialog = false }
                    )
                }
            }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(12.dp),
            text = {
                ProvideLocalizedDialogContent(prefs.language) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            fontFamily = AmiriWordmark,
                            fontWeight = FontWeight.Bold,
                            fontSize = 38.sp,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.app_latin_name),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.about_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("about_offline_pill")
                        ) {
                            Text(
                                text = stringResource(R.string.about_offline_pill),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.about_licenses_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { heading() }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.about_licenses_body),
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                ProvideLocalizedDialogContent(prefs.language) {
                    GawayaDialogDismissButton(
                        text = stringResource(R.string.action_close),
                        onClick = { showAboutDialog = false }
                    )
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.2.sp
        ),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun SettingsGroupTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.3.sp
        ),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 6.dp)
    )
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String? = null,
    isDanger: Boolean = false,
    testTag: String? = null,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onClick() }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isDanger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 20.dp),
        thickness = 0.75.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

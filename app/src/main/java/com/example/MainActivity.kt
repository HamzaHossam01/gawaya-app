package com.example

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.gawaya.GawayaApp
import com.example.gawaya.bubble.FloatingBubbleService
import com.example.gawaya.data.AppLanguage
import com.example.gawaya.data.SearchPeriod
import com.example.gawaya.data.SmartCollection
import com.example.gawaya.data.ThemeMode
import com.example.gawaya.quicksave.QuickSaveSheetContent
import com.example.gawaya.ui.BiometricHelper
import androidx.compose.ui.res.vectorResource
import com.example.gawaya.ui.ActiveRemindersDialog
import com.example.gawaya.ui.CardsScreen
import com.example.gawaya.ui.CollectionItemsScreen
import com.example.gawaya.ui.CollectionsScreen
import com.example.gawaya.ui.GawayaIcons
import com.example.gawaya.ui.GawayaLocaleHelper
import com.example.gawaya.ui.GawayaViewModel
import com.example.gawaya.ui.ItemDetailScreen
import com.example.gawaya.ui.OnboardingScreen
import com.example.gawaya.ui.ProvideLocalizedActivity
import com.example.gawaya.ui.SavedScreen
import com.example.gawaya.ui.SettingsScreen
import com.example.gawaya.ui.SmartReminderAlertDialog
import com.example.gawaya.ui.VaultScreen
import com.example.gawaya.ui.VoiceNoteDialog
import com.example.ui.theme.AmiriWordmark
import com.example.ui.theme.GawayaTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class MainTab(val labelRes: Int, @DrawableRes val iconRes: Int) {
    SAVED(R.string.tab_saved, R.drawable.ic_bookmarks_outlined),
    COLLECTIONS(R.string.tab_collections, R.drawable.ic_folder_open_outlined),
    CARDS(R.string.tab_cards, R.drawable.ic_credit_card_outlined),
    VAULT(R.string.tab_vault, R.drawable.ic_lock_outlined)
}

private sealed class SubScreen {
    data object None : SubScreen()
    data object Settings : SubScreen()
    data object Tutorial : SubScreen()
    data class Detail(val itemId: Long) : SubScreen()
    data class SmartList(val smart: SmartCollection) : SubScreen()
    data class CustomList(val collectionId: Long, val title: String) : SubScreen()
}

class MainActivity : FragmentActivity() {

    private val viewModel: GawayaViewModel by viewModels {
        GawayaViewModel.Factory((application as GawayaApp).repository)
    }

    private var pendingOpenItemId = mutableStateOf<Long?>(null)
    private var pendingFilterLastWeek = mutableStateOf(false)
    private var pendingOpenTab = mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        val lang = GawayaLocaleHelper.getSavedLanguage(newBase)
        super.attachBaseContext(GawayaLocaleHelper.createConfigContext(newBase, lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingOpenItemId.value = intent?.getLongExtra(EXTRA_OPEN_ITEM_ID, -1L)?.takeIf { it > 0L }
        pendingFilterLastWeek.value = intent?.getBooleanExtra(EXTRA_FILTER_LAST_WEEK, false) == true
        pendingOpenTab.value = intent?.getStringExtra(EXTRA_OPEN_TAB)

        setContent {
            val prefs by viewModel.prefs.collectAsStateWithLifecycle()
            val darkTheme = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            ProvideLocalizedActivity(
                activity = this@MainActivity,
                language = prefs.language
            ) {
                GawayaTheme(darkTheme = darkTheme, isRtl = prefs.language.isRtl) {
                    var showBrandSplash by rememberSaveable { mutableStateOf(true) }
                    LaunchedEffect(Unit) {
                        if (showBrandSplash) {
                            delay(700L)
                            showBrandSplash = false
                        }
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        if (!prefs.onboardingDone) {
                            OnboardingScreen(
                                selectedLanguage = prefs.language,
                                onLanguageChange = { lang ->
                                    viewModel.setLanguage(lang)
                                },
                                onStart = {
                                    viewModel.completeOnboarding(prefs.language)
                                }
                            )
                        } else {
                            GawayaMainShell(
                                activity = this@MainActivity,
                                viewModel = viewModel,
                                pendingOpenItemId = pendingOpenItemId.value,
                                onConsumedOpenItem = { pendingOpenItemId.value = null },
                                pendingFilterLastWeek = pendingFilterLastWeek.value,
                                onConsumedFilterLastWeek = { pendingFilterLastWeek.value = false },
                                pendingOpenTab = pendingOpenTab.value,
                                onConsumedOpenTab = { pendingOpenTab.value = null }
                            )
                        }

                        GawayaBrandSplashOverlay(visible = showBrandSplash)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val id = intent.getLongExtra(EXTRA_OPEN_ITEM_ID, -1L).takeIf { it > 0L }
        if (id != null) pendingOpenItemId.value = id
        if (intent.getBooleanExtra(EXTRA_FILTER_LAST_WEEK, false)) {
            pendingFilterLastWeek.value = true
        }
        intent.getStringExtra(EXTRA_OPEN_TAB)?.let { pendingOpenTab.value = it }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForeground()
        viewModel.checkSmartRemindersOnForeground(this)
        // Resume optional floating bubble if user left it enabled and granted overlay permission
        lifecycleScope.launch {
            val state = (application as GawayaApp).repository.preferences.getOnce()
            if (state.bubbleEnabled && android.provider.Settings.canDrawOverlays(this@MainActivity)) {
                FloatingBubbleService.start(this@MainActivity)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackground()
    }

    override fun onDestroy() {
        if (isFinishing && !isChangingConfigurations) {
            viewModel.lockVault()
        }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_OPEN_ITEM_ID = "extra_open_item_id"
        const val EXTRA_FILTER_LAST_WEEK = "extra_filter_last_week"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }
}

@Composable
private fun GawayaBrandSplashOverlay(visible: Boolean) {
    AnimatedVisibility(
        visible = visible,
        enter = EnterTransition.None,
        exit = fadeOut(animationSpec = tween(durationMillis = 220))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .testTag("brand_splash_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_gawaya_mark),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.app_name),
                    fontFamily = AmiriWordmark,
                    fontWeight = FontWeight.Bold,
                    fontSize = 40.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GawayaMainShell(
    activity: FragmentActivity,
    viewModel: GawayaViewModel,
    pendingOpenItemId: Long?,
    onConsumedOpenItem: () -> Unit,
    pendingFilterLastWeek: Boolean,
    onConsumedFilterLastWeek: () -> Unit,
    pendingOpenTab: String?,
    onConsumedOpenTab: () -> Unit
) {
    val context = LocalContext.current
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val mainItems by viewModel.mainFeed.collectAsStateWithLifecycle()
    val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
    val isSearching by viewModel.isSearching.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedType by viewModel.selectedType.collectAsStateWithLifecycle()
    val selectedPeriod by viewModel.selectedPeriod.collectAsStateWithLifecycle()
    val selectedCollectionId by viewModel.selectedCollectionFilter.collectAsStateWithLifecycle()
    val filterRowExpanded by viewModel.filterRowExpanded.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val vaultUnlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
    val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
    val collectionsWithCount by viewModel.collectionsWithCount.collectAsStateWithLifecycle()
    val allCollections by viewModel.allCollections.collectAsStateWithLifecycle()
    val smartCounts by viewModel.smartCounts.collectAsStateWithLifecycle()
    val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
    val activeReminderCount by viewModel.activeReminderCount.collectAsStateWithLifecycle()
    val activeReminders by viewModel.activeReminders.collectAsStateWithLifecycle()
    val cards by viewModel.cards.collectAsStateWithLifecycle()
    val pendingAppOpenReminders by viewModel.pendingAppOpenReminders.collectAsStateWithLifecycle()
    val pendingLocationAlerts by viewModel.pendingLocationAlerts.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.SAVED) }
    var subScreen by remember { mutableStateOf<SubScreen>(SubScreen.None) }
    var showQuickSaveSheet by remember { mutableStateOf(false) }
    var showVoiceNoteDialog by remember { mutableStateOf(false) }
    var showManageRemindersDialog by remember { mutableStateOf(false) }
    var vaultAuthError by remember { mutableStateOf<String?>(null) }
    var viewingVaultDetail by remember { mutableStateOf(false) }
    var savedBannerIds by remember { mutableStateOf<List<Long>?>(null) }

    val vaultPromptTitle = stringResource(R.string.vault_prompt_title)
    val vaultPromptSubtitle = stringResource(R.string.vault_prompt_subtitle)
    val vaultFallbackMsg = stringResource(R.string.vault_fallback_device_lock)
    val archivedMsg = stringResource(R.string.detail_archived_msg)
    val unarchivedMsg = stringResource(R.string.detail_unarchived_msg)
    val vaultAddedMsg = stringResource(R.string.detail_vault_added)
    val vaultRemovedMsg = stringResource(R.string.detail_vault_removed)
    val movedToFolderMsg = stringResource(R.string.detail_moved_to_folder)
    val deletedMsg = stringResource(R.string.detail_deleted_msg)
    val savedMsg = stringResource(R.string.quick_save_saved)
    val undoneMsg = stringResource(R.string.save_undone)
    val cardSavedMsg = stringResource(R.string.card_saved_toast)
    val voiceAudioSavedMsg = stringResource(R.string.voice_audio_saved_msg)
    val resources = androidx.compose.ui.platform.LocalResources.current

    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // Block Recents thumbnails and screenshots while Vault is unlocked or viewing a Vault item
    val shouldSecureWindow = (currentTab == MainTab.VAULT && vaultUnlocked) ||
        (subScreen is SubScreen.Detail && viewingVaultDetail)
    DisposableEffect(shouldSecureWindow, activity) {
        if (shouldSecureWindow) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    // If Vault locks immediately when backgrounded, dismiss any open Vault detail screen
    LaunchedEffect(vaultUnlocked, viewingVaultDetail, subScreen) {
        if (!vaultUnlocked && subScreen is SubScreen.Detail && viewingVaultDetail) {
            viewingVaultDetail = false
            subScreen = SubScreen.None
        }
    }

    // Auto-dismiss post-save Open/Undo banner after 5 seconds
    LaunchedEffect(savedBannerIds) {
        if (savedBannerIds != null) {
            kotlinx.coroutines.delay(5_000L)
            savedBannerIds = null
        }
    }

    LaunchedEffect(pendingOpenItemId) {
        if (pendingOpenItemId != null) {
            subScreen = SubScreen.Detail(pendingOpenItemId)
            onConsumedOpenItem()
        }
    }

    LaunchedEffect(pendingFilterLastWeek) {
        if (pendingFilterLastWeek) {
            subScreen = SubScreen.None
            currentTab = MainTab.SAVED
            viewModel.clearSelection()
            viewModel.onSearchQueryChange("")
            viewModel.setFilterType(null)
            viewModel.setFilterCollection(null)
            viewModel.setFilterPeriod(SearchPeriod.WEEK)
            onConsumedFilterLastWeek()
        }
    }

    LaunchedEffect(pendingOpenTab) {
        when (pendingOpenTab) {
            "vault" -> {
                subScreen = SubScreen.None
                currentTab = MainTab.VAULT
            }
            "cards" -> {
                subScreen = SubScreen.None
                currentTab = MainTab.CARDS
            }
            "collections" -> {
                subScreen = SubScreen.None
                currentTab = MainTab.COLLECTIONS
            }
            "saved" -> {
                subScreen = SubScreen.None
                currentTab = MainTab.SAVED
            }
            null -> Unit
        }
        if (pendingOpenTab != null) onConsumedOpenTab()
    }

    // Back handling for secondary screens
    BackHandler(enabled = subScreen != SubScreen.None || selectedIds.isNotEmpty()) {
        when {
            selectedIds.isNotEmpty() -> viewModel.clearSelection()
            subScreen != SubScreen.None -> {
                viewingVaultDetail = false
                subScreen = SubScreen.None
            }
        }
    }

    val isMainLevel = subScreen == SubScreen.None

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = {
            val ids = savedBannerIds
            if (!ids.isNullOrEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                        .testTag("post_save_snackbar")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = savedMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.background,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val openId = ids.first()
                                savedBannerIds = null
                                subScreen = SubScreen.Detail(openId)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("snackbar_open_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.action_open),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.primaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        TextButton(
                            onClick = {
                                val undoIds = ids
                                savedBannerIds = null
                                scope.launch {
                                    viewModel.repository.hardDelete(undoIds)
                                    viewModel.refreshStorageStats()
                                    viewModel.triggerRefreshSearch()
                                }
                                Toast.makeText(context, undoneMsg, Toast.LENGTH_SHORT).show()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("snackbar_undo_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.action_undo),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.background
                            )
                        }
                    }
                }
            }
        },
        floatingActionButtonPosition = FabPosition.Start, // Right side in RTL!
        floatingActionButton = {
            if (isMainLevel && selectedIds.isEmpty() && currentTab != MainTab.CARDS) {
                FloatingActionButton(
                    onClick = { showQuickSaveSheet = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(12.dp),
                    elevation = FloatingActionButtonDefaults.elevation(
                        defaultElevation = 2.dp,
                        pressedElevation = 3.dp
                    ),
                    modifier = Modifier.testTag("fab_quick_save")
                ) {
                    Icon(
                        imageVector = GawayaIcons.Add,
                        contentDescription = stringResource(R.string.quick_save_title)
                    )
                }
            }
        },
        bottomBar = {
            if (isMainLevel) {
                Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                    HorizontalDivider(
                        thickness = 0.75.dp,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.background,
                        tonalElevation = 0.dp
                    ) {
                        MainTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    currentTab = tab
                                    viewModel.clearSelection()
                                },
                                icon = {
                                    Icon(
                                        imageVector = ImageVector.vectorResource(tab.iconRes),
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = Color.Transparent,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            when (val current = subScreen) {
                SubScreen.None -> {
                    when (currentTab) {
                        MainTab.SAVED -> SavedScreen(
                            mainItems = mainItems,
                            sortOrder = prefs.sortOrder,
                            onSortOrderChange = viewModel::setSortOrder,
                            searchResults = searchResults,
                            isSearching = isSearching,
                            searchQuery = searchQuery,
                            selectedType = selectedType,
                            selectedPeriod = selectedPeriod,
                            selectedCollectionId = selectedCollectionId,
                            recentSearches = prefs.recentSearches,
                            filterRowExpanded = filterRowExpanded,
                            selectedIds = selectedIds,
                            collections = allCollections,
                            showSearchHint = "hint_search" !in prefs.dismissedHints,
                            showMultiSelectHint = "hint_multiselect" !in prefs.dismissedHints,
                            onSearchQueryChange = viewModel::onSearchQueryChange,
                            onCommitSearch = viewModel::commitRecentSearch,
                            onClearRecentSearches = viewModel::clearRecentSearches,
                            onTypeSelected = viewModel::setFilterType,
                            onPeriodSelected = viewModel::setFilterPeriod,
                            onCollectionFilterSelected = viewModel::setFilterCollection,
                            onToggleFilterRow = viewModel::toggleFilterRow,
                            onClearSearch = viewModel::clearSearchAndFilters,
                            onItemClick = { id ->
                                viewingVaultDetail = false
                                subScreen = SubScreen.Detail(id)
                            },
                            onItemLongClick = viewModel::toggleSelection,
                            onClearSelection = viewModel::clearSelection,
                            onAssignCollection = viewModel::assignCollectionToSelection,
                            onArchiveSelection = viewModel::archiveSelection,
                            onVaultSelection = viewModel::moveSelectionToVault,
                            onDeleteSelection = viewModel::deleteSelectionToTrash,
                            onOpenSettings = { subScreen = SubScreen.Settings },
                            onOpenQuickSave = { showQuickSaveSheet = true },
                            onDismissSearchHint = { viewModel.dismissHint("hint_search") },
                            onDismissMultiSelectHint = { viewModel.dismissHint("hint_multiselect") },
                            onOpenVoiceNote = { showVoiceNoteDialog = true }
                        )

                        MainTab.COLLECTIONS -> CollectionsScreen(
                            smartCounts = smartCounts,
                            collections = collectionsWithCount,
                            onOpenSmart = { smart -> subScreen = SubScreen.SmartList(smart) },
                            onOpenCollection = { id, name -> subScreen = SubScreen.CustomList(id, name) },
                            onCreateCollection = viewModel::createCollection,
                            onDeleteCollection = viewModel::deleteCollection,
                            onOpenSettings = { subScreen = SubScreen.Settings },
                            showCollectionsHint = "hint_collections" !in prefs.dismissedHints,
                            onDismissCollectionsHint = { viewModel.dismissHint("hint_collections") }
                        )

                        MainTab.CARDS -> CardsScreen(
                            cards = cards,
                            mediaStorage = viewModel.repository.mediaStorage,
                            onImportImage = { uri -> viewModel.repository.importCardImage(uri) },
                            onSaveCard = { existingId, name, type, code, format, front, back ->
                                viewModel.saveCard(
                                    existingId = existingId,
                                    name = name,
                                    cardType = type,
                                    codeText = code,
                                    barcodeFormat = format,
                                    frontImagePath = front,
                                    backImagePath = back
                                )
                                Toast.makeText(
                                    context,
                                    cardSavedMsg,
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onDeleteCard = viewModel::deleteCard,
                            onOpenSettings = { subScreen = SubScreen.Settings }
                        )

                        MainTab.VAULT -> VaultScreen(
                            isUnlocked = vaultUnlocked,
                            items = vaultItems,
                            showVaultHint = "hint_vault" !in prefs.dismissedHints,
                            authMessage = vaultAuthError,
                            onUnlockClick = {
                                vaultAuthError = null
                                BiometricHelper.authenticateVault(
                                    activity = activity,
                                    title = vaultPromptTitle,
                                    subtitle = vaultPromptSubtitle,
                                    onSuccess = { viewModel.unlockVault() },
                                    onError = { err -> vaultAuthError = err },
                                    onDeviceLockFallback = { vaultAuthError = vaultFallbackMsg }
                                )
                            },
                            onLockClick = { viewModel.lockVault() },
                            onItemClick = { id ->
                                viewingVaultDetail = true
                                subScreen = SubScreen.Detail(id)
                            },
                            onDismissVaultHint = { viewModel.dismissHint("hint_vault") },
                            onOpenSettings = { subScreen = SubScreen.Settings },
                            onOpenQuickSave = { showQuickSaveSheet = true }
                        )
                    }
                }

                SubScreen.Tutorial -> OnboardingScreen(
                    selectedLanguage = prefs.language,
                    onLanguageChange = viewModel::setLanguage,
                    onStart = { subScreen = SubScreen.None },
                    isReplay = true
                )

                SubScreen.Settings -> SettingsScreen(
                    prefs = prefs,
                    onBackupNow = { cb -> viewModel.backupNow(cb) },
                    storageStats = storageStats,
                    activeReminderCount = activeReminderCount,
                    trashCount = smartCounts.trash,
                    onBack = { subScreen = SubScreen.None },
                    onReplayTutorial = { subScreen = SubScreen.Tutorial },
                    onThemeChange = viewModel::setThemeMode,
                    onLanguageChange = viewModel::setLanguage,
                    onVaultLockDelayChange = viewModel::setVaultLockDelay,
                    onBubbleToggle = viewModel::setBubbleEnabled,
                    onQuickTileToggle = viewModel::setQuickTileEnabled,
                    onWeeklySummaryToggle = viewModel::setWeeklySummaryEnabled,
                    onAutoBackupFolderPicked = viewModel::setAutoBackupFolder,
                    onExportBackup = viewModel::exportBackup,
                    onCheckEncrypted = viewModel::isBackupEncrypted,
                    onPreviewImport = viewModel::previewImportBackup,
                    onImportBackup = viewModel::importBackup,
                    onOpenTrash = { subScreen = SubScreen.SmartList(SmartCollection.TRASH) },
                    onEraseAll = { onDone ->
                        viewModel.eraseEverything {
                            subScreen = SubScreen.None
                            currentTab = MainTab.SAVED
                            onDone()
                        }
                    },
                    onDismissBubbleHint = { viewModel.dismissHint("hint_bubble") },
                    onDismissBackupHint = { viewModel.dismissHint("hint_backup") },
                    onRefreshStorage = viewModel::refreshStorageStats,
                    showQsTileHint = "hint_qs_tile" !in prefs.dismissedHints,
                    onDismissQsTileHint = { viewModel.dismissHint("hint_qs_tile") },
                    onSeedDebugSampleData = viewModel::seedDebugSampleData,
                    onOpenManageReminders = { showManageRemindersDialog = true }
                )

                is SubScreen.Detail -> {
                    val personalFolderName = stringResource(R.string.personal_folder_name)
                    val itemFlow = remember(current.itemId) {
                        viewModel.repository.observeItem(current.itemId)
                    }
                    val item by itemFlow.collectAsState(initial = null)
                    val loaded = item
                    LaunchedEffect(loaded?.isVault) {
                        if (loaded != null) {
                            viewingVaultDetail = loaded.isVault
                        }
                    }
                    if (loaded != null) {
                        ItemDetailScreen(
                            item = loaded,
                            collections = allCollections,
                            mediaStorage = viewModel.repository.mediaStorage,
                            isArabic = prefs.language == AppLanguage.AR,
                            onBack = {
                                viewingVaultDetail = false
                                subScreen = SubScreen.None
                            },
                            onEdit = { t, c, tags -> viewModel.updateItem(loaded.id, t, c, tags) },
                            onAssignCollection = { colId -> viewModel.setItemCollection(loaded.id, colId) },
                            onSetReminder = { at, repeat -> viewModel.setItemReminder(loaded.id, at, repeat) },
                            onTogglePin = {
                                viewModel.setItemPinned(loaded.id, !loaded.isPinned)
                            },
                            onToggleArchive = {
                                val next = !loaded.isArchived
                                viewModel.setItemArchived(loaded.id, next)
                                Toast.makeText(
                                    context,
                                    if (next) archivedMsg else unarchivedMsg,
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onMoveToPersonalFolder = {
                                val folderName = personalFolderName
                                val existingFolder = allCollections.firstOrNull { it.name.trim() == folderName.trim() }
                                if (existingFolder != null) {
                                    viewModel.setItemCollection(loaded.id, existingFolder.id)
                                } else {
                                    viewModel.createCollectionAndAssign(loaded.id, folderName)
                                }
                                Toast.makeText(context, movedToFolderMsg, Toast.LENGTH_SHORT).show()
                            },
                            onToggleVault = {
                                val next = !loaded.isVault
                                viewModel.setItemVault(loaded.id, next)
                                Toast.makeText(
                                    context,
                                    if (next) vaultAddedMsg else vaultRemovedMsg,
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (next && !vaultUnlocked) subScreen = SubScreen.None
                            },
                            onDelete = {
                                viewModel.moveItemToTrash(loaded.id)
                                Toast.makeText(
                                    context,
                                    deletedMsg,
                                    Toast.LENGTH_SHORT
                                ).show()
                                subScreen = SubScreen.None
                            },
                            showDetailHint = "hint_detail" !in prefs.dismissedHints,
                            onDismissDetailHint = { viewModel.dismissHint("hint_detail") },
                            onSetLocationReminder = { lat, lon, radius, label ->
                                viewModel.setItemLocationReminder(loaded.id, lat, lon, radius, label)
                            },
                            onSetAppOpenReminder = {
                                viewModel.setItemAppOpenReminder(loaded.id)
                            },
                            onClearReminder = {
                                viewModel.clearItemReminder(loaded.id)
                            }
                        )
                    }
                }

                is SubScreen.SmartList -> {
                    val listFlow = remember(current.smart, vaultUnlocked) {
                        viewModel.repository.observeSmartCollection(current.smart, vaultUnlocked)
                    }
                    val listItems by listFlow.collectAsState(initial = emptyList())
                    val titleRes = when (current.smart) {
                        SmartCollection.UNCATEGORIZED -> R.string.collections_uncategorized
                        SmartCollection.LAST_WEEK -> R.string.collections_last_week
                        SmartCollection.IMAGES -> R.string.collections_images
                        SmartCollection.LINKS -> R.string.collections_links
                        SmartCollection.ARCHIVE -> R.string.collections_archive
                        SmartCollection.TRASH -> R.string.collections_trash
                    }
                    CollectionItemsScreen(
                        title = stringResource(titleRes),
                        items = listItems,
                        isTrash = current.smart == SmartCollection.TRASH,
                        isArchive = current.smart == SmartCollection.ARCHIVE,
                        onBack = { subScreen = SubScreen.None },
                        onItemClick = { id -> subScreen = SubScreen.Detail(id) },
                        onRestore = viewModel::restoreItemFromTrash,
                        onHardDelete = viewModel::hardDeleteItem,
                        onEmptyTrash = viewModel::emptyTrash
                    )
                }

                is SubScreen.CustomList -> {
                    val listFlow = remember(current.collectionId, vaultUnlocked) {
                        viewModel.repository.observeByCollection(current.collectionId, vaultUnlocked)
                    }
                    val listItems by listFlow.collectAsState(initial = emptyList())
                    CollectionItemsScreen(
                        title = current.title,
                        items = listItems,
                        isTrash = false,
                        isArchive = false,
                        onBack = { subScreen = SubScreen.None },
                        onItemClick = { id -> subScreen = SubScreen.Detail(id) },
                        onRestore = {},
                        onHardDelete = {},
                        onEmptyTrash = {}
                    )
                }
            }
        }
    }

    if (showQuickSaveSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQuickSaveSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
            contentWindowInsets = { WindowInsets(0) }
        ) {
            ProvideLocalizedActivity(
                activity = activity,
                language = prefs.language
            ) {
                QuickSaveSheetContent(
                collections = allCollections,
                defaultVault = currentTab == MainTab.VAULT && vaultUnlocked,
                onCreateCameraTarget = { viewModel.repository.mediaStorage.createCameraTempUri() },
                onCheckDuplicateLink = viewModel::checkDuplicateLink,
                onSave = { payload ->
                    showQuickSaveSheet = false
                    scope.launch {
                        val savedIds = mutableListOf<Long>()
                        if (payload.cameraFile != null) {
                            runCatching {
                                viewModel.repository.saveCameraFile(
                                    file = payload.cameraFile,
                                    title = payload.title,
                                    collectionId = payload.collectionId,
                                    isVault = payload.isVault
                                )
                            }.onSuccess { id -> savedIds.add(id) }
                        }
                        if (payload.mediaUris.isNotEmpty()) {
                            payload.mediaUris.forEach { uri ->
                                runCatching {
                                    viewModel.repository.saveMediaUri(
                                        uri = uri,
                                        title = payload.title,
                                        noteContent = payload.content,
                                        tagsRaw = payload.tagsRaw,
                                        collectionId = payload.collectionId,
                                        isVault = payload.isVault,
                                        reminderAt = payload.reminderAt,
                                        reminderRepeat = payload.reminderRepeat
                                    )
                                }.onSuccess { id -> savedIds.add(id) }
                            }
                        } else if (payload.content.isNotBlank()) {
                            runCatching {
                                viewModel.repository.saveTextOrLink(
                                    rawText = payload.content,
                                    title = payload.title,
                                    tagsRaw = payload.tagsRaw,
                                    collectionId = payload.collectionId,
                                    isVault = payload.isVault,
                                    reminderAt = payload.reminderAt,
                                    reminderRepeat = payload.reminderRepeat
                                )
                            }.onSuccess { id -> savedIds.add(id) }
                        }
                        viewModel.refreshStorageStats()
                        viewModel.triggerRefreshSearch()
                        if (savedIds.isNotEmpty()) {
                            savedBannerIds = savedIds
                        } else {
                            Toast.makeText(context, savedMsg, Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onCancel = { showQuickSaveSheet = false },
                showQuickSaveHint = "hint_quicksave" !in prefs.dismissedHints,
                onDismissQuickSaveHint = { viewModel.dismissHint("hint_quicksave") }
            )
            }
        }
    }

    if (showVoiceNoteDialog) {
        val voiceLangTag = if (prefs.language == AppLanguage.AR) "ar-EG" else "en-US"
        VoiceNoteDialog(
            languageTag = voiceLangTag,
            onSaveTasks = { tasks, rawTranscript ->
                showVoiceNoteDialog = false
                viewModel.saveVoiceTasks(tasks, rawTranscript) { count ->
                    Toast.makeText(
                        context,
                        resources.getString(R.string.voice_tasks_saved, count),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onSaveAudioFallback = { audioFile ->
                viewModel.saveVoiceAudioFallback(audioFile) { savedId ->
                    if (savedId != null) {
                        Toast.makeText(
                            context,
                            voiceAudioSavedMsg,
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onDismiss = { showVoiceNoteDialog = false }
        )
    }

    if (showManageRemindersDialog) {
        ActiveRemindersDialog(
            reminders = activeReminders,
            onOpenItem = { itemId ->
                showManageRemindersDialog = false
                subScreen = SubScreen.Detail(itemId)
            },
            onCancelReminder = { itemId ->
                viewModel.clearItemReminder(itemId)
            },
            onDismiss = { showManageRemindersDialog = false }
        )
    }

    if (pendingAppOpenReminders.isNotEmpty()) {
        SmartReminderAlertDialog(
            title = stringResource(R.string.reminder_app_open_dialog_title),
            items = pendingAppOpenReminders,
            onOpenItem = { itemId ->
                viewModel.dismissPendingAppOpenReminders()
                subScreen = SubScreen.Detail(itemId)
            },
            onDismiss = { viewModel.dismissPendingAppOpenReminders() }
        )
    } else if (pendingLocationAlerts.isNotEmpty()) {
        SmartReminderAlertDialog(
            title = stringResource(R.string.reminder_location_alert_title),
            items = pendingLocationAlerts,
            onOpenItem = { itemId ->
                viewModel.dismissPendingLocationAlerts()
                subScreen = SubScreen.Detail(itemId)
            },
            onDismiss = { viewModel.dismissPendingLocationAlerts() }
        )
    }
}

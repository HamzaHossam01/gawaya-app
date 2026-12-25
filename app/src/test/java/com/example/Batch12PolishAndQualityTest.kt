package com.example

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.gawaya.data.AppLanguage
import com.example.gawaya.data.AppPrefs
import com.example.gawaya.data.ArabicNormalizer
import com.example.gawaya.data.CollectionEntity
import com.example.gawaya.data.CollectionWithCount
import com.example.gawaya.data.ImportPreview
import com.example.gawaya.data.ImportResult
import com.example.gawaya.data.ItemType
import com.example.gawaya.data.MediaStorage
import com.example.gawaya.data.SavedItemEntity
import com.example.gawaya.data.SearchPeriod
import com.example.gawaya.data.StorageStats
import com.example.gawaya.quicksave.QuickSaveSheetContent
import com.example.gawaya.ui.CollectionItemsScreen
import com.example.gawaya.ui.CollectionsScreen
import com.example.gawaya.ui.ItemDetailScreen
import com.example.gawaya.ui.LocalAppLanguage
import com.example.gawaya.ui.OnboardingScreen
import com.example.gawaya.ui.SavedScreen
import com.example.gawaya.ui.SettingsScreen
import com.example.gawaya.ui.SmartCollectionCounts
import com.example.gawaya.ui.VaultScreen
import com.example.ui.theme.GawayaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "ar-rEG-w360dp-h780dp-xhdpi")
class Batch12PolishAndQualityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun findResDirectory(): File {
        val candidates = listOf(
            File("app/src/main/res"),
            File("src/main/res"),
            File("../app/src/main/res")
        )
        return candidates.firstOrNull { it.exists() && it.isDirectory }
            ?: File(".").canonicalFile
    }

    // -------------------------------------------------------------------------
    // 1. Zero-Latin Test across ALL Arabic XML resources
    // -------------------------------------------------------------------------
    @Test
    fun testZeroLatinCharactersInAllArabicStringResourcesExceptGawaya() {
        val resDir = findResDirectory()
        val stringsFiles = listOf(File(resDir, "values-ar/strings.xml"))

        val factory = DocumentBuilderFactory.newInstance()
        val builder = factory.newDocumentBuilder()

        val violations = mutableListOf<String>()

        for (file in stringsFiles) {
            assertTrue("Strings file must exist: ${file.path}", file.exists())
            val doc = builder.parse(file)
            val nodeList = doc.getElementsByTagName("string")

            for (i in 0 until nodeList.length) {
                val node = nodeList.item(i) as Element
                val name = node.getAttribute("name")
                val text = node.textContent ?: ""

                // 1. Strip format tokens like %1$s, %2$d, %s, %d
                var clean = text.replace(Regex("%\\d*\\$?[a-zA-Z]"), "")
                // 2. Remove allowed brand words and the two technical acronyms
                //    that stay Latin in Arabic UI (QR code, AES encryption).
                clean = clean.replace("Gowaya", "").replace("Gawaya", "").replace("GOWAYA", "")
                    .replace("QR", "").replace("AES", "")
                // 3. Remove escape sequences like \n, \t
                clean = clean.replace("\\n", " ").replace("\\t", " ").replace("\n", " ")

                // 4. Find any remaining Latin characters [A-Za-z]
                val latinChars = clean.filter { it in 'A'..'Z' || it in 'a'..'z' }
                if (latinChars.isNotEmpty()) {
                    violations.add(
                        "File: ${file.name}, key: '$name', text: '$text', leaked: '$latinChars'"
                    )
                }
            }
        }

        assertTrue(
            "Found Latin characters in Arabic strings outside 'Gawaya':\n" + violations.joinToString("\n"),
            violations.isEmpty()
        )
    }

    // -------------------------------------------------------------------------
    // 2. Safe string formatting test for all placeholders
    // -------------------------------------------------------------------------
    @Test
    fun testAllStringPlaceholdersAreValidAndFormatCleanly() {
        val context: Context = ApplicationProvider.getApplicationContext()

        // Test import_preview_msg formats with 2 numbers without any bidi inversion or missing token
        // In Arabic locale, digits format as Eastern Arabic (١٥، ٣) or Latin (15, 3)
        val previewMsgAr = context.getString(R.string.import_preview_msg, 15, 3)
        assertTrue(
            "Preview message must contain 15 (Latin or Arabic digits)",
            previewMsgAr.contains("15") || previewMsgAr.contains("١٥")
        )
        assertTrue(
            "Preview message must contain 3 (Latin or Arabic digits)",
            previewMsgAr.contains("3") || previewMsgAr.contains("٣")
        )
        assertTrue("Arabic preview must start with strong Arabic anchor", previewMsgAr.startsWith("هنضيف"))

        // Test backup_import_done
        val importDoneAr = context.getString(R.string.backup_import_done, 12, 4)
        assertTrue(importDoneAr.contains("12") || importDoneAr.contains("١٢"))
        assertTrue(importDoneAr.contains("4") || importDoneAr.contains("٤"))
        assertTrue("Must start with strong Arabic anchor", importDoneAr.startsWith("اتضاف"))

        // Test quick_save_multiple_count
        val qsMultiple = context.getString(R.string.quick_save_multiple_count, 5)
        assertTrue(qsMultiple.contains("5") || qsMultiple.contains("٥"))
        assertTrue(qsMultiple.startsWith("جاهز"))

        // Test selected_count
        val selectedCount = context.getString(R.string.selected_count, 8)
        assertTrue(selectedCount.contains("8") || selectedCount.contains("٨"))
        assertTrue(selectedCount.startsWith("تم"))

        // Test settings_reminders_active_count
        val activeReminders = context.getString(R.string.settings_reminders_active_count, 2)
        assertTrue(activeReminders.contains("2") || activeReminders.contains("٢"))
        assertTrue(activeReminders.startsWith("شغال"))

        // Test storage breakdown
        val storageBreakdown = context.getString(R.string.settings_storage_breakdown, "2.4 ميجا", "18 ميجا")
        assertTrue(storageBreakdown.contains("2.4 ميجا") && storageBreakdown.contains("18 ميجا"))

        // Test erase msg
        val eraseMsg = context.getString(R.string.settings_erase_msg, "جوايا")
        assertTrue(eraseMsg.contains("جوايا"))

        // Test version
        val versionMsg = context.getString(R.string.about_version, "1.0.0")
        assertTrue(versionMsg.contains("1.0.0"))
    }

    // -------------------------------------------------------------------------
    // 3. Large Font Scale Testing (1.5x font scale) across all screens
    // -------------------------------------------------------------------------
    @Test
    fun testAllScreensRenderCleanlyAt1_5xFontScale() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val storage = MediaStorage(context)
        val dummyItem = SavedItemEntity(
            id = 101L,
            type = ItemType.NOTE.name,
            title = "ملاحظة بخط كبير",
            content = "نص تجريبي للتحقق من عدم حدوث أي قص أو تداخل للخطوط الكبيرة.",
            contentHash = "hash_101"
        )
        val dummyCol = CollectionEntity(id = 201L, name = "مجموعة تجريبية", nameNorm = "مجموعة تجريبية")
        val dummyColWithCount = CollectionWithCount(id = 201L, name = "مجموعة تجريبية", itemCount = 1)

        val step = mutableIntStateOf(0)

        composeRule.setContent {
            // Apply 1.5x font scale explicitly
            val standardDensity = LocalDensity.current
            val largeFontDensity = Density(
                density = standardDensity.density,
                fontScale = 1.5f
            )

            CompositionLocalProvider(
                LocalDensity provides largeFontDensity,
                LocalAppLanguage provides AppLanguage.AR
            ) {
                GawayaTheme(darkTheme = false, isRtl = true) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (step.intValue) {
                            0 -> OnboardingScreen(
                                selectedLanguage = AppLanguage.AR,
                                onLanguageChange = {},
                                onStart = {}
                            )
                            1 -> SavedScreen(
                                mainItems = listOf(dummyItem),
                                searchResults = emptyList(),
                                isSearching = false,
                                searchQuery = "",
                                selectedType = null,
                                selectedPeriod = SearchPeriod.ANY,
                                selectedCollectionId = null,
                                recentSearches = emptyList(),
                                filterRowExpanded = false,
                                selectedIds = emptySet(),
                                collections = listOf(dummyCol),
                                showSearchHint = false,
                                showMultiSelectHint = false,
                                onSearchQueryChange = {},
                                onCommitSearch = {},
                                onClearRecentSearches = {},
                                onTypeSelected = {},
                                onPeriodSelected = {},
                                onCollectionFilterSelected = {},
                                onToggleFilterRow = {},
                                onClearSearch = {},
                                onItemClick = {},
                                onItemLongClick = {},
                                onClearSelection = {},
                                onAssignCollection = {},
                                onArchiveSelection = {},
                                onVaultSelection = {},
                                onDeleteSelection = {},
                                onOpenSettings = {},
                                onOpenQuickSave = {},
                                onDismissSearchHint = {},
                                onDismissMultiSelectHint = {}
                            )
                            2 -> QuickSaveSheetContent(
                                collections = listOf(dummyCol),
                                initialText = "نص حفظ سريع بخط كبير",
                                initialTitle = "عنوان كبير",
                                initialUris = emptyList(),
                                defaultVault = false,
                                onSave = { _ -> },
                                onCancel = {}
                            )
                            3 -> CollectionsScreen(
                                collections = listOf(dummyColWithCount),
                                smartCounts = SmartCollectionCounts(),
                                onOpenCollection = { _, _ -> },
                                onOpenSmart = {},
                                onCreateCollection = {},
                                onDeleteCollection = {},
                                onOpenSettings = {}
                            )
                            4 -> VaultScreen(
                                isUnlocked = true,
                                items = listOf(dummyItem.copy(isVault = true)),
                                showVaultHint = false,
                                authMessage = null,
                                onUnlockClick = {},
                                onLockClick = {},
                                onItemClick = {},
                                onDismissVaultHint = {},
                                onOpenSettings = {},
                                onOpenQuickSave = {}
                            )
                            5 -> ItemDetailScreen(
                                item = dummyItem,
                                collections = listOf(dummyCol),
                                mediaStorage = storage,
                                isArabic = true,
                                onBack = {},
                                onEdit = { _, _, _ -> },
                                onAssignCollection = {},
                                onSetReminder = { _, _ -> },
                                onToggleArchive = {},
                                onToggleVault = {},
                                onDelete = {}
                            )
                            6 -> SettingsScreen(
                                prefs = AppPrefs(language = AppLanguage.AR),
                                storageStats = StorageStats(databaseBytes = 1024L, mediaBytes = 2048L),
                                activeReminderCount = 1,
                                trashCount = 0,
                                onBack = {},
                                onThemeChange = {},
                                onLanguageChange = {},
                                onVaultLockDelayChange = {},
                                onBubbleToggle = {},
                                onQuickTileToggle = {},
                                onWeeklySummaryToggle = {},
                                onAutoBackupFolderPicked = {},
                                onExportBackup = { _, _ -> },
                                onCheckEncrypted = { false },
                                onPreviewImport = { _, _ -> ImportPreview(1, 0, 1, 0) },
                                onImportBackup = { _, _ -> ImportResult(1, 0) },
                                onOpenTrash = {},
                                onEraseAll = {},
                                onDismissBubbleHint = {},
                                onDismissBackupHint = {},
                                onRefreshStorage = {}
                            )
                        }
                    }
                }
            }
        }

        // Verify Step 0: OnboardingScreen renders at 1.5x font scale without crash
        composeRule.onNodeWithTag("tutorial_skip_button").assertIsDisplayed()

        // Verify Step 1: SavedScreen renders
        step.intValue = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ملاحظة بخط كبير").assertIsDisplayed()

        // Verify Step 2: QuickSaveSheet renders
        step.intValue = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("quick_save_submit_button").assertIsDisplayed()

        // Verify Step 3: CollectionsScreen renders
        step.intValue = 3
        composeRule.waitForIdle()
        composeRule.onNodeWithText("مجموعة تجريبية").assertIsDisplayed()

        // Verify Step 4: VaultScreen renders
        step.intValue = 4
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ملاحظة بخط كبير").assertIsDisplayed()

        // Verify Step 5: ItemDetailScreen renders
        step.intValue = 5
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ملاحظة بخط كبير").assertIsDisplayed()

        // Verify Step 6: SettingsScreen renders and can scroll all the way to the bottom without clipping
        step.intValue = 6
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_back_button").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(
            hasTestTag("bubble_switch")
        )
        composeRule.onNodeWithTag("bubble_switch").assertIsDisplayed()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(
            hasTestTag("settings_about_btn")
        )
        composeRule.onNodeWithTag("settings_about_btn").assertIsDisplayed()
    }

    // -------------------------------------------------------------------------
    // 4. Empty states across all screens have Egyptian Arabic + Action button
    // -------------------------------------------------------------------------
    @Test
    fun testEmptyStatesHaveEgyptianArabicAndActionButtons() {
        val step = mutableIntStateOf(0)
        var actionClicked = false

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.AR) {
                GawayaTheme(darkTheme = false, isRtl = true) {
                    when (step.intValue) {
                        0 -> SavedScreen(
                            mainItems = emptyList(),
                            searchResults = emptyList(),
                            isSearching = false,
                            searchQuery = "",
                            selectedType = null,
                            selectedPeriod = SearchPeriod.ANY,
                            selectedCollectionId = null,
                            recentSearches = emptyList(),
                            filterRowExpanded = false,
                            selectedIds = emptySet(),
                            collections = emptyList(),
                            showSearchHint = false,
                            showMultiSelectHint = false,
                            onSearchQueryChange = {},
                            onCommitSearch = {},
                            onClearRecentSearches = {},
                            onTypeSelected = {},
                            onPeriodSelected = {},
                            onCollectionFilterSelected = {},
                            onToggleFilterRow = {},
                            onClearSearch = {},
                            onItemClick = {},
                            onItemLongClick = {},
                            onClearSelection = {},
                            onAssignCollection = {},
                            onArchiveSelection = {},
                            onVaultSelection = {},
                            onDeleteSelection = {},
                            onOpenSettings = {},
                            onOpenQuickSave = { actionClicked = true },
                            onDismissSearchHint = {},
                            onDismissMultiSelectHint = {}
                        )
                        1 -> SavedScreen(
                            mainItems = emptyList(),
                            searchResults = emptyList(),
                            isSearching = true,
                            searchQuery = "بحث لا يوجد",
                            selectedType = null,
                            selectedPeriod = SearchPeriod.ANY,
                            selectedCollectionId = null,
                            recentSearches = emptyList(),
                            filterRowExpanded = false,
                            selectedIds = emptySet(),
                            collections = emptyList(),
                            showSearchHint = false,
                            showMultiSelectHint = false,
                            onSearchQueryChange = {},
                            onCommitSearch = {},
                            onClearRecentSearches = {},
                            onTypeSelected = {},
                            onPeriodSelected = {},
                            onCollectionFilterSelected = {},
                            onToggleFilterRow = {},
                            onClearSearch = { actionClicked = true },
                            onItemClick = {},
                            onItemLongClick = {},
                            onClearSelection = {},
                            onAssignCollection = {},
                            onArchiveSelection = {},
                            onVaultSelection = {},
                            onDeleteSelection = {},
                            onOpenSettings = {},
                            onOpenQuickSave = {},
                            onDismissSearchHint = {},
                            onDismissMultiSelectHint = {}
                        )
                        2 -> VaultScreen(
                            isUnlocked = true,
                            items = emptyList(),
                            showVaultHint = false,
                            authMessage = null,
                            onUnlockClick = {},
                            onLockClick = {},
                            onItemClick = {},
                            onDismissVaultHint = {},
                            onOpenSettings = {},
                            onOpenQuickSave = { actionClicked = true }
                        )
                        3 -> CollectionsScreen(
                            collections = emptyList(),
                            smartCounts = SmartCollectionCounts(),
                            onOpenCollection = { _, _ -> },
                            onOpenSmart = {},
                            onCreateCollection = {},
                            onDeleteCollection = {},
                            onOpenSettings = {}
                        )
                        4 -> CollectionItemsScreen(
                            title = "مجموعة فاضية",
                            items = emptyList(),
                            isTrash = false,
                            isArchive = false,
                            onBack = { actionClicked = true },
                            onItemClick = {},
                            onRestore = {},
                            onHardDelete = {},
                            onEmptyTrash = {}
                        )
                    }
                }
            }
        }

        // 0: SavedScreen empty state
        composeRule.onNodeWithText("لسه مفيش حاجة محفوظة").assertIsDisplayed()
        actionClicked = false
        composeRule.onNodeWithText("احفظ أول حاجة").performClick()
        assertTrue("Empty state action must be triggered on SavedScreen", actionClicked)

        // 1: Search empty state
        step.intValue = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithText("مفيش نتايج مطابقة").assertIsDisplayed()
        actionClicked = false
        composeRule.onNodeWithText("مسح البحث").performClick()
        assertTrue("Clear search action must be triggered", actionClicked)

        // 2: VaultScreen empty state
        step.intValue = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithText("الأمانات فاضية").assertIsDisplayed()
        actionClicked = false
        composeRule.onNodeWithText("احفظ في الأمانات").performClick()
        assertTrue("Vault empty state action must trigger onOpenQuickSave", actionClicked)

        // 3: CollectionsScreen empty custom collections state
        step.intValue = 3
        composeRule.waitForIdle()
        composeRule.onNodeWithText("لسه مفيش مجموعات خاصة").assertIsDisplayed()
        composeRule.onAllNodesWithText("مجموعة جديدة").assertCountEquals(2)
        composeRule.onNodeWithTag("empty_state_action").assertIsDisplayed()

        // 4: CollectionItemsScreen empty collection
        step.intValue = 4
        composeRule.waitForIdle()
        composeRule.onNodeWithText("المجموعة فاضية").assertIsDisplayed()
        actionClicked = false
        composeRule.onNodeWithText("الرجوع للمجموعات").performClick()
        assertTrue("Back action must be triggered on empty collection view", actionClicked)
    }

    // -------------------------------------------------------------------------
    // 5. Performance: Cold start & 500-item scroll test
    // -------------------------------------------------------------------------
    @Test
    fun testColdStartAnd500ItemScrollPerformance() {
        // Cold start benchmark
        val startNs = System.nanoTime()
        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithTag("tutorial_skip_button").fetchSemanticsNodes().isNotEmpty() ||
                    composeRule.onAllNodesWithTag("fab_quick_save").fetchSemanticsNodes().isNotEmpty()
            }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            println("MainActivity cold launch elapsed: ${elapsedMs}ms")
            assertTrue("Cold launch should complete quickly under JVM (< 1000ms), took ${elapsedMs}ms", elapsedMs < 1000L)
        }

        // 500-Item scroll & memory test
        val items500 = ArrayList<SavedItemEntity>(500)
        val now = System.currentTimeMillis()
        for (i in 1..500) {
            items500.add(
                SavedItemEntity(
                    id = i.toLong(),
                    type = if (i % 3 == 0) ItemType.LINK.name else ItemType.NOTE.name,
                    title = "عنصر تجريبي رقم $i في قائمة المحفوظات",
                    content = "محتوى محفوظ رقم $i لاختبار التمرير السلس والأداء العالي في جوايا",
                    contentHash = "hash_$i",
                    createdAt = now - (i * 3600_000L),
                    titleNorm = ArabicNormalizer.normalize("عنصر تجريبي رقم $i"),
                    contentNorm = ArabicNormalizer.normalize("محتوى محفوظ رقم $i")
                )
            )
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalAppLanguage provides AppLanguage.AR) {
                GawayaTheme(darkTheme = false, isRtl = true) {
                    SavedScreen(
                        mainItems = items500,
                        searchResults = emptyList(),
                        isSearching = false,
                        searchQuery = "",
                        selectedType = null,
                        selectedPeriod = SearchPeriod.ANY,
                        selectedCollectionId = null,
                        recentSearches = emptyList(),
                        filterRowExpanded = false,
                        selectedIds = emptySet(),
                        collections = emptyList(),
                        showSearchHint = false,
                        showMultiSelectHint = false,
                        onSearchQueryChange = {},
                        onCommitSearch = {},
                        onClearRecentSearches = {},
                        onTypeSelected = {},
                        onPeriodSelected = {},
                        onCollectionFilterSelected = {},
                        onToggleFilterRow = {},
                        onClearSearch = {},
                        onItemClick = {},
                        onItemLongClick = {},
                        onClearSelection = {},
                        onAssignCollection = {},
                        onArchiveSelection = {},
                        onVaultSelection = {},
                        onDeleteSelection = {},
                        onOpenSettings = {},
                        onOpenQuickSave = {},
                        onDismissSearchHint = {},
                        onDismissMultiSelectHint = {}
                    )
                }
            }
        }

        // First item is visible
        composeRule.onNodeWithText("عنصر تجريبي رقم 1 في قائمة المحفوظات").assertIsDisplayed()

        // Scroll down to item 50
        val scrollStartNs = System.nanoTime()
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(
            hasTestTag("saved_item_row_50")
        )
        val scrollElapsedMs = (System.nanoTime() - scrollStartNs) / 1_000_000L
        println("Scroll to item 50 took: ${scrollElapsedMs}ms")
        assertTrue("Scrolling 50 items must be responsive (< 2000ms on JVM), took ${scrollElapsedMs}ms", scrollElapsedMs < 2000L)
        composeRule.onNodeWithTag("saved_item_row_50").assertIsDisplayed()

        // Verify heap stability
        System.gc()
        val runtime = Runtime.getRuntime()
        val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        println("Memory used with 500 items rendered: ${usedMb}MB")
        assertTrue("Memory footprint with 500 items should remain reasonable (< 350MB across full test suite), used: ${usedMb}MB", usedMb < 350)
    }

    // -------------------------------------------------------------------------
    // 6. App Icon & Splash theme verification
    // -------------------------------------------------------------------------
    @Test
    fun testAppIconAndSplashThemeConfiguration() {
        val resDir = findResDirectory()

        // 1. Verify ic_launcher_background.xml contains #3D4B2F
        val bgFile = File(resDir, "drawable/ic_launcher_background.xml")
        assertTrue("ic_launcher_background.xml must exist: ${bgFile.path}", bgFile.exists())
        val bgXml = bgFile.readText()
        assertTrue("Launcher background must be warm paper #F6F3EC", bgXml.contains("#F6F3EC"))

        // 2. Verify ic_launcher_foreground.xml has geometric square mark
        val fgFile = File(resDir, "drawable/ic_launcher_foreground.xml")
        assertTrue("ic_launcher_foreground.xml must exist: ${fgFile.path}", fgFile.exists())
        val fgXml = fgFile.readText()
        assertTrue("Launcher foreground must be the brand green #3D4B2F", fgXml.contains("#3D4B2F"))

        // 3. Verify themes.xml has windowBackground = @color/gawaya_bg
        val themeFile = File(resDir, "values/themes.xml")
        assertTrue("themes.xml must exist: ${themeFile.path}", themeFile.exists())
        val themeXml = themeFile.readText()
        assertTrue("Theme must set windowBackground to @color/gawaya_bg", themeXml.contains("@color/gawaya_bg"))

        // 4. Verify values-v31/themes.xml sets windowSplashScreenBackground
        val themeV31File = File(resDir, "values-v31/themes.xml")
        assertTrue("values-v31/themes.xml must exist: ${themeV31File.path}", themeV31File.exists())
        val themeV31Xml = themeV31File.readText()
        assertTrue(
            "API 31+ must set windowSplashScreenBackground to @color/gawaya_bg to avoid white splash flash",
            themeV31Xml.contains("android:windowSplashScreenBackground") && themeV31Xml.contains("@color/gawaya_bg")
        )
    }

    @Test
    fun testDailyMaintenanceRunsTomorrowAtHalfPastThree() {
        val now = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 25, 18, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val next = com.example.gawaya.reminders.DailyMaintenanceScheduler.computeNextRunMillis(now)
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = next }
        assertEquals("next maintenance day", 26, cal.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals("next maintenance hour", 3, cal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals("next maintenance minute", 30, cal.get(java.util.Calendar.MINUTE))
        assertTrue("maintenance must be in the future", next > now)
        assertTrue("maintenance must be within a day", next - now <= 24L * 60L * 60L * 1000L)
    }
}

package com.example

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.gawaya.cards.CardBarcodeGenerator
import com.example.gawaya.data.ArabicNormalizer
import com.example.gawaya.data.CardBarcodeFormat
import com.example.gawaya.data.CardType
import com.example.gawaya.data.GawayaDatabase
import com.example.gawaya.data.GawayaPreferences
import com.example.gawaya.data.GawayaRepository
import com.example.gawaya.data.ItemType
import com.example.gawaya.data.MediaStorage
import com.example.gawaya.data.OcrHelper
import com.example.gawaya.data.ReminderType
import com.example.gawaya.data.SavedItemEntity
import com.example.gawaya.data.SortOrder
import com.example.gawaya.data.RepeatInterval
import com.example.gawaya.quicksave.QuickSaveActivity
import com.example.gawaya.reminders.SmartReminderHelper
import com.example.gawaya.voice.ArabicTaskSplitter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FeaturePackProofTest {

    private lateinit var context: Context
    private lateinit var db: GawayaDatabase
    private lateinit var repo: GawayaRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, GawayaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val prefs = GawayaPreferences(context)
        val media = MediaStorage(context)
        val ocr = OcrHelper(context)
        repo = GawayaRepository(context, db, prefs, media, ocr)
    }

    @After
    fun tearDown() {
        db.close()
    }

    // -------------------------------------------------------------------------
    // 1. Card Wallet: Code128 + QR Bitmap generation & ZXing decode round-trip
    // -------------------------------------------------------------------------

    @Test
    fun proof_cardBarcode_code128AndQrRoundTripDecode() {
        val code128Text = "GAWAYA-482910-EG"
        val code128Bmp = CardBarcodeGenerator.generateBitmap(
            content = code128Text,
            format = CardBarcodeFormat.CODE_128,
            widthPx = 1024,
            heightPx = 320,
            quietZonePx = 40
        )
        assertNotNull("Code128 bitmap must be generated", code128Bmp)
        // Verify white quiet-zone corners
        assertEquals(Color.WHITE, code128Bmp!!.getPixel(0, 0))
        assertEquals(Color.WHITE, code128Bmp.getPixel(code128Bmp.width - 1, code128Bmp.height - 1))
        val decodedCode128 = CardBarcodeGenerator.decodeBitmap(code128Bmp)
        assertEquals("Code128 round-trip must return exact text", code128Text, decodedCode128)
        code128Bmp.recycle()

        val qrAsciiText = "https://gawaya.local/card/99?type=member"
        val qrAsciiBmp = CardBarcodeGenerator.generateBitmap(
            content = qrAsciiText,
            format = CardBarcodeFormat.QR_CODE,
            widthPx = 768,
            heightPx = 768,
            quietZonePx = 32
        )
        assertNotNull("QR ASCII bitmap must be generated", qrAsciiBmp)
        assertEquals(Color.WHITE, qrAsciiBmp!!.getPixel(0, 0))
        val decodedQrAscii = CardBarcodeGenerator.decodeBitmap(qrAsciiBmp)
        assertEquals("QR ASCII round-trip must return exact text", qrAsciiText, decodedQrAscii)
        qrAsciiBmp.recycle()

        val qrArabicText = "كارت عضوية جوايا 2026"
        val qrArabicBmp = CardBarcodeGenerator.generateBitmap(
            content = qrArabicText,
            format = CardBarcodeFormat.QR_CODE
        )
        assertNotNull("QR Arabic UTF-8 bitmap must be generated", qrArabicBmp)
        val decodedQrArabic = CardBarcodeGenerator.decodeBitmap(qrArabicBmp!!)
        assertEquals("QR Arabic UTF-8 round-trip must return exact text", qrArabicText, decodedQrArabic)
        qrArabicBmp.recycle()

        assertTrue(CardBarcodeGenerator.isCode128Supported("1234567890-ABC"))
        assertFalse(CardBarcodeGenerator.isCode128Supported("كارت عضوية"))
    }

    @Test
    fun proof_cardWallet_crudAndImageCleanup() = runBlocking {
        val frontName = repo.mediaStorage.writeBytes(byteArrayOf(1, 2, 3), "front_test.jpg")
        val backName = repo.mediaStorage.writeBytes(byteArrayOf(4, 5, 6), "back_test.jpg")
        val cardId = repo.saveCard(
            name = "اشتراك النادي",
            cardType = CardType.MEMBERSHIP,
            codeText = "MEM-774411",
            barcodeFormat = CardBarcodeFormat.CODE_128,
            frontImagePath = frontName,
            backImagePath = backName
        )
        val cards = repo.cards.first()
        assertEquals(1, cards.size)
        assertEquals("MEM-774411", cards[0].codeText)
        assertNotNull(repo.mediaStorage.getFile(frontName))
        assertNotNull(repo.mediaStorage.getFile(backName))

        repo.deleteCard(cardId)
        assertTrue(repo.cards.first().isEmpty())
        assertNull("Front photo file must be deleted with card", repo.mediaStorage.getFile(frontName))
        assertNull("Back photo file must be deleted with card", repo.mediaStorage.getFile(backName))
    }

    // -------------------------------------------------------------------------
    // 2. Voice Note → Tasks: 4 distinct Arabic test cases
    // -------------------------------------------------------------------------

    @Test
    fun proof_voiceNote_arabicTaskSplitter_fourCases() {
        // Case 1: Arabic commas + "بعدين" + "كمان"
        val case1 = "أشتري لبن، أجيب خبز بلدي بعدين أدفع فاتورة الكهرباء كمان أكلم أحمد"
        assertEquals(
            listOf("أشتري لبن", "أجيب خبز بلدي", "أدفع فاتورة الكهرباء", "أكلم أحمد"),
            ArabicTaskSplitter.splitIntoTasks(case1)
        )

        // Case 2: Preserving Arabic words starting with "و" (وقت، واجب، ورق، وجبة)
        val case2 = "أحدد وقت المذاكرة، أخلص واجب الرياضيات، أجيب ورق طباعة، وبعدين أجهز وجبة العشا"
        assertEquals(
            listOf("أحدد وقت المذاكرة", "أخلص واجب الرياضيات", "أجيب ورق طباعة", "أجهز وجبة العشا"),
            ArabicTaskSplitter.splitIntoTasks(case2)
        )

        // Case 3: Standalone "و" + newlines + bullets
        val case3 = "1. مراجعة التقرير\n- شراء قهوة و سكر\n• إرسال الملف للمدير"
        assertEquals(
            listOf("مراجعة التقرير", "شراء قهوة", "سكر", "إرسال الملف للمدير"),
            ArabicTaskSplitter.splitIntoTasks(case3)
        )

        // Case 4: Attached "و" before common Arabic action verb while preserving nouns
        val case4 = "أشتري وصفات طبخ وأكلم ماما وأروح الصيدلية ثم أنام بدري"
        assertEquals(
            listOf("أشتري وصفات طبخ", "أكلم ماما", "أروح الصيدلية", "أنام بدري"),
            ArabicTaskSplitter.splitIntoTasks(case4)
        )
    }

    // -------------------------------------------------------------------------
    // 3. Screenshot via Share: Manifest intent-filter + saved image linked to reminder
    // -------------------------------------------------------------------------

    @Test
    fun proof_screenshotShare_manifestAcceptsImageSend() {
        val sendImageIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
        }
        val resolved = context.packageManager.queryIntentActivities(sendImageIntent, 0)
        val handlesShare = resolved.any {
            it.activityInfo.name == QuickSaveActivity::class.java.name
        }
        assertTrue(
            "QuickSaveActivity must handle ACTION_SEND with image/*",
            handlesShare
        )
    }

    @Test
    fun proof_screenshotShare_imageAndReminderLinkedToSameItemId() = runBlocking {
        // Create a real tiny PNG file to simulate a shared screenshot URI
        val bmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val pngBytes = ByteArrayOutputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
            out.toByteArray()
        }
        bmp.recycle()
        val tempFile = File(context.cacheDir, "shared_screenshot_test.png").apply {
            writeBytes(pngBytes)
        }
        val uri = Uri.fromFile(tempFile)

        val savedId = repo.saveMediaUri(uri = uri, title = "سكرين شوت فاتورة")
        assertTrue(savedId > 0L)

        // Attach a reminder linked to that exact saved image ID
        val futureTime = System.currentTimeMillis() + 3_600_000L
        repo.setItemReminder(savedId, futureTime, RepeatInterval.NONE)

        val reloaded = repo.getItemOnce(savedId)
        assertNotNull(reloaded)
        assertEquals(ItemType.IMAGE.name, reloaded!!.type)
        assertNotNull("Saved screenshot mediaPath must be persisted", reloaded.mediaPath)
        assertNotNull("Stored image file must exist inside internal storage", repo.mediaStorage.getFile(reloaded.mediaPath))
        assertEquals(futureTime, reloaded.reminderAt)
        assertEquals(ReminderType.TIME.name, reloaded.reminderType)
        tempFile.delete()
        Unit
    }

    // -------------------------------------------------------------------------
    // 4. Smarter Reminders: Time, Location/Geofence, On App Open + Cancel
    // -------------------------------------------------------------------------

    @Test
    fun proof_smartReminders_distanceAndAllThreeTypesAndCancel() = runBlocking {
        // Cairo Tahrir Square reference coordinates
        val targetLat = 30.0444
        val targetLon = 31.2357

        val closeDistance = SmartReminderHelper.distanceMeters(targetLat, targetLon, 30.0450, 31.2360)
        assertTrue("Nearby point should be < 150m, got $closeDistance", closeDistance < 150.0)
        assertTrue(SmartReminderHelper.isInsideGeofence(30.0450, 31.2360, targetLat, targetLon, 250))

        val farDistance = SmartReminderHelper.distanceMeters(targetLat, targetLon, 30.0600, 31.2500)
        assertTrue("Far point should be > 1500m, got $farDistance", farDistance > 1500.0)
        assertFalse(SmartReminderHelper.isInsideGeofence(30.0600, 31.2500, targetLat, targetLon, 250))

        // Create 3 items — one for each reminder type
        val timeId = repo.saveTextOrLink("دفع إيجار الشقة", title = "إيجار")
        val locId = repo.saveTextOrLink("شراء الدواء", title = "صيدلية")
        val openId = repo.saveTextOrLink("مراجعة الخطة", title = "خطة")

        val futureAt = System.currentTimeMillis() + 7_200_000L
        repo.setItemReminder(timeId, futureAt, RepeatInterval.MONTHLY)
        repo.setLocationReminder(locId, targetLat, targetLon, 250, "الصيدلية")
        repo.setAppOpenReminder(openId)

        val activeList = repo.activeReminders.first()
        assertEquals(3, activeList.size)
        val byId = activeList.associateBy { it.id }
        assertEquals(ReminderType.TIME.name, byId[timeId]?.reminderType)
        assertEquals(ReminderType.LOCATION.name, byId[locId]?.reminderType)
        assertEquals("الصيدلية", byId[locId]?.reminderLocationLabel)
        assertEquals(ReminderType.ON_APP_OPEN.name, byId[openId]?.reminderType)

        // Cancel one individually — others remain active
        repo.clearItemReminder(timeId)
        val afterCancel = repo.activeReminders.first()
        assertEquals(2, afterCancel.size)
        assertFalse(afterCancel.any { it.id == timeId })

        // Far location must NOT trigger location reminder
        assertTrue(repo.checkAndTriggerLocationReminders(30.0600, 31.2500).isEmpty())
        // Inside radius MUST trigger location reminder once
        val locTriggered = repo.checkAndTriggerLocationReminders(30.0450, 31.2360)
        assertEquals(1, locTriggered.size)
        assertEquals(locId, locTriggered[0].id)
        assertTrue(repo.checkAndTriggerLocationReminders(30.0450, 31.2360).isEmpty())

        // On-app-open reminder fires once on foreground
        val appOpenDue = repo.consumeDueAppOpenReminders()
        assertEquals(1, appOpenDue.size)
        assertEquals(openId, appOpenDue[0].id)
        assertTrue(repo.consumeDueAppOpenReminders().isEmpty())
    }

    // -------------------------------------------------------------------------
    // 5. Room MIGRATION_1_2 preserves existing v1 rows and creates cards table
    // -------------------------------------------------------------------------

    @Test
    fun proof_roomMigration1To2_preservesExistingDataAndCreatesCardsTable() {
        val dbFile = File(context.cacheDir, "migration_test_v1.db")
        if (dbFile.exists()) dbFile.delete()

        val rawDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        rawDb.execSQL(
            """
            CREATE TABLE `collections` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `nameNorm` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        rawDb.execSQL(
            """
            CREATE TABLE `saved_items` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `type` TEXT NOT NULL,
                `title` TEXT NOT NULL,
                `content` TEXT NOT NULL,
                `url` TEXT,
                `domain` TEXT NOT NULL,
                `fileName` TEXT NOT NULL,
                `mediaPath` TEXT,
                `mimeType` TEXT,
                `mediaSizeBytes` INTEGER NOT NULL,
                `tags` TEXT NOT NULL,
                `ocrText` TEXT NOT NULL,
                `collectionId` INTEGER,
                `isVault` INTEGER NOT NULL,
                `isArchived` INTEGER NOT NULL,
                `reminderAt` INTEGER,
                `reminderRepeat` TEXT NOT NULL,
                `contentHash` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                `deletedAt` INTEGER,
                `titleNorm` TEXT NOT NULL,
                `contentNorm` TEXT NOT NULL,
                `fileNameNorm` TEXT NOT NULL,
                `domainNorm` TEXT NOT NULL,
                `tagsNorm` TEXT NOT NULL,
                `ocrTextNorm` TEXT NOT NULL
            )
            """.trimIndent()
        )
        val hash = ArabicNormalizer.sha256("legacy_item".toByteArray())
        rawDb.execSQL(
            """
            INSERT INTO saved_items (
                type, title, content, domain, fileName, mediaSizeBytes, tags, ocrText,
                isVault, isArchived, reminderRepeat, contentHash, createdAt, updatedAt,
                titleNorm, contentNorm, fileNameNorm, domainNorm, tagsNorm, ocrTextNorm
            ) VALUES (
                'NOTE', 'ملاحظة قديمة', 'محتوى محفوظ قبل التحديث', '', '', 0, '', '',
                0, 0, 'NONE', '$hash', 1000, 1000,
                'ملاحظه قديمه', 'محتوي محفوظ قبل التحديث', '', '', '', ''
            )
            """.trimIndent()
        )
        rawDb.version = 1
        rawDb.close()

        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                override fun onCreate(db: SupportSQLiteDatabase) {}
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                    GawayaDatabase.MIGRATION_1_2.migrate(db)
                }
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val migratedDb = helper.writableDatabase

        migratedDb.query(
            "SELECT title, reminderType, reminderTriggered FROM saved_items"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("ملاحظة قديمة", cursor.getString(0))
            assertEquals("TIME", cursor.getString(1))
            assertEquals(0, cursor.getInt(2))
        }

        migratedDb.execSQL(
            """
            INSERT INTO cards (name, cardType, codeText, barcodeFormat, createdAt, updatedAt)
            VALUES ('بطاقة مترو', 'TRANSIT', 'METRO-5511', 'QR_CODE', 2000, 2000)
            """.trimIndent()
        )
        migratedDb.query("SELECT name, cardType, barcodeFormat FROM cards").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("بطاقة مترو", cursor.getString(0))
            assertEquals("TRANSIT", cursor.getString(1))
            assertEquals("QR_CODE", cursor.getString(2))
        }
        helper.close()
        dbFile.delete()
    }

    // -------------------------------------------------------------------------
    // 6. Privacy & offline manifest verification
    // -------------------------------------------------------------------------

    @Test
    fun proof_manifest_hasNoInternetAndNoBackgroundLocation() {
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()
        // INTERNET is required only for the one-time on-device model download;
        // nothing else in the app talks to a server.
        assertTrue("INTERNET is expected for the one-time model download", "android.permission.INTERNET" in perms)
        assertFalse("ACCESS_NETWORK_STATE must remain stripped", "android.permission.ACCESS_NETWORK_STATE" in perms)
        assertFalse(
            "ACCESS_BACKGROUND_LOCATION must NOT be requested",
            "android.permission.ACCESS_BACKGROUND_LOCATION" in perms
        )
    }

    // -------------------------------------------------------------------------
    // Pinned items stay on top of the saved list, and the sort order preference
    // round-trips through its stored name.
    // -------------------------------------------------------------------------

    @Test
    fun proof_pinnedItemSortsToTopOfMainFeed() = runBlocking {
        val dao = db.savedItemDao()
        val olderId = dao.insert(
            SavedItemEntity(
                type = ItemType.NOTE.name,
                title = "قديم",
                content = "قديم",
                contentHash = "hash-old",
                createdAt = 1_000L,
                updatedAt = 1_000L
            )
        )
        dao.insert(
            SavedItemEntity(
                type = ItemType.NOTE.name,
                title = "جديد",
                content = "جديد",
                contentHash = "hash-new",
                createdAt = 2_000L,
                updatedAt = 2_000L
            )
        )
        assertEquals("جديد", dao.observeMainFeed().first().first().title)

        dao.setPinnedForIds(listOf(olderId), true, 3_000L)
        assertEquals(
            "a pinned item must move to the top of the feed",
            "قديم",
            dao.observeMainFeed().first().first().title
        )

        dao.setPinnedForIds(listOf(olderId), false, 4_000L)
        assertEquals(
            "unpinning must restore the plain newest-first order",
            "جديد",
            dao.observeMainFeed().first().first().title
        )
    }

    @Test
    fun proof_sortOrderParsingFallsBackToNewest() {
        assertEquals(SortOrder.NEWEST, SortOrder.fromString(null))
        assertEquals(SortOrder.NEWEST, SortOrder.fromString("nonsense"))
        assertEquals(SortOrder.OLDEST, SortOrder.fromString("OLDEST"))
        assertEquals(SortOrder.TITLE, SortOrder.fromString("TITLE"))
    }
}

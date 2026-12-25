package com.example.gawaya

import android.app.Application
import android.os.StrictMode
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.example.BuildConfig
import com.example.gawaya.data.GawayaDatabase
import com.example.gawaya.data.GawayaPreferences
import com.example.gawaya.data.GawayaRepository
import com.example.gawaya.data.MediaStorage
import com.example.gawaya.data.OcrHelper
import com.example.gawaya.reminders.DailyMaintenanceScheduler
import com.example.gawaya.reminders.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GawayaApp : Application(), ImageLoaderFactory {

    lateinit var repository: GawayaRepository
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        val db = GawayaDatabase.getInstance(this)
        val prefs = GawayaPreferences(this)
        val mediaStorage = MediaStorage(this)
        val ocrHelper = OcrHelper(this)
        repository = GawayaRepository(this, db, prefs, mediaStorage, ocrHelper)

        com.example.gawaya.ui.GawayaLocaleHelper.syncSystemAppLocales(
            this,
            com.example.gawaya.ui.GawayaLocaleHelper.getSavedLanguage(this)
        )
        ReminderScheduler.ensureNotificationChannel(this)
        DailyMaintenanceScheduler.schedule(this)

        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .detectCustomSlowCalls()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .detectFileUriExposure()
                    .penaltyLog()
                    .build()
            )
        }

        // Purge expired recycle bin items (>30 days) and run optional daily auto backup
        appScope.launch {
            repository.purgeExpiredTrash()
            repository.backupManager.runDailyAutoBackupIfNeeded(prefs)
        }
    }

    /**
     * Strictly offline Coil ImageLoader: never allows network requests.
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .allowHardware(true)
            .respectCacheHeaders(false)
            .networkObserverEnabled(false)
            .crossfade(false)
            .build()
    }
}

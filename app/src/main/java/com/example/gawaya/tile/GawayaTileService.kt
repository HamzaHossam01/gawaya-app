package com.example.gawaya.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import com.example.R
import com.example.gawaya.GawayaApp
import com.example.gawaya.quicksave.QuickSaveActivity
import com.example.gawaya.ui.createLocalizedContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Optional Quick Settings tile (disabled by default in Settings).
 * Saves current clipboard text/link directly in one tap, or falls back cleanly to a
 * translucent focus-acquiring capture via QuickSaveActivity on Android 10+ when
 * background clipboard reads are restricted by the OS.
 */
class GawayaTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch {
            val app = applicationContext as? GawayaApp ?: return@launch
            val prefs = app.repository.preferences.getOnce()
            val tile = qsTile ?: return@launch
            tile.state = if (prefs.quickTileEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = createLocalizedContext(this@GawayaTileService, prefs.language)
                .getString(R.string.qs_tile_label)
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        scope.launch {
            val app = applicationContext as? GawayaApp ?: return@launch
            val prefs = app.repository.preferences.getOnce()
            val localized = createLocalizedContext(this@GawayaTileService, prefs.language)

            if (!prefs.quickTileEnabled) {
                Toast.makeText(
                    localized,
                    localized.getString(R.string.qs_tile_disabled_toast),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            val directText = runCatching {
                val cm = getSystemService(ClipboardManager::class.java)
                cm?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(this@GawayaTileService)
                    ?.toString()
                    ?.trim()
            }.getOrNull().orEmpty()

            if (directText.isNotEmpty()) {
                val saved = withContext(Dispatchers.IO) {
                    runCatching { app.repository.saveTextOrLink(directText) }.isSuccess
                }
                Toast.makeText(
                    localized,
                    localized.getString(if (saved) R.string.quick_save_saved else R.string.error_file_save_failed),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                // On Android 10+, background clipboard reads may be blocked until an Activity gains focus.
                val captureIntent = Intent(this@GawayaTileService, QuickSaveActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(QuickSaveActivity.EXTRA_SAVE_CLIPBOARD_ON_FOCUS, true)
                }
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val pi = PendingIntent.getActivity(
                            this@GawayaTileService,
                            REQUEST_CODE_TILE_CAPTURE,
                            captureIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        startActivityAndCollapse(pi)
                    } else {
                        launchCaptureLegacy(captureIntent)
                    }
                }.onFailure {
                    Toast.makeText(
                        localized,
                        localized.getString(R.string.bubble_empty_toast),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchCaptureLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_CODE_TILE_CAPTURE = 910_002

        fun requestTileRefresh(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, GawayaTileService::class.java)
                )
            }
        }
    }
}

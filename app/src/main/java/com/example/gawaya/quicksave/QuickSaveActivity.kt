package com.example.gawaya.quicksave

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.R
import com.example.gawaya.GawayaApp
import com.example.gawaya.data.AppPrefs
import com.example.gawaya.data.StorageFullException
import com.example.gawaya.data.ThemeMode
import com.example.gawaya.ui.GawayaLocaleHelper
import com.example.gawaya.ui.ProvideLocalizedActivity
import com.example.gawaya.ui.SmartReminderPickerDialog
import com.example.gawaya.ui.createLocalizedContext
import com.example.ui.theme.GawayaTheme
import kotlinx.coroutines.launch

/**
 * Translucent quick-save activity invoked via:
 * - ACTION_SEND (text, link, image, video, file — including Chrome, WhatsApp, Gallery)
 * - ACTION_SEND_MULTIPLE (multiple images/videos/files)
 * - 2x1 Home Screen Widget
 * Saves with one tap and returns directly to the originating app.
 */
class QuickSaveActivity : FragmentActivity() {

    private var clipboardCapturePending = false

    override fun attachBaseContext(newBase: Context) {
        val lang = GawayaLocaleHelper.getSavedLanguage(newBase)
        super.attachBaseContext(GawayaLocaleHelper.createConfigContext(newBase, lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as GawayaApp
        val repo = app.repository

        if (intent?.getBooleanExtra(EXTRA_SAVE_CLIPBOARD_ON_FOCUS, false) == true) {
            clipboardCapturePending = true
            setContent {
                Box(modifier = Modifier.fillMaxSize())
            }
            return
        }

        val shared = extractSharedPayload(intent)
        val isSingleSharedImage = intent?.action == Intent.ACTION_SEND &&
            (intent.type?.startsWith("image/") == true) &&
            shared.uris.isNotEmpty()

        setContent {
            val prefs by repo.preferences.prefs.collectAsState(initial = AppPrefs())
            val collections by repo.allCollections.collectAsState(initial = emptyList())
            var linkedReminderItemId by remember { mutableStateOf<Long?>(null) }
            var autoSaveStarted by remember { mutableStateOf(false) }

            val dark = when (prefs.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            ProvideLocalizedActivity(
                activity = this@QuickSaveActivity,
                language = prefs.language
            ) {
                val localizedContext = LocalContext.current
                val resources = LocalResources.current

                // Screenshot via Share: save the image immediately, then open the reminder sheet
                // linked to that exact saved image ID.
                LaunchedEffect(isSingleSharedImage) {
                    if (isSingleSharedImage && !autoSaveStarted) {
                        autoSaveStarted = true
                        val uri = shared.uris.first()
                        runCatching {
                            repo.saveMediaUri(
                                uri = uri,
                                title = shared.title,
                                noteContent = shared.text
                            )
                        }.onSuccess { savedId ->
                            linkedReminderItemId = savedId
                        }.onFailure { err ->
                            val msgRes = when (err) {
                                is StorageFullException -> R.string.error_storage_full
                                is SecurityException -> R.string.error_share_read_failed
                                else -> R.string.error_file_save_failed
                            }
                            Toast.makeText(
                                localizedContext,
                                resources.getString(msgRes),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }

                GawayaTheme(darkTheme = dark, isRtl = prefs.language.isRtl) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.25f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { finish() },
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        val activeReminderId = linkedReminderItemId
                        if (activeReminderId != null) {
                            SmartReminderPickerDialog(
                                titleOverride = resources.getString(R.string.quicksave_screenshot_reminder_title),
                                hasExistingReminder = false,
                                skipLabel = resources.getString(R.string.quicksave_screenshot_skip),
                                onSetTime = { triggerAt, repeat ->
                                    lifecycleScope.launch {
                                        repo.setItemReminder(activeReminderId, triggerAt, repeat)
                                        Toast.makeText(
                                            localizedContext,
                                            resources.getString(R.string.quick_save_saved),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        finish()
                                    }
                                },
                                onSetLocation = { lat, lon, radius, label ->
                                    lifecycleScope.launch {
                                        repo.setLocationReminder(activeReminderId, lat, lon, radius, label)
                                        Toast.makeText(
                                            localizedContext,
                                            resources.getString(R.string.quick_save_saved),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        finish()
                                    }
                                },
                                onSetAppOpen = {
                                    lifecycleScope.launch {
                                        repo.setAppOpenReminder(activeReminderId)
                                        Toast.makeText(
                                            localizedContext,
                                            resources.getString(R.string.quick_save_saved),
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        finish()
                                    }
                                },
                                onClear = { finish() },
                                onDismiss = { finish() }
                            )
                        } else if (!isSingleSharedImage) {
                            Surface(
                                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                                color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 48.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {}
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 10.dp)
                                            .align(Alignment.CenterHorizontally)
                                            .size(width = 36.dp, height = 4.dp)
                                            .background(
                                                color = androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant,
                                                shape = RoundedCornerShape(2.dp)
                                            )
                                    )
                                    QuickSaveSheetContent(
                                        collections = collections,
                                        initialText = shared.text,
                                        initialTitle = shared.title,
                                        initialUris = shared.uris,
                                        showMediaActions = true,
                                        showQuickSaveHint = "hint_quicksave" !in prefs.dismissedHints,
                                        onDismissQuickSaveHint = {
                                            lifecycleScope.launch { repo.preferences.dismissHint("hint_quicksave") }
                                        },
                                        onCreateCameraTarget = { repo.mediaStorage.createCameraTempUri() },
                                        onCheckDuplicateLink = { repo.findDuplicateLinkId(it) },
                                        onSave = { payload ->
                                            lifecycleScope.launch {
                                                var anyFailed: Throwable? = null
                                                if (payload.cameraFile != null) {
                                                    runCatching {
                                                        repo.saveCameraFile(
                                                            file = payload.cameraFile,
                                                            title = payload.title,
                                                            collectionId = payload.collectionId,
                                                            isVault = payload.isVault
                                                        )
                                                    }.onFailure { anyFailed = it }
                                                }
                                                if (payload.mediaUris.isNotEmpty()) {
                                                    payload.mediaUris.forEach { uri ->
                                                        runCatching {
                                                            repo.saveMediaUri(
                                                                uri = uri,
                                                                title = payload.title,
                                                                noteContent = payload.content,
                                                                tagsRaw = payload.tagsRaw,
                                                                collectionId = payload.collectionId,
                                                                isVault = payload.isVault,
                                                                reminderAt = payload.reminderAt,
                                                                reminderRepeat = payload.reminderRepeat
                                                            )
                                                        }.onFailure { anyFailed = it }
                                                    }
                                                } else if (payload.content.isNotBlank()) {
                                                    runCatching {
                                                        repo.saveTextOrLink(
                                                            rawText = payload.content,
                                                            title = payload.title,
                                                            tagsRaw = payload.tagsRaw,
                                                            collectionId = payload.collectionId,
                                                            isVault = payload.isVault,
                                                            reminderAt = payload.reminderAt,
                                                            reminderRepeat = payload.reminderRepeat
                                                        )
                                                    }.onFailure { anyFailed = it }
                                                }

                                                val err = anyFailed
                                                val msgRes = when (err) {
                                                    null -> R.string.quick_save_saved
                                                    is StorageFullException -> R.string.error_storage_full
                                                    is SecurityException -> R.string.error_share_read_failed
                                                    else -> R.string.error_file_save_failed
                                                }
                                                Toast.makeText(
                                                    localizedContext,
                                                    resources.getString(msgRes),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                if (err == null) finish()
                                            }
                                        },
                                        onCancel = { finish() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private data class SharedPayload(
        val text: String,
        val title: String,
        val uris: List<Uri>
    )

    @Suppress("DEPRECATION")
    private fun extractSharedPayload(intent: Intent?): SharedPayload {
        if (intent == null) return SharedPayload("", "", emptyList())
        val title = intent.getStringExtra(Intent.EXTRA_SUBJECT)
            ?: intent.getStringExtra(Intent.EXTRA_TITLE)
            ?: ""
        var text = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val uriSet = LinkedHashSet<Uri>()

        when (intent.action) {
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (streamUri != null) uriSet.add(streamUri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                } ?: emptyList()
                uriSet.addAll(uris)
            }
        }

        // Also inspect ClipData because Chrome/WhatsApp/Gallery sometimes place shared URIs or text there
        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                val item = clip.getItemAt(i)
                item.uri?.let { uriSet.add(it) }
                if (text.isBlank()) {
                    val clipText = item.text?.toString()?.trim().orEmpty()
                    if (clipText.isNotEmpty()) text = clipText
                }
            }
        }

        return SharedPayload(
            text = text,
            title = title,
            uris = uriSet.toList()
        )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !clipboardCapturePending) return
        clipboardCapturePending = false
        val app = application as GawayaApp
        val repo = app.repository
        lifecycleScope.launch {
            val prefs = repo.preferences.getOnce()
            val localized = createLocalizedContext(this@QuickSaveActivity, prefs.language)
            val clipText = runCatching {
                val cm = getSystemService(ClipboardManager::class.java)
                cm?.primaryClip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.coerceToText(this@QuickSaveActivity)
                    ?.toString()
                    ?.trim()
            }.getOrNull().orEmpty()

            val msgRes = if (clipText.isNotEmpty()) {
                val ok = runCatching { repo.saveTextOrLink(clipText) }.isSuccess
                if (ok) R.string.quick_save_saved else R.string.error_file_save_failed
            } else {
                R.string.bubble_empty_toast
            }
            Toast.makeText(localized, localized.getString(msgRes), Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    companion object {
        const val EXTRA_SAVE_CLIPBOARD_ON_FOCUS = "extra_save_clipboard_on_focus"
    }
}

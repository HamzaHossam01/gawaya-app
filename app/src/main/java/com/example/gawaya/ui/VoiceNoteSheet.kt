package com.example.gawaya.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.gawaya.ai.AiModels
import com.example.gawaya.ai.SmartTaskAi
import com.example.gawaya.ai.WhisperAsr
import com.example.gawaya.voice.ArabicTaskSplitter
import com.example.gawaya.voice.VoiceCaptureEvent
import com.example.gawaya.voice.VoiceNoteHelper
import java.io.File
import kotlinx.coroutines.launch

private data class DraftVoiceTask(
    val id: Int,
    val text: String,
    val checked: Boolean = true
)

/**
 * One-button offline Voice Note → Tasks dialog.
 * - Uses on-device SpeechRecognizer with EXTRA_PREFER_OFFLINE = true.
 * - If offline speech recognition is unavailable or fails, automatically records raw audio
 *   via MediaRecorder and saves it locally so nothing is lost.
 * - Clearly informs the user that transcribed text is auto-heard and needs review.
 */
@Composable
fun VoiceNoteDialog(
    languageTag: String,
    onSaveTasks: (tasks: List<String>, rawTranscript: String) -> Unit,
    onSaveAudioFallback: (File) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activeLang = LocalAppLanguage.current
    val helper = remember(context) { VoiceNoteHelper(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val asr = remember(context) { WhisperAsr(context.applicationContext) }
    val smartAi = remember(context) { SmartTaskAi(context.applicationContext) }
    val isArabic = languageTag.startsWith("ar")
    var isTranscribing by remember { mutableStateOf(false) }
    var showAiSetup by remember { mutableStateOf(false) }

    var isListening by remember { mutableStateOf(false) }
    var isRecordingFallback by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var transcript by remember { mutableStateOf("") }
    var nextId by remember { mutableStateOf(1) }
    val draftTasks = remember { mutableStateListOf<DraftVoiceTask>() }

    val listeningLabel = stringResource(R.string.voice_listening)
    val fallbackBanner = stringResource(R.string.voice_recording_fallback)
    val audioSavedMsg = stringResource(R.string.voice_audio_saved_msg)
    val recordFailedMsg = stringResource(R.string.voice_record_failed_msg)
    val permNeededMsg = stringResource(R.string.voice_permission_needed)
    val transcribingLabel = if (isArabic) "بيفرّغ الصوت على الجهاز…" else "Transcribing on device…"
    val transcriptFailedMsg = if (isArabic) "مقدرتش أفرّغ التسجيل، بس التسجيل محفوظ عندك." else "Couldn't transcribe. Your recording is saved."
    val aiSetupLabel = if (isArabic) "شغّل الذكاء الاصطناعي على الجهاز" else "Set up on-device AI"

    fun rebuildTasks(text: String) {
        draftTasks.clear()
        val split = ArabicTaskSplitter.splitIntoTasks(text)
        split.forEach { task ->
            draftTasks.add(DraftVoiceTask(id = nextId++, text = task, checked = true))
        }
        // When the local language model is available, let it re-split messy speech.
        if (AiModels.llmReady(context) && text.isNotBlank()) {
            scope.launch {
                val smart = runCatching { smartAi.splitIntoTasks(text) }.getOrDefault(emptyList())
                if (smart.size >= 2) {
                    draftTasks.clear()
                    smart.forEach { task ->
                        draftTasks.add(DraftVoiceTask(id = nextId++, text = task, checked = true))
                    }
                }
            }
        }
    }

    fun startCapture() {
        statusBanner = null
        // Preferred path: record locally, then transcribe with the on-device whisper model.
        if (AiModels.asrReady(context)) {
            val audioFile = helper.startAudioRecordingFallback()
            if (audioFile != null) {
                isRecordingFallback = true
                statusBanner = listeningLabel
                return
            }
        }
        val startedSpeech = helper.startOfflineRecognition(languageTag) { event ->
            when (event) {
                is VoiceCaptureEvent.Listening -> {
                    isListening = true
                    statusBanner = listeningLabel
                }
                is VoiceCaptureEvent.PartialText -> {
                    transcript = event.text
                }
                is VoiceCaptureEvent.FinalText -> {
                    isListening = false
                    transcript = event.text
                    statusBanner = null
                    rebuildTasks(event.text)
                }
                is VoiceCaptureEvent.SpeechUnavailable -> {
                    isListening = false
                    val audioFile = helper.startAudioRecordingFallback()
                    if (audioFile != null) {
                        isRecordingFallback = true
                        statusBanner = fallbackBanner
                    } else {
                        isRecordingFallback = false
                        statusBanner = recordFailedMsg
                    }
                }
            }
        }
        if (startedSpeech) {
            isListening = true
            statusBanner = listeningLabel
        }
    }

    fun stopCapture() {
        if (isListening) {
            helper.stopRecognition()
            isListening = false
            statusBanner = null
        }
        if (isRecordingFallback) {
            val savedFile = helper.stopAudioRecordingFallback()
            isRecordingFallback = false
            if (savedFile != null) {
                if (AiModels.asrReady(context)) {
                    isTranscribing = true
                    statusBanner = transcribingLabel
                    scope.launch {
                        val text = runCatching { asr.transcribe(savedFile, if (isArabic) "ar" else "en") }
                            .getOrDefault("")
                        isTranscribing = false
                        if (text.isNotBlank()) {
                            transcript = text
                            statusBanner = null
                            rebuildTasks(text)
                        } else {
                            statusBanner = transcriptFailedMsg
                            onSaveAudioFallback(savedFile)
                        }
                    }
                } else {
                    onSaveAudioFallback(savedFile)
                    statusBanner = audioSavedMsg
                }
            } else {
                statusBanner = recordFailedMsg
            }
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCapture()
        } else {
            statusBanner = permNeededMsg
        }
    }

    DisposableEffect(helper) {
        onDispose {
            helper.release()
            asr.release()
            smartAi.release()
        }
    }

    AlertDialog(
        onDismissRequest = {
            helper.release()
            onDismiss()
        },
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        title = {
            ProvideLocalizedDialogContent(activeLang) {
                Text(
                    text = stringResource(R.string.voice_sheet_title),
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
                    // Explicit honesty disclaimer required for auto-heard text
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.voice_honesty_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    // One-button capture / stop control
                    if (isListening || isRecordingFallback) {
                        OutlinedButton(
                            onClick = { stopCapture() },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("voice_stop_btn")
                        ) {
                            Icon(
                                imageVector = GawayaIcons.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.voice_stop_btn),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        GawayaPrimaryButton(
                            text = stringResource(R.string.voice_start_btn),
                            onClick = {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    startCapture()
                                } else {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_start_btn")
                        )
                    }

                    if (!statusBanner.isNullOrBlank()) {
                        Text(
                            text = statusBanner!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (isTranscribing) {
                        Text(
                            text = transcribingLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (!AiModels.asrReady(context)) {
                        GawayaSecondaryButton(
                            text = aiSetupLabel,
                            onClick = { showAiSetup = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_ai_setup_btn")
                        )
                    }

                    OutlinedTextField(
                        value = transcript,
                        onValueChange = { transcript = it },
                        minLines = 2,
                        maxLines = 5,
                        label = { Text(stringResource(R.string.voice_transcript_label)) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("voice_transcript_input")
                    )

                    if (transcript.isNotBlank()) {
                        GawayaSecondaryButton(
                            text = stringResource(R.string.voice_split_btn),
                            onClick = { rebuildTasks(transcript) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_split_btn")
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.voice_no_tasks_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (draftTasks.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.voice_tasks_header, draftTasks.size),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            draftTasks.forEachIndexed { idx, task ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            color = MaterialTheme.colorScheme.background,
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .border(
                                            0.75.dp,
                                            MaterialTheme.colorScheme.outlineVariant,
                                            RoundedCornerShape(8.dp)
                                        )
                                        .clickable {
                                            draftTasks[idx] = task.copy(checked = !task.checked)
                                        }
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = task.checked,
                                        onCheckedChange = { checked ->
                                            draftTasks[idx] = task.copy(checked = checked)
                                        }
                                    )
                                    Text(
                                        text = task.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { draftTasks.removeAt(idx) }
                                    ) {
                                        Icon(
                                            imageVector = GawayaIcons.Close,
                                            contentDescription = stringResource(R.string.action_delete),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            ProvideLocalizedDialogContent(activeLang) {
                val chosen = draftTasks.filter { it.checked && it.text.isNotBlank() }.map { it.text }
                GawayaDialogConfirmButton(
                    text = stringResource(R.string.voice_save_tasks_btn, chosen.size),
                    enabled = chosen.isNotEmpty(),
                    onClick = {
                        helper.release()
                        onSaveTasks(chosen, transcript)
                    },
                    modifier = Modifier.testTag("voice_save_tasks_btn")
                )
            }
        },
        dismissButton = {
            ProvideLocalizedDialogContent(activeLang) {
                GawayaDialogDismissButton(
                    text = stringResource(R.string.action_close),
                    onClick = {
                        helper.release()
                        onDismiss()
                    }
                )
            }
        }
    )

    if (showAiSetup) {
        AiSetupDialog(isArabic = isArabic, onDismiss = { showAiSetup = false })
    }
}

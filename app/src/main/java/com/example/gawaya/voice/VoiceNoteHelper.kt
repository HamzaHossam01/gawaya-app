package com.example.gawaya.voice

import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.io.File
import java.util.UUID

sealed class VoiceCaptureEvent {
    data object Listening : VoiceCaptureEvent()
    data class PartialText(val text: String) : VoiceCaptureEvent()
    data class FinalText(val text: String) : VoiceCaptureEvent()
    data class SpeechUnavailable(val reasonCode: Int) : VoiceCaptureEvent()
}

/**
 * 100% on-device voice capture helper.
 * - Primary path: Android SpeechRecognizer with EXTRA_PREFER_OFFLINE = true.
 * - Fallback path: local MediaRecorder audio file saved directly in internal cache/storage
 *   so recordings are never lost when offline speech recognition is unavailable on a device.
 */
class VoiceNoteHelper(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var mediaRecorder: MediaRecorder? = null
    private var activeRecordingFile: File? = null

    fun isSpeechRecognitionAvailable(): Boolean {
        return try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Throwable) {
            false
        }
    }

    fun startOfflineRecognition(
        languageTag: String,
        onEvent: (VoiceCaptureEvent) -> Unit
    ): Boolean {
        stopRecognition()
        if (!isSpeechRecognitionAvailable()) {
            onEvent(VoiceCaptureEvent.SpeechUnavailable(-1))
            return false
        }
        return try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    onEvent(VoiceCaptureEvent.Listening)
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    onEvent(VoiceCaptureEvent.SpeechUnavailable(error))
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        onEvent(VoiceCaptureEvent.FinalText(best))
                    } else {
                        onEvent(VoiceCaptureEvent.SpeechUnavailable(SpeechRecognizer.ERROR_NO_MATCH))
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        onEvent(VoiceCaptureEvent.PartialText(best))
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            recognizer.startListening(intent)
            true
        } catch (_: Throwable) {
            onEvent(VoiceCaptureEvent.SpeechUnavailable(-2))
            false
        }
    }

    fun stopRecognition() {
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    fun startAudioRecordingFallback(): File? {
        stopAudioRecordingFallback()
        val outDir = File(context.cacheDir, "voice").apply {
            if (!exists()) mkdirs()
        }
        val outFile = File(outDir, "voice_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.m4a")
        return try {
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(16000)
                setAudioEncodingBitRate(64000)
                setOutputFile(outFile.absolutePath)
                prepare()
                start()
            }
            mediaRecorder = recorder
            activeRecordingFile = outFile
            outFile
        } catch (_: Throwable) {
            outFile.delete()
            mediaRecorder = null
            activeRecordingFile = null
            null
        }
    }

    fun stopAudioRecordingFallback(): File? {
        val file = activeRecordingFile
        val recorder = mediaRecorder
        mediaRecorder = null
        activeRecordingFile = null
        if (recorder != null) {
            val ok = runCatching {
                recorder.stop()
                true
            }.getOrDefault(false)
            runCatching { recorder.release() }
            if (!ok) {
                file?.delete()
                return null
            }
        }
        return file?.takeIf { it.exists() && it.length() > 0L }
    }

    fun release() {
        stopRecognition()
        stopAudioRecordingFallback()
    }
}

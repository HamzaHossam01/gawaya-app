package com.example.gawaya.ai

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.whispercpp.whisper.WhisperContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Gawaya on-device AI.
 *
 * Two models, both downloaded once on first use and then used fully offline:
 *  - ASR: whisper.cpp "small" q5_1 (190 MB, MIT)
 *  - Tasks: Gemma 3 1B IT int4 in LiteRT-LM format (584 MB)
 *
 * The network is used only to download these two files. Nothing else ever leaves
 * the device: no analytics, no requests, no uploads.
 */
data class AiModelSpec(
    val id: String,
    val fileName: String,
    val url: String,
    val sizeBytes: Long,
    val titleResId: Int
)

object AiModels {

    const val ASR_ID = "asr"
    const val LLM_ID = "llm"

    val asr = AiModelSpec(
        id = ASR_ID,
        fileName = "ggml-small-q5_1.bin",
        url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin",
        sizeBytes = 190_085_487L,
        titleResId = 0
    )

    val llm = AiModelSpec(
        id = LLM_ID,
        fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        url = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/main/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        sizeBytes = 343_490_560L,
        titleResId = 0
    )

    fun all(): List<AiModelSpec> = listOf(asr, llm)

    fun dir(context: Context): File {
        val d = File(context.filesDir, "ai_models")
        if (!d.exists()) d.mkdirs()
        return d
    }

    fun file(context: Context, spec: AiModelSpec): File = File(dir(context), spec.fileName)

    fun isReady(context: Context, spec: AiModelSpec): Boolean {
        val f = file(context, spec)
        return f.exists() && f.length() >= spec.sizeBytes
    }

    fun downloadedBytes(context: Context, spec: AiModelSpec): Long {
        val f = file(context, spec)
        return if (f.exists()) minOf(f.length(), spec.sizeBytes) else 0L
    }

    fun asrReady(context: Context): Boolean = isReady(context, asr)

    fun llmReady(context: Context): Boolean = isReady(context, llm)

    fun totalDownloadBytes(): Long = asr.sizeBytes + llm.sizeBytes

    /**
     * Downloads one model into app-private storage.
     *
     * The transfer is resumable: the partial file is kept between attempts and every retry
     * asks the server for the remaining bytes only. Transient network failures are retried
     * here with backoff so the user never sees them; progress always reflects the number of
     * bytes actually written to disk.
     */
    suspend fun download(
        context: Context,
        spec: AiModelSpec,
        onProgress: (bytes: Long, total: Long) -> Unit,
        onRetry: (attempt: Int) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val target = file(context, spec)
        if (target.exists() && target.length() == spec.sizeBytes) return@withContext target
        var attempt = 0
        var lastError: Throwable? = null
        while (attempt < MAX_ATTEMPTS) {
            try {
                return@withContext downloadOnce(context, spec, onProgress)
            } catch (e: java.io.FileNotFoundException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
                attempt++
                if (attempt >= MAX_ATTEMPTS) break
                onRetry(attempt)
                kotlinx.coroutines.delay(minOf(2_000L * attempt, 10_000L))
            }
        }
        throw lastError ?: IllegalStateException("download failed")
    }

    private fun downloadOnce(
        context: Context,
        spec: AiModelSpec,
        onProgress: (bytes: Long, total: Long) -> Unit
    ): File {
        val target = file(context, spec)
        val part = File(dir(context), spec.fileName + ".part")
        var have = if (part.exists()) part.length() else 0L
        if (have > spec.sizeBytes) {
            part.delete()
            have = 0L
        }
        if (have >= spec.sizeBytes) {
            if (target.exists()) target.delete()
            if (part.renameTo(target)) return target
            part.delete()
            have = 0L
        }
        onProgress(have, spec.sizeBytes)
        val conn = (URL(spec.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            if (have > 0L) setRequestProperty("Range", "bytes=$have-")
        }
        try {
            conn.connect()
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) throw java.io.FileNotFoundException(spec.url)
            if (code !in 200..299) throw java.io.IOException("HTTP $code")
            val append = have > 0L && code == HttpURLConnection.HTTP_PARTIAL
            if (!append) have = 0L
            conn.inputStream.use { input ->
                java.io.FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(256 * 1024)
                    var read = input.read(buf)
                    var written = have
                    while (read >= 0) {
                        out.write(buf, 0, read)
                        written += read
                        onProgress(written, spec.sizeBytes)
                        read = input.read(buf)
                    }
                    out.flush()
                }
            }
        } finally {
            conn.disconnect()
        }
        if (part.length() < spec.sizeBytes) {
            throw java.io.IOException("incomplete: ${part.length()} of ${spec.sizeBytes}")
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) throw java.io.IOException("could not finalise ${spec.fileName}")
        return target
    }

    fun delete(context: Context, spec: AiModelSpec) {
        file(context, spec).delete()
        File(dir(context), spec.fileName + ".part").delete()
    }

    private const val MAX_ATTEMPTS = 60

    fun human(bytes: Long): String = ltr(humanPlain(bytes))

    /** Wraps a Latin/digit run in a left-to-right isolate so Arabic layouts keep the order. */
    fun ltr(text: String): String = "\u2066" + text + "\u2069"

    fun progressText(done: Long, total: Long, percent: Int): String =
        ltr(humanPlain(done) + " / " + humanPlain(total) + "  \u00b7  " + percent + "%")

    private fun humanPlain(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1000) String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0)
        else String.format(java.util.Locale.US, "%.0f MB", mb)
    }
}

/** Decodes the recorded m4a/aac voice note into the 16 kHz mono float PCM whisper expects. */
object AudioDecoder {

    fun decodeTo16kMono(file: File): FloatArray {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return FloatArray(0)
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 16_000
            val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT))
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val pcm = ArrayList<Short>(sampleRate * 30)
            val info = MediaCodec.BufferInfo()
            var sawInputEos = false
            var sawOutputEos = false
            while (!sawOutputEos) {
                if (!sawInputEos) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val inBuf: ByteBuffer = codec.getInputBuffer(inIndex) ?: ByteBuffer.allocate(0)
                        inBuf.clear()
                        val size = extractor.readSampleData(inBuf, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, 10_000)
                if (outIndex >= 0) {
                    val outBuf = codec.getOutputBuffer(outIndex)
                    if (outBuf != null && info.size > 0) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        val shorts = outBuf.order(ByteOrder.nativeOrder()).asShortBuffer()
                        while (shorts.hasRemaining()) pcm.add(shorts.get())
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) sawOutputEos = true
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    // channel layout changed mid-stream; keep reading with the original assumption
                }
            }

            var mono = FloatArray(pcm.size)
            if (channels >= 2) {
                val frames = pcm.size / channels
                mono = FloatArray(frames)
                for (i in 0 until frames) {
                    var sum = 0f
                    for (c in 0 until channels) sum += pcm[i * channels + c] / 32768f
                    mono[i] = sum / channels
                }
            } else {
                for (i in pcm.indices) mono[i] = pcm[i] / 32768f
            }
            return if (sampleRate == 16_000) mono else resample(mono, sampleRate, 16_000)
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun resample(input: FloatArray, from: Int, to: Int): FloatArray {
        if (input.isEmpty() || from == to) return input
        val outLen = (input.size.toLong() * to / from).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        val ratio = from.toDouble() / to
        for (i in 0 until outLen) {
            val src = i * ratio
            val i0 = src.toInt().coerceIn(0, input.size - 1)
            val i1 = (i0 + 1).coerceAtMost(input.size - 1)
            val frac = (src - i0).toFloat()
            out[i] = input[i0] * (1 - frac) + input[i1] * frac
        }
        return out
    }
}

/**
 * Process-wide download coordinator.
 *
 * The transfer lives here, not inside the dialog, so it keeps going when the screen is closed,
 * the dialog dismissed or the activity recreated. The UI only observes it.
 */
object AiDownloader {

    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
    )

    private val _bytes = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Long>>(emptyMap())
    val bytes: kotlinx.coroutines.flow.StateFlow<Map<String, Long>> = _bytes

    private val _running = kotlinx.coroutines.flow.MutableStateFlow(false)
    val running: kotlinx.coroutines.flow.StateFlow<Boolean> = _running

    private val _retrying = kotlinx.coroutines.flow.MutableStateFlow(false)
    val retrying: kotlinx.coroutines.flow.StateFlow<Boolean> = _retrying

    private val _failed = kotlinx.coroutines.flow.MutableStateFlow(false)
    val failed: kotlinx.coroutines.flow.StateFlow<Boolean> = _failed

    fun start(context: Context, specs: List<AiModelSpec>) {
        if (_running.value) return
        _running.value = true
        _failed.value = false
        val app = context.applicationContext
        scope.launch {
            try {
                for (spec in specs) {
                    if (AiModels.isReady(app, spec)) {
                        _bytes.value = _bytes.value + (spec.id to spec.sizeBytes)
                        continue
                    }
                    _bytes.value = _bytes.value + (spec.id to AiModels.downloadedBytes(app, spec))
                    AiModels.download(
                        context = app,
                        spec = spec,
                        onProgress = { written, _ -> _bytes.value = _bytes.value + (spec.id to written) },
                        onRetry = { _retrying.value = true }
                    )
                    _retrying.value = false
                    _bytes.value = _bytes.value + (spec.id to spec.sizeBytes)
                }
            } catch (e: Throwable) {
                _failed.value = true
            } finally {
                _retrying.value = false
                _running.value = false
            }
        }
    }

    fun prime(context: Context) {
        if (_bytes.value.isNotEmpty()) return
        _bytes.value = AiModels.all().associate { it.id to AiModels.downloadedBytes(context, it) }
    }
}

/** Runs whisper.cpp on a recorded voice note. One model in memory at a time. */
class WhisperAsr(private val context: Context) {

    private var ctx: WhisperContext? = null

    suspend fun transcribe(audioFile: File, language: String = "ar"): String = withContext(Dispatchers.Default) {
        val model = AiModels.file(context, AiModels.asr)
        check(model.exists()) { "asr model missing" }
        val samples = AudioDecoder.decodeTo16kMono(audioFile)
        if (samples.size < 16_000 / 4) return@withContext ""
        val engine = ctx ?: WhisperContext.fromFile(model.absolutePath).also { ctx = it }
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        engine.transcribe(samples, language, threads)
    }

    fun release() {
        ctx?.release()
        ctx = null
    }
}

package com.example.gawaya.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Swappable on-device OCR engine contract.
 * Implementations must run off the main thread and fail safely returning "".
 */
interface TextRecognizerEngine {
    suspend fun extractText(file: File): String
}

/**
 * Offline bilingual Arabic + English OCR backed by Tesseract4Android (Apache-2.0)
 * and bundled `ara.traineddata` + `eng.traineddata`.
 * Serialized with a Mutex because TessBaseAPI is not thread-safe.
 */
class TesseractOcrEngine(
    private val context: Context,
    private val language: String = DEFAULT_LANGUAGES
) : TextRecognizerEngine {

    private val mutex = Mutex()

    internal fun ensureTessDataReady(): Pair<File, String>? {
        return try {
            val tessParent = File(context.filesDir, "tesseract")
            val tessDir = File(tessParent, "tessdata").apply { if (!exists()) mkdirs() }
            val requested = language.split("+")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf("ara") }

            val readyLanguages = mutableListOf<String>()
            for (lang in requested) {
                val trainedFile = File(tessDir, "$lang.traineddata")
                if (!trainedFile.exists() || trainedFile.length() == 0L) {
                    try {
                        context.assets.open("tessdata/$lang.traineddata").use { input ->
                            FileOutputStream(trainedFile).use { output ->
                                input.copyTo(output, bufferSize = 16 * 1024)
                            }
                        }
                    } catch (_: Throwable) {
                        trainedFile.delete()
                    }
                }
                if (trainedFile.exists() && trainedFile.length() > 0L) {
                    readyLanguages += lang
                }
            }
            if (readyLanguages.isEmpty()) null
            else tessParent to readyLanguages.joinToString("+")
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun extractText(file: File): String = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext ""
        mutex.withLock {
            val (dataPath, activeLang) = ensureTessDataReady() ?: return@withLock ""
            val bitmap = decodeScaledBitmap(file, maxDim = 1600) ?: return@withLock ""
            var tess: TessBaseAPI? = null
            try {
                tess = TessBaseAPI()
                val initialized = tess.init(dataPath.absolutePath, activeLang, TessBaseAPI.OEM_LSTM_ONLY)
                if (!initialized) return@withLock ""
                tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
                tess.setImage(bitmap)
                tess.utF8Text?.trim().orEmpty()
            } catch (_: Throwable) {
                ""
            } finally {
                try {
                    tess?.recycle()
                } catch (_: Throwable) {
                }
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }

    companion object {
        const val DEFAULT_LANGUAGES = "ara+eng"
    }
}

typealias TesseractArabicOcrEngine = TesseractOcrEngine

/**
 * Composes multiple [TextRecognizerEngine] implementations and merges non-empty
 * extracted text lines cleanly for FTS indexing.
 */
class CompositeTextRecognizerEngine(
    private val engines: List<TextRecognizerEngine>
) : TextRecognizerEngine {
    override suspend fun extractText(file: File): String = withContext(Dispatchers.IO) {
        val parts = LinkedHashSet<String>()
        for (engine in engines) {
            val text = try {
                engine.extractText(file).trim()
            } catch (_: Throwable) {
                ""
            }
            if (text.isNotEmpty()) {
                parts.add(text)
            }
        }
        parts.joinToString("\n").trim()
    }
}

/**
 * Default entry point used by [GawayaRepository].
 * Uses Tesseract4Android with bundled Arabic + English LSTM models ("ara+eng")
 * behind [TextRecognizerEngine] so engines can be swapped without touching callers.
 */
class OcrHelper(
    context: Context,
    private val engine: TextRecognizerEngine = TesseractOcrEngine(context, TesseractOcrEngine.DEFAULT_LANGUAGES)
) : TextRecognizerEngine {
    override suspend fun extractText(file: File): String = engine.extractText(file)
}

internal fun decodeScaledBitmap(file: File, maxDim: Int): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim, maxDim)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    } catch (_: Throwable) {
        null
    }
}

private fun calculateInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
    var inSampleSize = 1
    if (height > reqH || width > reqW) {
        val halfH = height / 2
        val halfW = width / 2
        while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
            inSampleSize *= 2
        }
    }
    return inSampleSize.coerceAtLeast(1)
}

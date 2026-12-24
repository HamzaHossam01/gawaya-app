package com.whispercpp.whisper

import android.util.Log

/**
 * Thin Kotlin wrapper over the bundled whisper.cpp JNI library.
 * Everything runs on-device; no network access is performed here.
 */
class WhisperContext private constructor(private var ptr: Long) {

    private val lock = Any()

    fun transcribe(data: FloatArray, language: String, threads: Int): String = synchronized(lock) {
        check(ptr != 0L) { "whisper context released" }
        WhisperLib.fullTranscribe(ptr, threads, language, data)
        val count = WhisperLib.getTextSegmentCount(ptr)
        val sb = StringBuilder()
        for (i in 0 until count) {
            sb.append(WhisperLib.getTextSegment(ptr, i))
        }
        sb.toString().trim()
    }

    fun release() {
        synchronized(lock) {
            if (ptr != 0L) {
                WhisperLib.freeContext(ptr)
                ptr = 0L
            }
        }
    }

    companion object {
        fun fromFile(modelPath: String): WhisperContext {
            val p = WhisperLib.initContext(modelPath)
            if (p == 0L) throw IllegalStateException("whisper: could not load model at $modelPath")
            return WhisperContext(p)
        }
    }
}

private class WhisperLib {
    companion object {
        init {
            Log.d("LibWhisper", "loading libwhisper.so for ${android.os.Build.SUPPORTED_ABIS.firstOrNull()}")
            System.loadLibrary("whisper")
        }

        external fun initContext(modelPath: String): Long
        external fun freeContext(contextPtr: Long)
        external fun fullTranscribe(contextPtr: Long, numThreads: Int, language: String, audioData: FloatArray)
        external fun getTextSegmentCount(contextPtr: Long): Int
        external fun getTextSegment(contextPtr: Long, index: Int): String
    }
}

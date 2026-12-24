package com.example.gawaya.ai

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Local language model (Gemma 3 1B IT, int4) that turns one messy dictated transcript
 * into a short list of separate, clear tasks. Runs entirely on the device.
 *
 * The engine is loaded lazily and released right after use so only one model
 * (ASR or LLM) is resident in memory at a time.
 */
class SmartTaskAi(private val context: Context) {

    private var engine: Engine? = null

    suspend fun splitIntoTasks(transcript: String): List<String> = withContext(Dispatchers.Default) {
        val model = AiModels.file(context, AiModels.llm)
        if (!model.exists() || transcript.isBlank()) return@withContext emptyList()
        val active = engine ?: run {
            val config = EngineConfig(
                modelPath = model.absolutePath,
                backend = Backend.CPU(),
                cacheDir = context.cacheDir.absolutePath
            )
            val created = Engine(config)
            created.initialize()
            engine = created
            created
        }
        val conversation = active.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(SYSTEM_INSTRUCTION),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0)
            )
        )
        val reply = conversation.use { it.sendMessage(userPrompt(transcript)) }
        val parts: List<Content> = reply.contents.contents
        val text = parts
            .filterIsInstance<Content.Text>()
            .joinToString("\n") { it.text }
        parseTasks(text)
    }

    fun release() {
        runCatching { engine?.close() }
        engine = null
    }

    private fun userPrompt(transcript: String): String = buildString {
        appendLine("حوّل الكلام ده لمهام منفصلة وواضحة.")
        appendLine("قواعد: كل مهمة في سطر لوحدها، من غير ترقيم ومن غير شرح، وبنفس لغة الكلام.")
        appendLine("النص:")
        appendLine(transcript.trim())
    }

    private fun parseTasks(raw: String): List<String> {
        // Qwen3 may emit a reasoning block; keep only the answer.
        val withoutThinking = raw
            .replace(Regex("(?s)<\\s*think\\s*>.*?<\\s*/\\s*think\\s*>"), "")
        return withoutThinking
            .replace("**", "")
            .replace("`", "")
            .lineSequence()
            .map { line -> line.trim().trimStart('-', '*', '•', '–', '—', '.', ' ').trim() }
            .map { line -> line.replace(Regex("^\\d+[).\\-]\\s*"), "").trim() }
            .filter { it.length >= 2 }
            .filterNot { it.startsWith("النص") || it.startsWith("المهام") }
            .take(12)
            .toList()
    }

    companion object {
        private const val SYSTEM_INSTRUCTION =
            "أنت مساعد عربي بسيط. مهمتك تفصل كلام منطوق لمهام قصيرة واضحة. " +
                "تكتب عربي سليم، سطر لكل مهمة، بدون ترقيم وبدون أي كلام زيادة. " +
                "ممنوع تكتب أي شرح أو تفكير، اكتب المهام فقط."
    }
}

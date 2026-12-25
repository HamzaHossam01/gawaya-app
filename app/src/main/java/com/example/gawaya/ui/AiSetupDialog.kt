package com.example.gawaya.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.gawaya.ai.AiDownloader
import com.example.gawaya.ai.AiModels

/**
 * One-time setup for Gawaya's on-device AI.
 *
 * The download runs in a process-wide coordinator, so closing this screen never cancels it.
 * Progress is the real number of bytes on disk, and a dropped connection resumes from the
 * same byte instead of starting over.
 */
@Composable
fun AiSetupDialog(
    isArabic: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    fun tr(ar: String, en: String): String = if (isArabic) ar else en

    LaunchedEffect(Unit) { AiDownloader.prime(context) }
    val bytes by AiDownloader.bytes.collectAsState()
    val running by AiDownloader.running.collectAsState()
    val retrying by AiDownloader.retrying.collectAsState()
    val failed by AiDownloader.failed.collectAsState()

    val asrReady = AiModels.asrReady(context)
    val llmReady = AiModels.llmReady(context)
    val allReady = asrReady && llmReady

    val asrDone = if (asrReady) AiModels.asr.sizeBytes else (bytes[AiModels.ASR_ID] ?: 0L)
    val llmDone = if (llmReady) AiModels.llm.sizeBytes else (bytes[AiModels.LLM_ID] ?: 0L)
    val totalBytes = AiModels.totalDownloadBytes()
    val downloaded = asrDone + llmDone

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(16.dp),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = tr("ذكاء اصطناعي على جهازك", "AI on your device"),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = tr(
                        "التنزيل مرة واحدة بس. بعد كده كل حاجة أوفلاين، ومفيش أي حاجة بتطلع من جهازك.",
                        "Downloaded once. After that everything runs offline and nothing leaves your device."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AiModelCard(
                    name = "Whisper Small",
                    variant = "q5_1",
                    purpose = tr("تفريغ الصوت لمهام", "Voice to tasks"),
                    note = tr("يفهم العربي واللهجة المصرية", "Understands Arabic and Egyptian dialect"),
                    sizeBytes = AiModels.asr.sizeBytes,
                    doneBytes = asrDone,
                    ready = asrReady,
                    running = running,
                    isArabic = isArabic
                )

                AiModelCard(
                    name = "Qwen3 0.6B",
                    variant = "int4",
                    purpose = tr("تنظيم المهام", "Task organising"),
                    note = tr("يرتّب الكلام لمهام واضحة", "Turns speech into clear tasks"),
                    sizeBytes = AiModels.llm.sizeBytes,
                    doneBytes = llmDone,
                    ready = llmReady,
                    running = running,
                    isArabic = isArabic
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = tr("الإجمالي", "Total"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = AiModels.progressText(
                                    downloaded,
                                    totalBytes,
                                    if (totalBytes > 0) ((downloaded * 100) / totalBytes).toInt() else 0
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        ProgressBar(
                            fraction = if (totalBytes > 0) (downloaded.toFloat() / totalBytes) else 0f,
                            height = 8.dp
                        )
                        when {
                            allReady -> Text(
                                text = tr(
                                    "كل حاجة جاهزة — يشتغل من غير نت.",
                                    "Everything is ready — works without internet."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            retrying -> Text(
                                text = tr(
                                    "الشبكة قطعت — بنكمل من نفس المكان، مش بنعيد من الأول.",
                                    "Connection dropped — resuming from where it stopped, not starting over."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            failed -> Text(
                                text = tr(
                                    "التنزيل وقف. اللي اتنزل محفوظ، واضغط «حاول تاني» وهيكمل من مكانه.",
                                    "Download paused. What arrived is saved — tap retry and it continues from there."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            running -> Text(
                                text = tr(
                                    "بيتنزّل في الخلفية — تقدر تقفل الشاشة والتحميل هيكمل.",
                                    "Downloading in the background — you can close this and it keeps going."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { AiDownloader.start(context, AiModels.all()) },
                enabled = !running && !allReady,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("ai_download_all_btn")
            ) {
                Text(
                    text = when {
                        allReady -> tr("تم", "Done")
                        failed -> tr("حاول تاني", "Retry")
                        running -> tr("بيتنزّل…", "Downloading…")
                        else -> tr("نزّل الكل (", "Download all (") + AiModels.human(totalBytes) + ")"
                    },
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = tr("إغلاق", "Close"), color = MaterialTheme.colorScheme.primary)
            }
        }
    )
}

@Composable
private fun ProgressBar(fraction: Float, height: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(height / 2)
            )
    ) {
        val safe = fraction.coerceIn(0f, 1f)
        if (safe > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(safe)
                    .height(height)
                    .background(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(height / 2)
                    )
            )
        }
    }
}

@Composable
private fun AiModelCard(
    name: String,
    variant: String,
    purpose: String,
    note: String,
    sizeBytes: Long,
    doneBytes: Long,
    ready: Boolean,
    running: Boolean,
    isArabic: Boolean
) {
    fun tr(ar: String, en: String): String = if (isArabic) ar else en
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = variant,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = purpose,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = AiModels.human(sizeBytes),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (ready) {
                Text(
                    text = tr("جاهز ✓", "Ready ✓"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (doneBytes > 0L) {
                val fraction = (doneBytes.toFloat() / sizeBytes.toFloat()).coerceIn(0f, 1f)
                ProgressBar(fraction = fraction, height = 6.dp)
                Text(
                    text = AiModels.progressText(doneBytes, sizeBytes, (fraction * 100).toInt()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (!running) {
                Text(
                    text = tr("مش متحمّل", "Not downloaded"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

package com.example.gawaya.data

import java.util.Locale

/**
 * Pure offline helpers for Batch 5 daily-use features:
 * - Link type classification (zero network calls)
 * - Focused OCR snippet extraction centered around a matched Arabic/Latin query
 * - Plain Markdown export for collections and search results
 */
object DailyHelpers {

    /**
     * Classifies a saved link strictly offline from its URL/domain/extension.
     */
    fun classifyLink(url: String?, domain: String = ""): LinkKind {
        val rawUrl = url?.trim().orEmpty()
        val lowerUrl = rawUrl.lowercase(Locale.ROOT)
        val urlWithoutQuery = lowerUrl.substringBefore('?').substringBefore('#')
        val host = domain.trim().lowercase(Locale.ROOT)
            .ifBlank { ArabicNormalizer.extractDomain(rawUrl) }
            .removePrefix("www.")

        return when {
            urlWithoutQuery.endsWith(".pdf") -> LinkKind.PDF
            host == "youtu.be" ||
                host == "youtube.com" ||
                host.endsWith(".youtube.com") ||
                host == "youtube-nocookie.com" ||
                host.endsWith(".youtube-nocookie.com") -> LinkKind.YOUTUBE
            host == "instagram.com" ||
                host.endsWith(".instagram.com") ||
                host == "instagr.am" ||
                host.endsWith(".instagr.am") -> LinkKind.INSTAGRAM
            else -> LinkKind.WEBSITE
        }
    }

    /**
     * Extracts a compact single-line snippet from OCR text centered on the first
     * Arabic-normalized query token match, adding ellipsis when truncated.
     */
    fun extractOcrSnippet(
        ocrText: String,
        query: String,
        radiusBefore: Int = 35,
        radiusAfter: Int = 65
    ): String {
        val clean = ocrText.replace('\r', ' ').replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isEmpty()) return ""

        val maxFallback = (radiusBefore + radiusAfter).coerceAtLeast(40)
        val normQuery = ArabicNormalizer.normalize(query)
        if (normQuery.isEmpty()) {
            return if (clean.length <= maxFallback) clean else clean.take(maxFallback).trimEnd() + "…"
        }

        val tokens = normQuery.split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) {
            return if (clean.length <= maxFallback) clean else clean.take(maxFallback).trimEnd() + "…"
        }

        // Map normalized char indices back to original character indices in `clean`.
        val normBuilder = StringBuilder(clean.length)
        val origIndices = ArrayList<Int>(clean.length)
        var lastWasSpace = true
        clean.forEachIndexed { idx, ch ->
            val normCh = ArabicNormalizer.normalize(ch.toString())
            if (normCh.isEmpty()) {
                if (ch.isWhitespace() && !lastWasSpace) {
                    normBuilder.append(' ')
                    origIndices.add(idx)
                    lastWasSpace = true
                }
            } else {
                for (nc in normCh) {
                    normBuilder.append(nc)
                    origIndices.add(idx)
                    lastWasSpace = nc == ' '
                }
            }
        }
        val normText = normBuilder.toString()

        var matchOrigStart = -1
        var matchOrigEnd = -1
        for (token in tokens) {
            val idx = normText.indexOf(token)
            if (idx >= 0) {
                matchOrigStart = origIndices.getOrNull(idx) ?: continue
                val endIdx = (idx + token.length - 1).coerceAtMost(origIndices.lastIndex)
                matchOrigEnd = (origIndices[endIdx] + 1).coerceAtMost(clean.length)
                break
            }
        }

        if (matchOrigStart < 0) {
            return if (clean.length <= maxFallback) clean else clean.take(maxFallback).trimEnd() + "…"
        }

        var start = (matchOrigStart - radiusBefore).coerceAtLeast(0)
        var end = (matchOrigEnd + radiusAfter).coerceAtMost(clean.length)

        // Snap slightly outward to avoid splitting words when possible
        if (start > 0) {
            val prevSpace = clean.lastIndexOf(' ', startIndex = start)
            if (prevSpace >= 0 && start - prevSpace <= 12) {
                start = prevSpace + 1
            }
        }
        if (end < clean.length) {
            val nextSpace = clean.indexOf(' ', startIndex = end)
            if (nextSpace >= 0 && nextSpace - end <= 12) {
                end = nextSpace
            }
        }

        val snippet = clean.substring(start, end).trim()
        val prefix = if (start > 0) "…" else ""
        val suffix = if (end < clean.length) "…" else ""
        return "$prefix$snippet$suffix"
    }

    /**
     * Generates a clean plain Markdown (.md) document containing heading, item title,
     * optional link, and text/OCR content.
     */
    fun exportItemsToMarkdown(
        heading: String,
        items: List<SavedItemEntity>
    ): String {
        val sb = StringBuilder()
        val safeHeading = heading.trim().ifBlank { "Gawaya" }
        sb.append("# ").append(safeHeading).append("\n")

        if (items.isEmpty()) {
            return sb.toString()
        }

        items.forEachIndexed { index, item ->
            sb.append("\n")
            val title = item.title.trim()
                .ifBlank { item.domain.trim() }
                .ifBlank { item.fileName.trim() }
                .ifBlank { item.type }
            sb.append("## ").append(title).append("\n")

            val url = item.url?.trim().orEmpty()
            if (url.isNotEmpty()) {
                sb.append("\n- **الرابط:** ").append(url).append("\n")
            }

            val body = item.content.trim()
            if (body.isNotEmpty() && body != url) {
                sb.append("\n").append(body).append("\n")
            }

            val ocr = item.ocrText.trim()
            if (ocr.isNotEmpty() && ocr != body) {
                sb.append("\n").append(ocr).append("\n")
            }

            if (index < items.lastIndex) {
                sb.append("\n---\n")
            }
        }

        return sb.toString()
    }

    fun sanitizeMarkdownFileName(heading: String): String {
        val cleaned = heading.trim()
            .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
            .trim('_')
            .take(40)
        return if (cleaned.isNotEmpty()) "$cleaned.md" else "gawaya_export.md"
    }
}

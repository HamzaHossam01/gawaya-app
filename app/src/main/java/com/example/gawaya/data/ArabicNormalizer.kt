package com.example.gawaya.data

import java.net.URI
import java.security.MessageDigest
import java.util.Locale

object ArabicNormalizer {

    // Arabic diacritics (harakat/tashkeel) + superscript alef + Quranic marks
    private val TASHKEEL_REGEX = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED]")
    private const val TATWEEL = '\u0640'
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val URL_REGEX = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)
    private val BARE_DOMAIN_REGEX = Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(/.*)?$")

    /**
     * Mandatory Arabic normalization applied BEFORE indexing and BEFORE searching:
     * - Unify Alef variants (أ, إ, آ, ٱ) -> ا
     * - Unify Yaa / Alif Maqsura (ى) -> ي
     * - Unify Taa Marbuta (ة) -> ه
     * - Strip Tashkeel (diacritics) and Tatweel (ـ)
     * - Convert Arabic-Indic (٠-٩) and Eastern Arabic-Indic (۰-۹) digits to ASCII (0-9)
     * - Collapse repeated whitespace and trim
     * - Lowercase Latin text
     */
    fun normalize(input: String): String {
        if (input.isBlank()) return ""
        val withoutTashkeel = TASHKEEL_REGEX.replace(input, "")
        val sb = StringBuilder(withoutTashkeel.length)
        var lastWasSpace = true
        for (ch in withoutTashkeel) {
            when (ch) {
                TATWEEL -> continue
                'أ', 'إ', 'آ', 'ٱ' -> {
                    sb.append('ا')
                    lastWasSpace = false
                }
                'ى' -> {
                    sb.append('ي')
                    lastWasSpace = false
                }
                'ة' -> {
                    sb.append('ه')
                    lastWasSpace = false
                }
                in '٠'..'٩' -> {
                    sb.append(('0'.code + (ch.code - '٠'.code)).toChar())
                    lastWasSpace = false
                }
                in '۰'..'۹' -> {
                    sb.append(('0'.code + (ch.code - '۰'.code)).toChar())
                    lastWasSpace = false
                }
                else -> {
                    if (ch.isWhitespace()) {
                        if (!lastWasSpace) {
                            sb.append(' ')
                            lastWasSpace = true
                        }
                    } else {
                        sb.append(ch.lowercaseChar())
                        lastWasSpace = false
                    }
                }
            }
        }
        return sb.toString().trim()
    }

    /**
     * Builds a safe SQLite FTS4 prefix query string from user input.
     * Strips special FTS operators to prevent malformed MATCH syntax exceptions.
     */
    fun toFtsQuery(rawQuery: String): String {
        val norm = normalize(rawQuery)
        if (norm.isBlank()) return ""
        val tokens = norm.split(WHITESPACE_REGEX)
            .map { token -> token.filter { it.isLetterOrDigit() || it == '_' } }
            .filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return ""
        return tokens.joinToString(" ") { "$it*" }
    }

    fun extractFirstUrl(text: String): String? {
        val match = URL_REGEX.find(text.trim())
        if (match != null) return match.value.trimEnd('.', ',', ')', ';', '،')
        val trimmed = text.trim()
        if (!trimmed.contains(' ') && BARE_DOMAIN_REGEX.matches(trimmed)) {
            return "https://$trimmed"
        }
        return null
    }

    fun isLikelyUrl(text: String): Boolean = extractFirstUrl(text) != null

    fun extractDomain(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return try {
            val normalizedUrl = if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                url
            } else {
                "https://$url"
            }
            val host = URI(normalizedUrl).host ?: return ""
            host.removePrefix("www.").lowercase(Locale.ROOT)
        } catch (_: Exception) {
            ""
        }
    }

    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = StringBuilder(digest.size * 2)
        for (b in digest) {
            hex.append(String.format(Locale.ROOT, "%02x", b))
        }
        return hex.toString()
    }

    fun sha256Text(text: String): String = sha256(normalize(text).toByteArray(Charsets.UTF_8))

    fun computeItemHash(
        type: String,
        content: String,
        mediaSha256: String?
    ): String {
        return if (!mediaSha256.isNullOrBlank()) {
            sha256("$type|$mediaSha256".toByteArray(Charsets.UTF_8))
        } else {
            val normContent = if (type == ItemType.LINK.name) {
                (extractFirstUrl(content) ?: content).trim().lowercase(Locale.ROOT)
            } else {
                normalize(content)
            }
            sha256("$type|$normContent".toByteArray(Charsets.UTF_8))
        }
    }

    fun parseTags(raw: String): List<String> {
        return raw.split(',', '،', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    /**
     * Generates a clean automatic title from content so items never end up "untitled".
     */
    fun generateAutoTitle(
        type: ItemType,
        content: String,
        url: String?,
        domain: String,
        fileName: String,
        fallbackLabel: String = ""
    ): String {
        val trimmed = content.trim()
        return when (type) {
            ItemType.LINK -> domain.ifBlank { extractDomain(url).ifBlank { url?.take(60).orEmpty() } }
            ItemType.IMAGE, ItemType.VIDEO, ItemType.FILE -> fileName.ifBlank {
                trimmed.lineSequence().firstOrNull()?.take(60)?.trim().orEmpty()
            }.ifBlank { fallbackLabel }
            ItemType.NOTE -> trimmed.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.isNotEmpty() }
                ?.take(60)
                .orEmpty()
                .ifBlank { fallbackLabel }
        }
    }

    /**
     * Detects which field of a saved item matched the normalized search query.
     */
    fun detectMatchSource(
        item: SavedItemEntity,
        rawQuery: String
    ): MatchSource {
        val norm = normalize(rawQuery)
        if (norm.isEmpty()) return MatchSource.CONTENT
        val tokens = norm.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        fun matches(field: String): Boolean = field.contains(norm) || (tokens.isNotEmpty() && tokens.any { field.contains(it) })
        return when {
            matches(item.titleNorm) -> MatchSource.TITLE
            item.ocrTextNorm.isNotBlank() && matches(item.ocrTextNorm) -> MatchSource.IMAGE_OCR
            item.domainNorm.isNotBlank() && matches(item.domainNorm) -> MatchSource.LINK
            item.fileNameNorm.isNotBlank() && matches(item.fileNameNorm) -> MatchSource.FILE
            item.tagsNorm.isNotBlank() && matches(item.tagsNorm) -> MatchSource.TAGS
            matches(item.contentNorm) -> MatchSource.CONTENT
            else -> MatchSource.CONTENT
        }
    }
}

enum class MatchSource {
    TITLE,
    CONTENT,
    IMAGE_OCR,
    LINK,
    FILE,
    TAGS
}

package com.example.gawaya.ui

import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import com.example.R
import com.example.gawaya.data.AppLanguage
import com.example.gawaya.data.ArabicNormalizer
import com.example.gawaya.data.DateBucket
import com.example.gawaya.data.ItemType
import com.example.gawaya.data.SortOrder
import com.example.gawaya.data.LinkKind
import com.example.gawaya.data.MatchSource
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Synchronous locale mirror so attachBaseContext() in Activities can apply the
 * user-selected app language before the very first frame (including Dialogs and ModalBottomSheets).
 */
object GawayaLocaleHelper {
    private const val PREFS_NAME = "gawaya_locale"
    private const val KEY_LANGUAGE = "language"

    @Volatile
    private var cachedLanguage: AppLanguage? = null

    fun getSavedLanguage(context: Context): AppLanguage {
        cachedLanguage?.let { return it }
        val code = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANGUAGE, AppLanguage.AR.code)
            ?: AppLanguage.AR.code
        return AppLanguage.fromCode(code).also { cachedLanguage = it }
    }

    fun saveLanguageSync(context: Context, language: AppLanguage) {
        cachedLanguage = language
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANGUAGE, language.code)
            .apply()
        syncSystemAppLocales(context, language)
    }

    fun buildLocalizedConfiguration(baseConfig: Configuration, language: AppLanguage): Configuration {
        val locale = Locale.forLanguageTag(language.code)
        return Configuration(baseConfig).apply {
            setLocale(locale)
            setLocales(LocaleList(locale))
            setLayoutDirection(locale)
        }
    }

    fun createConfigContext(base: Context, language: AppLanguage): Context {
        val locale = Locale.forLanguageTag(language.code)
        Locale.setDefault(locale)
        val config = buildLocalizedConfiguration(base.resources.configuration, language)
        return base.createConfigurationContext(config)
    }

    /**
     * Keeps Android 13+ per-app LocaleManager in sync so Activities, Dialogs,
     * ModalBottomSheets, Toasts, Widgets, and system share sheets all resolve the
     * selected language natively (without overriding en-US fallback onto Arabic).
     */
    fun syncSystemAppLocales(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val lm = context.getSystemService(LocaleManager::class.java) ?: return
                val desired = LocaleList.forLanguageTags(language.code)
                val current = lm.applicationLocales
                val currentTag = if (current.isEmpty) "" else current.get(0)?.language.orEmpty()
                if (currentTag != language.code || current.size() != 1) {
                    lm.applicationLocales = desired
                }
            }
        }
    }
}

/**
 * Wraps a base Context (typically a ComponentActivity) so localized resources and
 * Configuration are applied WITHOUT severing the ContextWrapper chain to the Activity
 * (preserving ActivityResultRegistryOwner, OnBackPressedDispatcherOwner, etc.).
 */
class LocalizedContextWrapper(
    base: Context,
    private val localizedConfigContext: Context
) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedConfigContext.resources
    override fun getAssets(): AssetManager = localizedConfigContext.assets
    override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
        return localizedConfigContext.createConfigurationContext(overrideConfiguration)
    }
}

fun createLocalizedContext(base: Context, language: AppLanguage): Context {
    val configContext = GawayaLocaleHelper.createConfigContext(base, language)
    return LocalizedContextWrapper(base, configContext)
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.AR }

/**
 * Provides localized Context, Configuration, Resources & LayoutDirection while explicitly
 * keeping the hosting ComponentActivity as ActivityResultRegistryOwner and
 * OnBackPressedDispatcherOwner.
 */
@Composable
fun ProvideLocalizedActivity(
    activity: ComponentActivity,
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val localizedContext = remember(activity, language) {
        createLocalizedContext(activity, language)
    }
    val localizedConfig = remember(localizedContext) {
        Configuration(localizedContext.resources.configuration)
    }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(
        LocalAppLanguage provides language,
        LocalContext provides localizedContext,
        LocalConfiguration provides localizedConfig,
        LocalResources provides localizedContext.resources,
        LocalLayoutDirection provides layoutDirection,
        LocalActivityResultRegistryOwner provides activity,
        LocalOnBackPressedDispatcherOwner provides activity,
        content = content
    )
}

/**
 * Re-applies localized Context, Configuration, Resources & LayoutDirection inside any
 * separate Dialog / AlertDialog / ModalBottomSheet window where ComposeViewContext resets
 * LocalContext and LocalConfiguration back to the Dialog's AndroidComposeView context.
 */
@Composable
fun ProvideLocalizedDialogContent(
    language: AppLanguage = LocalAppLanguage.current,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val activityOwner = LocalActivityResultRegistryOwner.current
    val backOwner = LocalOnBackPressedDispatcherOwner.current
    val localizedContext = remember(baseContext, language) {
        createLocalizedContext(baseContext, language)
    }
    val localizedConfig = remember(localizedContext) {
        Configuration(localizedContext.resources.configuration)
    }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val provided = buildList {
        add(LocalAppLanguage provides language)
        add(LocalContext provides localizedContext)
        add(LocalConfiguration provides localizedConfig)
        add(LocalResources provides localizedContext.resources)
        add(LocalLayoutDirection provides layoutDirection)
        if (activityOwner != null) add(LocalActivityResultRegistryOwner provides activityOwner)
        if (backOwner != null) add(LocalOnBackPressedDispatcherOwner provides backOwner)
    }
    CompositionLocalProvider(*provided.toTypedArray(), content = content)
}

fun formatRelativeTime(context: Context, timestamp: Long, now: Long = System.currentTimeMillis()): String {
    val diff = (now - timestamp).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    return when {
        minutes < 1 -> context.getString(R.string.time_now)
        minutes < 60 -> context.getString(R.string.time_minutes, minutes.toInt())
        hours < 24 -> context.getString(R.string.time_hours, hours.toInt())
        days == 1L -> context.getString(R.string.time_yesterday)
        days < 7 -> context.getString(R.string.time_days, days.toInt())
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault()).format(Date(timestamp))
    }
}

fun formatDateTime(timestamp: Long): String {
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault())
        .format(Date(timestamp))
}

fun formatBytes(bytes: Long, isArabic: Boolean): String {
    val unitsAr = arrayOf("بايت", "ك.ب", "م.ب", "ج.ب")
    val unitsEn = arrayOf("B", "KB", "MB", "GB")
    val units = if (isArabic) unitsAr else unitsEn
    if (bytes <= 0L) return "0 ${units[0]}"
    var value = bytes.toDouble()
    var idx = 0
    while (value >= 1024.0 && idx < units.lastIndex) {
        value /= 1024.0
        idx++
    }
    return if (idx == 0) "${value.toInt()} ${units[idx]}"
    else String.format(Locale.US, "%.1f %s", value, units[idx])
}

@Composable
fun ItemType.labelRes(): Int = when (this) {
    ItemType.NOTE -> R.string.type_note
    ItemType.LINK -> R.string.type_link
    ItemType.IMAGE -> R.string.type_image
    ItemType.VIDEO -> R.string.type_video
    ItemType.FILE -> R.string.type_file
}

fun Context.itemTypeLabel(type: ItemType): String = when (type) {
    ItemType.NOTE -> getString(R.string.type_note)
    ItemType.LINK -> getString(R.string.type_link)
    ItemType.IMAGE -> getString(R.string.type_image)
    ItemType.VIDEO -> getString(R.string.type_video)
    ItemType.FILE -> getString(R.string.type_file)
}

fun dateBucketFor(timestamp: Long, now: Long = System.currentTimeMillis()): DateBucket {
    val startOfToday = Calendar.getInstance().apply {
        timeInMillis = now
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val startOfYesterday = startOfToday - 86_400_000L
    val startOfWeek = startOfToday - (6L * 86_400_000L)
    return when {
        timestamp >= startOfToday -> DateBucket.TODAY
        timestamp >= startOfYesterday -> DateBucket.YESTERDAY
        timestamp >= startOfWeek -> DateBucket.LAST_WEEK
        else -> DateBucket.OLDER
    }
}

@Composable
fun DateBucket.labelRes(): Int = when (this) {
    DateBucket.PINNED -> R.string.section_pinned
    DateBucket.TODAY -> R.string.date_today
    DateBucket.YESTERDAY -> R.string.date_yesterday
    DateBucket.LAST_WEEK -> R.string.date_last_week
    DateBucket.OLDER -> R.string.date_older
}

fun SortOrder.labelRes(): Int = when (this) {
    SortOrder.NEWEST -> R.string.sort_newest
    SortOrder.OLDEST -> R.string.sort_oldest
    SortOrder.TITLE -> R.string.sort_title_az
}

@Composable
fun MatchSource.labelRes(): Int = when (this) {
    MatchSource.TITLE -> R.string.match_title
    MatchSource.CONTENT -> R.string.match_content
    MatchSource.IMAGE_OCR -> R.string.match_image_ocr
    MatchSource.LINK -> R.string.match_link
    MatchSource.FILE -> R.string.match_file
    MatchSource.TAGS -> R.string.match_tags
}

@Composable
fun LinkKind.labelRes(): Int = when (this) {
    LinkKind.YOUTUBE -> R.string.link_kind_youtube
    LinkKind.INSTAGRAM -> R.string.link_kind_instagram
    LinkKind.PDF -> R.string.link_kind_pdf
    LinkKind.WEBSITE -> R.string.link_kind_website
}

/**
 * Highlights Arabic-normalized query words inside original text while keeping original diacritics/spelling intact.
 */
fun highlightQueryText(
    text: String,
    query: String,
    highlightBg: Color,
    highlightFg: Color
): AnnotatedString {
    val normQuery = ArabicNormalizer.normalize(query)
    if (normQuery.isEmpty() || text.isEmpty()) return AnnotatedString(text)
    val tokens = normQuery.split(' ').filter { it.isNotEmpty() }.distinct()
    if (tokens.isEmpty()) return AnnotatedString(text)

    // Map each normalized char index back to its original character range in `text`.
    val normBuilder = StringBuilder(text.length)
    val origIndices = ArrayList<Int>(text.length)
    var lastWasSpace = true
    text.forEachIndexed { idx, ch ->
        val normCh = ArabicNormalizer.normalize(ch.toString())
        if (normCh.isEmpty()) {
            // Diacritic/tatweel or collapsed whitespace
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
    val ranges = mutableListOf<IntRange>()
    for (token in tokens) {
        var searchFrom = 0
        while (searchFrom < normText.length) {
            val found = normText.indexOf(token, startIndex = searchFrom)
            if (found < 0) break
            val origStart = origIndices.getOrNull(found) ?: break
            val origEndIdx = (found + token.length - 1).coerceAtMost(origIndices.lastIndex)
            val origEnd = (origIndices[origEndIdx] + 1).coerceAtMost(text.length)
            ranges.add(origStart until origEnd)
            searchFrom = found + token.length
        }
    }
    if (ranges.isEmpty()) return AnnotatedString(text)

    return buildAnnotatedString {
        append(text)
        ranges.forEach { r ->
            addStyle(
                style = SpanStyle(
                    background = highlightBg,
                    color = highlightFg,
                    fontWeight = FontWeight.SemiBold
                ),
                start = r.first,
                end = r.last + 1
            )
        }
    }
}

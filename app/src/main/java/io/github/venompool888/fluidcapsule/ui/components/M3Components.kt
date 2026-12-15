package io.github.venompool888.fluidcapsule.ui.components

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.venompool888.fluidcapsule.R
import io.github.venompool888.fluidcapsule.rules.RulePack
import io.github.venompool888.fluidcapsule.rules.RuleRuntime
import io.github.venompool888.fluidcapsule.settings.AppLocaleBucket
import io.github.venompool888.fluidcapsule.settings.AppRule
import io.github.venompool888.fluidcapsule.settings.activeLocale
import io.github.venompool888.fluidcapsule.settings.appLocaleBucket
import io.github.venompool888.fluidcapsule.settings.pickRussianPlural
import io.github.venompool888.fluidcapsule.ui.state.RuleSandboxEvaluator
import io.github.venompool888.fluidcapsule.ui.state.SandboxResult
import io.github.venompool888.fluidcapsule.ui.motion.Motion
import io.github.venompool888.fluidcapsule.ui.motion.RollingNumberText
import io.github.venompool888.fluidcapsule.ui.motion.performTickHaptic
import io.github.venompool888.fluidcapsule.ui.motion.pressScale
import io.github.venompool888.fluidcapsule.ui.motion.rememberReducedMotion
import io.github.venompool888.fluidcapsule.ui.theme.FluidTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class StatusTone {
    PRIMARY,
    SECONDARY,
    TERTIARY,
    SUCCESS,
    WARNING,
    ERROR,
    NEUTRAL,
}

@Immutable
data class RuleChipSpec(
    val label: String,
    val highlighted: Boolean = false,
    val warning: Boolean = false,
)

internal const val DEFAULT_APP_ICON_BITMAP_SIZE_PX = 160

@Immutable
internal data class CachedAppIcon(
    val bitmap: ImageBitmap,
    val isAdaptive: Boolean,
)

internal sealed interface AppIconCacheEntry {
    data class Found(val icon: CachedAppIcon) : AppIconCacheEntry
    data object Missing : AppIconCacheEntry
}

internal fun resolveAppIconBitmapDimensions(
    intrinsicWidth: Int,
    intrinsicHeight: Int,
    targetSizePx: Int = DEFAULT_APP_ICON_BITMAP_SIZE_PX,
): Pair<Int, Int> {
    val safeTarget = targetSizePx.coerceIn(64, 256)
    if (intrinsicWidth <= 0 || intrinsicHeight <= 0 || intrinsicWidth == intrinsicHeight) {
        return safeTarget to safeTarget
    }
    return if (intrinsicWidth > intrinsicHeight) {
        val scaledHeight = (safeTarget * intrinsicHeight.toFloat() / intrinsicWidth)
            .roundToInt()
            .coerceAtLeast(1)
        safeTarget to scaledHeight
    } else {
        val scaledWidth = (safeTarget * intrinsicWidth.toFloat() / intrinsicHeight)
            .roundToInt()
            .coerceAtLeast(1)
        scaledWidth to safeTarget
    }
}

internal object AppIconCache {
    private const val MAX_ENTRIES = 128

    private val cache = object : LinkedHashMap<String, AppIconCacheEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AppIconCacheEntry>?): Boolean =
            size > MAX_ENTRIES
    }

    fun key(packageName: String, targetSizePx: Int): String = "$packageName@${targetSizePx.coerceIn(64, 256)}"

    fun getEntry(packageName: String, targetSizePx: Int = DEFAULT_APP_ICON_BITMAP_SIZE_PX): AppIconCacheEntry? =
        synchronized(cache) { cache[key(packageName, targetSizePx)] }

    fun get(packageName: String, targetSizePx: Int = DEFAULT_APP_ICON_BITMAP_SIZE_PX): CachedAppIcon? =
        (getEntry(packageName, targetSizePx) as? AppIconCacheEntry.Found)?.icon

    fun put(packageName: String, icon: CachedAppIcon, targetSizePx: Int = DEFAULT_APP_ICON_BITMAP_SIZE_PX) {
        synchronized(cache) { cache[key(packageName, targetSizePx)] = AppIconCacheEntry.Found(icon) }
    }

    fun putMissing(packageName: String, targetSizePx: Int = DEFAULT_APP_ICON_BITMAP_SIZE_PX) {
        synchronized(cache) { cache[key(packageName, targetSizePx)] = AppIconCacheEntry.Missing }
    }

    internal fun clearForTest() {
        synchronized(cache) { cache.clear() }
    }
}

object RelativeTimeFormatter {
    fun format(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        emptyLabel: String? = null,
        locale: Locale = Locale.ENGLISH,
    ): String {
        val bucket = locale.appLocaleBucket()
        val resolvedEmpty = emptyLabel ?: when (bucket) {
            AppLocaleBucket.ZH -> "尚无记录"
            AppLocaleBucket.RU -> "Нет данных"
            AppLocaleBucket.EN -> "No records"
        }
        if (timestampMillis <= 0L) return resolvedEmpty
        val elapsedMillis = (nowMillis - timestampMillis).coerceAtLeast(0L)
        val minutes = elapsedMillis / 60_000L
        return when {
            minutes == 0L -> when (bucket) {
                AppLocaleBucket.ZH -> "刚刚"
                AppLocaleBucket.RU -> "Только что"
                AppLocaleBucket.EN -> "Just now"
            }
            minutes < 60L -> when (bucket) {
                AppLocaleBucket.ZH -> "$minutes 分钟前"
                AppLocaleBucket.RU -> "$minutes ${pickRussianPlural(minutes, "минуту", "минуты", "минут")} назад"
                AppLocaleBucket.EN -> "${minutes}m ago"
            }
            minutes < 1_440L -> {
                val hours = minutes / 60L
                when (bucket) {
                    AppLocaleBucket.ZH -> "$hours 小时前"
                    AppLocaleBucket.RU -> "$hours ${pickRussianPlural(hours, "час", "часа", "часов")} назад"
                    AppLocaleBucket.EN -> "${hours}h ago"
                }
            }
            minutes < 7 * 1_440L -> {
                val days = minutes / 1_440L
                when (bucket) {
                    AppLocaleBucket.ZH -> "$days 天前"
                    AppLocaleBucket.RU -> "$days ${pickRussianPlural(days, "день", "дня", "дней")} назад"
                    AppLocaleBucket.EN -> "${days}d ago"
                }
            }
            else -> {
                val pattern = when (bucket) {
                    AppLocaleBucket.ZH -> "M月d日 HH:mm"
                    AppLocaleBucket.RU -> "d MMM, HH:mm"
                    AppLocaleBucket.EN -> "MMM d, HH:mm"
                }
                SimpleDateFormat(pattern, locale).format(Date(timestampMillis))
            }
        }
    }
}

fun summarizeRuleChips(
    rule: AppRule,
    otpOnly: Boolean,
    locale: Locale = Locale.ENGLISH,
): List<RuleChipSpec> {
    val bucket = locale.appLocaleBucket()
    val chips = mutableListOf<RuleChipSpec>()
    chips += RuleChipSpec(
        label = if (rule.ttlMinutes == 0) {
            when (bucket) {
                AppLocaleBucket.ZH -> "跟随全局时长"
                AppLocaleBucket.RU -> "Как в общих"
                AppLocaleBucket.EN -> "Follow global"
            }
        } else {
            when (bucket) {
                AppLocaleBucket.ZH -> "胶囊 ${rule.ttlMinutes} 分钟"
                AppLocaleBucket.RU -> "Капсула ${rule.ttlMinutes} мин"
                AppLocaleBucket.EN -> "${rule.ttlMinutes} min capsule"
            }
        },
        highlighted = rule.ttlMinutes > 0,
    )
    val priorityLabel = when (bucket) {
        AppLocaleBucket.ZH -> when (rule.priority.coerceIn(-1, 1)) {
            -1 -> "低优先级"
            1 -> "高优先级"
            else -> "普通优先级"
        }
        AppLocaleBucket.RU -> when (rule.priority.coerceIn(-1, 1)) {
            -1 -> "Низкий приоритет"
            1 -> "Высокий приоритет"
            else -> "Обычный приоритет"
        }
        AppLocaleBucket.EN -> when (rule.priority.coerceIn(-1, 1)) {
            -1 -> "Low priority"
            1 -> "High priority"
            else -> "Normal priority"
        }
    }
    chips += RuleChipSpec(
        label = priorityLabel,
        highlighted = rule.priority != 0,
    )
    if (otpOnly) {
        chips += RuleChipSpec(
            label = when (bucket) {
                AppLocaleBucket.ZH -> "仅识别验证码"
                AppLocaleBucket.RU -> "Только коды"
                AppLocaleBucket.EN -> "OTP only"
            },
            highlighted = true,
        )
    }
    when (rule.contentMode) {
        AppRule.CONTENT_SHOW -> chips += RuleChipSpec(
            label = when (bucket) {
                AppLocaleBucket.ZH -> "始终显示正文"
                AppLocaleBucket.RU -> "Всегда показывать"
                AppLocaleBucket.EN -> "Always show"
            },
            highlighted = true,
        )
        AppRule.CONTENT_HIDE -> chips += RuleChipSpec(
            label = when (bucket) {
                AppLocaleBucket.ZH -> "始终隐藏正文"
                AppLocaleBucket.RU -> "Всегда скрывать"
                AppLocaleBucket.EN -> "Always hide"
            },
            highlighted = true,
        )
    }
    if (rule.maxBodyChars != AppRule.DEFAULT_MAX_BODY_CHARS) {
        chips += RuleChipSpec(
            label = when (bucket) {
                AppLocaleBucket.ZH -> "上限 ${rule.maxBodyChars} 字"
                AppLocaleBucket.RU -> "Лимит ${rule.maxBodyChars} симв."
                AppLocaleBucket.EN -> "Max ${rule.maxBodyChars} chars"
            },
            highlighted = true,
        )
    }
    val includeCount = AppRule.keywordList(rule.includeKeywords).size
    val excludeCount = AppRule.keywordList(rule.excludeKeywords).size
    if (includeCount > 0 || excludeCount > 0) {
        val label = when (bucket) {
            AppLocaleBucket.ZH -> when {
                includeCount > 0 && excludeCount > 0 -> "关键词 含$includeCount/排$excludeCount"
                includeCount > 0 -> "包含关键词 $includeCount"
                else -> "排除关键词 $excludeCount"
            }
            AppLocaleBucket.RU -> when {
                includeCount > 0 && excludeCount > 0 -> "Слова +$includeCount/-$excludeCount"
                includeCount > 0 -> "Включ. $includeCount"
                else -> "Искл. $excludeCount"
            }
            AppLocaleBucket.EN -> when {
                includeCount > 0 && excludeCount > 0 -> "Keywords +$includeCount/-$excludeCount"
                includeCount > 0 -> "Include $includeCount"
                else -> "Exclude $excludeCount"
            }
        }
        chips += RuleChipSpec(label = label, highlighted = true)
    }
    if (!rule.recordHistory) {
        chips += RuleChipSpec(
            label = when (bucket) {
                AppLocaleBucket.ZH -> "不记历史"
                AppLocaleBucket.RU -> "Без истории"
                AppLocaleBucket.EN -> "No history"
            },
            warning = true,
        )
    }
    return chips
}

fun summarizeRuleInline(
    rule: AppRule,
    otpOnly: Boolean,
    locale: Locale = Locale.ENGLISH,
): String {
    val bucket = locale.appLocaleBucket()
    val parts = buildList {
        if (otpOnly) {
            add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "仅识别验证码"
                    AppLocaleBucket.RU -> "Только коды"
                    AppLocaleBucket.EN -> "OTP only"
                },
            )
        }
        if (rule.ttlMinutes > 0) {
            add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "${rule.ttlMinutes} 分钟"
                    AppLocaleBucket.RU -> "${rule.ttlMinutes} мин"
                    AppLocaleBucket.EN -> "${rule.ttlMinutes} min"
                },
            )
        }
        when (rule.priority.coerceIn(-1, 1)) {
            1 -> add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "高优先级"
                    AppLocaleBucket.RU -> "Высокий"
                    AppLocaleBucket.EN -> "High priority"
                },
            )
            -1 -> add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "低优先级"
                    AppLocaleBucket.RU -> "Низкий"
                    AppLocaleBucket.EN -> "Low priority"
                },
            )
        }
        when (rule.contentMode) {
            AppRule.CONTENT_SHOW -> add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "始终显示正文"
                    AppLocaleBucket.RU -> "Показывать"
                    AppLocaleBucket.EN -> "Always show"
                },
            )
            AppRule.CONTENT_HIDE -> add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "始终隐藏正文"
                    AppLocaleBucket.RU -> "Скрывать"
                    AppLocaleBucket.EN -> "Always hide"
                },
            )
        }
        if (rule.maxBodyChars != AppRule.DEFAULT_MAX_BODY_CHARS) {
            add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "上限 ${rule.maxBodyChars} 字"
                    AppLocaleBucket.RU -> "До ${rule.maxBodyChars} симв."
                    AppLocaleBucket.EN -> "Max ${rule.maxBodyChars}"
                },
            )
        }
        val includeCount = AppRule.keywordList(rule.includeKeywords).size
        val excludeCount = AppRule.keywordList(rule.excludeKeywords).size
        when {
            includeCount > 0 && excludeCount > 0 -> add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "关键词 含$includeCount/排$excludeCount"
                    AppLocaleBucket.RU -> "Слова +$includeCount/-$excludeCount"
                    AppLocaleBucket.EN -> "+$includeCount/-$excludeCount words"
                },
            )
            includeCount > 0 -> add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "含词 $includeCount"
                    AppLocaleBucket.RU -> "+$includeCount сл."
                    AppLocaleBucket.EN -> "+$includeCount words"
                },
            )
            excludeCount > 0 -> add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "排词 $excludeCount"
                    AppLocaleBucket.RU -> "-$excludeCount сл."
                    AppLocaleBucket.EN -> "-$excludeCount words"
                },
            )
        }
        if (!rule.recordHistory) {
            add(
                when (bucket) {
                    AppLocaleBucket.ZH -> "不记历史"
                    AppLocaleBucket.RU -> "Без истории"
                    AppLocaleBucket.EN -> "No history"
                },
            )
        }
    }
    return if (parts.isEmpty()) {
        when (bucket) {
            AppLocaleBucket.ZH -> "默认规则 · 点击配置"
            AppLocaleBucket.RU -> "По умолчанию · Настроить"
            AppLocaleBucket.EN -> "Default rules · Tap to tune"
        }
    } else {
        parts.joinToString(" · ")
    }
}

@Composable
fun SectionLabel(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
fun TonalSectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    shape: Shape = RoundedCornerShape(22.dp),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    border: BorderStroke? = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.40f),
    ),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = containerColor,
        border = border,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content,
        )
    }
}

@Composable
fun AppIconBadge(
    packageName: String,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    cornerRadius: Dp = 14.dp,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetPx = remember(size, density) {
        with(density) { size.roundToPx() }.coerceIn(64, 256)
    }
    var cachedEntry by remember(packageName, targetPx) {
        mutableStateOf(
            if (packageName.isBlank()) AppIconCacheEntry.Missing else AppIconCache.getEntry(packageName, targetPx),
        )
    }

    LaunchedEffect(packageName, targetPx) {
        if (cachedEntry == null && packageName.isNotBlank()) {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val drawable = context.packageManager.getApplicationIcon(packageName)
                    val isAdaptive = drawable is AdaptiveIconDrawable
                    val (width, height) = if (isAdaptive) {
                        targetPx to targetPx
                    } else {
                        resolveAppIconBitmapDimensions(
                            intrinsicWidth = drawable.intrinsicWidth,
                            intrinsicHeight = drawable.intrinsicHeight,
                            targetSizePx = targetPx,
                        )
                    }
                    CachedAppIcon(
                        bitmap = drawable.toBitmap(width = width, height = height).asImageBitmap(),
                        isAdaptive = isAdaptive,
                    )
                }.getOrNull()
            }
            if (loaded != null) {
                AppIconCache.put(packageName, loaded, targetPx)
                cachedEntry = AppIconCacheEntry.Found(loaded)
            } else {
                AppIconCache.putMissing(packageName, targetPx)
                cachedEntry = AppIconCacheEntry.Missing
            }
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val initial = label.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: packageName.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: "?"
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier.clearAndSetSemantics {}
    }

    when (val entry = cachedEntry) {
        is AppIconCacheEntry.Found -> {
            Box(
                modifier = modifier.size(size),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = entry.icon.bitmap,
                    contentDescription = contentDescription,
                    contentScale = ContentScale.Fit,
                    modifier = if (entry.icon.isAdaptive) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier
                            .fillMaxSize()
                            .clip(shape)
                    },
                )
            }
        }
        null -> {
            Box(
                modifier = modifier
                    .size(size)
                    .then(semanticsModifier),
            )
        }
        AppIconCacheEntry.Missing -> {
            Surface(
                modifier = modifier.size(size),
                shape = shape,
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(semanticsModifier),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initial,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

/**
 * Splits a formatted plural/template string around its trailing integer argument so
 * [RollingNumberText] can animate the number. Supports both ASCII and non-Latin Unicode
 * decimal numerals (e.g. Arabic-Indic, Persian, Devanagari) as well as negative signs.
 */
fun splitFormattedAroundNumber(formatted: String, number: Long): Pair<String, String> {
    val asciiToken = number.toString()
    val directIndex = formatted.lastIndexOf(asciiToken)
    if (directIndex >= 0) {
        return formatted.substring(0, directIndex) to formatted.substring(directIndex + asciiToken.length)
    }

    // Fallback for locales that render non-Latin decimal digits (e.g., Arabic-Indic ٣, Devanagari ३).
    val normalizedChars = CharArray(formatted.length) { idx ->
        val ch = formatted[idx]
        val digit = Character.digit(ch, 10)
        when {
            digit in 0..9 -> ('0'.code + digit).toChar()
            ch == '\u2212' -> '-' // Unicode minus sign
            else -> ch
        }
    }
    val normalized = String(normalizedChars)
    val unicodeIndex = normalized.lastIndexOf(asciiToken)
    if (unicodeIndex >= 0) {
        return formatted.substring(0, unicodeIndex) to formatted.substring(unicodeIndex + asciiToken.length)
    }
    return "" to formatted
}

@Composable
fun RollingStatusBadge(
    number: Int,
    prefix: String = "",
    suffix: String = "",
    tone: StatusTone = StatusTone.SECONDARY,
    modifier: Modifier = Modifier,
    leadingDot: Boolean = false,
) {
    RollingStatusBadge(
        number = number.toLong(),
        prefix = prefix,
        suffix = suffix,
        tone = tone,
        modifier = modifier,
        leadingDot = leadingDot,
    )
}

@Composable
fun RollingStatusBadge(
    number: Long,
    prefix: String = "",
    suffix: String = "",
    tone: StatusTone = StatusTone.SECONDARY,
    modifier: Modifier = Modifier,
    leadingDot: Boolean = false,
) {
    val (container, content) = resolveStatusToneColors(tone)
    StatusBadgeSurface(
        containerColor = container,
        contentColor = content,
        modifier = modifier,
        leadingDot = leadingDot,
    ) {
        RollingNumberText(
            number = number,
            prefix = prefix,
            suffix = suffix,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun resolveStatusToneColors(tone: StatusTone): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val semantic = FluidTheme.semanticColors
    return when (tone) {
        StatusTone.PRIMARY -> scheme.primaryContainer to scheme.onPrimaryContainer
        StatusTone.SECONDARY -> scheme.secondaryContainer to scheme.onSecondaryContainer
        StatusTone.TERTIARY -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        StatusTone.SUCCESS -> semantic.successContainer to semantic.onSuccessContainer
        StatusTone.WARNING -> semantic.warningContainer to semantic.onWarningContainer
        StatusTone.ERROR -> scheme.errorContainer to scheme.onErrorContainer
        StatusTone.NEUTRAL -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
}

@Composable
fun StatusBadge(
    text: String,
    tone: StatusTone = StatusTone.SECONDARY,
    modifier: Modifier = Modifier,
    leadingDot: Boolean = false,
) {
    val (container, content) = resolveStatusToneColors(tone)
    StatusBadge(
        text = text,
        containerColor = container,
        contentColor = content,
        modifier = modifier,
        leadingDot = leadingDot,
    )
}

@Composable
fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leadingDot: Boolean = false,
) {
    StatusBadgeSurface(
        containerColor = containerColor,
        contentColor = contentColor,
        modifier = modifier,
        leadingDot = leadingDot,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StatusBadgeSurface(
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leadingDot: Boolean = false,
    content: @Composable () -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val colorSpec = Motion.colorSpec(reducedMotion)
    val animatedContainerColor by animateColorAsState(
        targetValue = containerColor,
        animationSpec = colorSpec,
        label = "badge_container_color",
    )
    val animatedContentColor by animateColorAsState(
        targetValue = contentColor,
        animationSpec = colorSpec,
        label = "badge_content_color",
    )
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = animatedContainerColor,
        contentColor = animatedContentColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (leadingDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(animatedContentColor),
                )
            }
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuleSummaryChips(
    rule: AppRule,
    otpOnly: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val locale = LocalContext.current.activeLocale()
    val chips = remember(rule, otpOnly, locale) { summarizeRuleChips(rule, otpOnly, locale) }
    val semantic = FluidTheme.semanticColors
    val scheme = MaterialTheme.colorScheme
    val clickModifier = if (onClick != null) {
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    } else {
        Modifier
    }

    FlowRow(
        modifier = modifier.then(clickModifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        chips.forEach { chip ->
            val containerColor = when {
                chip.warning -> semantic.warningContainer
                chip.highlighted -> scheme.primaryContainer
                else -> scheme.surfaceContainerLowest
            }
            val contentColor = when {
                chip.warning -> semantic.onWarningContainer
                chip.highlighted -> scheme.onPrimaryContainer
                else -> scheme.onSurfaceVariant
            }
            Surface(
                shape = CircleShape,
                color = containerColor,
                contentColor = contentColor,
            ) {
                Text(
                    text = chip.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (chip.highlighted || chip.warning) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Medium
                    },
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    switchContentDescription: String? = null,
) {
    val view = LocalView.current
    val rowInteraction = remember { MutableInteractionSource() }
    val onToggle: (Boolean) -> Unit = { newValue ->
        view.performTickHaptic()
        onCheckedChange(newValue)
    }
    val semanticsModifier = if (switchContentDescription != null) {
        Modifier.semantics(mergeDescendants = true) {
            contentDescription = switchContentDescription
        }
    } else {
        Modifier.semantics(mergeDescendants = true) {}
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .pressScale(rowInteraction, enabled = enabled)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = rowInteraction,
                indication = LocalIndication.current,
                onValueChange = onToggle,
            )
            .then(semanticsModifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
fun ConfirmAlertDialog(
    title: String,
    message: String,
    confirmLabel: String,
    dismissLabel: String? = null,
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val resolvedDismissLabel = dismissLabel ?: stringResource(R.string.common_cancel)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (isDestructive) {
                    ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    )
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) {
                Text(text = confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = resolvedDismissLabel)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuleSandboxCard(
    rule: AppRule,
    otpOnly: Boolean,
    sampleText: String,
    onSampleTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    rulePack: RulePack? = null,
) {
    val context = LocalContext.current
    val locale = context.activeLocale()
    val loadedRulePack by produceState(initialValue = rulePack ?: RulePack.EMPTY, context, rulePack) {
        value = rulePack ?: withContext(Dispatchers.IO) {
            runCatching { RuleRuntime.current(context) }.getOrDefault(RulePack.EMPTY)
        }
    }
    val activeRulePack = rulePack ?: loadedRulePack
    val evaluation = remember(sampleText, rule, otpOnly, activeRulePack, locale) {
        RuleSandboxEvaluator.evaluate(
            sampleText = sampleText,
            rule = rule,
            otpOnly = otpOnly,
            rulePack = activeRulePack,
            locale = locale,
        )
    }
    val semantic = FluidTheme.semanticColors
    val scheme = MaterialTheme.colorScheme
    val view = LocalView.current
    val reducedMotion = rememberReducedMotion()
    val (resultBg, resultFg) = when (evaluation) {
        is SandboxResult.MatchedOtp -> semantic.successContainer to semantic.onSuccessContainer
        is SandboxResult.MatchedVerificationLink -> scheme.primaryContainer to scheme.onPrimaryContainer
        is SandboxResult.MatchedWhitelist -> scheme.primaryContainer to scheme.onPrimaryContainer
        is SandboxResult.BlockedByExcludeKeyword -> scheme.errorContainer to scheme.onErrorContainer
        is SandboxResult.BlockedByIncludeKeyword -> semantic.warningContainer to semantic.onWarningContainer
        is SandboxResult.SkippedNotOtp,
        is SandboxResult.EmptyInput,
        -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
    val colorSpec = Motion.colorSpec(reducedMotion)
    val animatedResultBg by animateColorAsState(
        targetValue = resultBg,
        animationSpec = colorSpec,
        label = "sandbox_result_bg",
    )
    val animatedResultFg by animateColorAsState(
        targetValue = resultFg,
        animationSpec = colorSpec,
        label = "sandbox_result_fg",
    )

    TonalSectionCard(
        modifier = modifier,
        containerColor = scheme.surfaceContainer,
    ) {
        Text(
            text = stringResource(R.string.sandbox_title),
            style = MaterialTheme.typography.titleSmall,
            color = scheme.primary,
        )
        Text(
            text = stringResource(R.string.sandbox_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
        )
        OutlinedTextField(
            value = sampleText,
            onValueChange = onSampleTextChange,
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
            maxLines = 4,
            placeholder = { Text(stringResource(R.string.sandbox_input_hint)) },
            trailingIcon = {
                if (sampleText.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            view.performTickHaptic()
                            onSampleTextChange("")
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = stringResource(R.string.sandbox_clear_desc),
                        )
                    }
                }
            },
            shape = RoundedCornerShape(16.dp),
        )
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RuleSandboxEvaluator.defaultSamples(locale).forEach { (label, text) ->
                AssistChip(
                    onClick = {
                        view.performTickHaptic()
                        onSampleTextChange(text)
                    },
                    label = { Text(text = stringResource(R.string.sandbox_sample_prefix, label)) },
                )
            }
        }
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            shape = RoundedCornerShape(14.dp),
            color = animatedResultBg,
            contentColor = animatedResultFg,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = evaluation.message,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (evaluation is SandboxResult.MatchedWhitelist && evaluation.truncated) {
                    Text(
                        text = stringResource(R.string.sandbox_preview_truncated, evaluation.previewText),
                        style = MaterialTheme.typography.bodySmall,
                        color = animatedResultFg.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

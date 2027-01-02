package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

@Immutable
public data class PosTechnicalDetailEntry(
    public val label: String,
    public val value: String,
    public val monospace: Boolean = true,
)

@Composable
private fun defaultTechnicalCloseLabel(): String = when (LocalAppLanguage.current) {
    AppLanguage.ARABIC -> "إغلاق"
    AppLanguage.ENGLISH -> "Close"
}

@Composable
private fun defaultTechnicalCopyLabel(): String = when (LocalAppLanguage.current) {
    AppLanguage.ARABIC -> "نسخ"
    AppLanguage.ENGLISH -> "Copy"
}

@Composable
private fun defaultTechnicalCopiedLabel(): String = when (LocalAppLanguage.current) {
    AppLanguage.ARABIC -> "تم النسخ"
    AppLanguage.ENGLISH -> "Copied"
}

/**
 * Quiet, accessible info-icon trigger that keeps technical IDs, hashes, UUIDs, and audit references
 * out of everyday cashier/manager surfaces while keeping them 1-tap inspectable and copyable.
 *
 * Renders nothing when there are no displayable entries and [extraContent] is null.
 */
@Composable
public fun PosInfoDetailsButton(
    title: String,
    entries: List<PosTechnicalDetailEntry>,
    subtitle: String? = null,
    closeLabel: String = defaultTechnicalCloseLabel(),
    copyLabel: String = defaultTechnicalCopyLabel(),
    copiedLabel: String = defaultTechnicalCopiedLabel(),
    modifier: Modifier = Modifier,
    testTag: String? = null,
    contentDescription: String? = null,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val visibleEntries = remember(entries) { entries.filter { it.value.isNotBlank() } }
    if (visibleEntries.isEmpty() && extraContent == null) return

    val tokens = LocalUkkeraTokens.current
    var dialogOpen by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val resolvedDescription = contentDescription?.takeIf { it.isNotBlank() } ?: title

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .size(48.dp)
            .touchTarget()
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = resolvedDescription,
                onClick = { dialogOpen = true },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    when {
                        pressed -> tokens.surface.hover
                        hovered -> tokens.surface.sunken
                        else -> Color.Transparent
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            PosIcon(
                glyph = Glyph.INFO,
                description = resolvedDescription,
                tint = if (hovered || pressed) tokens.text.secondary else tokens.text.muted,
                size = 18.dp,
            )
        }
    }

    if (dialogOpen) {
        PosTechnicalDetailsDialog(
            title = title,
            entries = visibleEntries,
            onDismissRequest = { dialogOpen = false },
            subtitle = subtitle,
            closeLabel = closeLabel,
            copyLabel = copyLabel,
            copiedLabel = copiedLabel,
            extraContent = extraContent,
        )
    }
}

/**
 * Centered technical-details modal presenting LTR-isolated monospace identifiers with copy actions
 * and optional supplementary technical content.
 */
@Suppress("DEPRECATION")
@Composable
public fun PosTechnicalDetailsDialog(
    title: String,
    entries: List<PosTechnicalDetailEntry>,
    onDismissRequest: () -> Unit,
    subtitle: String? = null,
    closeLabel: String = defaultTechnicalCloseLabel(),
    copyLabel: String = defaultTechnicalCopyLabel(),
    copiedLabel: String = defaultTechnicalCopiedLabel(),
    extraContent: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val tokens = LocalUkkeraTokens.current
    val clipboardManager = LocalClipboardManager.current
    var copiedIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(copiedIndex) {
        if (copiedIndex != null) {
            delay(1_800L)
            copiedIndex = null
        }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(min = 280.dp, max = 460.dp)
                .fillMaxWidth()
                .heightIn(max = 640.dp),
            color = tokens.surface.raised,
            contentColor = tokens.text.primary,
            shape = RoundedCornerShape(tokens.radius.xxl),
            border = BorderStroke(1.dp, tokens.border.default),
            shadowElevation = 6.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.spacing.space5, vertical = tokens.spacing.space4),
                    horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(tokens.surface.sunken),
                        contentAlignment = Alignment.Center,
                    ) {
                        PosIcon(
                            glyph = Glyph.INFO,
                            tint = tokens.text.muted,
                            size = 16.dp,
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.text.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { heading() },
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.text.secondary,
                            )
                        }
                    }
                }

                HorizontalDivider(color = tokens.border.subtle)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = tokens.spacing.space5, vertical = tokens.spacing.space4),
                    verticalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
                ) {
                    if (entries.isNotEmpty()) {
                        SelectionContainer {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                            ) {
                                entries.forEachIndexed { index, entry ->
                                    TechnicalDetailRow(
                                        entry = entry,
                                        copied = copiedIndex == index,
                                        copyLabel = copyLabel,
                                        copiedLabel = copiedLabel,
                                        onCopy = {
                                            clipboardManager.setText(AnnotatedString(entry.value))
                                            copiedIndex = index
                                        },
                                    )
                                }
                            }
                        }
                    }

                    if (extraContent != null) {
                        if (entries.isNotEmpty()) {
                            HorizontalDivider(color = tokens.border.subtle)
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                            content = extraContent,
                        )
                    }
                }

                HorizontalDivider(color = tokens.border.subtle)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.spacing.space5, vertical = tokens.spacing.space3),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PosSecondaryButton(
                        text = closeLabel,
                        onClick = onDismissRequest,
                    )
                }
            }
        }
    }
}

@Composable
private fun TechnicalDetailRow(
    entry: PosTechnicalDetailEntry,
    copied: Boolean,
    copyLabel: String,
    copiedLabel: String,
    onCopy: () -> Unit,
) {
    val tokens = LocalUkkeraTokens.current
    val copyInteraction = remember { MutableInteractionSource() }
    val copyHovered by copyInteraction.collectIsHoveredAsState()
    val copyPressed by copyInteraction.collectIsPressedAsState()
    val displayValue = if (entry.monospace || !containsArabicScript(entry.value)) {
        "\u2066${entry.value}\u2069"
    } else {
        entry.value
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = tokens.surface.sunken,
        shape = RoundedCornerShape(tokens.radius.lg),
        border = BorderStroke(1.dp, tokens.border.subtle),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.space3, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.text.secondary,
                    modifier = Modifier.weight(1f),
                )
                DisableSelection {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(tokens.radius.md))
                            .background(
                                when {
                                    copied -> tokens.status.success.surface
                                    copyPressed -> tokens.surface.hover
                                    copyHovered -> tokens.surface.card
                                    else -> Color.Transparent
                                },
                            )
                            .clickable(
                                interactionSource = copyInteraction,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = if (copied) copiedLabel else copyLabel,
                                onClick = onCopy,
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PosIcon(
                            glyph = if (copied) Glyph.CHECK else Glyph.COPY,
                            tint = if (copied) tokens.status.success.text else tokens.text.muted,
                            size = 14.dp,
                        )
                        Text(
                            text = if (copied) copiedLabel else copyLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (copied) tokens.status.success.text else tokens.text.secondary,
                            maxLines = 1,
                        )
                    }
                }
            }
            Text(
                text = displayValue,
                style = if (entry.monospace) {
                    MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        textDirection = TextDirection.Ltr,
                    )
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = tokens.text.primary,
            )
        }
    }
}

private fun containsArabicScript(value: String): Boolean =
    containsArabicCharacters(value)

// ---------------------------------------------------------------------------
// Pure Display Title Sanitizer & Raw Technical ID Detector
// ---------------------------------------------------------------------------

private const val BIDI_OPEN_PATTERN = "[\\u2066\\u2067\\u2068]*"
private const val BIDI_CLOSE_PATTERN = "\\u2069*"
private const val ELLIPSIS_PATTERN = "(?:…|\\.{3})"
private const val RFC4122_UUID_CORE =
    "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"

private val ENCLOSED_UUID_REGEX = Regex(
    "\\s*[(\\[]\\s*$BIDI_OPEN_PATTERN#?$RFC4122_UUID_CORE$BIDI_CLOSE_PATTERN\\s*[)\\]]",
)

private val STANDALONE_UUID_REGEX = Regex(
    "(?<![0-9a-fA-F])$BIDI_OPEN_PATTERN#?$RFC4122_UUID_CORE$BIDI_CLOSE_PATTERN(?![0-9a-fA-F])",
)

private val ENCLOSED_HEX_REGEX = Regex(
    "\\s*[(\\[]\\s*$BIDI_OPEN_PATTERN(?:(#?)([0-9a-fA-F]{32}|[0-9a-fA-F]{6,12})($ELLIPSIS_PATTERN)?|($ELLIPSIS_PATTERN)([0-9a-fA-F]{6,12}))$BIDI_CLOSE_PATTERN\\s*[)\\]]",
)

private val HASH_HEX_REGEX = Regex(
    "(?<![A-Za-z0-9_-])$BIDI_OPEN_PATTERN#([0-9a-fA-F]{32}|[0-9a-fA-F]{6,12})($ELLIPSIS_PATTERN)?$BIDI_CLOSE_PATTERN(?![A-Za-z0-9_-])",
)

private val ELLIPSIS_HEX_REGEX = Regex(
    "(?<![A-Za-z0-9_-])$BIDI_OPEN_PATTERN(?:($ELLIPSIS_PATTERN)([0-9a-fA-F]{6,12})|([0-9a-fA-F]{6,12})($ELLIPSIS_PATTERN))$BIDI_CLOSE_PATTERN(?![A-Za-z0-9_-])",
)

private val COMPACT_UUID_REGEX = Regex(
    "(?<![A-Za-z0-9_-])$BIDI_OPEN_PATTERN([0-9a-fA-F]{32})$BIDI_CLOSE_PATTERN(?![A-Za-z0-9_-])",
)

// Does NOT match immediately after ASCII '-' / '_' / '/' so human codes like "SKU-550E8400" or "RCP-550E8400" stay intact.
private val TRAILING_BARE_HEX_REGEX = Regex(
    "(?:^|(?<=[\\s–—·•|:,،]))$BIDI_OPEN_PATTERN([0-9a-fA-F]{6,12})$BIDI_CLOSE_PATTERN\\s*$",
)

private val SINGLE_UPPER_ALPHA_DIGITS_REGEX = Regex("^[A-F][0-9]{5,6}$")
private val EMPTY_ENCLOSURE_REGEX = Regex("\\s*[(\\[]\\s*[\\-–—·•|:/,،]*\\s*[)\\]]")
private val EMPTY_BIDI_ISOLATE_REGEX = Regex("[\\u2066\\u2067\\u2068]+\\s*\\u2069+")
private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
private val DUPLICATE_MIDDLE_SEP_REGEX = Regex("\\s*([·•|])(?:\\s*[·•|])+\\s*")
private val LEADING_ORPHAN_SEP_REGEX = Regex("^[\\s\\-–—·•|:/,،]+")
private val TRAILING_ORPHAN_SEP_REGEX = Regex("[\\s\\-–—·•|:/,،]+$")

private fun isMixedHex(token: String): Boolean {
    var hasDigit = false
    var hasHexLetter = false
    for (ch in token) {
        when (ch) {
            in '0'..'9' -> hasDigit = true
            in 'a'..'f', in 'A'..'F' -> hasHexLetter = true
            else -> return false
        }
    }
    return hasDigit && hasHexLetter
}

private fun isTechnicalEnclosedHex(token: String, hasLeadingEllipsis: Boolean, hasTrailingEllipsis: Boolean): Boolean =
    hasLeadingEllipsis || hasTrailingEllipsis || isMixedHex(token)

private fun isTechnicalHashHex(token: String, hasTrailingEllipsis: Boolean): Boolean =
    isMixedHex(token) || (hasTrailingEllipsis && token.length >= 6)

private fun isTechnicalTrailingBareHex(token: String): Boolean {
    if (!isMixedHex(token)) return false
    if (token.length <= 7 && SINGLE_UPPER_ALPHA_DIGITS_REGEX.matches(token)) return false
    return true
}

/**
 * Returns `true` when [value] contains a raw RFC-4122 UUID, compact 32-hex UUID, `#xxxxxxxx` hex
 * identifier, ellipsis-truncated hex UUID fragment, or trailing 6–12 hex UUID suffix.
 *
 * Real human product codes (`SKU-1042`, `SKU-550E8400`, `A12345`), numeric receipt numbers
 * (`#1042`, `#100234`), barcodes (`6221000123456`), currency amounts, and Arabic/English names
 * return `false`.
 */
public fun containsRawTechnicalId(value: String): Boolean {
    if (value.isBlank()) return false
    if (STANDALONE_UUID_REGEX.containsMatchIn(value)) return true
    if (ENCLOSED_HEX_REGEX.findAll(value).any { match ->
            val leadingToken = match.groupValues[5]
            if (leadingToken.isNotEmpty()) {
                isTechnicalEnclosedHex(leadingToken, hasLeadingEllipsis = true, hasTrailingEllipsis = false)
            } else {
                isTechnicalEnclosedHex(
                    token = match.groupValues[2],
                    hasLeadingEllipsis = false,
                    hasTrailingEllipsis = match.groupValues[3].isNotEmpty(),
                )
            }
        }
    ) return true
    if (HASH_HEX_REGEX.findAll(value).any { match ->
            isTechnicalHashHex(match.groupValues[1], match.groupValues[2].isNotEmpty())
        }
    ) return true
    if (ELLIPSIS_HEX_REGEX.findAll(value).any { match ->
            val leadingToken = match.groupValues[2]
            if (leadingToken.isNotEmpty()) {
                true
            } else {
                isMixedHex(match.groupValues[3])
            }
        }
    ) return true
    if (COMPACT_UUID_REGEX.findAll(value).any { match -> isMixedHex(match.groupValues[1]) }) return true
    val trailing = TRAILING_BARE_HEX_REGEX.find(value)
    if (trailing != null && isTechnicalTrailingBareHex(trailing.groupValues[1])) return true
    return false
}

/**
 * Strips raw technical UUIDs and hex UUID prefix/tail fragments from a user-visible display title
 * while preserving genuine product names, SKU/product codes, receipt numbers, currency amounts, and
 * Arabic/English text. Returns [fallback] when the sanitized result is blank.
 */
public fun sanitizeDisplayTitle(raw: String, fallback: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return fallback
    if (!containsRawTechnicalId(trimmed)) return trimmed

    var cleaned = trimmed
    cleaned = ENCLOSED_UUID_REGEX.replace(cleaned, "")
    cleaned = STANDALONE_UUID_REGEX.replace(cleaned, "")
    cleaned = ENCLOSED_HEX_REGEX.replace(cleaned) { match ->
        val leadingToken = match.groupValues[5]
        val strip = if (leadingToken.isNotEmpty()) {
            isTechnicalEnclosedHex(leadingToken, hasLeadingEllipsis = true, hasTrailingEllipsis = false)
        } else {
            isTechnicalEnclosedHex(
                token = match.groupValues[2],
                hasLeadingEllipsis = false,
                hasTrailingEllipsis = match.groupValues[3].isNotEmpty(),
            )
        }
        if (strip) "" else match.value
    }
    cleaned = HASH_HEX_REGEX.replace(cleaned) { match ->
        if (isTechnicalHashHex(match.groupValues[1], match.groupValues[2].isNotEmpty())) "" else match.value
    }
    cleaned = ELLIPSIS_HEX_REGEX.replace(cleaned) { match ->
        val leadingToken = match.groupValues[2]
        val strip = if (leadingToken.isNotEmpty()) true else isMixedHex(match.groupValues[3])
        if (strip) "" else match.value
    }
    cleaned = COMPACT_UUID_REGEX.replace(cleaned) { match ->
        if (isMixedHex(match.groupValues[1])) "" else match.value
    }

    // Repeatedly strip trailing bare hex UUID suffixes and any separator left behind.
    while (true) {
        val stripped = cleanupSanitizedTitle(cleaned)
        val trailing = TRAILING_BARE_HEX_REGEX.find(stripped)
        if (trailing != null && isTechnicalTrailingBareHex(trailing.groupValues[1])) {
            cleaned = stripped.removeRange(trailing.range)
        } else {
            cleaned = stripped
            break
        }
    }

    return cleaned.ifBlank { fallback }
}

private fun cleanupSanitizedTitle(input: String): String {
    var result = input
    result = EMPTY_BIDI_ISOLATE_REGEX.replace(result, "")
    result = EMPTY_ENCLOSURE_REGEX.replace(result, "")
    result = DUPLICATE_MIDDLE_SEP_REGEX.replace(result, " $1 ")
    result = MULTI_SPACE_REGEX.replace(result, " ")
    result = LEADING_ORPHAN_SEP_REGEX.replace(result, "")
    result = TRAILING_ORPHAN_SEP_REGEX.replace(result, "")
    return result.trim()
}

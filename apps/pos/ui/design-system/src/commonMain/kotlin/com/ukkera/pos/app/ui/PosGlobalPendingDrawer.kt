package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

public enum class PosPendingItemKind {
    SALE_CHECKOUT,
    ORDER_ACTION,
    CASH_DRAWER,
    INVENTORY,
    CATALOG,
    STAFF,
    SETTINGS,
    FISCAL_OR_RECEIPT,
    PHYSICAL_EVIDENCE,
    OTHER,
}

public enum class PosPendingItemStatus {
    READY_TO_SUBMIT,
    NEEDS_APPROVAL,
    NEEDS_CONFIRMATION,
    UNCERTAIN,
    PHYSICAL_RECOVERY,
}

@Immutable
public data class PosPendingItemUi(
    val id: String,
    val title: String,
    val areaLabel: String,
    val explanation: String,
    val kind: PosPendingItemKind = PosPendingItemKind.OTHER,
    val status: PosPendingItemStatus = PosPendingItemStatus.READY_TO_SUBMIT,
    val primaryActionLabel: String? = null,
    val secondaryActionLabel: String? = null,
    val operationId: String? = null,
    val technicalDetails: Map<String, String> = emptyMap(),
    val timestampLabel: String? = null,
    val busy: Boolean = false,
    val showOpenScreenAction: Boolean = true,
)

/** True when this status requires urgent/error-level attention rather than routine submission. */
public fun PosPendingItemStatus.isUrgent(): Boolean =
    this == PosPendingItemStatus.UNCERTAIN || this == PosPendingItemStatus.PHYSICAL_RECOVERY

/** Plain-language localized status badge label. */
public fun PosPendingItemStatus.defaultLabel(language: AppLanguage): String {
    val ar = language == AppLanguage.ARABIC
    return when (this) {
        PosPendingItemStatus.READY_TO_SUBMIT -> if (ar) "جاهز للإرسال" else "Ready to submit"
        PosPendingItemStatus.NEEDS_APPROVAL -> if (ar) "بانتظار الاعتماد" else "Needs approval"
        PosPendingItemStatus.NEEDS_CONFIRMATION -> if (ar) "بانتظار التأكيد" else "Needs confirmation"
        PosPendingItemStatus.UNCERTAIN -> if (ar) "الحالة غير مؤكدة" else "Outcome uncertain"
        PosPendingItemStatus.PHYSICAL_RECOVERY -> if (ar) "يتطلب تسوية فعلية" else "Physical recovery"
    }
}

/** Plain-language localized 1-click primary action label. */
public fun PosPendingItemStatus.defaultPrimaryActionLabel(language: AppLanguage): String {
    val ar = language == AppLanguage.ARABIC
    return when (this) {
        PosPendingItemStatus.READY_TO_SUBMIT -> if (ar) "إرسال الآن" else "Submit now"
        PosPendingItemStatus.NEEDS_APPROVAL -> if (ar) "اعتماد وإرسال" else "Approve & submit"
        PosPendingItemStatus.NEEDS_CONFIRMATION -> if (ar) "تأكيد وإغلاق" else "Confirm & clear"
        PosPendingItemStatus.UNCERTAIN -> if (ar) "التحقق من الحالة" else "Check status"
        PosPendingItemStatus.PHYSICAL_RECOVERY -> if (ar) "فتح التسوية" else "Open reconciliation"
    }
}

/** Localized pending badge label (e.g. `"3 pending"` / `"٣ معلّقة"`). */
public fun formatPendingBadgeLabel(count: Int, language: AppLanguage): String {
    val safeCount = count.coerceAtLeast(0)
    return when (language) {
        AppLanguage.ARABIC -> "${language.digits(safeCount.toString())} معلّقة"
        AppLanguage.ENGLISH -> "$safeCount pending"
    }
}

/**
 * Global pending operations badge for the top app bar.
 * Completely hidden when [count] <= 0.
 */
@Composable
public fun PosPendingBadge(
    count: Int,
    hasUrgent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (count <= 0) return
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val tone = if (hasUrgent) tokens.status.danger else tokens.status.warning
    val label = formatPendingBadgeLabel(count, language)
    val accessibilityText = when (language) {
        AppLanguage.ARABIC -> "فتح العمليات المعلّقة: $label"
        AppLanguage.ENGLISH -> "Open pending actions: $label"
    }

    Box(
        modifier = modifier
            .testTag("global-pending-badge")
            .touchTarget()
            .clip(RoundedCornerShape(tokens.radius.pill))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = accessibilityText },
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = tone.surface,
            shape = RoundedCornerShape(tokens.radius.pill),
            border = BorderStroke(1.dp, tone.border),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PosIcon(
                    glyph = Glyph.PENDING,
                    tint = tone.text,
                    size = 15.dp,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tone.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Unified adaptive global pending operations drawer / bottom sheet.
 *
 * - Wide (`>= [wideBreakpoint]`, default 840.dp): end-aligned side sheet inside a scrim [Dialog].
 * - Compact (`< [wideBreakpoint]`): Material 3 [ModalBottomSheet].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun PosGlobalPendingOperationsDrawer(
    visible: Boolean,
    items: List<PosPendingItemUi>,
    onDismissRequest: () -> Unit,
    onRefresh: () -> Unit,
    onPrimaryAction: (PosPendingItemUi) -> Unit,
    modifier: Modifier = Modifier,
    onSecondaryAction: ((PosPendingItemUi) -> Unit)? = null,
    onOpenScreen: ((PosPendingItemUi) -> Unit)? = null,
    refreshing: Boolean = false,
    feedback: String? = null,
    feedbackError: Boolean = false,
    footerNote: String? = null,
    wideBreakpoint: Dp = 840.dp,
    compactOverride: Boolean? = null,
) {
    if (!visible) return
    val tokens = LocalUkkeraTokens.current
    val windowWidth = rememberWindowWidthDp()
    val useSheet = compactOverride ?: (windowWidth < wideBreakpoint)

    if (useSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            containerColor = tokens.surface.raised,
            contentColor = tokens.text.primary,
            shape = RoundedCornerShape(topStart = tokens.radius.xxl, topEnd = tokens.radius.xxl),
            modifier = modifier,
        ) {
            PosPendingDrawerContent(
                items = items,
                refreshing = refreshing,
                feedback = feedback,
                feedbackError = feedbackError,
                footerNote = footerNote,
                onDismissRequest = onDismissRequest,
                onRefresh = onRefresh,
                onPrimaryAction = onPrimaryAction,
                onSecondaryAction = onSecondaryAction,
                onOpenScreen = onOpenScreen,
                modifier = Modifier.fillMaxWidth().heightIn(max = 680.dp),
            )
        }
    } else {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(tokens.surface.scrim)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismissRequest,
                        ),
                )
                Surface(
                    modifier = modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .widthIn(min = 380.dp, max = 460.dp)
                        .fillMaxWidth(),
                    color = tokens.surface.raised,
                    contentColor = tokens.text.primary,
                    shape = RoundedCornerShape(
                        topStart = tokens.radius.xxl,
                        bottomStart = tokens.radius.xxl,
                        topEnd = 0.dp,
                        bottomEnd = 0.dp,
                    ),
                    border = BorderStroke(1.dp, tokens.border.default),
                    shadowElevation = 8.dp,
                ) {
                    PosPendingDrawerContent(
                        items = items,
                        refreshing = refreshing,
                        feedback = feedback,
                        feedbackError = feedbackError,
                        footerNote = footerNote,
                        onDismissRequest = onDismissRequest,
                        onRefresh = onRefresh,
                        onPrimaryAction = onPrimaryAction,
                        onSecondaryAction = onSecondaryAction,
                        onOpenScreen = onOpenScreen,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun PosPendingDrawerContent(
    items: List<PosPendingItemUi>,
    refreshing: Boolean,
    feedback: String?,
    feedbackError: Boolean,
    footerNote: String?,
    onDismissRequest: () -> Unit,
    onRefresh: () -> Unit,
    onPrimaryAction: (PosPendingItemUi) -> Unit,
    onSecondaryAction: ((PosPendingItemUi) -> Unit)?,
    onOpenScreen: ((PosPendingItemUi) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val ar = language == AppLanguage.ARABIC

    Column(modifier = modifier.testTag("global-pending-drawer")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.space5, vertical = tokens.spacing.space4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
                ) {
                    Text(
                        text = if (ar) "العمليات المعلّقة" else "Pending actions",
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.text.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .semantics { heading() },
                    )
                    if (items.isNotEmpty()) {
                        val hasUrgent = items.any { it.status.isUrgent() }
                        StatusPill(
                            text = language.digits(items.size.toString()),
                            caution = !hasUrgent,
                            error = hasUrgent,
                        )
                    }
                }
                Text(
                    text = if (ar) {
                        "راجع العمليات غير المكتملة وأرسلها أو تحقق من حالتها."
                    } else {
                        "Review queued work and submit, approve, or check status."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.text.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PosTopBarIconButton(
                glyph = Glyph.REFRESH,
                contentDescription = if (ar) "تحديث العمليات المعلّقة" else "Refresh pending actions",
                onClick = onRefresh,
                enabled = !refreshing,
            )
            PosTopBarIconButton(
                glyph = Glyph.CLOSE,
                contentDescription = if (ar) "إغلاق" else "Close",
                onClick = onDismissRequest,
            )
        }
        PosFixedProgressSlot(visible = refreshing)
        HorizontalDivider(thickness = 1.dp, color = tokens.border.subtle)

        if (!feedback.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = tokens.spacing.space4, vertical = tokens.spacing.space2),
            ) {
                if (feedbackError) {
                    Notice(
                        text = feedback,
                        error = true,
                        code = "POS-PND-001",
                        screen = "global.pending.drawer",
                    )
                } else {
                    Notice(text = feedback, info = true)
                }
            }
        }

        if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(tokens.spacing.space5),
                contentAlignment = Alignment.Center,
            ) {
                PosEmptyState(
                    glyph = Glyph.CHECK_CIRCLE,
                    title = if (ar) "كل شيء محدّث — لا توجد عمليات معلّقة" else "All caught up — no pending actions",
                    subtitle = if (ar) {
                        "تم إرسال جميع العمليات وحفظها بنجاح."
                    } else {
                        "All queued sales, inventory, and store changes are settled."
                    },
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(tokens.spacing.space4),
                verticalArrangement = Arrangement.spacedBy(tokens.spacing.space3),
            ) {
                items(
                    items = items,
                    key = { it.id },
                    contentType = { "pending-item" },
                ) { item ->
                    PosPendingItemCard(
                        item = item,
                        onPrimaryAction = { onPrimaryAction(item) },
                        onSecondaryAction = onSecondaryAction?.let { cb -> { cb(item) } },
                        onOpenScreen = if (item.showOpenScreenAction) onOpenScreen?.let { cb -> { cb(item) } } else null,
                    )
                }
                if (!footerNote.isNullOrBlank()) {
                    item(key = "pending-footer-note", contentType = "footer-note") {
                        Notice(text = footerNote, info = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun PosPendingItemCard(
    item: PosPendingItemUi,
    onPrimaryAction: () -> Unit,
    onSecondaryAction: (() -> Unit)?,
    onOpenScreen: (() -> Unit)?,
) {
    val tokens = LocalUkkeraTokens.current
    val language = LocalAppLanguage.current
    val ar = language == AppLanguage.ARABIC
    val urgent = item.status.isUrgent()
    val visibleTitle = remember(item.title, item.areaLabel) {
        sanitizeDisplayTitle(item.title, item.areaLabel)
    }
    val supportEntries = remember(item.operationId, item.technicalDetails, item.title, ar) {
        buildList {
            if (!item.operationId.isNullOrBlank()) {
                add(
                    PosTechnicalDetailEntry(
                        label = if (ar) "معرّف العملية" else "Operation ID",
                        value = item.operationId,
                        monospace = true,
                    ),
                )
            }
            if (containsRawTechnicalId(item.title)) {
                add(
                    PosTechnicalDetailEntry(
                        label = if (ar) "المرجع الكامل" else "Full reference",
                        value = item.title,
                        monospace = true,
                    ),
                )
            }
            item.technicalDetails.forEach { (k, v) ->
                if (v.isNotBlank()) {
                    add(PosTechnicalDetailEntry(label = k, value = v, monospace = true))
                }
            }
        }
    }

    PosCard(padding = PaddingValues(tokens.spacing.space4)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
        ) {
            StatusPill(text = item.areaLabel, info = true)
            StatusPill(
                text = item.status.defaultLabel(language),
                caution = !urgent,
                error = urgent,
            )
            if (!item.timestampLabel.isNullOrBlank()) {
                Text(
                    text = item.timestampLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.text.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            if (supportEntries.isNotEmpty()) {
                PosInfoDetailsButton(
                    title = if (ar) "تفاصيل الدعم" else "Support details",
                    entries = supportEntries,
                    closeLabel = if (ar) "إغلاق" else "Close",
                    copyLabel = if (ar) "نسخ" else "Copy",
                    copiedLabel = if (ar) "تم النسخ" else "Copied",
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = isolateIdentifiersInRtl(visibleTitle, language),
                style = MaterialTheme.typography.titleMedium,
                color = tokens.text.primary,
            )
            Text(
                text = isolateIdentifiersInRtl(item.explanation, language),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.text.secondary,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(tokens.spacing.space2),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosPrimaryButton(
                text = item.primaryActionLabel ?: item.status.defaultPrimaryActionLabel(language),
                onClick = onPrimaryAction,
                enabled = !item.busy,
                modifier = Modifier.weight(1f),
            )
            if (onSecondaryAction != null) {
                PosSecondaryButton(
                    text = item.secondaryActionLabel ?: if (ar) "التحقق من الحالة" else "Check status",
                    onClick = onSecondaryAction,
                    enabled = !item.busy,
                )
            } else if (onOpenScreen != null) {
                PosSecondaryButton(
                    text = if (ar) "فتح الشاشة" else "Open screen",
                    onClick = onOpenScreen,
                    enabled = !item.busy,
                )
            }
        }
        if (onSecondaryAction != null && onOpenScreen != null) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(
                    onClick = onOpenScreen,
                    enabled = !item.busy,
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(if (ar) "فتح الشاشة" else "Open screen")
                }
            }
        }
    }
}

package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalBranchWholePeriodSummary
import com.ukkera.pos.app.resolveLocalBranchUtcOffsetMinutes
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.UtcInstant
import org.jetbrains.compose.resources.StringResource

@Composable
private fun ReportMetricRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Immutable
private data class ReportKpiItem(
    val label: String,
    val value: String,
    val caption: String? = null,
    val accent: Boolean = false,
)

@Composable
private fun ReportKpiGrid(items: List<ReportKpiItem>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 820.dp -> 4
            maxWidth >= 460.dp -> 2
            else -> 1
        }
        val rows = remember(items, columns) { items.chunked(columns) }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    rowItems.forEach { item ->
                        KpiMetricTile(
                            label = item.label,
                            value = item.value,
                            caption = item.caption,
                            accent = item.accent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun reportPluralCount(
    count: Int,
    language: AppLanguage,
    oneEn: StringResource,
    oneAr: StringResource,
    twoEn: StringResource,
    twoAr: StringResource,
    fewEn: StringResource,
    fewAr: StringResource,
    otherEn: StringResource,
    otherAr: StringResource,
): String {
    val digits = language.digits(count.toString())
    return if (language == AppLanguage.ENGLISH) {
        val word = if (count == 1) posResolvedText(language, oneEn, oneAr) else posResolvedText(language, otherEn, otherAr)
        "$digits $word"
    } else {
        when {
            count == 0 -> "$digits ${posResolvedText(language, fewEn, fewAr)}"
            count == 1 -> posResolvedText(language, oneEn, oneAr)
            count == 2 -> posResolvedText(language, twoEn, twoAr)
            count % 100 in 3..10 -> "$digits ${posResolvedText(language, fewEn, fewAr)}"
            else -> "$digits ${posResolvedText(language, otherEn, otherAr)}"
        }
    }
}

internal fun formatWholePeriodRangeLabel(
    fromInclusive: UtcInstant?,
    throughExclusive: UtcInstant?,
    language: AppLanguage,
    utcOffsetMinutes: Int,
): String {
    if (fromInclusive == null && throughExclusive == null) {
        return posResolvedText(
            language,
            Res.string.pos_reports_all_time_complete_branch_history_en,
            Res.string.pos_reports_all_time_complete_branch_history_ar,
        )
    }
    val formatted = formatStoreInclusiveDateRange(
        fromInclusive = fromInclusive,
        throughExclusive = throughExclusive,
        language = language,
        utcOffsetMinutes = utcOffsetMinutes,
    )
    if (formatted.isNotBlank()) return formatted
    val startFallback = posResolvedText(
        language,
        Res.string.pos_w19_rpt_period_beginning_en,
        Res.string.pos_w19_rpt_period_beginning_ar,
    )
    val endFallback = posResolvedText(
        language,
        Res.string.pos_w19_rpt_period_now_en,
        Res.string.pos_w19_rpt_period_now_ar,
    )
    return "$startFallback – $endFallback"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportWholePeriodSummaryCard(summary: LocalBranchWholePeriodSummary) {
    val language = LocalAppLanguage.current
    val localOffsetMinutes = remember { resolveLocalBranchUtcOffsetMinutes() }
    val periodLabel = remember(summary.periodFromInclusive, summary.periodThroughExclusive, language, localOffsetMinutes) {
        formatWholePeriodRangeLabel(
            fromInclusive = summary.periodFromInclusive,
            throughExclusive = summary.periodThroughExclusive,
            language = language,
            utcOffsetMinutes = localOffsetMinutes,
        )
    }
    val paidSalesCountLabel = reportPluralCount(
        count = summary.paidSaleCount,
        language = language,
        oneEn = Res.string.pos_w19_rpt_plural_paid_sale_one_en,
        oneAr = Res.string.pos_w19_rpt_plural_paid_sale_one_ar,
        twoEn = Res.string.pos_w19_rpt_plural_paid_sale_two_en,
        twoAr = Res.string.pos_w19_rpt_plural_paid_sale_two_ar,
        fewEn = Res.string.pos_w19_rpt_plural_paid_sale_few_en,
        fewAr = Res.string.pos_w19_rpt_plural_paid_sale_few_ar,
        otherEn = Res.string.pos_w19_rpt_plural_paid_sale_other_en,
        otherAr = Res.string.pos_w19_rpt_plural_paid_sale_other_ar,
    )
    val returnsCountLabel = reportPluralCount(
        count = summary.acceptedReturnCount,
        language = language,
        oneEn = Res.string.pos_w19_rpt_plural_return_one_en,
        oneAr = Res.string.pos_w19_rpt_plural_return_one_ar,
        twoEn = Res.string.pos_w19_rpt_plural_return_two_en,
        twoAr = Res.string.pos_w19_rpt_plural_return_two_ar,
        fewEn = Res.string.pos_w19_rpt_plural_return_few_en,
        fewAr = Res.string.pos_w19_rpt_plural_return_few_ar,
        otherEn = Res.string.pos_w19_rpt_plural_return_other_en,
        otherAr = Res.string.pos_w19_rpt_plural_return_other_ar,
    )
    val sessionsCountLabel = reportPluralCount(
        count = summary.cashSessionCount,
        language = language,
        oneEn = Res.string.pos_w19_rpt_plural_session_one_en,
        oneAr = Res.string.pos_w19_rpt_plural_session_one_ar,
        twoEn = Res.string.pos_w19_rpt_plural_session_two_en,
        twoAr = Res.string.pos_w19_rpt_plural_session_two_ar,
        fewEn = Res.string.pos_w19_rpt_plural_session_few_en,
        fewAr = Res.string.pos_w19_rpt_plural_session_few_ar,
        otherEn = Res.string.pos_w19_rpt_plural_session_other_en,
        otherAr = Res.string.pos_w19_rpt_plural_session_other_ar,
    )
    val transfersCountLabel = reportPluralCount(
        count = summary.safeTransferCount,
        language = language,
        oneEn = Res.string.pos_w19_rpt_plural_transfer_one_en,
        oneAr = Res.string.pos_w19_rpt_plural_transfer_one_ar,
        twoEn = Res.string.pos_w19_rpt_plural_transfer_two_en,
        twoAr = Res.string.pos_w19_rpt_plural_transfer_two_ar,
        fewEn = Res.string.pos_w19_rpt_plural_transfer_few_en,
        fewAr = Res.string.pos_w19_rpt_plural_transfer_few_ar,
        otherEn = Res.string.pos_w19_rpt_plural_transfer_other_en,
        otherAr = Res.string.pos_w19_rpt_plural_transfer_other_ar,
    )
    val depositsCountLabel = reportPluralCount(
        count = summary.containerDepositCount,
        language = language,
        oneEn = Res.string.pos_w19_rpt_plural_deposit_one_en,
        oneAr = Res.string.pos_w19_rpt_plural_deposit_one_ar,
        twoEn = Res.string.pos_w19_rpt_plural_deposit_two_en,
        twoAr = Res.string.pos_w19_rpt_plural_deposit_two_ar,
        fewEn = Res.string.pos_w19_rpt_plural_deposit_few_en,
        fewAr = Res.string.pos_w19_rpt_plural_deposit_few_ar,
        otherEn = Res.string.pos_w19_rpt_plural_deposit_other_en,
        otherAr = Res.string.pos_w19_rpt_plural_deposit_other_ar,
    )
    val kpis = listOf(
        ReportKpiItem(
            label = posText(Res.string.pos_reports_paid_sales_en, Res.string.pos_reports_paid_sales_ar),
            value = formatMoneyGrouped(summary.paidSalesTotal, language),
            caption = paidSalesCountLabel,
            accent = true,
        ),
        ReportKpiItem(
            label = posText(Res.string.pos_reports_accepted_returns_en, Res.string.pos_reports_accepted_returns_ar),
            value = formatMoneyGrouped(summary.acceptedReturnAmount, language),
            caption = posText(Res.string.pos_reports_refunded_en, Res.string.pos_reports_refunded_ar, returnsCountLabel, formatMoneyGrouped(summary.actualRefunds, language)),
        ),
        ReportKpiItem(
            label = posText(Res.string.pos_reports_expected_cash_en, Res.string.pos_reports_expected_cash_ar),
            value = formatMoneyGrouped(summary.totalExpectedCash, language),
            caption = posText(Res.string.pos_reports_open_closed_en, Res.string.pos_reports_open_closed_ar, sessionsCountLabel, language.digits(summary.openCashSessionCount.toString()), language.digits(summary.closedCashSessionCount.toString())),
        ),
        ReportKpiItem(
            label = posText(Res.string.pos_reports_safe_drops_en, Res.string.pos_reports_safe_drops_ar),
            value = formatMoneyGrouped(summary.totalSafeDrops, language),
            caption = posText(Res.string.pos_reports_pending_en, Res.string.pos_reports_pending_ar, transfersCountLabel, language.digits(summary.pendingSafeTransferCount.toString())),
        ),
        ReportKpiItem(
            label = posText(Res.string.pos_reports_item_net_tax_en, Res.string.pos_reports_item_net_tax_ar),
            value = formatMoneyGrouped(summary.paidSalesItemNet, language),
            caption = posText(Res.string.pos_reports_tax_en, Res.string.pos_reports_tax_ar, formatMoneyGrouped(summary.paidSalesItemTax, language)),
        ),
        ReportKpiItem(
            label = posText(Res.string.pos_reports_advertised_discount_en, Res.string.pos_reports_advertised_discount_ar),
            value = formatMoneyGrouped(summary.paidSalesAdvertisedDiscount, language),
            caption = posText(Res.string.pos_reports_before_discount_en, Res.string.pos_reports_before_discount_ar, formatMoneyGrouped(summary.paidSalesBeforeDiscount, language)),
        ),
        ReportKpiItem(
            label = posText(Res.string.pos_reports_closing_variance_en, Res.string.pos_reports_closing_variance_ar),
            value = formatMoneyGrouped(summary.totalClosingVariance, language),
            caption = posText(Res.string.pos_reports_refund_due_en, Res.string.pos_reports_refund_due_ar, formatMoneyGrouped(summary.refundDue, language)),
        ),
        ReportKpiItem(
            label = posText(Res.string.pos_reports_deposit_liability_en, Res.string.pos_reports_deposit_liability_ar),
            value = formatMoneyGrouped(summary.containerDepositOutstanding, language),
            caption = posText(Res.string.pos_reports_not_revenue_en, Res.string.pos_reports_not_revenue_ar, depositsCountLabel),
        ),
    )

    PosCard {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CardHeading(
                title = posText(Res.string.pos_reports_whole_period_branch_totals_en, Res.string.pos_reports_whole_period_branch_totals_ar),
                subtitle = periodLabel,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatusPill(
                    text = if (summary.truncated) {
                        posText(Res.string.pos_reports_truncated_en, Res.string.pos_reports_truncated_ar)
                    } else {
                        posText(Res.string.pos_reports_complete_not_truncated_en, Res.string.pos_reports_complete_not_truncated_ar)
                    },
                    caution = summary.truncated,
                )
                if (summary.costAndMarginRedacted) {
                    StatusPill(
                        text = posText(Res.string.pos_reports_cost_margin_redacted_en, Res.string.pos_reports_cost_margin_redacted_ar),
                        info = true,
                    )
                }
            }
        }

        ReportKpiGrid(kpis)

        ExpandableDetailsSection(
            title = posText(Res.string.pos_reports_detailed_financial_custody_breakdown_en, Res.string.pos_reports_detailed_financial_custody_breakdown_ar),
            subtitle = posText(Res.string.pos_reports_paid_sales_returns_cash_custody_safe_en, Res.string.pos_reports_paid_sales_returns_cash_custody_safe_ar),
            initiallyExpanded = false,
        ) {
            ReportMetricRow(posText(Res.string.pos_reports_period_window_utc_en, Res.string.pos_reports_period_window_utc_ar), periodLabel)
            HorizontalDivider(color = Outline)
            Text(posText(Res.string.pos_reports_paid_sales_immutable_paid_documents_en, Res.string.pos_reports_paid_sales_immutable_paid_documents_ar), style = MaterialTheme.typography.titleSmall)
            ReportMetricRow(posText(Res.string.pos_reports_paid_sale_count_en, Res.string.pos_reports_paid_sale_count_ar), language.digits(summary.paidSaleCount.toString()))
            ReportMetricRow(posText(Res.string.pos_reports_paid_sales_total_en, Res.string.pos_reports_paid_sales_total_ar), formatMoneyGrouped(summary.paidSalesTotal, language))
            ReportMetricRow(posText(Res.string.pos_food_before_discount_en, Res.string.pos_food_before_discount_ar), formatMoneyGrouped(summary.paidSalesBeforeDiscount, language))
            ReportMetricRow(posText(Res.string.pos_reports_advertised_discount_en, Res.string.pos_reports_advertised_discount_ar), formatMoneyGrouped(summary.paidSalesAdvertisedDiscount, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_item_net_en, Res.string.pos_w12_b6_rpt_item_net_ar), formatMoneyGrouped(summary.paidSalesItemNet, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_item_tax_en, Res.string.pos_w12_b6_rpt_item_tax_ar), formatMoneyGrouped(summary.paidSalesItemTax, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_charge_net_en, Res.string.pos_w12_b6_rpt_charge_net_ar), formatMoneyGrouped(summary.paidSalesChargeNet, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_charge_tax_en, Res.string.pos_w12_b6_rpt_charge_tax_ar), formatMoneyGrouped(summary.paidSalesChargeTax, language))
            HorizontalDivider(color = Outline)
            Text(posText(Res.string.pos_reports_accepted_returns_refunds_separate_fr_en, Res.string.pos_reports_accepted_returns_refunds_separate_fr_ar), style = MaterialTheme.typography.titleSmall)
            ReportMetricRow(posText(Res.string.pos_reports_accepted_returns_en, Res.string.pos_reports_accepted_returns_ar), language.digits(summary.acceptedReturnCount.toString()))
            ReportMetricRow(posText(Res.string.pos_reports_accepted_return_amount_en, Res.string.pos_reports_accepted_return_amount_ar), formatMoneyGrouped(summary.acceptedReturnAmount, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_actual_refunds_en, Res.string.pos_w12_b6_rpt_actual_refunds_ar), formatMoneyGrouped(summary.actualRefunds, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_refund_due_label_en, Res.string.pos_w12_b6_rpt_refund_due_label_ar), formatMoneyGrouped(summary.refundDue, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_cash_refunds_en, Res.string.pos_w12_b6_rpt_cash_refunds_ar), formatMoneyGrouped(summary.cashRefunds, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_external_refunds_en, Res.string.pos_w12_b6_rpt_external_refunds_ar), formatMoneyGrouped(summary.externalRefunds, language))
            HorizontalDivider(color = Outline)
            Text(posText(Res.string.pos_reports_cash_custody_safe_transfers_separate_en, Res.string.pos_reports_cash_custody_safe_transfers_separate_ar), style = MaterialTheme.typography.titleSmall)
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_total_cash_sessions_en, Res.string.pos_w12_b6_rpt_total_cash_sessions_ar), language.digits(summary.cashSessionCount.toString()))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_open_sessions_en, Res.string.pos_w12_b6_rpt_open_sessions_ar), language.digits(summary.openCashSessionCount.toString()))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_closed_sessions_en, Res.string.pos_w12_b6_rpt_closed_sessions_ar), language.digits(summary.closedCashSessionCount.toString()))
            ReportMetricRow(posText(Res.string.pos_reports_expected_cash_en, Res.string.pos_reports_expected_cash_ar), formatMoneyGrouped(summary.totalExpectedCash, language))
            ReportMetricRow(posText(Res.string.pos_reports_closing_variance_en, Res.string.pos_reports_closing_variance_ar), formatMoneyGrouped(summary.totalClosingVariance, language))
            ReportMetricRow(posText(Res.string.pos_reports_safe_drops_en, Res.string.pos_reports_safe_drops_ar), formatMoneyGrouped(summary.totalSafeDrops, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_safe_transfers_count_en, Res.string.pos_w12_b6_rpt_safe_transfers_count_ar), language.digits(summary.safeTransferCount.toString()))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_pending_safe_transfers_en, Res.string.pos_w12_b6_rpt_pending_safe_transfers_ar), language.digits(summary.pendingSafeTransferCount.toString()))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_safe_transfers_total_en, Res.string.pos_w12_b6_rpt_safe_transfers_total_ar), formatMoneyGrouped(summary.totalSafeTransferAmount, language))
            HorizontalDivider(color = Outline)
            Text(posText(Res.string.pos_reports_container_deposits_liability_never_r_en, Res.string.pos_reports_container_deposits_liability_never_r_ar), style = MaterialTheme.typography.titleSmall)
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_deposits_count_en, Res.string.pos_w12_b6_rpt_deposits_count_ar), language.digits(summary.containerDepositCount.toString()))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_deposits_collected_en, Res.string.pos_w12_b6_rpt_deposits_collected_ar), formatMoneyGrouped(summary.containerDepositCollected, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_deposits_refunded_en, Res.string.pos_w12_b6_rpt_deposits_refunded_ar), formatMoneyGrouped(summary.containerDepositRefunded, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_deposits_outstanding_en, Res.string.pos_w12_b6_rpt_deposits_outstanding_ar), formatMoneyGrouped(summary.containerDepositOutstanding, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_collections_count_en, Res.string.pos_w12_b6_rpt_collections_count_ar), language.digits(summary.collectionCount.toString()))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_collections_locked_en, Res.string.pos_w12_b6_rpt_collections_locked_ar), formatMoneyGrouped(summary.collectionsLockedPayable, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_collections_collected_en, Res.string.pos_w12_b6_rpt_collections_collected_ar), formatMoneyGrouped(summary.collectionsActualCollected, language))
            ReportMetricRow(posText(Res.string.pos_w12_b6_rpt_collections_remaining_en, Res.string.pos_w12_b6_rpt_collections_remaining_ar), formatMoneyGrouped(summary.collectionsRemainingPayable, language))
            ReportMetricRow(posText(Res.string.pos_reports_unresolved_collection_attempts_en, Res.string.pos_reports_unresolved_collection_attempts_ar), language.digits(summary.unresolvedCollectionAttempts.toString()))
        }
    }
}

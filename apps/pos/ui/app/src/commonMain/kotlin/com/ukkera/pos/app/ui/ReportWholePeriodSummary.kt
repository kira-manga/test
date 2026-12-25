package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalBranchWholePeriodSummary
import com.ukkera.pos.app.resources.*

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
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items.chunked(columns).forEach { rowItems ->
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
    enSingular: String,
    enPlural: String,
    arOne: String,
    arTwo: String,
    arFew: String,
    arMany: String,
): String {
    val digits = language.digits(count.toString())
    return if (language == AppLanguage.ENGLISH) {
        if (count == 1) "$digits $enSingular" else "$digits $enPlural"
    } else {
        when {
            count == 0 -> "$digits $arFew"
            count == 1 -> arOne
            count == 2 -> arTwo
            count % 100 in 3..10 -> "$digits $arFew"
            else -> "$digits $arMany"
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReportWholePeriodSummaryCard(summary: LocalBranchWholePeriodSummary) {
    val language = LocalAppLanguage.current
    val periodLabel = when {
        summary.periodFromInclusive == null && summary.periodThroughExclusive == null ->
            posText(Res.string.pos_reports_all_time_complete_branch_history_en, Res.string.pos_reports_all_time_complete_branch_history_ar)
        else -> {
            val start = summary.periodFromInclusive?.canonicalString()
            val end = summary.periodThroughExclusive?.canonicalString()
            posText(Res.string.pos_reports_from_to_utc_en, Res.string.pos_reports_from_to_utc_ar, start ?: "beginning", end ?: "now", start?.let(BilingualRtlFormatting::isolateCode) ?: "البداية", end?.let(BilingualRtlFormatting::isolateCode) ?: "الآن")
        }
    }
    val paidSalesCountLabel = reportPluralCount(
        count = summary.paidSaleCount,
        language = language,
        enSingular = "paid sale",
        enPlural = "paid sales",
        arOne = "مبيعة واحدة مدفوعة",
        arTwo = "مبيعتان مدفوعتان",
        arFew = "مبيعات مدفوعة",
        arMany = "مبيعة مدفوعة",
    )
    val returnsCountLabel = reportPluralCount(
        count = summary.acceptedReturnCount,
        language = language,
        enSingular = "return",
        enPlural = "returns",
        arOne = "مرتجع واحد",
        arTwo = "مرتجعان",
        arFew = "مرتجعات",
        arMany = "مرتجعًا",
    )
    val sessionsCountLabel = reportPluralCount(
        count = summary.cashSessionCount,
        language = language,
        enSingular = "session",
        enPlural = "sessions",
        arOne = "جلسة واحدة",
        arTwo = "جلستان",
        arFew = "جلسات",
        arMany = "جلسة",
    )
    val transfersCountLabel = reportPluralCount(
        count = summary.safeTransferCount,
        language = language,
        enSingular = "transfer",
        enPlural = "transfers",
        arOne = "تحويل واحد",
        arTwo = "تحويلان",
        arFew = "تحويلات",
        arMany = "تحويلًا",
    )
    val depositsCountLabel = reportPluralCount(
        count = summary.containerDepositCount,
        language = language,
        enSingular = "deposit",
        enPlural = "deposits",
        arOne = "تأمين واحد",
        arTwo = "تأمينان",
        arFew = "تأمينات",
        arMany = "تأمينًا",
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
            ReportScalar(posText(Res.string.pos_reports_period_window_utc_en, Res.string.pos_reports_period_window_utc_ar), periodLabel)
            ReportScalar(
                posText(Res.string.pos_reports_truncated_en, Res.string.pos_reports_truncated_ar),
                if (summary.truncated) posText(Res.string.pos_admin_yes_en, Res.string.pos_admin_yes_ar)
                else posText(Res.string.pos_admin_no_en, Res.string.pos_admin_no_ar),
            )
            ReportScalar(
                posText(Res.string.pos_reports_cost_margin_redacted_en, Res.string.pos_reports_cost_margin_redacted_ar),
                if (summary.costAndMarginRedacted) posText(Res.string.pos_admin_yes_en, Res.string.pos_admin_yes_ar)
                else posText(Res.string.pos_admin_no_en, Res.string.pos_admin_no_ar),
            )
            HorizontalDivider(color = Outline)
            Text(posText(Res.string.pos_reports_paid_sales_immutable_paid_documents_en, Res.string.pos_reports_paid_sales_immutable_paid_documents_ar), style = MaterialTheme.typography.titleSmall)
            ReportScalar(posText(Res.string.pos_reports_paid_sale_count_en, Res.string.pos_reports_paid_sale_count_ar), language.digits(summary.paidSaleCount.toString()))
            ReportScalar(posText(Res.string.pos_reports_paid_sales_total_en, Res.string.pos_reports_paid_sales_total_ar), formatMoneyGrouped(summary.paidSalesTotal, language))
            ReportScalar(posText(Res.string.pos_food_before_discount_en, Res.string.pos_food_before_discount_ar), formatMoneyGrouped(summary.paidSalesBeforeDiscount, language))
            ReportScalar(posText(Res.string.pos_reports_advertised_discount_en, Res.string.pos_reports_advertised_discount_ar), formatMoneyGrouped(summary.paidSalesAdvertisedDiscount, language))
            ReportScalar(posText(Res.string.pos_reports_item_net_tax_en, Res.string.pos_reports_item_net_tax_ar), "${formatMoneyGrouped(summary.paidSalesItemNet, language)} / ${formatMoneyGrouped(summary.paidSalesItemTax, language)}")
            ReportScalar(posText(Res.string.pos_reports_charge_net_tax_en, Res.string.pos_reports_charge_net_tax_ar), "${formatMoneyGrouped(summary.paidSalesChargeNet, language)} / ${formatMoneyGrouped(summary.paidSalesChargeTax, language)}")
            HorizontalDivider(color = Outline)
            Text(posText(Res.string.pos_reports_accepted_returns_refunds_separate_fr_en, Res.string.pos_reports_accepted_returns_refunds_separate_fr_ar), style = MaterialTheme.typography.titleSmall)
            ReportScalar(posText(Res.string.pos_reports_accepted_returns_en, Res.string.pos_reports_accepted_returns_ar), language.digits(summary.acceptedReturnCount.toString()))
            ReportScalar(posText(Res.string.pos_reports_accepted_return_amount_en, Res.string.pos_reports_accepted_return_amount_ar), formatMoneyGrouped(summary.acceptedReturnAmount, language))
            ReportScalar(posText(Res.string.pos_reports_actual_refunds_due_en, Res.string.pos_reports_actual_refunds_due_ar), "${formatMoneyGrouped(summary.actualRefunds, language)} / ${formatMoneyGrouped(summary.refundDue, language)}")
            ReportScalar(posText(Res.string.pos_reports_cash_external_refunds_en, Res.string.pos_reports_cash_external_refunds_ar), "${formatMoneyGrouped(summary.cashRefunds, language)} / ${formatMoneyGrouped(summary.externalRefunds, language)}")
            HorizontalDivider(color = Outline)
            Text(posText(Res.string.pos_reports_cash_custody_safe_transfers_separate_en, Res.string.pos_reports_cash_custody_safe_transfers_separate_ar), style = MaterialTheme.typography.titleSmall)
            ReportScalar(
                posText(Res.string.pos_reports_cash_sessions_open_closed_en, Res.string.pos_reports_cash_sessions_open_closed_ar),
                "${language.digits(summary.cashSessionCount.toString())} (${language.digits(summary.openCashSessionCount.toString())} / ${language.digits(summary.closedCashSessionCount.toString())})",
            )
            ReportScalar(
                posText(Res.string.pos_reports_expected_cash_variance_safe_drops_en, Res.string.pos_reports_expected_cash_variance_safe_drops_ar),
                "${formatMoneyGrouped(summary.totalExpectedCash, language)} / ${formatMoneyGrouped(summary.totalClosingVariance, language)} / ${formatMoneyGrouped(summary.totalSafeDrops, language)}",
            )
            ReportScalar(
                posText(Res.string.pos_reports_safe_transfers_pending_en, Res.string.pos_reports_safe_transfers_pending_ar),
                "${language.digits(summary.safeTransferCount.toString())} (${language.digits(summary.pendingSafeTransferCount.toString())}) · ${formatMoneyGrouped(summary.totalSafeTransferAmount, language)}",
            )
            HorizontalDivider(color = Outline)
            Text(posText(Res.string.pos_reports_container_deposits_liability_never_r_en, Res.string.pos_reports_container_deposits_liability_never_r_ar), style = MaterialTheme.typography.titleSmall)
            ReportScalar(
                posText(Res.string.pos_reports_deposits_collected_refunded_outstand_en, Res.string.pos_reports_deposits_collected_refunded_outstand_ar),
                "${language.digits(summary.containerDepositCount.toString())} · ${formatMoneyGrouped(summary.containerDepositCollected, language)} / ${formatMoneyGrouped(summary.containerDepositRefunded, language)} / ${formatMoneyGrouped(summary.containerDepositOutstanding, language)}",
            )
            ReportScalar(
                posText(Res.string.pos_reports_collections_locked_collected_remaini_en, Res.string.pos_reports_collections_locked_collected_remaini_ar),
                "${language.digits(summary.collectionCount.toString())} · ${formatMoneyGrouped(summary.collectionsLockedPayable, language)} / ${formatMoneyGrouped(summary.collectionsActualCollected, language)} / ${formatMoneyGrouped(summary.collectionsRemainingPayable, language)}",
            )
            ReportScalar(posText(Res.string.pos_reports_unresolved_collection_attempts_en, Res.string.pos_reports_unresolved_collection_attempts_ar), language.digits(summary.unresolvedCollectionAttempts.toString()))
        }
    }
}

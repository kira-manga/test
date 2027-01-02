package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalFoodPricePreview
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.types.Money

/** This panel cannot confirm, stage or dispatch a sale. It displays one exact protected read. */
@Composable
internal fun LocalFoodPricePreviewPanel(
    preview: LocalFoodPricePreview?,
    problem: LocalServiceProblem?,
    enabled: Boolean,
    remoteMasterClient: Boolean = false,
    read: () -> Unit,
) {
    val language = LocalAppLanguage.current
    val tokens = LocalUkkeraTokens.current
    PosCard(padding = PaddingValues(18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(color = tokens.brand.container, shape = RoundedCornerShape(10.dp)) {
                PosIcon(Glyph.ORDER, tint = tokens.brand.action, modifier = Modifier.padding(8.dp).size(18.dp))
            }
            CardHeading(
                title = posText(Res.string.pos_w17_food_preview_title_en, Res.string.pos_w17_food_preview_title_ar),
                subtitle = posText(Res.string.pos_w17_food_preview_sub_en, Res.string.pos_w17_food_preview_sub_ar),
                modifier = Modifier.weight(1f),
            )
            if (preview != null && preview.lines.isNotEmpty()) {
                val lineEntries = preview.lines.mapIndexed { index, line ->
                    val itemLabel = posResolvedText(
                        language,
                        Res.string.pos_w12_b5_preview_item_number_en,
                        Res.string.pos_w12_b5_preview_item_number_ar,
                        language.digits((index + 1).toString()),
                    )
                    PosTechnicalDetailEntry(
                        label = "$itemLabel · ${posResolvedText(language, Res.string.pos_food_commercial_line_en, Res.string.pos_food_commercial_line_ar)}",
                        value = line.lineId.value,
                    )
                }
                PosLocalizedInfoButton(
                    title = posResolvedText(language, Res.string.pos_w12_b5_preview_line_ids_en, Res.string.pos_w12_b5_preview_line_ids_ar),
                    entries = lineEntries,
                )
            }
            PosSecondaryButton(
                text = posText(Res.string.pos_w17_food_preview_refresh_en, Res.string.pos_w17_food_preview_refresh_ar),
                onClick = read,
                enabled = enabled,
                glyph = Glyph.REFRESH,
            )
        }
        problem?.let {
            Notice(
                localReadProblem(it, remoteMasterClient),
                caution = true,
                code = "POS-FOD-013",
                screen = "food.price.preview.panel",
            )
        }
        preview?.let { result ->
            Column(
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (result.lines.isNotEmpty()) {
                    Surface(
                        color = tokens.surface.sunken,
                        shape = RoundedCornerShape(tokens.radius.xl),
                        border = BorderStroke(1.dp, tokens.border.subtle),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            result.lines.forEachIndexed { index, line ->
                                key(line.lineId.value) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                "${language.foodQuantity(line.quantity)} × " + posResolvedText(
                                                    language,
                                                    Res.string.pos_w12_b5_preview_item_number_en,
                                                    Res.string.pos_w12_b5_preview_item_number_ar,
                                                    language.digits((index + 1).toString()),
                                                ),
                                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.SemiBold,
                                                color = tokens.text.primary,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                language.foodMoney(line.payable),
                                                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                                fontWeight = FontWeight.Bold,
                                                color = tokens.text.primary,
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val canonicalUnit = line.unitPrice.amount.canonicalString()
                                            val unitMinor = parseMoneyMinor(canonicalUnit, line.unitPrice.currency)
                                            val unitText = if (unitMinor != null) {
                                                formatMoneyGrouped(Money(line.unitPrice.currency, unitMinor), language)
                                            } else {
                                                val localizedAmount = if (language == AppLanguage.ARABIC) {
                                                    language.digits(canonicalUnit.replace('.', '٫'))
                                                } else {
                                                    canonicalUnit
                                                }
                                                BilingualRtlFormatting.isolateCode(
                                                    "$localizedAmount ${language.currencyLabel(line.unitPrice.currency)}",
                                                )
                                            }
                                            val taxLabel = language.text(
                                                if (line.taxIncluded) posLocalText(Res.string.pos_food_unit_price_includes_tax_en, Res.string.pos_food_unit_price_includes_tax_ar)
                                                else posLocalText(Res.string.pos_food_unit_price_excludes_tax_en, Res.string.pos_food_unit_price_excludes_tax_ar),
                                            )
                                            Text(
                                                "$unitText · $taxLabel",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = tokens.text.secondary,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Text(
                                                "${posResolvedText(language, Res.string.pos_food_line_tax_en, Res.string.pos_food_line_tax_ar)}: ${language.foodMoney(line.tax)}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                                color = tokens.text.secondary,
                                            )
                                        }
                                    }
                                    if (index < result.lines.lastIndex) {
                                        HorizontalDivider(color = tokens.border.subtle)
                                    }
                                }
                            }
                        }
                    }
                }
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReceiptSummaryRow(
                        label = posResolvedText(language, Res.string.pos_food_before_discount_en, Res.string.pos_food_before_discount_ar),
                        amount = language.foodMoney(result.beforeDiscount),
                    )
                    if (result.discount.minor != 0L) {
                        ReceiptSummaryRow(
                            label = posResolvedText(language, Res.string.pos_food_discount_en, Res.string.pos_food_discount_ar),
                            amount = language.foodMoney(result.discount),
                        )
                    }
                    ReceiptSummaryRow(
                        label = posResolvedText(language, Res.string.pos_food_net_total_en, Res.string.pos_food_net_total_ar),
                        amount = language.foodMoney(result.net),
                    )
                    ReceiptSummaryRow(
                        label = posResolvedText(language, Res.string.pos_food_included_tax_total_en, Res.string.pos_food_included_tax_total_ar),
                        amount = language.foodMoney(result.tax),
                    )
                    if (result.charges.minor != 0L) {
                        ReceiptSummaryRow(
                            label = posResolvedText(language, Res.string.pos_food_included_charges_total_en, Res.string.pos_food_included_charges_total_ar),
                            amount = language.foodMoney(result.charges),
                        )
                    }
                }
                Surface(
                    color = tokens.status.success.surface,
                    shape = RoundedCornerShape(tokens.radius.xl),
                    border = BorderStroke(1.dp, tokens.status.success.border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            posResolvedText(language, Res.string.pos_food_new_selection_payable_en, Res.string.pos_food_new_selection_payable_ar),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.status.success.text,
                        )
                        Text(
                            language.foodMoney(result.payable),
                            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = tokens.status.success.text,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptSummaryRow(label: String, amount: String) {
    val tokens = LocalUkkeraTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.text.secondary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = amount,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = tokens.text.primary,
        )
    }
}

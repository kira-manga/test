package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.LocalFoodPricePreview
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.resources.*

/** This panel cannot confirm, stage or dispatch a sale. It displays one exact protected read. */
@Composable
internal fun LocalFoodPricePreviewPanel(preview: LocalFoodPricePreview?, problem: LocalServiceProblem?,
    enabled: Boolean, remoteMasterClient: Boolean = false, read: () -> Unit) {
    val language = LocalAppLanguage.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = read, enabled = enabled, modifier = Modifier.touchTarget()) {
            Text(posText(Res.string.pos_food_preview_selected_food_prices_en, Res.string.pos_food_preview_selected_food_prices_ar))
        }
        Text(posText(Res.string.pos_food_read_only_current_prices_for_the_new_en, Res.string.pos_food_read_only_current_prices_for_the_new_ar),
            style = MaterialTheme.typography.bodySmall)
        problem?.let { Notice(localReadProblem(it, remoteMasterClient), caution = true, code = "POS-FOD-013", screen = "food.price.preview.panel") }
        preview?.let { result ->
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                result.lines.forEach { line ->
                    key(line.lineId.value) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            FoodIdentifier(posResolvedText(language, Res.string.pos_food_commercial_line_en, Res.string.pos_food_commercial_line_ar), line.lineId.value)
                            Text("${posResolvedText(language, Res.string.pos_admin_quantity_en, Res.string.pos_admin_quantity_ar)}: ${language.foodQuantity(line.quantity)}")
                            Text("${posResolvedText(language, Res.string.pos_food_selected_unit_price_en, Res.string.pos_food_selected_unit_price_ar)}: " +
                                BilingualRtlFormatting.isolateCode("${language.digits(line.unitPrice.amount.canonicalString())} ${language.currencyLabel(line.unitPrice.currency)}"))
                            Text(language.text(if (line.taxIncluded) posLocalText(Res.string.pos_food_unit_price_includes_tax_en, Res.string.pos_food_unit_price_includes_tax_ar)
                                else posLocalText(Res.string.pos_food_unit_price_excludes_tax_en, Res.string.pos_food_unit_price_excludes_tax_ar)))
                            Text("${posResolvedText(language, Res.string.pos_food_line_net_en, Res.string.pos_food_line_net_ar)}: ${language.foodMoney(line.net)}")
                            Text("${posResolvedText(language, Res.string.pos_food_line_tax_en, Res.string.pos_food_line_tax_ar)}: ${language.foodMoney(line.tax)}")
                            Text("${posResolvedText(language, Res.string.pos_food_line_total_en, Res.string.pos_food_line_total_ar)}: ${language.foodMoney(line.payable)}")
                        }
                    }
                }
                Text("${posResolvedText(language, Res.string.pos_food_before_discount_en, Res.string.pos_food_before_discount_ar)}: ${language.foodMoney(result.beforeDiscount)}")
                Text("${posResolvedText(language, Res.string.pos_food_discount_en, Res.string.pos_food_discount_ar)}: ${language.foodMoney(result.discount)}")
                Text("${posResolvedText(language, Res.string.pos_food_net_total_en, Res.string.pos_food_net_total_ar)}: ${language.foodMoney(result.net)}")
                Text("${posResolvedText(language, Res.string.pos_food_included_tax_total_en, Res.string.pos_food_included_tax_total_ar)}: ${language.foodMoney(result.tax)}")
                Text("${posResolvedText(language, Res.string.pos_food_included_charges_total_en, Res.string.pos_food_included_charges_total_ar)}: ${language.foodMoney(result.charges)}")
                Text("${posResolvedText(language, Res.string.pos_food_new_selection_payable_en, Res.string.pos_food_new_selection_payable_ar)}: ${language.foodMoney(result.payable)}",
                    style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

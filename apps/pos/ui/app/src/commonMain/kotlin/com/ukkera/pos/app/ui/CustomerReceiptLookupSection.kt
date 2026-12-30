package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.app.resources.*

@Immutable
internal data class CustomerReceiptLookupParse(
    val saleId: DomainId?,
    val operationId: DomainId?,
    val saleIdInvalid: Boolean,
    val operationIdInvalid: Boolean,
) {
    val selector: String?
        get() = when {
            saleId == null || saleIdInvalid || operationIdInvalid -> null
            operationId == null -> "customer-receipt:${saleId.value}"
            else -> "customer-receipt-event:${saleId.value}:${operationId.value}"
        }
}

private fun normalizeScannedReceiptCode(raw: String): String {
    val trimmed = raw.trim()
    return when {
        trimmed.startsWith("customer-receipt:", ignoreCase = true) -> trimmed.substringAfter(':').trim()
        trimmed.startsWith("sale:", ignoreCase = true) -> trimmed.substringAfter(':').trim()
        else -> trimmed
    }
}

internal fun parseCustomerReceiptLookup(saleInput: String, operationInput: String): CustomerReceiptLookupParse {
    val trimmedSale = normalizeScannedReceiptCode(saleInput)
    val trimmedOp = operationInput.trim()
    val saleId = if (trimmedSale.isEmpty()) null else runCatching { DomainId(trimmedSale) }.getOrNull()
    val opId = if (trimmedOp.isEmpty()) null else runCatching { DomainId(trimmedOp) }.getOrNull()
    return CustomerReceiptLookupParse(
        saleId = saleId,
        operationId = opId,
        saleIdInvalid = trimmedSale.isNotEmpty() && saleId == null,
        operationIdInvalid = trimmedOp.isNotEmpty() && opId == null,
    )
}

internal fun extractCustomerReceiptLookupInputs(search: String): Pair<String, String>? {
    val trimmed = search.trim()
    return when {
        trimmed.startsWith("customer-receipt:") -> trimmed.removePrefix("customer-receipt:") to ""
        trimmed.startsWith("customer-receipt-event:") -> {
            val parts = trimmed.removePrefix("customer-receipt-event:").split(':')
            if (parts.size == 2) parts[0] to parts[1] else null
        }
        else -> null
    }
}

@Composable
internal fun CustomerReceiptLookupFields(
    currentSearch: String,
    enabled: Boolean,
    onLookup: (String) -> Unit,
) {
    var saleInput by remember { mutableStateOf(extractCustomerReceiptLookupInputs(currentSearch)?.first.orEmpty()) }
    var operationInput by remember { mutableStateOf(extractCustomerReceiptLookupInputs(currentSearch)?.second.orEmpty()) }
    LaunchedEffect(currentSearch) {
        extractCustomerReceiptLookupInputs(currentSearch)?.let { (sale, op) ->
            if (sale != saleInput) saleInput = sale
            if (op != operationInput) operationInput = op
        }
    }
    val parsed = remember(saleInput, operationInput) { parseCustomerReceiptLookup(saleInput, operationInput) }
    val invalidIdMessage = posText(Res.string.pos_register_enter_a_valid_uuid_for_example_00000_en, Res.string.pos_register_enter_a_valid_uuid_for_example_00000_ar)
    PosCard(padding = PaddingValues(16.dp)) {
        CardHeading(
            posText(Res.string.pos_w12_b2_search_receipt_en, Res.string.pos_w12_b2_search_receipt_ar),
            posText(Res.string.pos_w12_b2_search_receipt_sub_en, Res.string.pos_w12_b2_search_receipt_sub_ar),
        )
        OutlinedTextField(
            value = saleInput,
            onValueChange = { raw ->
                saleInput = raw.replace("\r", "").replace("\n", "").take(96)
            },
            enabled = enabled,
            singleLine = true,
            isError = parsed.saleIdInvalid,
            shape = RoundedCornerShape(12.dp),
            leadingIcon = { PosIcon(Glyph.SEARCH, tint = Muted, size = 18.dp) },
            trailingIcon = if (saleInput.isNotEmpty() && enabled) {
                {
                    IconButton(
                        onClick = { saleInput = "" },
                        modifier = Modifier.touchTarget(),
                    ) {
                        PosIcon(
                            glyph = Glyph.CLOSE,
                            description = posText(Res.string.pos_w12_b2_clear_input_en, Res.string.pos_w12_b2_clear_input_ar),
                            tint = Muted,
                            size = 16.dp,
                        )
                    }
                }
            } else null,
            label = { Text(posText(Res.string.pos_register_sale_id_en, Res.string.pos_register_sale_id_ar)) },
            placeholder = {
                Text(posText(Res.string.pos_w12_b2_search_receipt_placeholder_en, Res.string.pos_w12_b2_search_receipt_placeholder_ar))
            },
            supportingText = {
                Text(if (parsed.saleIdInvalid) invalidIdMessage else posText(Res.string.pos_register_required_paid_sale_uuid_en, Res.string.pos_register_required_paid_sale_uuid_ar))
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { parsed.selector?.let(onLookup) }),
            modifier = Modifier.fillMaxWidth().semantics {
                if (parsed.saleIdInvalid) error(invalidIdMessage)
            },
        )
        ExpandableDetailsSection(
            title = posText(Res.string.pos_w12_b2_support_details_en, Res.string.pos_w12_b2_support_details_ar),
            subtitle = posText(Res.string.pos_w12_b2_receipt_support_sub_en, Res.string.pos_w12_b2_receipt_support_sub_ar),
            initiallyExpanded = remember { operationInput.isNotEmpty() },
            tag = "customer-receipt-support-details",
        ) {
            OutlinedTextField(
                value = operationInput,
                onValueChange = { operationInput = it.take(64) },
                enabled = enabled,
                singleLine = true,
                isError = parsed.operationIdInvalid,
                shape = RoundedCornerShape(12.dp),
                label = { Text(posText(Res.string.pos_register_original_operation_id_optional_en, Res.string.pos_register_original_operation_id_optional_ar)) },
                supportingText = {
                    Text(if (parsed.operationIdInvalid) invalidIdMessage else posText(Res.string.pos_register_optional_original_observation_operat_en, Res.string.pos_register_optional_original_observation_operat_ar))
                },
                modifier = Modifier.fillMaxWidth().semantics {
                    if (parsed.operationIdInvalid) error(invalidIdMessage)
                },
            )
        }
        PosPrimaryButton(
            text = posText(Res.string.pos_register_look_up_original_receipt_en, Res.string.pos_register_look_up_original_receipt_ar),
            onClick = { parsed.selector?.let(onLookup) },
            enabled = enabled && parsed.selector != null,
            glyph = Glyph.SEARCH,
        )
    }
}

package com.ukkera.pos.app.ui

import com.ukkera.pos.app.resources.Res
import com.ukkera.pos.app.resources.pos_w18_activity_cafe_ar
import com.ukkera.pos.app.resources.pos_w18_activity_cafe_en
import com.ukkera.pos.app.resources.pos_w18_activity_clothing_ar
import com.ukkera.pos.app.resources.pos_w18_activity_clothing_en
import com.ukkera.pos.app.resources.pos_w18_activity_general_ar
import com.ukkera.pos.app.resources.pos_w18_activity_general_en
import com.ukkera.pos.app.resources.pos_w18_activity_restaurant_ar
import com.ukkera.pos.app.resources.pos_w18_activity_restaurant_en
import com.ukkera.pos.app.resources.pos_w18_activity_retail_ar
import com.ukkera.pos.app.resources.pos_w18_activity_retail_en
import com.ukkera.pos.app.resources.pos_w18_activity_supermarket_ar
import com.ukkera.pos.app.resources.pos_w18_activity_supermarket_en
import com.ukkera.pos.app.resources.pos_w18_status_cancelled_ar
import com.ukkera.pos.app.resources.pos_w18_status_cancelled_en
import com.ukkera.pos.app.resources.pos_w18_status_completed_ar
import com.ukkera.pos.app.resources.pos_w18_status_completed_en
import com.ukkera.pos.app.resources.pos_w18_status_failed_ar
import com.ukkera.pos.app.resources.pos_w18_status_failed_en
import com.ukkera.pos.app.resources.pos_w18_status_in_progress_ar
import com.ukkera.pos.app.resources.pos_w18_status_in_progress_en
import com.ukkera.pos.app.resources.pos_w18_status_pending_ar
import com.ukkera.pos.app.resources.pos_w18_status_pending_en
import com.ukkera.pos.app.resources.pos_w18_status_unresolved_ar
import com.ukkera.pos.app.resources.pos_w18_status_unresolved_en
import com.ukkera.pos.app.resources.pos_w18_tender_card_ar
import com.ukkera.pos.app.resources.pos_w18_tender_card_en
import com.ukkera.pos.app.resources.pos_w18_tender_cash_ar
import com.ukkera.pos.app.resources.pos_w18_tender_cash_en
import com.ukkera.pos.app.resources.pos_w18_tender_credit_ar
import com.ukkera.pos.app.resources.pos_w18_tender_credit_en
import com.ukkera.pos.app.resources.pos_w18_tender_transfer_ar
import com.ukkera.pos.app.resources.pos_w18_tender_transfer_en
import com.ukkera.pos.app.resources.pos_w18_tender_wallet_ar
import com.ukkera.pos.app.resources.pos_w18_tender_wallet_en
import com.ukkera.pos.app.resources.pos_w18_unit_kg_ar
import com.ukkera.pos.app.resources.pos_w18_unit_kg_en
import com.ukkera.pos.types.Currency

private val TRAINING_CASH_INT_REGEX = Regex("(?:0|[1-9][0-9]{0,6})")
private val TRAINING_CASH_DECIMAL_REGEXES: Map<Int, Regex> = (1..6).associateWith { decimals ->
    Regex("(?:0|[1-9][0-9]{0,6})(?:\\.[0-9]{1,$decimals})?")
}

/** A scalar input parser, not a float conversion. Counts are bounded for the training drawer only. */
public fun parseTrainingCash(input: String, currency: Currency = Currency.EGP): Long? {
    val normalized = com.ukkera.pos.app.training.TrainingWorkspace.normalizeSearch(input).replace('٫', '.')
    val decimals = currency.fractionDigits
    val pattern = if (decimals <= 0) {
        TRAINING_CASH_INT_REGEX
    } else {
        TRAINING_CASH_DECIMAL_REGEXES[decimals] ?: Regex("(?:0|[1-9][0-9]{0,6})(?:\\.[0-9]{1,$decimals})?")
    }
    if (!pattern.matches(normalized)) return null
    val parts = normalized.split('.')
    var scale = 1L
    repeat(decimals) { scale *= 10L }
    return parts[0].toLong() * scale + (parts.getOrNull(1)?.padEnd(decimals, '0')?.toLong() ?: 0L)
}

internal fun formatWeightKgLabel(kgText: String, language: AppLanguage): String {
    val unit = posResolvedText(language, Res.string.pos_w18_unit_kg_en, Res.string.pos_w18_unit_kg_ar)
    return "${language.digits(kgText)} $unit"
}

internal fun localizedTenderLabel(raw: String, language: AppLanguage): String {
    return when (raw.trim().uppercase().replace('-', '_').replace(' ', '_')) {
        "CASH" -> posResolvedText(language, Res.string.pos_w18_tender_cash_en, Res.string.pos_w18_tender_cash_ar)
        "CARD", "DEBIT_CARD", "CREDIT_CARD", "POS_CARD", "EXTERNAL_CARD" ->
            posResolvedText(language, Res.string.pos_w18_tender_card_en, Res.string.pos_w18_tender_card_ar)
        "TRANSFER", "BANK_TRANSFER", "WIRE", "INSTAPAY" ->
            posResolvedText(language, Res.string.pos_w18_tender_transfer_en, Res.string.pos_w18_tender_transfer_ar)
        "WALLET", "E_WALLET", "MOBILE_WALLET" ->
            posResolvedText(language, Res.string.pos_w18_tender_wallet_en, Res.string.pos_w18_tender_wallet_ar)
        "CREDIT", "ACCOUNT", "ACCOUNT_CREDIT", "STORE_CREDIT" ->
            posResolvedText(language, Res.string.pos_w18_tender_credit_en, Res.string.pos_w18_tender_credit_ar)
        else -> humanizePlainCode(raw)
    }
}

internal fun localizedRecoveryStatusLabel(raw: String, language: AppLanguage): String {
    return when (raw.trim().uppercase().replace('-', '_').replace(' ', '_')) {
        "PENDING", "QUEUED", "STAGED", "OPEN" ->
            posResolvedText(language, Res.string.pos_w18_status_pending_en, Res.string.pos_w18_status_pending_ar)
        "UNRESOLVED", "DISPATCH_UNRESOLVED", "AWAITING_CONFIRMATION", "UNCERTAIN", "NEEDS_RESOLUTION" ->
            posResolvedText(language, Res.string.pos_w18_status_unresolved_en, Res.string.pos_w18_status_unresolved_ar)
        "IN_PROGRESS", "STARTED", "RUNNING", "DISPATCHED", "ACTIVE" ->
            posResolvedText(language, Res.string.pos_w18_status_in_progress_en, Res.string.pos_w18_status_in_progress_ar)
        "COMPLETED", "RECORDED", "APPLIED", "RESOLVED", "SETTLED", "DONE" ->
            posResolvedText(language, Res.string.pos_w18_status_completed_en, Res.string.pos_w18_status_completed_ar)
        "FAILED", "REJECTED", "DECLINED", "NOT_PAID", "ERROR" ->
            posResolvedText(language, Res.string.pos_w18_status_failed_en, Res.string.pos_w18_status_failed_ar)
        "CANCELLED", "CANCELED", "VOIDED", "ABANDONED" ->
            posResolvedText(language, Res.string.pos_w18_status_cancelled_en, Res.string.pos_w18_status_cancelled_ar)
        else -> humanizePlainCode(raw)
    }
}

internal fun localizedBusinessActivityLabel(raw: String, language: AppLanguage): String {
    return when (raw.trim().uppercase().replace('-', '_').replace(' ', '_')) {
        "RESTAURANT", "DINING", "FOOD_RESTAURANT" ->
            posResolvedText(language, Res.string.pos_w18_activity_restaurant_en, Res.string.pos_w18_activity_restaurant_ar)
        "CAFE", "COFFEE", "COFFEE_SHOP", "FOOD_CAFE" ->
            posResolvedText(language, Res.string.pos_w18_activity_cafe_en, Res.string.pos_w18_activity_cafe_ar)
        "CLOTHING", "APPAREL", "FASHION" ->
            posResolvedText(language, Res.string.pos_w18_activity_clothing_en, Res.string.pos_w18_activity_clothing_ar)
        "SUPERMARKET", "GROCERY", "MARKET" ->
            posResolvedText(language, Res.string.pos_w18_activity_supermarket_en, Res.string.pos_w18_activity_supermarket_ar)
        "RETAIL", "RETAIL_STORE" ->
            posResolvedText(language, Res.string.pos_w18_activity_retail_en, Res.string.pos_w18_activity_retail_ar)
        "GENERAL", "GENERAL_STORE", "MIXED" ->
            posResolvedText(language, Res.string.pos_w18_activity_general_en, Res.string.pos_w18_activity_general_ar)
        else -> humanizePlainCode(raw)
    }
}

private fun humanizePlainCode(raw: String): String =
    raw.trim()
        .replace('_', ' ')
        .replace('-', ' ')
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .joinToString(" ") { part ->
            part.lowercase().replaceFirstChar { ch -> ch.uppercaseChar() }
        }
        .ifEmpty { raw }

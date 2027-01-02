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
import com.ukkera.pos.app.resources.pos_w19_activity_bakery_ar
import com.ukkera.pos.app.resources.pos_w19_activity_bakery_en
import com.ukkera.pos.app.resources.pos_w19_activity_electronics_ar
import com.ukkera.pos.app.resources.pos_w19_activity_electronics_en
import com.ukkera.pos.app.resources.pos_w19_activity_pharmacy_ar
import com.ukkera.pos.app.resources.pos_w19_activity_pharmacy_en
import com.ukkera.pos.app.resources.pos_w19_status_other_ar
import com.ukkera.pos.app.resources.pos_w19_status_other_en
import com.ukkera.pos.app.resources.pos_w19_tender_cheque_ar
import com.ukkera.pos.app.resources.pos_w19_tender_cheque_en
import com.ukkera.pos.app.resources.pos_w19_tender_loyalty_ar
import com.ukkera.pos.app.resources.pos_w19_tender_loyalty_en
import com.ukkera.pos.app.resources.pos_w19_tender_other_ar
import com.ukkera.pos.app.resources.pos_w19_tender_other_en
import com.ukkera.pos.app.resources.pos_w19_tender_voucher_ar
import com.ukkera.pos.app.resources.pos_w19_tender_voucher_en
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.UtcInstant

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

// ---------------------------------------------------------------------------
// Store-Timezone-Aware Date / Time / Period Formatting Wrappers
// ---------------------------------------------------------------------------

public fun formatStoreDateTime(
    epochMillis: Long,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
    style: PosDateTimeStyle = PosDateTimeStyle.COMPACT,
): String = formatPosDateTime(
    epochMillis = epochMillis,
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
    use24Hour = use24Hour,
    style = style,
)

public fun formatStoreDateTime(
    isoOrDate: String,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
    style: PosDateTimeStyle = PosDateTimeStyle.COMPACT,
): String = formatPosDateTime(
    isoOrDate = isoOrDate,
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
    use24Hour = use24Hour,
    style = style,
)

public fun formatStoreDateTime(
    instant: UtcInstant,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
    style: PosDateTimeStyle = PosDateTimeStyle.COMPACT,
): String = formatPosDateTime(
    isoOrDate = instant.canonicalString(),
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
    use24Hour = use24Hour,
    style = style,
)

public fun formatStoreDate(
    epochMillis: Long,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String = formatPosDate(
    epochMillis = epochMillis,
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
)

public fun formatStoreDate(
    isoDateOrInstant: String,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String = formatPosDate(
    isoDateOrInstant = isoDateOrInstant,
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
)

public fun formatStoreDate(
    instant: UtcInstant,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String = formatPosDate(
    isoDateOrInstant = instant.canonicalString(),
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
)

public fun formatStoreTime(
    epochMillis: Long,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
): String = formatPosTime(
    epochMillis = epochMillis,
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
    use24Hour = use24Hour,
)

public fun formatStoreTime(
    isoDateTime: String,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
): String = formatPosTime(
    isoDateTime = isoDateTime,
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
    use24Hour = use24Hour,
)

public fun formatStoreTime(
    instant: UtcInstant,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
    use24Hour: Boolean = false,
): String = formatPosTime(
    isoDateTime = instant.canonicalString(),
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
    use24Hour = use24Hour,
)

public fun formatStoreInclusiveDateRange(
    fromIso: String?,
    throughExclusiveIso: String?,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String = formatInclusiveDateRange(
    fromIso = fromIso,
    throughExclusiveIso = throughExclusiveIso,
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
)

public fun formatStoreInclusiveDateRange(
    fromInclusive: UtcInstant?,
    throughExclusive: UtcInstant?,
    language: AppLanguage,
    utcOffsetMinutes: Int = 0,
): String = formatInclusiveDateRange(
    fromIso = fromInclusive?.canonicalString(),
    throughExclusiveIso = throughExclusive?.canonicalString(),
    language = language,
    utcOffsetMinutes = utcOffsetMinutes,
)

// ---------------------------------------------------------------------------
// Localized Commercial Labels (Zero Raw English Fallbacks in Arabic)
// ---------------------------------------------------------------------------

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
        "CHECK", "CHEQUE", "BANK_CHECK" ->
            posResolvedText(language, Res.string.pos_w19_tender_cheque_en, Res.string.pos_w19_tender_cheque_ar)
        "VOUCHER", "COUPON", "GIFT_CARD", "GIFT_VOUCHER" ->
            posResolvedText(language, Res.string.pos_w19_tender_voucher_en, Res.string.pos_w19_tender_voucher_ar)
        "LOYALTY", "POINTS", "LOYALTY_POINTS" ->
            posResolvedText(language, Res.string.pos_w19_tender_loyalty_en, Res.string.pos_w19_tender_loyalty_ar)
        else -> posResolvedText(language, Res.string.pos_w19_tender_other_en, Res.string.pos_w19_tender_other_ar)
    }
}

internal fun localizedRecoveryStatusLabel(raw: String, language: AppLanguage): String {
    val norm = raw.trim().uppercase().replace('-', '_').replace(' ', '_')
    return when (norm) {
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
        "CANCELLED", "CANCELED", "VOIDED", "VOID", "ABANDONED" ->
            posResolvedText(language, Res.string.pos_w18_status_cancelled_en, Res.string.pos_w18_status_cancelled_ar)
        else -> {
            val humanized = humanizeRecordStatus(raw, language).label
            val looksRawMachineCode = humanized == raw.trim() || humanized == "\u2066${raw.trim()}\u2069"
            if (looksRawMachineCode && language == AppLanguage.ARABIC) {
                posResolvedText(language, Res.string.pos_w19_status_other_en, Res.string.pos_w19_status_other_ar)
            } else if (looksRawMachineCode && raw.isBlank()) {
                posResolvedText(language, Res.string.pos_w19_status_other_en, Res.string.pos_w19_status_other_ar)
            } else {
                humanized
            }
        }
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
        "PHARMACY", "DRUGSTORE" ->
            posResolvedText(language, Res.string.pos_w19_activity_pharmacy_en, Res.string.pos_w19_activity_pharmacy_ar)
        "BAKERY", "PASTRY" ->
            posResolvedText(language, Res.string.pos_w19_activity_bakery_en, Res.string.pos_w19_activity_bakery_ar)
        "ELECTRONICS", "TECH_STORE" ->
            posResolvedText(language, Res.string.pos_w19_activity_electronics_en, Res.string.pos_w19_activity_electronics_ar)
        "GENERAL", "GENERAL_STORE", "MIXED" ->
            posResolvedText(language, Res.string.pos_w18_activity_general_en, Res.string.pos_w18_activity_general_ar)
        else -> posResolvedText(language, Res.string.pos_w18_activity_general_en, Res.string.pos_w18_activity_general_ar)
    }
}

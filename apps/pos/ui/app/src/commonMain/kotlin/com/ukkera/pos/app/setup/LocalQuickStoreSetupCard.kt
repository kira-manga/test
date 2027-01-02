package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.PosDropdownField
import com.ukkera.pos.app.ui.PosDropdownOption
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.normalizeNumericInput
import com.ukkera.pos.app.ui.percentToBasisPoints
import com.ukkera.pos.app.ui.posFilterChipColors
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.app.ui.posText
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.Currency

private val OWNER_LOGIN_REGEX: Regex = Regex("[a-z][a-z0-9._-]{2,63}")
private val VAT_RATE_PRESETS: List<String> = listOf("0", "5", "14", "15")

/**
 * Single-account commercial Master store setup.
 *
 * Replaces the legacy multi-role Installer + Company Head + First Employee 6-step ceremony
 * with ONE intuitive form (branch details + one Manager/Super-User account) while preserving
 * full cryptographic root signing, OS key custody, mTLS, and Master-enforced RBAC under the hood.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CreateYourStoreCard(
    enabled: Boolean,
    initialCurrency: Currency = Currency.EGP,
    onCreateStore: (LocalSetupQuickBranchInput, CharArray) -> Unit,
) {
    val language = LocalAppLanguage.current
    var branchName by remember { mutableStateOf("") }
    var businessType by remember { mutableStateOf(LocalBusinessType.RETAIL) }
    var currency by remember(initialCurrency) { mutableStateOf(initialCurrency) }
    var taxRate by remember { mutableStateOf("0") }
    var ownerName by remember { mutableStateOf("") }
    var ownerLogin by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (enabled) submitting = false
    }

    DisposableEffect(Unit) {
        onDispose {
            password = ""
            confirmPassword = ""
        }
    }

    val cleanBranch = branchName.trim()
    val cleanOwnerName = ownerName.trim()
    val cleanLogin = ownerLogin.trim().lowercase()
    val normalizedTax = normalizeNumericInput(taxRate)
    val taxBps = if (normalizedTax.isEmpty()) 0 else percentToBasisPoints(normalizedTax)
    val taxValid = taxBps != null && taxBps in 0..10_000

    val branchError = if ((submitted || branchName.isNotEmpty()) && cleanBranch.isBlank()) {
        posText(Res.string.pos_setup_enter_a_name_en, Res.string.pos_setup_enter_a_name_ar)
    } else null
    val taxError = if ((submitted || taxRate.isNotEmpty()) && !taxValid) {
        posText(Res.string.pos_w12_b1_tax_rate_range_error_en, Res.string.pos_w12_b1_tax_rate_range_error_ar)
    } else null
    val ownerNameError = if ((submitted || ownerName.isNotEmpty()) && cleanOwnerName.isBlank()) {
        posText(Res.string.pos_setup_enter_a_name_en, Res.string.pos_setup_enter_a_name_ar)
    } else null
    val loginValid = OWNER_LOGIN_REGEX.matches(cleanLogin)
    val loginError = if ((submitted || ownerLogin.isNotEmpty()) && !loginValid) {
        posText(
            Res.string.pos_setup_use_3_64_characters_a_z_0_9_starting_en,
            Res.string.pos_setup_use_3_64_characters_a_z_0_9_starting_ar,
        )
    } else null
    val pwdError = if (submitted && password.length < 6) {
        posText(Res.string.pos_setup_at_least_characters_en, Res.string.pos_setup_at_least_characters_ar, 6)
    } else {
        passwordError(password, min = 6)
    }
    val confirmError = if ((submitted || confirmPassword.isNotEmpty()) && confirmPassword != password) {
        posText(Res.string.pos_setup_passwords_must_match_en, Res.string.pos_setup_passwords_must_match_ar)
    } else null

    val formReady = enabled &&
        cleanBranch.isNotBlank() &&
        taxValid &&
        cleanOwnerName.isNotBlank() &&
        loginValid &&
        password.length in 6..256 &&
        password == confirmPassword

    val currencyOptions = remember(language) {
        Currency.entries.map { option ->
            val fullName = currencyFullName(option, language)
            val codeLabel = if (language == AppLanguage.ARABIC) {
                BilingualRtlFormatting.isolateCode(option.name)
            } else {
                option.name
            }
            PosDropdownOption(
                value = option,
                label = "$codeLabel · $fullName",
                badge = if (language == AppLanguage.ARABIC) language.currencyLabel(option) else null,
            )
        }
    }

    fun submit() {
        submitted = true
        if (!formReady || submitting) return
        submitting = true
        val owned = password.toCharArray()
        password = ""
        confirmPassword = ""
        val input = LocalSetupQuickBranchInput(
            branchName = cleanBranch,
            businessType = businessType,
            currencyCode = currency.name,
            taxRatePercent = normalizedTax.ifBlank { "0" },
            ownerDisplayName = cleanOwnerName,
            ownerLogin = cleanLogin,
            protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
        )
        try {
            onCreateStore(input, owned)
        } finally {
            owned.fill('\u0000')
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeading(
            title = posText(Res.string.pos_setup_create_your_store_en, Res.string.pos_setup_create_your_store_ar),
            subtitle = posText(Res.string.pos_setup_create_your_store_sub_en, Res.string.pos_setup_create_your_store_sub_ar),
        )
        SetupInput(
            value = branchName,
            change = { branchName = it },
            label = posText(Res.string.pos_setup_store_branch_name_en, Res.string.pos_setup_store_branch_name_ar),
            enabled = enabled,
            maximum = 160,
            error = branchError,
        )
        Text(
            text = posText(Res.string.pos_setup_business_type_en, Res.string.pos_setup_business_type_ar),
            style = MaterialTheme.typography.labelLarge,
            color = Muted,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LocalBusinessType.entries.forEach { type ->
                FilterChip(
                    selected = businessType == type,
                    enabled = enabled,
                    onClick = { businessType = type },
                    colors = posFilterChipColors(),
                    label = { Text(businessTypeLabel(type)) },
                    modifier = Modifier.touchTarget(),
                )
            }
        }
        PosDropdownField(
            selected = currency,
            options = currencyOptions,
            onSelect = { currency = it },
            label = posText(Res.string.pos_r2_currency_store_currency_en, Res.string.pos_r2_currency_store_currency_ar),
            enabled = enabled,
        )
        SetupInput(
            value = taxRate,
            change = { next ->
                val normalized = normalizeNumericInput(next)
                if (normalized.length <= 6 && normalized.count { it == '.' } <= 1 && normalized.all { it.isDigit() || it == '.' }) {
                    taxRate = normalized
                }
            },
            label = posText(Res.string.pos_setup_tax_rate_percent_en, Res.string.pos_setup_tax_rate_percent_ar),
            enabled = enabled,
            maximum = 6,
            error = taxError,
            keyboardType = KeyboardType.Decimal,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VAT_RATE_PRESETS.forEach { preset ->
                val presetBps = preset.toInt() * 100
                FilterChip(
                    selected = taxBps == presetBps,
                    enabled = enabled,
                    onClick = { taxRate = preset },
                    colors = posFilterChipColors(),
                    label = {
                        Text(
                            posText(
                                Res.string.pos_w12_b1_percent_chip_en,
                                Res.string.pos_w12_b1_percent_chip_ar,
                                language.digits(preset),
                            ),
                        )
                    },
                    modifier = Modifier.touchTarget(),
                )
            }
        }
        SectionHeading(
            title = posText(Res.string.pos_setup_manager_account_en, Res.string.pos_setup_manager_account_ar),
        )
        SetupInput(
            value = ownerName,
            change = { ownerName = it },
            label = posText(Res.string.pos_setup_manager_full_name_en, Res.string.pos_setup_manager_full_name_ar),
            enabled = enabled,
            maximum = 128,
            error = ownerNameError,
        )
        SetupInput(
            value = ownerLogin,
            change = { ownerLogin = it.lowercase() },
            label = posText(Res.string.pos_setup_manager_username_en, Res.string.pos_setup_manager_username_ar),
            enabled = enabled,
            maximum = 64,
            error = loginError,
        )
        SetupSecret(
            value = password,
            change = { password = it },
            label = posText(Res.string.pos_setup_password_en, Res.string.pos_setup_password_ar),
            enabled = enabled,
            error = pwdError,
        )
        SetupSecret(
            value = confirmPassword,
            change = { confirmPassword = it },
            label = posText(Res.string.pos_setup_confirm_password_en, Res.string.pos_setup_confirm_password_ar),
            enabled = enabled,
            submit = ::submit,
            error = confirmError,
        )
        PosPrimaryButton(
            text = posText(Res.string.pos_setup_create_store_btn_en, Res.string.pos_setup_create_store_btn_ar),
            onClick = ::submit,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled && !submitting,
        )
    }
}

private fun currencyFullName(currency: Currency, language: AppLanguage): String = when (currency) {
    Currency.EGP -> posResolvedText(language, Res.string.pos_w12_b1_currency_egp_en, Res.string.pos_w12_b1_currency_egp_ar)
    Currency.USD -> posResolvedText(language, Res.string.pos_w12_b1_currency_usd_en, Res.string.pos_w12_b1_currency_usd_ar)
    Currency.EUR -> posResolvedText(language, Res.string.pos_w12_b1_currency_eur_en, Res.string.pos_w12_b1_currency_eur_ar)
    Currency.GBP -> posResolvedText(language, Res.string.pos_w12_b1_currency_gbp_en, Res.string.pos_w12_b1_currency_gbp_ar)
    Currency.SAR -> posResolvedText(language, Res.string.pos_w12_b1_currency_sar_en, Res.string.pos_w12_b1_currency_sar_ar)
    Currency.AED -> posResolvedText(language, Res.string.pos_w12_b1_currency_aed_en, Res.string.pos_w12_b1_currency_aed_ar)
    Currency.QAR -> posResolvedText(language, Res.string.pos_w12_b1_currency_qar_en, Res.string.pos_w12_b1_currency_qar_ar)
    Currency.KWD -> posResolvedText(language, Res.string.pos_w12_b1_currency_kwd_en, Res.string.pos_w12_b1_currency_kwd_ar)
    Currency.BHD -> posResolvedText(language, Res.string.pos_w12_b1_currency_bhd_en, Res.string.pos_w12_b1_currency_bhd_ar)
    Currency.OMR -> posResolvedText(language, Res.string.pos_w12_b1_currency_omr_en, Res.string.pos_w12_b1_currency_omr_ar)
    Currency.JOD -> posResolvedText(language, Res.string.pos_w12_b1_currency_jod_en, Res.string.pos_w12_b1_currency_jod_ar)
}

@Composable
internal fun businessTypeLabel(type: LocalBusinessType): String = when (type) {
    LocalBusinessType.RETAIL -> posText(Res.string.pos_setup_btype_retail_en, Res.string.pos_setup_btype_retail_ar)
    LocalBusinessType.RESTAURANT -> posText(Res.string.pos_setup_btype_restaurant_en, Res.string.pos_setup_btype_restaurant_ar)
    LocalBusinessType.CAFE -> posText(Res.string.pos_setup_btype_cafe_en, Res.string.pos_setup_btype_cafe_ar)
    LocalBusinessType.CLOTHING -> posText(Res.string.pos_setup_btype_clothing_en, Res.string.pos_setup_btype_clothing_ar)
    LocalBusinessType.SUPERMARKET -> posText(Res.string.pos_setup_btype_supermarket_en, Res.string.pos_setup_btype_supermarket_ar)
}

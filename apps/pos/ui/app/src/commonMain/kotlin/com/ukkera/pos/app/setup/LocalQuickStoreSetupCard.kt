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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.SectionHeading
import com.ukkera.pos.app.ui.posFilterChipColors
import com.ukkera.pos.app.ui.posText
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.Currency

private val OWNER_LOGIN_REGEX: Regex = Regex("[a-z][a-z0-9._-]{2,63}")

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

    DisposableEffect(Unit) {
        onDispose {
            password = ""
            confirmPassword = ""
        }
    }

    val cleanBranch = branchName.trim()
    val cleanOwnerName = ownerName.trim()
    val cleanLogin = ownerLogin.trim().lowercase()

    val branchError = if ((submitted || branchName.isNotEmpty()) && cleanBranch.isBlank()) {
        posText(Res.string.pos_setup_enter_a_name_en, Res.string.pos_setup_enter_a_name_ar)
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
    val pwdError = passwordError(password, min = 6)
    val confirmError = if ((submitted || confirmPassword.isNotEmpty()) && confirmPassword != password) {
        posText(Res.string.pos_setup_passwords_must_match_en, Res.string.pos_setup_passwords_must_match_ar)
    } else null

    val formReady = enabled &&
        cleanBranch.isNotBlank() &&
        cleanOwnerName.isNotBlank() &&
        loginValid &&
        password.length in 6..256 &&
        password == confirmPassword

    fun submit() {
        submitted = true
        if (!formReady) return
        val owned = password.toCharArray()
        password = ""
        confirmPassword = ""
        val input = LocalSetupQuickBranchInput(
            branchName = cleanBranch,
            businessType = businessType,
            currencyCode = currency.name,
            taxRatePercent = taxRate.trim().ifBlank { "0" },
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
        Text(
            text = posText(Res.string.pos_r2_currency_store_currency_en, Res.string.pos_r2_currency_store_currency_ar),
            style = MaterialTheme.typography.labelLarge,
            color = Muted,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Currency.entries.forEach { option ->
                val chipLabel = if (language == AppLanguage.ARABIC) {
                    "${BilingualRtlFormatting.isolateCode(option.name)} · ${language.currencyLabel(option)}"
                } else {
                    option.name
                }
                FilterChip(
                    selected = currency == option,
                    enabled = enabled,
                    onClick = { currency = option },
                    colors = posFilterChipColors(),
                    label = { Text(chipLabel) },
                    modifier = Modifier.touchTarget(),
                )
            }
        }
        SetupInput(
            value = taxRate,
            change = { next ->
                if (next.length <= 6 && next.count { it == '.' } <= 1 && next.all { it.isDigit() || it == '.' }) {
                    taxRate = next
                }
            },
            label = posText(Res.string.pos_setup_tax_rate_percent_en, Res.string.pos_setup_tax_rate_percent_ar),
            enabled = enabled,
            maximum = 6,
        )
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
            enabled = formReady,
        )
    }
}

@Composable
internal fun businessTypeLabel(type: LocalBusinessType): String = when (type) {
    LocalBusinessType.RETAIL -> posText(Res.string.pos_setup_btype_retail_en, Res.string.pos_setup_btype_retail_ar)
    LocalBusinessType.RESTAURANT -> posText(Res.string.pos_setup_btype_restaurant_en, Res.string.pos_setup_btype_restaurant_ar)
    LocalBusinessType.CAFE -> posText(Res.string.pos_setup_btype_cafe_en, Res.string.pos_setup_btype_cafe_ar)
    LocalBusinessType.CLOTHING -> posText(Res.string.pos_setup_btype_clothing_en, Res.string.pos_setup_btype_clothing_ar)
    LocalBusinessType.SUPERMARKET -> posText(Res.string.pos_setup_btype_supermarket_en, Res.string.pos_setup_btype_supermarket_ar)
}

package com.ukkera.pos.app.setup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.SelfOwnedInstalledIdentityTargetKindV2
import com.ukkera.pos.security.SelfOwnedInstalledIdentityTargetV2
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedLinuxServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedLinuxUiIdentityV2
import com.ukkera.pos.security.SelfOwnedMacServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedMacUiIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsPackagedAppIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsPackagedServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsServiceIdentityV2
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.posLocalText
import com.ukkera.pos.app.ui.posResolvedText

/** Bilingual label/value pair for rendering native/installed application identity DATA. */
@Immutable
internal data class LocalSetupInstalledIdentityField(
    val englishLabel: String,
    val arabicLabel: String,
    val value: String,
    val localizedValue: LocalText? = null,
)

internal fun localizedInstalledIdentityKind(kind: SelfOwnedInstalledIdentityTargetKindV2): LocalText = when (kind) {
    SelfOwnedInstalledIdentityTargetKindV2.WINDOWS_PACKAGED_APP_V1 -> posLocalText(Res.string.pos_w19_stp_id_kind_win_pkg_app_en, Res.string.pos_w19_stp_id_kind_win_pkg_app_ar)
    SelfOwnedInstalledIdentityTargetKindV2.WINDOWS_PACKAGED_SERVICE_V1 -> posLocalText(Res.string.pos_w19_stp_id_kind_win_pkg_svc_en, Res.string.pos_w19_stp_id_kind_win_pkg_svc_ar)
    SelfOwnedInstalledIdentityTargetKindV2.WINDOWS_SERVICE_V1 -> posLocalText(Res.string.pos_w19_stp_id_kind_win_svc_en, Res.string.pos_w19_stp_id_kind_win_svc_ar)
    SelfOwnedInstalledIdentityTargetKindV2.MACOS_UI_V1 -> posLocalText(Res.string.pos_w19_stp_id_kind_mac_ui_en, Res.string.pos_w19_stp_id_kind_mac_ui_ar)
    SelfOwnedInstalledIdentityTargetKindV2.MACOS_SERVICE_V1 -> posLocalText(Res.string.pos_w19_stp_id_kind_mac_svc_en, Res.string.pos_w19_stp_id_kind_mac_svc_ar)
    SelfOwnedInstalledIdentityTargetKindV2.IOS_ACTIVE_APP_V1 -> posLocalText(Res.string.pos_w19_stp_id_kind_ios_app_en, Res.string.pos_w19_stp_id_kind_ios_app_ar)
    SelfOwnedInstalledIdentityTargetKindV2.LINUX_UI_V1 -> posLocalText(Res.string.pos_w19_stp_id_kind_linux_ui_en, Res.string.pos_w19_stp_id_kind_linux_ui_ar)
    SelfOwnedInstalledIdentityTargetKindV2.LINUX_SERVICE_V1 -> posLocalText(Res.string.pos_w19_stp_id_kind_linux_svc_en, Res.string.pos_w19_stp_id_kind_linux_svc_ar)
}

/**
 * Extracts review fields for an SDK-bound pairing identity without invoking the Android-only
 * [LocalDevicePairingSdkIdentityV2.nativeApplication] accessor on desktop/non-Android identities.
 */
internal fun sdkIdentityInstalledApplicationFields(
    identity: LocalDevicePairingSdkIdentityV2,
): List<LocalSetupInstalledIdentityField> = sdkIdentityInstalledApplicationFields(
    installedApplication = identity.installedApplication,
    readAndroidFields = {
        val installed = identity.nativeApplication
        androidInstalledApplicationFields(
            applicationId = installed.applicationId,
            applicationUid = installed.applicationUid,
            apkSignerSha256 = installed.apkSignerSha256,
            androidIdCommitment = installed.androidIdCommitment,
        )
    },
)

internal fun sdkIdentityInstalledApplicationFields(
    installedApplication: SelfOwnedInstalledIdentityTargetV2?,
    readAndroidFields: () -> List<LocalSetupInstalledIdentityField>,
): List<LocalSetupInstalledIdentityField> =
    if (installedApplication != null) installedIdentityTargetFields(installedApplication, masterPrefix = false)
    else readAndroidFields()

internal fun androidInstalledApplicationFields(
    applicationId: String,
    applicationUid: Int,
    apkSignerSha256: String,
    androidIdCommitment: String,
): List<LocalSetupInstalledIdentityField> = listOf(
    LocalSetupInstalledIdentityField(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_installed_application_id_en, Res.string.pos_setup_installed_application_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_installed_application_id_en, Res.string.pos_setup_installed_application_id_ar), applicationId),
    LocalSetupInstalledIdentityField(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_installed_application_uid_en, Res.string.pos_setup_installed_application_uid_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_installed_application_uid_en, Res.string.pos_setup_installed_application_uid_ar), applicationUid.toString()),
    LocalSetupInstalledIdentityField(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_installed_apk_signer_sha_256_en, Res.string.pos_setup_installed_apk_signer_sha_256_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_installed_apk_signer_sha_256_en, Res.string.pos_setup_installed_apk_signer_sha_256_ar), apkSignerSha256),
    LocalSetupInstalledIdentityField(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_original_android_id_commitment_en, Res.string.pos_setup_original_android_id_commitment_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_original_android_id_commitment_en, Res.string.pos_setup_original_android_id_commitment_ar), androidIdCommitment),
)

/** Exhaustive review fields for every [SelfOwnedInstalledIdentityTargetV2] platform variant. */
internal fun installedIdentityTargetFields(
    target: SelfOwnedInstalledIdentityTargetV2,
    masterPrefix: Boolean = false,
): List<LocalSetupInstalledIdentityField> {
    fun field(en: String, ar: String, value: String, localizedValue: LocalText? = null): LocalSetupInstalledIdentityField =
        if (masterPrefix) {
            LocalSetupInstalledIdentityField(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_master_a2bdf0_en, Res.string.pos_setup_master_a2bdf0_ar, en, ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_master_a2bdf0_en, Res.string.pos_setup_master_a2bdf0_ar, en, ar), value, localizedValue)
        } else {
            LocalSetupInstalledIdentityField(en.replaceFirstChar { it.uppercaseChar() }, ar, value, localizedValue)
        }
    val kindField = field(
        posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_installed_identity_kind_en, Res.string.pos_setup_installed_identity_kind_ar),
        posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_installed_identity_kind_en, Res.string.pos_setup_installed_identity_kind_ar),
        target.kind.name,
        localizedValue = localizedInstalledIdentityKind(target.kind),
    )
    return when (target) {
        is SelfOwnedWindowsPackagedAppIdentityV2 -> listOf(
            kindField,
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_windows_package_family_en, Res.string.pos_setup_windows_package_family_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_windows_package_family_en, Res.string.pos_setup_windows_package_family_ar), target.packageFamilyName),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_windows_application_user_model_id_en, Res.string.pos_setup_windows_application_user_model_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_windows_application_user_model_id_en, Res.string.pos_setup_windows_application_user_model_id_ar), target.applicationUserModelId),
        )
        is SelfOwnedWindowsPackagedServiceIdentityV2 -> listOf(
            kindField,
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_windows_package_family_en, Res.string.pos_setup_windows_package_family_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_windows_package_family_en, Res.string.pos_setup_windows_package_family_ar), target.packageFamilyName),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_windows_application_user_model_id_en, Res.string.pos_setup_windows_application_user_model_id_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_windows_application_user_model_id_en, Res.string.pos_setup_windows_application_user_model_id_ar), target.applicationUserModelId),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_windows_service_sid_en, Res.string.pos_setup_windows_service_sid_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_windows_service_sid_en, Res.string.pos_setup_windows_service_sid_ar), target.serviceSid),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_windows_service_account_sid_en, Res.string.pos_setup_windows_service_account_sid_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_windows_service_account_sid_en, Res.string.pos_setup_windows_service_account_sid_ar), target.serviceAccountSid),
        )
        is SelfOwnedWindowsServiceIdentityV2 -> listOf(
            kindField,
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_windows_service_sid_en, Res.string.pos_setup_windows_service_sid_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_windows_service_sid_en, Res.string.pos_setup_windows_service_sid_ar), target.serviceSid),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_windows_service_account_sid_en, Res.string.pos_setup_windows_service_account_sid_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_windows_service_account_sid_en, Res.string.pos_setup_windows_service_account_sid_ar), target.serviceAccountSid),
        )
        is SelfOwnedMacUiIdentityV2 -> listOf(
            kindField,
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_macos_signing_identifier_en, Res.string.pos_setup_macos_signing_identifier_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_macos_signing_identifier_en, Res.string.pos_setup_macos_signing_identifier_ar), target.signingIdentifier),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_macos_team_identifier_en, Res.string.pos_setup_macos_team_identifier_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_macos_team_identifier_en, Res.string.pos_setup_macos_team_identifier_ar), target.teamIdentifier),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_macos_designated_requirement_sha_256_en, Res.string.pos_setup_macos_designated_requirement_sha_256_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_macos_designated_requirement_sha_256_en, Res.string.pos_setup_macos_designated_requirement_sha_256_ar), target.designatedRequirementSha256),
        )
        is SelfOwnedMacServiceIdentityV2 -> listOf(
            kindField,
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_macos_signing_identifier_en, Res.string.pos_setup_macos_signing_identifier_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_macos_signing_identifier_en, Res.string.pos_setup_macos_signing_identifier_ar), target.signingIdentifier),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_macos_team_identifier_en, Res.string.pos_setup_macos_team_identifier_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_macos_team_identifier_en, Res.string.pos_setup_macos_team_identifier_ar), target.teamIdentifier),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_macos_designated_requirement_sha_256_en, Res.string.pos_setup_macos_designated_requirement_sha_256_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_macos_designated_requirement_sha_256_en, Res.string.pos_setup_macos_designated_requirement_sha_256_ar), target.designatedRequirementSha256),
        )
        is SelfOwnedIosActiveAppIdentityV2 -> listOf(
            kindField,
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_ios_bundle_identifier_en, Res.string.pos_setup_ios_bundle_identifier_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_ios_bundle_identifier_en, Res.string.pos_setup_ios_bundle_identifier_ar), target.bundleIdentifier),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_ios_app_id_group_en, Res.string.pos_setup_ios_app_id_group_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_ios_app_id_group_en, Res.string.pos_setup_ios_app_id_group_ar), target.appIdGroup),
        )
        is SelfOwnedLinuxUiIdentityV2 -> listOf(
            kindField,
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_linux_application_identifier_en, Res.string.pos_setup_linux_application_identifier_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_linux_application_identifier_en, Res.string.pos_setup_linux_application_identifier_ar), target.signingIdentifier),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_linux_user_uid_en, Res.string.pos_setup_linux_user_uid_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_linux_user_uid_en, Res.string.pos_setup_linux_user_uid_ar), target.uid.toString()),
        )
        is SelfOwnedLinuxServiceIdentityV2 -> listOf(
            kindField,
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_linux_service_identifier_en, Res.string.pos_setup_linux_service_identifier_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_linux_service_identifier_en, Res.string.pos_setup_linux_service_identifier_ar), target.signingIdentifier),
            field(posResolvedText(AppLanguage.ENGLISH, Res.string.pos_setup_linux_service_uid_en, Res.string.pos_setup_linux_service_uid_ar), posResolvedText(AppLanguage.ARABIC, Res.string.pos_setup_linux_service_uid_en, Res.string.pos_setup_linux_service_uid_ar), target.uid.toString()),
        )
    }
}

@Composable
internal fun InstalledIdentityFields(fields: List<LocalSetupInstalledIdentityField>) {
    val language = LocalAppLanguage.current
    fields.forEach { field ->
        val displayValue = field.localizedValue?.let { language.text(it) } ?: field.value
        ReviewField(
            language.text(LocalText(field.englishLabel, field.arabicLabel)),
            displayValue,
            code = field.localizedValue == null,
        )
    }
}

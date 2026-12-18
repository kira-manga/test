package com.ukkera.pos.app.setup

import androidx.compose.runtime.Composable
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.SelfOwnedInstalledIdentityTargetV2
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedLinuxServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedLinuxUiIdentityV2
import com.ukkera.pos.security.SelfOwnedMacServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedMacUiIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsPackagedAppIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsPackagedServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedWindowsServiceIdentityV2

/** Bilingual label/value pair for rendering native/installed application identity DATA. */
internal data class LocalSetupInstalledIdentityField(
    val englishLabel: String,
    val arabicLabel: String,
    val value: String,
)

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
    LocalSetupInstalledIdentityField("Installed application ID", "معرّف التطبيق المثبت", applicationId),
    LocalSetupInstalledIdentityField("Installed application UID", "معرّف مستخدم التطبيق المثبت", applicationUid.toString()),
    LocalSetupInstalledIdentityField("Installed APK signer SHA-256", "بصمة SHA-256 لموقّع APK المثبت", apkSignerSha256),
    LocalSetupInstalledIdentityField("Original Android ID commitment", "التزام معرّف Android الأصلي", androidIdCommitment),
)

/** Exhaustive review fields for every [SelfOwnedInstalledIdentityTargetV2] platform variant. */
internal fun installedIdentityTargetFields(
    target: SelfOwnedInstalledIdentityTargetV2,
    masterPrefix: Boolean = false,
): List<LocalSetupInstalledIdentityField> {
    fun field(en: String, ar: String, value: String): LocalSetupInstalledIdentityField =
        if (masterPrefix) {
            LocalSetupInstalledIdentityField("Master $en", "$ar للجهاز الرئيسي", value)
        } else {
            LocalSetupInstalledIdentityField(en.replaceFirstChar { it.uppercaseChar() }, ar, value)
        }
    val kindField = field("installed identity kind", "نوع الهوية المثبتة", target.kind.name)
    return when (target) {
        is SelfOwnedWindowsPackagedAppIdentityV2 -> listOf(
            kindField,
            field("Windows package family", "عائلة حزمة Windows", target.packageFamilyName),
            field("Windows application user model ID", "معرّف نموذج مستخدم تطبيق Windows", target.applicationUserModelId),
        )
        is SelfOwnedWindowsPackagedServiceIdentityV2 -> listOf(
            kindField,
            field("Windows package family", "عائلة حزمة Windows", target.packageFamilyName),
            field("Windows application user model ID", "معرّف نموذج مستخدم تطبيق Windows", target.applicationUserModelId),
            field("Windows service SID", "معرّف أمان خدمة Windows", target.serviceSid),
            field("Windows service account SID", "معرّف أمان حساب خدمة Windows", target.serviceAccountSid),
        )
        is SelfOwnedWindowsServiceIdentityV2 -> listOf(
            kindField,
            field("Windows service SID", "معرّف أمان خدمة Windows", target.serviceSid),
            field("Windows service account SID", "معرّف أمان حساب خدمة Windows", target.serviceAccountSid),
        )
        is SelfOwnedMacUiIdentityV2 -> listOf(
            kindField,
            field("macOS signing identifier", "معرّف توقيع macOS", target.signingIdentifier),
            field("macOS team identifier", "معرّف فريق macOS", target.teamIdentifier),
            field("macOS designated requirement SHA-256", "بصمة المتطلب المعيّن لـ macOS", target.designatedRequirementSha256),
        )
        is SelfOwnedMacServiceIdentityV2 -> listOf(
            kindField,
            field("macOS signing identifier", "معرّف توقيع macOS", target.signingIdentifier),
            field("macOS team identifier", "معرّف فريق macOS", target.teamIdentifier),
            field("macOS designated requirement SHA-256", "بصمة المتطلب المعيّن لـ macOS", target.designatedRequirementSha256),
        )
        is SelfOwnedIosActiveAppIdentityV2 -> listOf(
            kindField,
            field("iOS bundle identifier", "معرّف حزمة iOS", target.bundleIdentifier),
            field("iOS app ID group", "مجموعة معرّف تطبيق iOS", target.appIdGroup),
        )
        is SelfOwnedLinuxUiIdentityV2 -> listOf(
            kindField,
            field("Linux application identifier", "معرّف تطبيق Linux", target.signingIdentifier),
            field("Linux user UID", "معرّف مستخدم Linux", target.uid.toString()),
        )
        is SelfOwnedLinuxServiceIdentityV2 -> listOf(
            kindField,
            field("Linux service identifier", "معرّف خدمة Linux", target.signingIdentifier),
            field("Linux service UID", "معرّف مستخدم خدمة Linux", target.uid.toString()),
        )
    }
}

@Composable
internal fun InstalledIdentityFields(fields: List<LocalSetupInstalledIdentityField>) {
    fields.forEach { field ->
        ReviewField(t(field.englishLabel, field.arabicLabel), field.value)
    }
}

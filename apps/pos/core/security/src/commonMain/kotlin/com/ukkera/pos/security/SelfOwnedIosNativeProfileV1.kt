package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId

/**
 * Additive iPhone/iPad (iOS/iPadOS) original-target native custody profile (E3-028/029/012).
 *
 * Preserves frozen Android V1 bytes, desktop V2 platform discriminators (`WINDOWS`, `MACOS`),
 * and history formats 2-6 untouched. Every value here is inert DATA until the concrete iOS
 * native owner authenticates active-app code-signing evidence, POSIX private-container custody,
 * Darwin boot-session continuity, and Data Protection Keychain / Secure Enclave key possession.
 */
public object SelfOwnedIosNativeProfileV1 {
    public const val ID: String = "ukkera.installation/self-owned-ios-native/v1"
    public const val INTENT_DOMAIN: String = "native-ios-original-intent/v1"
    public const val BINDING_BODY_DOMAIN: String = "native-ios-binding-body/v1"
    public const val JOURNAL_AAD_DOMAIN: String = "native-ios-journal-aad/v1"
    public const val JOURNAL_SIGNATURE_DOMAIN: String = "native-ios-journal-signature/v1"
    public const val CLIENT_INTENT_AAD_DOMAIN: String = "native-ios-client-intent-aad/v1"
    public const val CLIENT_CREDENTIAL_AAD_DOMAIN: String = "native-ios-client-credential-aad/v1"
    public const val SDK_ASSOCIATION_DOMAIN: String = "native-ios-sdk-association/v1"
    public const val FORMAT_VERSION: Int = 1
    public const val MAXIMUM_PATH_BYTES: Int = 1_024
    public const val MAXIMUM_INTENT_BYTES: Int = 4 * 65_536
    public const val MAXIMUM_STATE_BYTES: Int = 256 * 1024
    /** Apple CryptoKit AES-256-GCM envelope overhead (12-byte nonce + 16-byte authentication tag). */
    public const val AES_GCM_ENVELOPE_OVERHEAD_BYTES: Int = 28
    /** Maximum plaintext size permitted for iOS encrypted Client journal manifests/entries (#438). */
    public const val MAXIMUM_CLIENT_JOURNAL_PLAINTEXT_BYTES: Int = 24 * 1024 * 1024
    /** Maximum sealed file size permitted for iOS encrypted Client journal files (#438). */
    public const val MAXIMUM_CLIENT_JOURNAL_FILE_BYTES: Int =
        MAXIMUM_CLIENT_JOURNAL_PLAINTEXT_BYTES + AES_GCM_ENVELOPE_OVERHEAD_BYTES
    /** Maximum plaintext size permitted per encrypted iOS Master backup chunk (4 MiB). */
    public const val MAXIMUM_BACKUP_CHUNK_BYTES: Int = 4 * 1024 * 1024
}

/**
 * Full, non-truncated Darwin kernel boot-session UUID (`kern.bootsessionuuid`) for an original
 * iPhone/iPad owner. Neither wall-clock time nor an integer counter is ever substituted.
 */
public data class SelfOwnedIosBootSessionV1(
    public val bootSessionUuid: String,
) {
    init {
        require(SelfOwnedInstalledIdentityGrammarV2.canonicalUuid(bootSessionUuid)) {
            "iOS boot session requires a canonical 36-character lowercase UUID"
        }
    }

    override fun toString(): String = "SelfOwnedIosBootSessionV1([REDACTED])"
}

/**
 * Observed iOS Data Protection file-class state for a private custody namespace (#443).
 *
 * Physical iOS targets (`iosArm64` / production [IosSelfOwnedOriginalNamespace]) unconditionally
 * require [OBSERVED_COMPLETE_UNTIL_FIRST_USER_AUTHENTICATION] on every created, reopened, and
 * atomically replaced custody object. Simulator fixtures explicitly record
 * [SIMULATOR_UNENFORCED_HOST_FILESYSTEM] because macOS host filesystems do not enforce iOS
 * Data Protection file classes.
 */
public enum class SelfOwnedIosFileProtectionStatusV1 {
    /** Intended `NSFileProtectionCompleteUntilFirstUserAuthentication` assigned and read back from OS. */
    OBSERVED_COMPLETE_UNTIL_FIRST_USER_AUTHENTICATION,

    /** iOS Simulator host-filesystem limitation: Data Protection class is not enforced by host macOS FS. */
    SIMULATOR_UNENFORCED_HOST_FILESYSTEM,
}

/**
 * Exact private-container storage namespace identity observed on iPhone/iPad (E3-028, #443).
 * Carries POSIX uid, local filesystem identifier/UUID, distinct inodes for the root, exclusive
 * lock, and database directory, verified backup-exclusion state (`NSURLIsExcludedFromBackupKey`),
 * and observed iOS Data Protection file-class status.
 */
public data class SelfOwnedIosNamespaceV1(
    public val canonicalPath: String,
    public val uid: Int,
    public val volumeId: String,
    public val directoryInode: Long,
    public val lockInode: Long,
    public val databaseDirectoryInode: Long,
    public val backupExcluded: Boolean,
    public val fileProtection: SelfOwnedIosFileProtectionStatusV1 =
        SelfOwnedIosFileProtectionStatusV1.OBSERVED_COMPLETE_UNTIL_FIRST_USER_AUTHENTICATION,
) {
    init {
        require(canonicalPath.startsWith("/") && canonicalPath.length in 2..SelfOwnedIosNativeProfileV1.MAXIMUM_PATH_BYTES)
        require('\u0000' !in canonicalPath && !canonicalPath.endsWith("/"))
        require(uid >= 0)
        require(volumeId.isNotBlank() && volumeId.length <= 128 && volumeId.all { it.code in 0x21..0x7e })
        require(directoryInode > 0L && lockInode > 0L && databaseDirectoryInode > 0L)
        require(setOf(directoryInode, lockInode, databaseDirectoryInode).size == 3)
        require(backupExcluded) { "iOS private custody namespace must be excluded from backup" }
    }

    override fun toString(): String = "SelfOwnedIosNamespaceV1([REDACTED])"
}

/** Actual observed Apple Keychain signing-key custody level; never inferred from requested policy (#444). */
public enum class SelfOwnedIosSigningKeySecurityV1 {
    /**
     * Permanent OS-isolated software P-256 key in the Apple Data Protection Keychain with
     * verified `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`, `kSecAttrSynchronizable = false`,
     * and absent `kSecAttrTokenID`. iOS `Security.framework` does not expose `kSecAttrIsExtractable`
     * for software keys; hardware isolation and non-extractability require [SECURE_ENCLAVE].
     * No hardware or non-extractability claim is made here.
     */
    DATA_PROTECTION_KEYCHAIN_SOFTWARE,

    /**
     * Permanent hardware-bound P-256 key whose private operations remain inside the Apple
     * Secure Enclave (`kSecAttrTokenIDSecureEnclave`, `kSecAccessControlPrivateKeyUsage`,
     * `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`, `kSecAttrSynchronizable = false`, and
     * verified non-extractable private representation).
     */
    SECURE_ENCLAVE,
}

/**
 * Fixed composition namespace for one iOS original-context key or storage lane.
 * A caller cannot supply an arbitrary path, Keychain service/tag, or profile name.
 */
public data class SelfOwnedIosCompositionNamespaceV1(
    public val mode: LocalSetupCompositionMode,
    public val trainingSlot: LocalTrainingCompositionSlot?,
) {
    init {
        require(
            (mode == LocalSetupCompositionMode.LIVE && trainingSlot == null) ||
                (mode == LocalSetupCompositionMode.TRAINING && trainingSlot != null),
        ) { "iOS composition namespace requires exactly LIVE or a training slot" }
    }

    public val directoryLabel: String
        get() = when (mode) {
            LocalSetupCompositionMode.LIVE -> "live"
            LocalSetupCompositionMode.TRAINING -> when (requireNotNull(trainingSlot)) {
                LocalTrainingCompositionSlot.TRAINING_1 -> "training-1"
                LocalTrainingCompositionSlot.TRAINING_2 -> "training-2"
            }
        }

    override fun toString(): String = "SelfOwnedIosCompositionNamespaceV1($directoryLabel)"
}

/**
 * Target-profile association binding one verified installed-target profile (Windows, macOS,
 * or approved iOS active full app) to the official P2pKit SDK identity facts (E3-012 / #232).
 *
 * Pure DATA: constructing this binding does not prove current transport ownership, device
 * admission, or Master authority; callers must compare actual factory readback against it
 * before admitting networking.
 */
public data class SelfOwnedNativeSdkTargetAssociationV1(
    public val installedTarget: SelfOwnedInstalledTargetBindingV1,
    public val composition: SelfOwnedIosCompositionNamespaceV1,
    public val allocationId: DomainId,
    public val appId: AppId,
    public val exactDeviceName: String,
    public val sdkIdentityDigestSha256: String,
) {
    init {
        require(exactDeviceName.isNotEmpty() && exactDeviceName.length <= 128 && exactDeviceName.all { it.code in 0x20..0x7e })
        require(sdkIdentityDigestSha256.length == 64 && sdkIdentityDigestSha256.all { it in '0'..'9' || it in 'a'..'f' })
    }

    /** Exact fail-closed comparison against live P2pKit factory readback before networking. */
    public fun matchesFactoryReadback(
        observedTarget: SelfOwnedInstalledTargetBindingV1,
        observedAppId: AppId,
        observedDeviceName: String,
        observedIdentityDigestSha256: String,
    ): Boolean =
        installedTarget.matches(observedTarget) &&
            appId == observedAppId &&
            exactDeviceName == observedDeviceName &&
            sdkIdentityDigestSha256 == observedIdentityDigestSha256

    override fun toString(): String = "SelfOwnedNativeSdkTargetAssociationV1([REDACTED])"
}

/**
 * Additive iPhone/iPad original preparation packet (E3-034 / #447).
 *
 * Joins the unchanged platform-neutral V1 root/delegation documents with the V2 signed
 * installed-identity preparation bound to an approved [SelfOwnedIosInstalledTargetBindingV1].
 * Preserves Android V1 and desktop V2 contracts completely untouched; DATA only until verified
 * by the concrete iOS native owner.
 */
public class SelfOwnedIosPreparationPacketV1 internal constructor(
    public val coordinates: SelfOwnedAllocationCoordinatesV1,
    public val installedTarget: SelfOwnedIosInstalledTargetBindingV1,
    public val root: SelfOwnedSignedDocumentV1,
    public val delegation: SelfOwnedSignedDocumentV1,
    public val preparation: SelfOwnedInstalledIdentitySignedDocumentV2,
) {
    init {
        require(
            root.role == SelfOwnedDocumentRoleV1.ROOT_ANNOUNCEMENT &&
                delegation.role == SelfOwnedDocumentRoleV1.ISSUER_DELEGATION,
        )
        val grant = preparation.preparation
        require(SelfOwnedInstalledIdentityV2.matches(installedTarget.target, grant.target))
        require(selfOwnedSameCoordinatesV1(coordinates, grant.coordinates))

        val rootDigest = selfOwnedPreparationDocumentDigest(root)
        val delegationDigest = selfOwnedPreparationDocumentDigest(delegation)
        val rootBytes = root.body()
        val rootBody = try { SelfOwnedInstallationWireV1.decodeRoot(rootBytes) } finally { rootBytes.fill(0) }
        val delegationBytes = delegation.body()
        val delegated = try { SelfOwnedInstallationWireV1.decodeDelegation(delegationBytes) } finally {
            delegationBytes.fill(0)
        }

        require(rootDigest == grant.rootDocumentDigest && delegated.rootDocumentDigest == grant.rootDocumentDigest)
        require(delegationDigest == grant.delegationDigest)
        require(rootBody.rootId == delegated.rootId && delegated.rootId == grant.rootId)
        require(
            rootBody.organizationId == delegated.organizationId &&
                delegated.organizationId == grant.coordinates.scope.organizationId,
        )
        require(
            rootBody.companyId == delegated.companyId &&
                delegated.companyId == grant.coordinates.scope.companyId,
        )
        require(rootBody.installerId == delegated.installerId && delegated.installerId == grant.installerId)
        require(delegated.issuerId == grant.issuerId)
        require(
            delegated.installerRevision == grant.installerRevision &&
                delegated.delegationRevision == grant.delegationRevision,
        )
        require(rootBody.protection == delegated.protection)
    }

    override fun toString(): String = "SelfOwnedIosPreparationPacketV1([REDACTED])"
}

/** Additive iOS original preparation result; DATA only. */
public sealed interface SelfOwnedIosPreparationResultV1 {
    public class Retained(public val packet: SelfOwnedIosPreparationPacketV1) : SelfOwnedIosPreparationResultV1
    public data class Unavailable(public val reason: SelfOwnedInstallationFailureV1) : SelfOwnedIosPreparationResultV1
}

/**
 * Retained original iOS target-signed binding bytes (E3-034 / #447).
 * Distinct from Android V1 and desktop V2 bindings; DATA only until verified by the iOS owner.
 */
public class SelfOwnedIosNativeBindingV1 internal constructor(
    body: ByteArray,
    signature: ByteArray,
) : SelfOwnedNativeOriginalBinding {
    private val bodyValue: SelfOwnedOctetsV1
    private val signatureValue: SelfOwnedOctetsV1

    init {
        require(body.size in 1..(SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES - 512))
        require(signature.size == 64)
        bodyValue = SelfOwnedOctetsV1(body, SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES)
        signatureValue = SelfOwnedOctetsV1(signature, 64)
    }

    override fun copyWireBytes(): ByteArray = SelfOwnedInstalledIdentityWireV2.frame(
        SelfOwnedIosNativeProfileV1.ID,
        SelfOwnedIosNativeProfileV1.BINDING_BODY_DOMAIN,
        SelfOwnedIosNativeProfileV1.MAXIMUM_STATE_BYTES,
    ) {
        int(SelfOwnedIosNativeProfileV1.FORMAT_VERSION)
        val b = bodyValue.copyBytes()
        val s = signatureValue.copyBytes()
        try {
            field(b)
            field(s)
        } finally {
            b.fill(0)
            s.fill(0)
        }
    }

    public fun wireDigest(): PayloadDigest {
        val bytes = copyWireBytes()
        return try { sha256(bytes) } finally { bytes.fill(0) }
    }

    internal fun body(): ByteArray = bodyValue.copyBytes()
    internal fun signature(): ByteArray = signatureValue.copyBytes()
    override fun toString(): String = "SelfOwnedIosNativeBindingV1([REDACTED])"
}

/** Additive retained iOS native binding read result; DATA only. */
public sealed interface SelfOwnedIosNativeReadResultV1 {
    public class Retained(
        public val material: SelfOwnedNativeMaterialView,
        public val binding: SelfOwnedIosNativeBindingV1,
    ) : SelfOwnedIosNativeReadResultV1 {
        init {
            require(material.installedTarget is SelfOwnedIosInstalledTargetBindingV1) {
                "iOS native binding requires an approved iOS installed target"
            }
        }
        public val installedTarget: SelfOwnedIosInstalledTargetBindingV1
            get() = material.installedTarget as SelfOwnedIosInstalledTargetBindingV1
    }
    public data class Unresolved(public val reason: SelfOwnedInstallationFailureV1) : SelfOwnedIosNativeReadResultV1
}

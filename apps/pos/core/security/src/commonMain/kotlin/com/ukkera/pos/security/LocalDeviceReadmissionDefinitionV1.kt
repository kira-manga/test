package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/** Separate, explicit purposes. These DATA types do not create an approval or permit. */
public object LocalDeviceReadmissionProfileV1 {
    public const val PURPOSE: String = "EXPLICIT_NAMED_COMPANY_HEAD_REVOKED_DEVICE_READMISSION_P256_SDK_V1"
    public const val UNSIGNED_RETIREMENT_PURPOSE: String = "EXPLICIT_KNOWN_UNSIGNED_DEVICE_READMISSION_DISPOSITION_V1"
    public const val MAXIMUM_ORIGIN_BYTES: Int = 128 * 1024
    public const val MAXIMUM_DEFINITION_BYTES: Int = LocalDevicePairingProfileV1.MAXIMUM_DEFINITION_BYTES
}

public enum class LocalDeviceReadmissionModeV1 { REINSTATE_ORIGINAL, REPLACE_ORIGINAL }

/** Descriptive reference to the LAST admitted original, not verification that it was
 * consumed, signed or observed in native history. The native consumer must establish all
 * of those facts, including this exact original's current withdrawal, independently. */
public class LocalDeviceReadmissionOriginV1 private constructor(canonical: ByteArray) {
    private val bytes = canonical.copyOf()
    private val value = ReadmissionWireV1.origin(bytes)
    public val originalActionId: DomainId get() = value.actionId
    public val originalRequestId: DomainId get() = value.requestId
    public val authorityDigest: PayloadDigest get() = value.authorityDigest
    public val admission: LocalDeviceAdmission get() = value.admission
    public val sdkIdentity: LocalDevicePairingSdkIdentityV2 get() = value.sdk
    public val masterSdkOriginal: LocalMasterSdkOriginal get() = value.master
    public val originDigest: PayloadDigest = sha256(bytes)
    public fun copyWireBytes(): ByteArray = bytes.copyOf()
    override fun toString(): String = "LocalDeviceReadmissionOriginV1([REDACTED])"

    public companion object {
        /** Pure public DATA capture. In particular a supplied digest is not authority. */
        public fun capture(originalActionId: DomainId, originalRequestId: DomainId,
            authorityDigest: PayloadDigest, admission: LocalDeviceAdmission,
            sdkIdentity: LocalDevicePairingSdkIdentityV2, masterSdkOriginal: LocalMasterSdkOriginal):
            LocalDeviceReadmissionOriginV1 = ReadmissionWireV1.encodeOrigin(ReadmissionOriginFieldsV1(
                originalActionId, originalRequestId, authorityDigest, admission, sdkIdentity, masterSdkOriginal)).let {
                try { decode(it) } finally { it.fill(0) }
            }

        public fun decode(canonical: ByteArray): LocalDeviceReadmissionOriginV1 {
            require(canonical.size in 1..LocalDeviceReadmissionProfileV1.MAXIMUM_ORIGIN_BYTES)
            val result = LocalDeviceReadmissionOriginV1(canonical)
            val encoded = ReadmissionWireV1.encodeOrigin(result.value)
            try { require(encoded.contentEquals(canonical)) } finally { encoded.fill(0) }
            return result
        }
    }
}

/** Complete requested transition DATA. It grants no native action, storage permit, live
 * association or employee session, and deliberately cannot be decoded as an old pairing.
 * Reinstatement preserves the original target/SDK identity; replacement names a distinct
 * new original and leaves the former admission revoked. Neither adopts an old connection. */
public class LocalDeviceReadmissionDefinitionV1 private constructor(canonical: ByteArray) {
    private val bytes = canonical.copyOf()
    private val value = ReadmissionWireV1.definition(bytes)
    public val mode: LocalDeviceReadmissionModeV1 get() = value.mode
    public val previousOriginal: LocalDeviceReadmissionOriginV1 get() = value.origin
    public val retiredAdmission: LocalDeviceAdmission get() = value.before
    public val sdkIdentity: LocalDevicePairingSdkIdentityV2 get() = value.sdk
    public val target: LocalDevicePairingTargetDescriptor get() = value.sdk.target
    public val masterSdkOriginal: LocalMasterSdkOriginal get() = value.origin.masterSdkOriginal
    public val retainedAdmissions: List<LocalDeviceAdmission> get() = value.admissions.toList()
    public val admission: LocalDeviceAdmission get() = value.after
    public val definitionDigest: PayloadDigest = sha256(bytes)
    public val request: LocalProvisioningRequest = LocalProvisioningRequest(value.before.scope,
        value.requestId, LocalProvisioningAction.ADMIT_DEVICE, value.after.deviceId, definitionDigest)
    public val purpose: String get() = LocalDeviceReadmissionProfileV1.PURPOSE
    public fun copyWireBytes(): ByteArray = bytes.copyOf()
    override fun toString(): String = "LocalDeviceReadmissionDefinitionV1([REDACTED])"

    public companion object {
        public fun capture(requestId: DomainId, mode: LocalDeviceReadmissionModeV1,
            previousOriginal: LocalDeviceReadmissionOriginV1, retiredAdmission: LocalDeviceAdmission,
            sdkIdentity: LocalDevicePairingSdkIdentityV2, retainedAdmissions: List<LocalDeviceAdmission>):
            LocalDeviceReadmissionDefinitionV1 = ReadmissionWireV1.encodeDefinition(ReadmissionDefinitionFieldsV1(
                requestId, mode, previousOriginal, retiredAdmission, sdkIdentity,
                retainedAdmissions.sortedBy { it.deviceId.value })).let {
                try { decode(it) } finally { it.fill(0) }
            }

        public fun decode(canonical: ByteArray): LocalDeviceReadmissionDefinitionV1 {
            require(canonical.size in 1..LocalDeviceReadmissionProfileV1.MAXIMUM_DEFINITION_BYTES)
            val result = LocalDeviceReadmissionDefinitionV1(canonical)
            val encoded = ReadmissionWireV1.encodeDefinition(result.value)
            try { require(encoded.contentEquals(canonical)) } finally { encoded.fill(0) }
            return result
        }
    }
}

private class ReadmissionOriginFieldsV1(val actionId: DomainId, val requestId: DomainId,
    val authorityDigest: PayloadDigest, val admission: LocalDeviceAdmission,
    val sdk: LocalDevicePairingSdkIdentityV2, val master: LocalMasterSdkOriginal) {
    init {
        require(admission.admitted && sameIdentity(admission, sdk.target.admission))
        require(admission.scope == master.allocation.coordinates.scope &&
            admission.deviceId != master.allocation.coordinates.deviceId && sdk.appId == master.appId &&
            sdk.peerId != master.peerId && sdk.fingerprint != master.fingerprint)
        val ids = listOf(actionId, requestId, admission.deviceId, sdk.target.keyId,
            sdk.originalAcquisitionId, sdk.originalPreparationId, master.originalAcquisitionId)
        require(ids.distinct().size == ids.size && ids.none { it in masterReservedIds(master) })
    }
}

private class ReadmissionDefinitionFieldsV1(val requestId: DomainId, val mode: LocalDeviceReadmissionModeV1,
    val origin: LocalDeviceReadmissionOriginV1, val before: LocalDeviceAdmission,
    val sdk: LocalDevicePairingSdkIdentityV2, val admissions: List<LocalDeviceAdmission>) {
    val after: LocalDeviceAdmission
    init {
        val old = origin.admission; val target = sdk.target.admission
        require(!before.admitted && old.revision.value < Long.MAX_VALUE &&
            before.revision == old.revision.next() && sameIdentity(old, before))
        require(target.scope == before.scope && sdk.appId == origin.masterSdkOriginal.appId)
        val references = setOf(origin.originalActionId, origin.originalRequestId, old.deviceId,
            origin.sdkIdentity.target.keyId, origin.sdkIdentity.originalAcquisitionId,
            origin.sdkIdentity.originalPreparationId, sdk.target.keyId, sdk.originalAcquisitionId,
            sdk.originalPreparationId, target.deviceId, origin.masterSdkOriginal.originalAcquisitionId) +
            masterReservedIds(origin.masterSdkOriginal)
        require(requestId !in references)
        require(admissions.size in 2..256 && admissions.all { it.scope == before.scope } &&
            admissions == admissions.sortedBy { it.deviceId.value } &&
            admissions.map { it.deviceId }.distinct().size == admissions.size &&
            admissions.mapNotNull { it.publicKeyIdentifier }.distinct().size == admissions.count { it.publicKeyIdentifier != null } &&
            admissions.mapNotNull { it.publicFingerprint }.distinct().size == admissions.count { it.publicFingerprint != null })
        require(admissions.none { it.deviceId == requestId })
        val retainedBefore = admissions.singleOrNull { it.deviceId == before.deviceId }
        require(retainedBefore != null && sameAdmission(before, retainedBefore))
        val master = origin.masterSdkOriginal
        val cohost = requireNotNull(admissions.singleOrNull { it.deviceId == master.allocation.coordinates.deviceId })
        require(cohost.admitted && cohost.revision == Revision(0) &&
            cohost.publicKeyIdentifier == master.allocation.coordinates.targetSigningKeyId.value)
        val point = master.allocation.copyTargetPublicKey()
        try { require(cohost.publicFingerprint == sha256(point).value) } finally { point.fill(0) }
        when (mode) {
            LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL -> {
                require(before.revision.value < Long.MAX_VALUE && sameIdentity(before, target))
                val a = origin.sdkIdentity.copyWireBytes(); val b = sdk.copyWireBytes()
                try { require(a.contentEquals(b)) } finally { a.fill(0); b.fill(0) }
                after = LocalDeviceAdmission(before.scope, before.deviceId, before.revision.next(), true,
                    before.publicKeyIdentifier, before.publicFingerprint, before.capabilities)
            }
            LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL -> {
                require(target.deviceId != before.deviceId && sdk.target.keyId != origin.sdkIdentity.target.keyId &&
                    target.publicFingerprint != before.publicFingerprint && sdk.peerId != origin.sdkIdentity.peerId &&
                    sdk.fingerprint != origin.sdkIdentity.fingerprint &&
                    sdk.originalAcquisitionId != origin.sdkIdentity.originalAcquisitionId &&
                    sdk.originalPreparationId != origin.sdkIdentity.originalPreparationId &&
                    sdk.peerId != master.peerId && sdk.fingerprint != master.fingerprint)
                val newIds = listOf(target.deviceId, sdk.target.keyId, sdk.originalAcquisitionId, sdk.originalPreparationId)
                require(newIds.distinct().size == newIds.size && newIds.none { it in masterReservedIds(master) ||
                    it in setOf(master.originalAcquisitionId, origin.originalActionId, origin.originalRequestId,
                        old.deviceId, origin.sdkIdentity.target.keyId, origin.sdkIdentity.originalAcquisitionId,
                        origin.sdkIdentity.originalPreparationId) } && admissions.none {
                    it.deviceId in newIds || it.publicKeyIdentifier == target.publicKeyIdentifier ||
                        it.publicFingerprint == target.publicFingerprint })
                require(admissions.size < 256)
                after = target
            }
        }
    }
}

private fun sameIdentity(a: LocalDeviceAdmission, b: LocalDeviceAdmission): Boolean =
    a.scope == b.scope && a.deviceId == b.deviceId && a.publicKeyIdentifier == b.publicKeyIdentifier &&
        a.publicFingerprint == b.publicFingerprint && a.capabilities == b.capabilities
private fun sameAdmission(a: LocalDeviceAdmission, b: LocalDeviceAdmission): Boolean =
    sameIdentity(a, b) && a.revision == b.revision && a.admitted == b.admitted
private fun masterReservedIds(master: LocalMasterSdkOriginal): Set<DomainId> = master.allocation.coordinates.let {
    setOf(it.allocationId, it.scope.organizationId, it.scope.companyId, it.scope.branchId, it.installationId,
        it.assignmentId, it.deviceId, it.storageInstanceId, it.storageKeyId, it.pepperKeyId, it.targetSigningKeyId, it.firstActorId)
}

private object ReadmissionWireV1 {
    private const val ORIGIN = "device-readmission-prior-original-data/v1"
    private const val DEFINITION = "explicit-revoked-device-readmission-definition-data/v1"
    fun encodeOrigin(v: ReadmissionOriginFieldsV1): ByteArray = selfOwnedEncode(ORIGIN,
        LocalDeviceReadmissionProfileV1.MAXIMUM_ORIGIN_BYTES) {
        id(v.actionId); id(v.requestId); string(v.authorityDigest.value); admission(v.admission)
        owned(v.sdk.copyWireBytes()); owned(v.master.copyWireBytes())
    }
    fun origin(bytes: ByteArray): ReadmissionOriginFieldsV1 = selfOwnedDecode(bytes, ORIGIN) {
        val action = id(); val request = id(); val authority = PayloadDigest(string(64)); val admission = admission()
        val sdk = readOwned(LocalDevicePairingProfileV2.MAXIMUM_SDK_IDENTITY_BYTES, LocalDevicePairingSdkIdentityV2::decode)
        val master = readOwned(LocalMasterSdkOriginal.MAXIMUM_ORIGINAL_BYTES, LocalMasterSdkOriginal::decode)
        ReadmissionOriginFieldsV1(action, request, authority, admission, sdk, master)
    }
    fun encodeDefinition(v: ReadmissionDefinitionFieldsV1): ByteArray = selfOwnedEncode(DEFINITION,
        LocalDeviceReadmissionProfileV1.MAXIMUM_DEFINITION_BYTES) {
        string(LocalDeviceReadmissionProfileV1.PURPOSE); id(v.requestId); string(v.mode.name)
        owned(v.origin.copyWireBytes()); admission(v.before); owned(v.sdk.copyWireBytes())
        int(v.admissions.size); v.admissions.forEach { admission(it) }
    }
    fun definition(bytes: ByteArray): ReadmissionDefinitionFieldsV1 = selfOwnedDecode(bytes, DEFINITION) {
        require(string(128) == LocalDeviceReadmissionProfileV1.PURPOSE)
        val request = id(); val mode = LocalDeviceReadmissionModeV1.valueOf(string(32))
        val origin = readOwned(LocalDeviceReadmissionProfileV1.MAXIMUM_ORIGIN_BYTES, LocalDeviceReadmissionOriginV1::decode)
        val before = admission()
        val sdk = readOwned(LocalDevicePairingProfileV2.MAXIMUM_SDK_IDENTITY_BYTES, LocalDevicePairingSdkIdentityV2::decode)
        val count = int(); require(count in 2..256)
        ReadmissionDefinitionFieldsV1(request, mode, origin, before, sdk, List(count) { admission() })
    }
    private fun SelfOwnedWireWriterV1.owned(bytes: ByteArray) { try { field(bytes) } finally { bytes.fill(0) } }
    private fun <T> SelfOwnedWireReaderV1.readOwned(maximum: Int, decode: (ByteArray) -> T): T {
        val bytes = field(maximum); return try { decode(bytes) } finally { bytes.fill(0) }
    }
    private fun SelfOwnedWireWriterV1.admission(v: LocalDeviceAdmission) {
        id(v.scope.organizationId); id(v.scope.companyId); id(v.scope.branchId); id(v.deviceId)
        long(v.revision.value); bool(v.admitted)
        bool(v.publicKeyIdentifier != null); v.publicKeyIdentifier?.let { string(it) }
        bool(v.publicFingerprint != null); v.publicFingerprint?.let { string(it) }
        int(v.capabilities.size); v.capabilities.sorted().forEach { string(it) }
    }
    private fun SelfOwnedWireReaderV1.admission(): LocalDeviceAdmission {
        val scope = BranchScope(id(), id(), id()); val device = id(); val revision = Revision(long()); val admitted = bool()
        val key = if (bool()) string(ProtectedLocalStorageFormat.MAX_ADMISSION_DESCRIPTOR_BYTES) else null
        val fingerprint = if (bool()) string(ProtectedLocalStorageFormat.MAX_ADMISSION_DESCRIPTOR_BYTES) else null
        val count = int(); require(count in 0..ProtectedLocalStorageFormat.MAX_DEVICE_CAPABILITIES)
        val capabilities = List(count) { string(ProtectedLocalStorageFormat.MAX_DEVICE_CAPABILITY_BYTES) }
        require(capabilities == capabilities.sorted() && capabilities.distinct().size == count)
        return LocalDeviceAdmission(scope, device, revision, admitted, key, fingerprint, capabilities.toSet())
    }
}

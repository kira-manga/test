package com.ukkera.pos.security

/** DATA observed by the actual native owner on its retained Room connection. This
 * object is not an admission origin, complete history proof, head approval or permit.
 * A consumer must independently join the original/withdrawal and current authority.
 * Capturing it inside a transaction does not establish normal outer settlement. */
public class NativeDeviceAdmissionReadV1 internal constructor(
    internal val ownerIdentity: Any,
    internal val frame: SelfOwnedNativeRoomFrame,
    admissions: List<LocalDeviceAdmission>,
) {
    private val entries = admissions.toList()
    public val originalRecordDigest: PayloadDigest get() = frame.original.recordDigest
    public val admissions: List<LocalDeviceAdmission> get() = entries.toList()
    init {
        require(entries.size in 1..256 && entries.map { it.deviceId }.distinct().size == entries.size &&
            entries == entries.sortedBy { it.deviceId.value } &&
            entries.all { it.scope == frame.original.record.allocation.coordinates.scope })
    }
    override fun toString(): String = "NativeDeviceAdmissionReadV1([REDACTED])"
}

/** Actual same-owner read only. No supplied SQL connection, key, verifier or fate callback. */
public suspend fun SelfOwnedNativeHistoryCustody.readDeviceAdmissionsForReadmission(
    frame: SelfOwnedNativeRoomFrame,
): NativeDeviceAdmissionReadV1 = (controller as? SelfOwnedDeviceAdmissionReadOwnerV1)
    ?.readDeviceAdmissionsForReadmission(frame)
    ?: throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)

/** Source traversal on the same actual IMMEDIATE Room connection. It is never an
 * original-startup read or physical connection-close proof. The core must run its
 * complete semantic scanner, refuse every hold, and close this source before the
 * original writer can settle. Neither these DATA nor a complete physical traversal
 * are head consent, target possession or an admission permit. */
public class NativeDeviceReadmissionHistoryReadV1 internal constructor(
    internal val ownerIdentity: Any,
    internal val admissionRead: NativeDeviceAdmissionReadV1,
    public val session: SelfOwnedNativeHistoryReadSession,
) {
    public val frameId: com.ukkera.pos.types.DomainId get() = admissionRead.frame.frameId
    override fun toString(): String = "NativeDeviceReadmissionHistoryReadV1([REDACTED])"
}

public suspend fun SelfOwnedNativeHistoryCustody.openDeviceReadmissionHistoryRead(
    read: NativeDeviceAdmissionReadV1,
): NativeDeviceReadmissionHistoryReadV1 = (controller as? SelfOwnedDeviceAdmissionReadOwnerV1)
    ?.openDeviceReadmissionHistoryRead(read)
    ?: throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)

/** Actual complete read-resource release and no-child outer settlement/current cut.
 * Semantic acceptance remains the core scanner's distinct required responsibility. */
public suspend fun SelfOwnedNativeHistoryCustody.reobserveDeviceReadmissionHistoryRead(
    source: NativeDeviceReadmissionHistoryReadV1,
): OriginalNativeHistorySnapshot = (controller as? SelfOwnedDeviceAdmissionReadOwnerV1)
    ?.reobserveDeviceReadmissionHistoryRead(source)
    ?: throw NativeHistoryUnavailable(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)

internal interface SelfOwnedDeviceAdmissionReadOwnerV1 {
    suspend fun readDeviceAdmissionsForReadmission(frame: SelfOwnedNativeRoomFrame): NativeDeviceAdmissionReadV1
    suspend fun readDeviceReadmissionOriginData(read: NativeDeviceAdmissionReadV1,
        deviceId: com.ukkera.pos.types.DomainId): LocalCompanyAuthorityResult<LocalDeviceReadmissionOriginV1>
    suspend fun openDeviceReadmissionHistoryRead(read: NativeDeviceAdmissionReadV1): NativeDeviceReadmissionHistoryReadV1
    suspend fun reobserveDeviceReadmissionHistoryRead(source: NativeDeviceReadmissionHistoryReadV1): OriginalNativeHistorySnapshot
}

/** Complete DATA comparison only. The native caller must separately own and qualify
 * the actual history source, original cut, target possession and current head authority. */
internal fun initialDeviceAdmissionCensusDataMatches(originalMaster: LocalDeviceAdmission,
    newTarget: LocalDeviceAdmission, expected: List<LocalDeviceAdmission>, actual: List<LocalDeviceAdmission>): Boolean {
    if (!originalMaster.admitted || originalMaster.revision.value != 0L ||
        !newTarget.admitted || newTarget.revision.value != 0L || newTarget.scope != originalMaster.scope ||
        newTarget.deviceId == originalMaster.deviceId || expected.size != actual.size || actual.size !in 1..256) return false
    for (rows in listOf(expected, actual)) {
        if (rows.any { it.scope != originalMaster.scope } || rows.map { it.deviceId }.distinct().size != rows.size ||
            rows != rows.sortedBy { it.deviceId.value }) return false
    }
    fun same(a: LocalDeviceAdmission, b: LocalDeviceAdmission): Boolean {
        val left = LocalDeviceAdmissionPlaintextCodecV1.encode(a)
        val right = LocalDeviceAdmissionPlaintextCodecV1.encode(b)
        return try { left.contentEquals(right) } finally { left.fill(0); right.fill(0) }
    }
    val master = actual.singleOrNull { it.deviceId == originalMaster.deviceId } ?: return false
    if (!same(originalMaster, master) || actual.any { it.deviceId == newTarget.deviceId ||
            newTarget.publicKeyIdentifier != null && it.publicKeyIdentifier == newTarget.publicKeyIdentifier ||
            newTarget.publicFingerprint != null && it.publicFingerprint == newTarget.publicFingerprint }) return false
    return expected.zip(actual).all { (a, b) -> same(a, b) }
}

/** Separate native source-required issuance lane. Old source-less pairing controllers
 * do not acquire readmission capability by implementing their existing protocol. */
internal interface SelfOwnedDeviceReadmissionPairingOwnerV1 {
    suspend fun prepareDeviceReadmissionPairing(requested: LocalDevicePairingDefinition,
        source: NativeDeviceReadmissionHistoryReadV1, original: OriginalNativeHistorySnapshot):
        LocalCompanyAuthorityResult<LocalDevicePairingAction>
}

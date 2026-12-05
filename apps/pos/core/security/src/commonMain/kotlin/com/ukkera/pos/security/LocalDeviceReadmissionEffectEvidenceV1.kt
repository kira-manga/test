package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/** Finite DATA profile; neither an image nor decoding creates a native effect permit. */
public enum class LocalDeviceReadmissionMutationV1 { INSERT, UPDATE }

public data class LocalDeviceReadmissionProtectedImageV1(override val table: ProtectedLocalTable,
    override val recordId: DomainId, override val dimension: String, override val revision: Revision,
    override val mutation: LocalDeviceReadmissionMutationV1, override val beforeDigest: PayloadDigest?,
    override val plaintextDigest: PayloadDigest) : NativeDeviceAdmissionEffectImage {
    init {
        require(table in setOf(ProtectedLocalTable.ADMISSION, ProtectedLocalTable.THROTTLE, ProtectedLocalTable.AUTH_EVENT))
        require(if (table == ProtectedLocalTable.THROTTLE) dimension.startsWith("device:") &&
            DomainId(dimension.removePrefix("device:")).value == dimension.removePrefix("device:") else dimension.isEmpty())
        when (mutation) {
            LocalDeviceReadmissionMutationV1.INSERT -> require(revision == Revision(0) && beforeDigest == null)
            LocalDeviceReadmissionMutationV1.UPDATE -> require(table == ProtectedLocalTable.ADMISSION &&
                revision.value > 0L && beforeDigest != null)
        }
    }
}

/** A commitment to an actual unchanged account/device penalty row. No state is seeded
 * from these DATA values. The protected writer and whole history must prove it. */
public data class LocalDeviceReadmissionThrottleImageV1(public val actorId: DomainId,
    public val dimension: String, public val revision: Revision, public val plaintextDigest: PayloadDigest) {
    init { require(dimension == "account" || dimension.startsWith("device:") &&
        DomainId(dimension.removePrefix("device:")).value == dimension.removePrefix("device:")) }
}

/** Separate readmission effects: exact UPDATE+audit or new admission/buckets+audit.
 * Old initial-admission evidence, domains and permits remain unchanged. Only the actual
 * protected writer may supply sealing commitments, complete account/throttle census,
 * native frame and current observations; this descriptive value cannot do so itself. */
public class LocalDeviceReadmissionEffectEvidenceV1(public val readmission: LocalDeviceReadmissionDefinitionV1,
    override val authorityDigest: PayloadDigest, override val nativeBindingDigest: PayloadDigest,
    override val eventAt: MonotonicMoment, override val protectedPreflight: LocalAuthenticationObservation,
    accountDigests: List<Pair<DomainId, PayloadDigest>>,
    preservedThrottles: List<LocalDeviceReadmissionThrottleImageV1>,
    images: List<LocalDeviceReadmissionProtectedImageV1>) : NativeDeviceAdmissionEffectProof {
    override val request: LocalProvisioningRequest get() = readmission.request
    override val definitionDigest: PayloadDigest = LocalDevicePairingDefinition.captureReadmission(readmission).definitionDigest
    override val accountDigests: List<Pair<DomainId, PayloadDigest>> = accountDigests.toList()
    public val preservedThrottles: List<LocalDeviceReadmissionThrottleImageV1> = preservedThrottles.toList()
    override val images: List<LocalDeviceReadmissionProtectedImageV1> = images.toList()
    override val admissionDigests: List<Pair<DomainId, PayloadDigest>> = readmission.retainedAdmissions.map { admission ->
        val bytes = LocalDeviceAdmissionPlaintextCodecV1.encode(admission)
        admission.deviceId to try { sha256(bytes) } finally { bytes.fill(0) }
    }
    init {
        require(this.accountDigests.size in 1..4096 && this.accountDigests == this.accountDigests.sortedBy { it.first.value } &&
            this.accountDigests.map { it.first }.distinct().size == this.accountDigests.size &&
            request.targetId !in this.accountDigests.map { it.first } &&
            eventAt.bootId == protectedPreflight.moment.bootId && eventAt.elapsedMillis <= protectedPreflight.moment.elapsedMillis)
        val oldDimension = "device:${readmission.retiredAdmission.deviceId.value}"
        val expectedThrottles = this.accountDigests.flatMap { (actor, _) -> listOf(actor to "account", actor to oldDimension) }
        require(this.preservedThrottles.map { it.actorId to it.dimension } == expectedThrottles)
        require(this.images.size == (if (readmission.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL) 2 else this.accountDigests.size + 2))
        val admission = readmission.admission
        val after = LocalDeviceAdmissionPlaintextCodecV1.encode(admission)
        val before = LocalDeviceAdmissionPlaintextCodecV1.encode(readmission.retiredAdmission)
        try {
            val replacement = readmission.mode == LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL
            require(this.images.first() == LocalDeviceReadmissionProtectedImageV1(ProtectedLocalTable.ADMISSION,
                admission.deviceId, "", admission.revision, if (replacement) LocalDeviceReadmissionMutationV1.INSERT
                    else LocalDeviceReadmissionMutationV1.UPDATE, if (replacement) null else sha256(before), sha256(after)))
            if (replacement) require(this.images.subList(1, this.images.lastIndex).map { it.recordId } == this.accountDigests.map { it.first } &&
                this.images.subList(1, this.images.lastIndex).all { it.table == ProtectedLocalTable.THROTTLE &&
                    it.dimension == "device:${admission.deviceId.value}" && it.revision == Revision(0) &&
                    it.mutation == LocalDeviceReadmissionMutationV1.INSERT && it.beforeDigest == null })
            require(this.images.last().let { it.table == ProtectedLocalTable.AUTH_EVENT && it.recordId == request.requestId &&
                it.dimension.isEmpty() && it.revision == Revision(0) && it.mutation == LocalDeviceReadmissionMutationV1.INSERT && it.beforeDigest == null })
        } finally { after.fill(0); before.fill(0) }
    }
    override fun copyWireBytes(): ByteArray = DeviceReadmissionEffectsWireV1.encode(this)
    override fun toString(): String = "LocalDeviceReadmissionEffectEvidenceV1([REDACTED])"
    public companion object {
        public fun decode(canonical: ByteArray): LocalDeviceReadmissionEffectEvidenceV1 {
            require(canonical.size in 1..NativeDeviceAdmissionWireV1.MAX_EVIDENCE_BYTES)
            val result = DeviceReadmissionEffectsWireV1.decode(canonical)
            val encoded = result.copyWireBytes()
            try { require(encoded.contentEquals(canonical)) } finally { encoded.fill(0) }
            return result
        }
    }
}

public fun localDeviceReadmissionDependenciesV1(evidence: LocalDeviceReadmissionEffectEvidenceV1): ByteArray =
    DeviceReadmissionEffectsWireV1.dependencies(evidence)

internal object DeviceReadmissionEffectsWireV1 {
    private const val DOMAIN = "explicit-source-bound-revoked-device-readmission-effects/v1"
    fun encode(value: LocalDeviceReadmissionEffectEvidenceV1): ByteArray = selfOwnedEncode(DOMAIN, NativeDeviceAdmissionWireV1.MAX_EVIDENCE_BYTES) {
        string(LocalDeviceReadmissionProfileV1.PURPOSE)
        val definition = value.readmission.copyWireBytes()
        try { field(definition) } finally { definition.fill(0) }
        digest(value.authorityDigest); digest(value.nativeBindingDigest); moment(value.eventAt)
        id(value.protectedPreflight.issuerContextId); moment(value.protectedPreflight.moment)
        int(value.accountDigests.size); value.accountDigests.forEach { (actor, hash) -> id(actor); digest(hash) }
        int(value.preservedThrottles.size); value.preservedThrottles.forEach { image ->
            id(image.actorId); string(image.dimension); long(image.revision.value); digest(image.plaintextDigest)
        }
        int(value.images.size); value.images.forEach { image ->
            string(image.table.name); id(image.recordId); string(image.dimension); long(image.revision.value); string(image.mutation.name)
            bool(image.beforeDigest != null); image.beforeDigest?.let { digest(it) }; digest(image.plaintextDigest)
        }
    }
    fun binding(frame: NativeDeviceAdmissionFrame): ByteArray = selfOwnedEncode("original-native-explicit-device-readmission-frame/v1") {
        require(frame.requested.readmission != null)
        string(LocalDeviceReadmissionProfileV1.PURPOSE); id(frame.frameId); digest(frame.native.original.recordDigest)
        digest(frame.requested.definitionDigest); digest(frame.authorityDigest); id(frame.permit.dispatch.record.dispatchId)
        id(frame.bindingObservation.issuerContextId); moment(frame.bindingObservation.moment)
    }
    fun dependencies(value: LocalDeviceReadmissionEffectEvidenceV1): ByteArray = selfOwnedEncode(
        "actual-room-explicit-device-readmission-dependencies/v1", NativeDeviceAdmissionWireV1.MAX_EVIDENCE_BYTES) {
        val request = value.request
        id(request.scope.organizationId); id(request.scope.companyId); id(request.scope.branchId)
        id(request.requestId); string(request.action.name); id(request.targetId); digest(request.contentDigest)
        digest(value.definitionDigest); digest(value.authorityDigest); digest(value.nativeBindingDigest)
        int(value.admissionDigests.size); value.admissionDigests.forEach { (device, hash) -> id(device); digest(hash) }
        int(value.accountDigests.size); value.accountDigests.forEach { (actor, hash) -> id(actor); digest(hash) }
        int(value.preservedThrottles.size); value.preservedThrottles.forEach { image ->
            id(image.actorId); string(image.dimension); long(image.revision.value); digest(image.plaintextDigest)
        }
    }
    fun decode(bytes: ByteArray): LocalDeviceReadmissionEffectEvidenceV1 = selfOwnedDecode(bytes, DOMAIN) {
        require(string(128) == LocalDeviceReadmissionProfileV1.PURPOSE)
        val definition = field(LocalDeviceReadmissionProfileV1.MAXIMUM_DEFINITION_BYTES)
        val readmission = try { LocalDeviceReadmissionDefinitionV1.decode(definition) } finally { definition.fill(0) }
        val authority = digest(); val binding = digest(); val at = moment(); val preflight = LocalAuthenticationObservation(id(), moment())
        val accounts = int(); require(accounts in 1..4096)
        val accountDigests = List(accounts) { id() to digest() }
        val preserved = int(); require(preserved == accounts * 2)
        val throttles = List(preserved) { LocalDeviceReadmissionThrottleImageV1(id(), string(64), Revision(long()), digest()) }
        val count = int(); require(count == if (readmission.mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL) 2 else accounts + 2)
        val images = List(count) { LocalDeviceReadmissionProtectedImageV1(named(ProtectedLocalTable.entries), id(), string(64),
            Revision(long()), named(LocalDeviceReadmissionMutationV1.entries), if (bool()) digest() else null, digest()) }
        LocalDeviceReadmissionEffectEvidenceV1(readmission, authority, binding, at, preflight, accountDigests, throttles, images)
    }
    private fun SelfOwnedWireWriterV1.digest(value: PayloadDigest) { string(value.value) }
    private fun SelfOwnedWireReaderV1.digest(): PayloadDigest = PayloadDigest(string(64))
    private fun SelfOwnedWireWriterV1.moment(value: MonotonicMoment) { id(value.bootId); long(value.elapsedMillis) }
    private fun SelfOwnedWireReaderV1.moment(): MonotonicMoment = MonotonicMoment(id(), long())
    private fun <T : Enum<T>> SelfOwnedWireReaderV1.named(values: List<T>): T = string(128).let { name ->
        requireNotNull(values.singleOrNull { it.name == name })
    }
}

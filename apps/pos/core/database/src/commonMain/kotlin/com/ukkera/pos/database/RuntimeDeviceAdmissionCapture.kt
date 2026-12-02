package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/** Same-writer literal producer. Initial admission retains its exact N+2 INSERT
 * profile; explicit readmission has separately typed images/dependencies/evidence.
 * Only actual protected sealing supplies commitments after whole census preflight. */
internal class RuntimeDeviceAdmissionCapture(
    val native: NativeDeviceAdmissionFrame,
    admission: LocalDeviceAdmission,
    retainedAdmissions: List<LocalDeviceAdmission>,
    private val event: LocalAuthEvent,
) {
    val request: LocalProvisioningRequest = native.requested.request
    val scope: BranchScope get() = request.scope
    val readmission: LocalDeviceReadmissionDefinitionV1? = native.requested.readmission
    private val admissionDigests: List<Pair<DomainId, PayloadDigest>>
    private val admissionImage: NativeDeviceAdmissionEffectImage
    private val eventImage: NativeDeviceAdmissionEffectImage
    private var accountDigests: List<Pair<DomainId, PayloadDigest>>? = null
    private var preservedThrottles: List<LocalDeviceReadmissionThrottleImageV1>? = null
    private var expectedImages: List<NativeDeviceAdmissionEffectImage>? = null
    private var preflight: LocalAuthenticationObservation? = null
    val images = mutableListOf<NativeDeviceAdmissionEffectImage>()

    init {
        val requested = native.requested
        val sdk = checkNotNull(requested.sdkIdentity)
        val service = ProtectedLocalSecurityCodec.encodeAdmission(admission)
        val retainedService = requested.copyCanonicalServiceAdmission()
        val retainedTargetService = ProtectedLocalSecurityCodec.encodeAdmission(requested.admission)
        try {
            check(service.contentEquals(retainedService) && service.contentEquals(retainedTargetService) && admission.admitted)
            val input = readmission
            val captured = if (input == null) {
                check(admission.revision == Revision(0) &&
                    localDevicePairingRequestV1(scope, request.requestId, admission.deviceId, service.copyOf()) == request)
                requested.masterSdkOriginal?.let { master -> LocalDevicePairingDefinition.captureMasterBound(request.requestId,
                    requested.target, service, retainedAdmissions, sdk, master) }
                    ?: LocalDevicePairingDefinition.captureSdkBound(request.requestId, requested.target, service, retainedAdmissions, sdk)
            } else {
                val before = retainedAdmissions.single { it.deviceId == input.retiredAdmission.deviceId }
                LocalDevicePairingDefinition.captureReadmission(LocalDeviceReadmissionDefinitionV1.capture(request.requestId,
                    input.mode, input.previousOriginal, before, sdk, retainedAdmissions))
            }
            val actualDefinition = captured.copyWireBytes(); val retainedDefinition = requested.copyWireBytes()
            try { check(actualDefinition.contentEquals(retainedDefinition)) }
            finally { actualDefinition.fill(0); retainedDefinition.fill(0) }
            admissionDigests = retainedAdmissions.sortedBy { it.deviceId.value }.map {
                it.deviceId to digest(ProtectedLocalSecurityCodec.encodeAdmission(it))
            }
            check(admissionDigests.size in 1..(if (input == null) 255 else 256) &&
                admissionDigests.map { it.first }.distinct().size == admissionDigests.size &&
                (input != null || admission.deviceId !in admissionDigests.map { it.first }) &&
                event.scope == scope && event.eventId == request.requestId && event.kind == LocalAuthEventKind.DEVICE_ADMITTED &&
                event.targetId == request.targetId && event.operatorId == null && event.sessionId == null &&
                event.accountRevision == null && event.contentDigest == request.contentDigest)
            admissionImage = if (input == null) LocalDeviceAdmissionProtectedImage(ProtectedLocalTable.ADMISSION,
                request.targetId, "", sha256(service)) else {
                val replacing = input.mode == LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL
                LocalDeviceReadmissionProtectedImageV1(ProtectedLocalTable.ADMISSION, request.targetId, "", admission.revision,
                    if (replacing) LocalDeviceReadmissionMutationV1.INSERT else LocalDeviceReadmissionMutationV1.UPDATE,
                    if (replacing) null else digest(ProtectedLocalSecurityCodec.encodeAdmission(input.retiredAdmission)), sha256(service))
            }
            eventImage = image(ProtectedLocalTable.AUTH_EVENT, request.requestId, "", LocalAuthenticationCodec.encodeEvent(event))
        } finally { service.fill(0); retainedService.fill(0); retainedTargetService.fill(0) }
    }

    /** These are the actual same-writer account/penalty read commitments, not a
     * supplied observer or a reconstructed historical view. New mode cannot default. */
    fun bindPreflight(accounts: List<Pair<DomainId, PayloadDigest>>, observed: RoomLocalAuthorizationObservation,
        preserved: List<LocalDeviceReadmissionThrottleImageV1> = emptyList()) {
        check(preflight == null && accountDigests == null && expectedImages == null && preservedThrottles == null && images.isEmpty() &&
            accounts.size in 1..4096 && accounts == accounts.sortedBy { it.first.value } &&
            accounts.map { it.first }.distinct().size == accounts.size && request.targetId !in accounts.map { it.first })
        val binding = native.bindingObservation; val current = observed.publicValue()
        check(current.issuerContextId == binding.issuerContextId && current.moment.bootId == binding.moment.bootId &&
            event.at.bootId == binding.moment.bootId && event.at.elapsedMillis >= binding.moment.elapsedMillis &&
            current.moment.elapsedMillis >= event.at.elapsedMillis)
        val input = readmission
        if (input == null) check(preserved.isEmpty())
        else check(preserved.map { it.actorId to it.dimension } == accounts.flatMap { (actor, _) ->
            listOf(actor to "account", actor to "device:${input.retiredAdmission.deviceId.value}") })
        accountDigests = accounts.toList(); preservedThrottles = preserved.toList()
        val insertsBuckets = input == null || input.mode == LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL
        expectedImages = listOf(admissionImage) + (if (insertsBuckets) accounts.map { (actor, _) ->
            val key = ThrottleKey(scope, actor, ThrottleDimension.Device(request.targetId))
            val throttle = PersistentThrottleState(key, Revision(0), 0, event.at, 0, null)
            image(ProtectedLocalTable.THROTTLE, actor, ProtectedLocalRecordKey.Throttle(key).dimensionKey,
                ProtectedLocalSecurityCodec.encodeThrottle(throttle))
        } else emptyList()) + eventImage
        preflight = current
    }

    fun captureImage(binding: ProtectedLocalBinding, commitment: PayloadDigest) {
        val expected = checkNotNull(expectedImages)
        check(preflight != null && binding.key.scope == scope && images.size < expected.size)
        val actual = expected[images.size]
        check(actual.table == binding.key.table && actual.recordId == binding.key.recordId && actual.revision == binding.revision &&
            actual.dimension == ((binding.key as? ProtectedLocalRecordKey.Throttle)?.dimensionKey ?: "") &&
            actual.plaintextDigest == commitment)
        images += actual
    }

    fun evidence(): NativeDeviceAdmissionEffectProof {
        check(images == checkNotNull(expectedImages))
        val input = readmission
        return if (input == null) LocalDeviceAdmissionEffectEvidence(request, native.requested.definitionDigest, native.authorityDigest,
            native.nativeBindingDigest, event.at, checkNotNull(preflight), admissionDigests, checkNotNull(accountDigests),
            images.map { check(it is LocalDeviceAdmissionProtectedImage); it })
        else LocalDeviceReadmissionEffectEvidenceV1(input, native.authorityDigest, native.nativeBindingDigest, event.at,
            checkNotNull(preflight), checkNotNull(accountDigests), checkNotNull(preservedThrottles),
            images.map { check(it is LocalDeviceReadmissionProtectedImageV1); it })
    }
    private fun image(table: ProtectedLocalTable, id: DomainId, dimension: String, bytes: ByteArray): NativeDeviceAdmissionEffectImage {
        val digest = digest(bytes)
        return if (readmission == null) LocalDeviceAdmissionProtectedImage(table, id, dimension, digest)
        else LocalDeviceReadmissionProtectedImageV1(table, id, dimension, Revision(0), LocalDeviceReadmissionMutationV1.INSERT, null, digest)
    }
    private fun digest(bytes: ByteArray): PayloadDigest = try { sha256(bytes) } finally { bytes.fill(0) }
    override fun toString(): String = "RuntimeDeviceAdmissionCapture([REDACTED])"
}

internal fun NativeDeviceAdmissionEffectImage.runtimeDeviceAdmissionKey(scope: BranchScope): ByteArray {
    val table = RuntimeHistoryTableV2.entries.single { it.protectedTable == this.table }
    return runtimeSecurityKey(table, listOf(scope.storageKey(), recordId.value) + if (dimension.isEmpty()) emptyList() else listOf(dimension))
}

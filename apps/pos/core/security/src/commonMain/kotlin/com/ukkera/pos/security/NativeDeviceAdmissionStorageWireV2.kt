package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId

/** Mixed-storage DATA retains every old record. Repeated target references are
 * admitted only by the finite explicit readmission chain; owned IDs never repeat.
 * Actual registry/root, consumed native child, withdrawal and Room history proof
 * remain mandatory at the owner/scanner boundaries. */
internal fun requireMixedNativeDeviceAdmissionRecords(records: List<NativeDeviceAdmissionRecordV1>) {
    require(records.any { it.pairing.body.requested().readmission != null })
    val owned = records.flatMap { it.pairing.ownedIds() }
    val references = records.flatMap { it.pairing.targetReferences() }.toSet()
    require(owned.distinct().size == owned.size && owned.none { it in references })
    val scope = records.first().pairing.body.origin.coordinates.scope
    val devices = mutableMapOf<DomainId, LocalDevicePairingDefinition>()
    val keys = mutableMapOf<DomainId, DomainId>()
    val sdkReferences = mutableMapOf<DomainId, DomainId>()
    val fingerprints = mutableMapOf<Pair<String, String>, DomainId>()
    val peers = mutableMapOf<Pair<String, String>, DomainId>()
    val consumed = mutableMapOf<DomainId, NativeDeviceAdmissionRecordV1>()
    val earlier = mutableMapOf<DomainId, NativeDeviceAdmissionRecordV1>()
    for (record in records) {
        val requested = record.pairing.body.requested()
        val device = requested.admission.deviceId
        require(requested.request.scope == scope && record.pairing.body.origin.coordinates.scope == scope)
        val input = requested.readmission
        if (input == null) require(device !in devices)
        else {
            val selected = input.previousOriginal
            val previous = requireNotNull(earlier[selected.originalActionId])
            require(previous.phase == NativeDeviceAdmissionPhaseV1.CONSUMED && consumed[selected.admission.deviceId] == previous &&
                selected.originalRequestId == previous.pairing.body.requested().request.requestId &&
                record.pairing.body.origin.preparationParent.historySequence > checkNotNull(previous.effect).child.historySequence)
            val old = previous.pairing.body.requested()
            require(LocalMasterSdkOriginal.same(selected.masterSdkOriginal, requireNotNull(old.masterSdkOriginal)))
            val certificate = NativeDevicePairingWireV1.certificate(previous.pairing)
            val admission = LocalDeviceAdmissionPlaintextCodecV1.encode(old.admission)
            val selectedAdmission = LocalDeviceAdmissionPlaintextCodecV1.encode(selected.admission)
            val sdk = requireNotNull(old.sdkIdentity).copyWireBytes()
            val selectedSdk = selected.sdkIdentity.copyWireBytes()
            try { require(selected.authorityDigest == sha256(certificate) && admission.contentEquals(selectedAdmission) && sdk.contentEquals(selectedSdk)) }
            finally { certificate.fill(0); admission.fill(0); selectedAdmission.fill(0); sdk.fill(0); selectedSdk.fill(0) }
            if (input.mode == LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL) require(device !in devices)
            else {
                require(device == selected.admission.deviceId && device in devices)
                requireReadmissionPairingPredecessor(previous.pairing, requested)
            }
        }
        devices[device]?.let { before ->
            val a = before.target.copyWireBytes(); val b = requested.target.copyWireBytes()
            val c = requireNotNull(before.sdkIdentity).copyWireBytes(); val d = requireNotNull(requested.sdkIdentity).copyWireBytes()
            try { require(a.contentEquals(b) && c.contentEquals(d)) } finally { a.fill(0); b.fill(0); c.fill(0); d.fill(0) }
        }
        require(keys[requested.target.keyId] == null || keys[requested.target.keyId] == device)
        keys[requested.target.keyId] = device
        val sdk = requireNotNull(requested.sdkIdentity)
        for (reference in listOf(sdk.originalAcquisitionId, sdk.originalPreparationId)) {
            require(sdkReferences[reference] == null || sdkReferences[reference] == device)
            sdkReferences[reference] = device
        }
        val fingerprint = sdk.appId.value to sdk.fingerprint.value
        val peer = sdk.appId.value to sdk.peerId.value
        require((fingerprints[fingerprint] == null || fingerprints[fingerprint] == device) &&
            (peers[peer] == null || peers[peer] == device))
        fingerprints[fingerprint] = device; peers[peer] = device; devices[device] = requested
        if (record.phase == NativeDeviceAdmissionPhaseV1.CONSUMED) consumed[device] = record
        earlier[record.pairing.body.originalActionId] = record
    }
    require(keys.keys.none { it in devices.keys } && sdkReferences.keys.none { it in devices.keys || it in keys.keys })
}

/** Closed router: exact V1 bytes for initial-only ledgers, a distinct V2 domain for
 * a complete mixed ledger. V1's parser/encoder cannot accept the new profile. */
internal object NativeDeviceAdmissionStorageWireV2 {
    private const val DOMAIN = "native-device-admission-and-explicit-readmission-ledger/v2"
    fun encode(value: NativeDeviceAdmissionStateV1): ByteArray = if (value.records.none {
        it.pairing.body.requested().readmission != null }) NativeDeviceAdmissionWireV1.encode(value)
    else selfOwnedEncode(DOMAIN, NativeDeviceAdmissionWireV1.MAX_STATE_BYTES) {
        string(LocalDeviceReadmissionProfileV1.PURPOSE); long(value.generation); int(value.records.size)
        value.records.forEach { record ->
            string(if (record.pairing.body.requested().readmission == null) "INITIAL_ORIGINAL_V1" else "EXPLICIT_READMISSION_V1")
            val pairing = NativeDevicePairingWireV1.encodeRetainedRecord(record.pairing)
            try { field(pairing) } finally { pairing.fill(0) }
            id(record.dispatchId); observation(record.dispatchObservation); string(record.phase.name); bool(record.effect != null)
            record.effect?.let { effect -> id(effect.frameId); head(effect.child); digest(effect.intentDigest); octets(effect.evidenceBytes) }
            bool(record.settledAnchorDigest != null); record.settledAnchorDigest?.let { digest(it) }
            bool(record.finalObservation != null); record.finalObservation?.let { observation(it) }
        }
    }
    fun decode(bytes: ByteArray): NativeDeviceAdmissionStateV1 {
        val prefix = SelfOwnedWireReaderV1(bytes)
        require(prefix.string(128) == SelfOwnedInstallationProfileV1.ID)
        return when (prefix.string(128)) {
            "native-original-device-admission-ledger/v1" -> NativeDeviceAdmissionWireV1.decode(bytes)
            DOMAIN -> selfOwnedDecode(bytes, DOMAIN) {
                require(string(128) == LocalDeviceReadmissionProfileV1.PURPOSE)
                val generation = long(); val count = int(); require(count in 1..256)
                val records = List(count) {
                    val profile = string(64)
                    require(profile == "INITIAL_ORIGINAL_V1" || profile == "EXPLICIT_READMISSION_V1")
                    val encoded = field(NativeDeviceAdmissionWireV1.MAX_STATE_BYTES)
                    val pairing = try { NativeDevicePairingWireV1.decodeRetainedRecord(encoded) } finally { encoded.fill(0) }
                    require((pairing.body.requested().readmission != null) == (profile == "EXPLICIT_READMISSION_V1"))
                    val dispatch = id(); val observed = observation(); val phase = named(NativeDeviceAdmissionPhaseV1.entries)
                    val effect = if (bool()) NativeDeviceAdmissionEffectV1(id(), head(), digest(), octets(NativeDeviceAdmissionWireV1.MAX_EVIDENCE_BYTES)) else null
                    NativeDeviceAdmissionRecordV1(pairing, dispatch, observed, phase, effect, if (bool()) digest() else null,
                        if (bool()) observation() else null)
                }
                require(records.any { it.pairing.body.requested().readmission != null })
                NativeDeviceAdmissionStateV1(generation, records)
            }
            else -> throw IllegalArgumentException("Unknown native device admission storage profile")
        }
    }
    fun validateTransition(previous: NativeDeviceAdmissionStateV1?, next: NativeDeviceAdmissionStateV1) =
        NativeDeviceAdmissionWireV1.validateTransition(previous, next)
    fun requireCompletionCapacity(state: NativeDeviceAdmissionStateV1, accountCount: Int, admissionCount: Int) {
        if (state.records.none { it.pairing.body.requested().readmission != null }) {
            NativeDeviceAdmissionWireV1.requireCompletionCapacity(state, accountCount, admissionCount); return
        }
        require(accountCount in 1..4096 && admissionCount in 1..256)
        val bytes = encode(state)
        val reserve = state.records.sumOf { record -> when (record.phase) {
            NativeDeviceAdmissionPhaseV1.DISPATCH_INTENT -> if (record.pairing.body.requested().readmission != null)
                NativeDeviceAdmissionWireV1.MAX_EVIDENCE_BYTES.toLong() + 4096L else
                accountCount.toLong() * 384L + maxOf(admissionCount, record.pairing.body.requested().retainedAdmissions.size).toLong() * 192L + 16_384L
            NativeDeviceAdmissionPhaseV1.CONSUMPTION_INTENT -> 1024L
            else -> 0L
        } }
        val revisions = state.records.sumOf { when (it.phase) {
            NativeDeviceAdmissionPhaseV1.DISPATCH_INTENT -> 2L
            NativeDeviceAdmissionPhaseV1.CONSUMPTION_INTENT -> 1L
            else -> 0L
        } }
        try { if (bytes.size.toLong() + reserve > NativeDeviceAdmissionWireV1.MAX_STATE_BYTES ||
            revisions > (Long.MAX_VALUE - 1L) - state.generation) selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED) }
        finally { bytes.fill(0) }
    }
    private fun SelfOwnedWireWriterV1.digest(value: PayloadDigest) { string(value.value) }
    private fun SelfOwnedWireReaderV1.digest(): PayloadDigest = PayloadDigest(string(64))
    private fun SelfOwnedWireWriterV1.observation(value: LocalAuthenticationObservation) {
        id(value.issuerContextId); id(value.moment.bootId); long(value.moment.elapsedMillis)
    }
    private fun SelfOwnedWireReaderV1.observation(): LocalAuthenticationObservation =
        LocalAuthenticationObservation(id(), MonotonicMoment(id(), long()))
    private fun SelfOwnedWireWriterV1.head(value: NativeHistoryRecordedHeadV2) {
        long(value.historySequence); digest(value.historyDigest); digest(value.installationGenesisDigest); long(value.commandEpoch)
        long(value.commandSequence); digest(value.commandDigest); digest(value.roleCommitment); digest(value.recoveryCommitment)
    }
    private fun SelfOwnedWireReaderV1.head(): NativeHistoryRecordedHeadV2 =
        NativeHistoryRecordedHeadV2(long(), digest(), digest(), long(), long(), digest(), digest(), digest())
    private fun <T : Enum<T>> SelfOwnedWireReaderV1.named(values: List<T>): T = string(128).let { name ->
        requireNotNull(values.singleOrNull { it.name == name })
    }
}

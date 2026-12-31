package com.ukkera.pos.security

import java.util.concurrent.atomic.AtomicLong

/**
 * Key-intent lifecycle shared by the Windows/macOS original target keys (V2 journal). A key is
 * created only after its STARTED intent naming the CURRENT boot session is durably retained. A
 * STARTED intent whose key already exists is adopted only in a LATER boot of the retained chain
 * (never a same-boot replay of a possibly still-completing creation); NOT_STARTED with an existing
 * key, or COMPLETE without one, is KEY_STATE_UNCERTAIN.
 */
internal abstract class DesktopOriginalKeyLifecycleV2(
    protected val environment: SelfOwnedOriginalEnvironment,
    protected val journal: AndroidSelfOwnedInstallationJournal,
    protected val work: AndroidOwnedInstallationWork,
    protected val custody: DesktopKeyCustody,
    protected val security: SelfOwnedNativeSecurityV1,
) {
    protected fun alias(original: SelfOwnedNativeIntentV2, role: SelfOwnedTargetKeyRoleV1): String =
        DesktopKeyAliases.target(environment.profile, original.key(role).keyId)

    protected fun present(original: SelfOwnedNativeIntentV2, role: SelfOwnedTargetKeyRoleV1): Boolean = when (role) {
        SelfOwnedTargetKeyRoleV1.TARGET_SIGNING -> custody.p256Point(alias(original, role))?.also { it.fill(0) } != null
        SelfOwnedTargetKeyRoleV1.STORAGE -> custody.symmetricCheckAes(alias(original, role))?.also { it.fill(0) } != null
        SelfOwnedTargetKeyRoleV1.PEPPER -> custody.symmetricCheckHmac(alias(original, role))?.also { it.fill(0) } != null
    }

    /** Returns the intent ready for proof (STARTED with the key present). */
    protected fun startOrAdopt(role: SelfOwnedTargetKeyRoleV1): SelfOwnedNativeIntentV2 {
        var original = guard(); val intent = original.key(role)
        environment.requireSupportedProtection(original.source.protection)
        if (intent.phase == SelfOwnedKeyIntentPhaseV1.STARTED && !laterBoot(requireNotNull(intent.startedBoot))) keyFailure()
        val exists = present(original, role)
        if (intent.phase == SelfOwnedKeyIntentPhaseV1.NOT_STARTED && exists) keyFailure()
        if (!exists) {
            journal.retainIntent(original.replaceKey(intent.copy(phase = SelfOwnedKeyIntentPhaseV1.STARTED,
                startedBoot = currentSession(), security = null, proof = SelfOwnedOctetsV1(ByteArray(0)))))
            original = guard()
            if (present(original, role)) keyFailure()
            try {
                when (role) {
                    SelfOwnedTargetKeyRoleV1.TARGET_SIGNING -> custody.createP256(alias(original, role)).fill(0)
                    SelfOwnedTargetKeyRoleV1.STORAGE -> custody.createAes(alias(original, role))
                    SelfOwnedTargetKeyRoleV1.PEPPER -> custody.createHmac(alias(original, role))
                }
            } catch (failure: SelfOwnedFailureV1) { throw failure } catch (_: Exception) { keyFailure() }
        }
        return guard()
    }

    protected fun complete(original: SelfOwnedNativeIntentV2, role: SelfOwnedTargetKeyRoleV1, proof: ByteArray) {
        if (guard() !== original) keyFailure()
        journal.retainIntent(original.replaceKey(original.key(role).copy(phase = SelfOwnedKeyIntentPhaseV1.COMPLETE,
            security = security, proof = SelfOwnedOctetsV1(proof))))
    }

    protected fun currentSession(): SelfOwnedNativeBootSessionV2 =
        (environment.bootMark as? SelfOwnedBootMark.Session)?.session ?: keyFailure()

    /** [started] is a strictly earlier boot of the verified retained chain. */
    private fun laterBoot(started: SelfOwnedNativeBootSessionV2): Boolean {
        val mark = environment.bootMark as? SelfOwnedBootMark.Session ?: return false
        val chain = SelfOwnedBootChainV2.verify(environment.bootLedgerChain(), mark.ledger) ?: return false
        val earlier = chain.ordinalOf(started) ?: return false
        return earlier < mark.ledger.ordinal
    }

    protected fun guard(): SelfOwnedNativeIntentV2 {
        work.requireActive()
        val original = journal.intentV2()
        work.requireActive()
        return original
    }

    protected fun keyFailure(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
}

/** Original V2 target signing identity. Only fixed native-binding/journal/history purposes. */
internal class DesktopOriginalSigningV2(
    environment: SelfOwnedOriginalEnvironment,
    journal: AndroidSelfOwnedInstallationJournal,
    work: AndroidOwnedInstallationWork,
    custody: DesktopKeyCustody,
    security: SelfOwnedNativeSecurityV1,
) : DesktopOriginalKeyLifecycleV2(environment, journal, work, custody, security), SelfOwnedOriginalSigning {
    private val role = SelfOwnedTargetKeyRoleV1.TARGET_SIGNING
    @Volatile private var verifiedOriginalSource: SelfOwnedNativeSourceV2? = null
    private class VerifiedOriginalBinding(
        val original: SelfOwnedNativeIntentV2,
        val point: ByteArray,
        val bindingDigest: PayloadDigest,
    )
    private class VerifiedJournalObservation(
        val original: SelfOwnedNativeIntentV2,
        val aadDigest: PayloadDigest,
        val envelopeDigest: PayloadDigest,
        val state: SelfOwnedNativeJournalStateV2,
    )
    private val cacheGate = Any()
    private val clearGeneration = AtomicLong(0L)
    @Volatile private var verifiedOriginalBinding: VerifiedOriginalBinding? = null
    @Volatile private var verifiedJournalObservation: VerifiedJournalObservation? = null

    override fun clearVerifiedObservations() {
        synchronized(cacheGate) {
            clearGeneration.incrementAndGet()
            verifiedOriginalSource = null
            verifiedJournalObservation = null
            verifiedOriginalBinding?.point?.fill(0)
            verifiedOriginalBinding = null
        }
        synchronized(verifiedGenesisSignatures) {
            verifiedGenesisSignatures.clear()
        }
    }

    override fun assertAliasNamespace() {
        work.requireActive(); environment.requireCurrent()
        val original = journal.intentV2OrNull() ?: return
        for (key in original.keys) {
            val exists = present(original, key.role)
            when (key.phase) {
                SelfOwnedKeyIntentPhaseV1.NOT_STARTED -> if (exists) keyFailure()
                SelfOwnedKeyIntentPhaseV1.COMPLETE -> if (!exists) keyFailure()
                SelfOwnedKeyIntentPhaseV1.STARTED -> Unit
            }
        }
        environment.requireCurrent(); work.requireActive()
    }

    override fun prepareOriginalSigningKey() {
        assertAliasNamespace()
        if (guard().key(role).phase == SelfOwnedKeyIntentPhaseV1.COMPLETE) { checkedPoint().fill(0); return }
        val original = startOrAdopt(role)
        val point = custody.p256Point(alias(original, role)) ?: keyFailure()
        try {
            prove(original, point)
            complete(original, role, point)
        } finally { point.fill(0) }
        checkedPoint().fill(0)
    }

    override fun assertOriginalSigningKey() { checkedPoint().fill(0); guard() }

    override fun originalPoint(): ByteArray = checkedPoint()

    override fun verifyOriginalSource() {
        val source = guard().source
        if (!SelfOwnedInstalledIdentityV2.matches(source.installedTarget.target, (environment.installedTarget as?
                SelfOwnedNativeInstalledTargetBindingV1 ?: keyFailure()).target)) keyFailure()
        if (verifiedOriginalSource !== source) {
            val rootPoint = source.rootBody.rootPublicKey.copyBytes()
            val issuerPoint = source.delegationBody.issuerPublicKey.copyBytes()
            val prepared = source.preparation.signedBody.copyWireBytes()
            val signature = source.preparation.copySignature()
            try {
                if (!JvmP256Primitives.verifyDocument(source.root, rootPoint) ||
                    !JvmP256Primitives.verifyDocument(source.delegation, rootPoint) ||
                    !JvmP256Primitives.verify(issuerPoint, prepared, signature)) keyFailure()
            } finally { rootPoint.fill(0); issuerPoint.fill(0); prepared.fill(0); signature.fill(0) }
        }
        guard()
        verifiedOriginalSource = source
    }

    override fun createOriginalBinding(): SelfOwnedNativeBindingV2 {
        val body = SelfOwnedNativeInstallationWireV2.encodeBindingBody(expectedBindingBody(currentSession()))
        val message = try { SelfOwnedNativeInstallationWireV2.bindingSigningMessage(body) }
        catch (failure: Throwable) { body.fill(0); throw failure }
        try {
            val signature = sign(message)
            try { return SelfOwnedNativeBindingV2(body, signature).also { validateOriginalBinding(it) } }
            finally { signature.fill(0) }
        } finally { body.fill(0); message.fill(0) }
    }

    override fun validateOriginalBinding(binding: SelfOwnedNativeOriginalBinding) {
        val original = guard()
        val point = checkedPoint()
        try {
            validateBindingAtPoint(binding, original, point)
            checkedPoint().fill(0)
            if (guard() !== original) keyFailure()
        } finally { point.fill(0) }
    }

    /** Reuse only this synchronous primitive's actual fresh preflight point. The public
     * primitive independently proves possession again after validation. No proof survives it. */
    private fun validateBindingAtPoint(binding: SelfOwnedNativeOriginalBinding,
        original: SelfOwnedNativeIntentV2, point: ByteArray, retain: Boolean = false): VerifiedOriginalBinding? {
        val v2Binding = binding as? SelfOwnedNativeBindingV2 ?: keyFailure()
        val encoded = v2Binding.copyWireBytes()
        val digest = try { sha256(encoded) } finally { encoded.fill(0) }
        val cachedHit = synchronized(cacheGate) {
            val cached = verifiedOriginalBinding
            if (cached != null && cached.original === original && cached.bindingDigest == digest && cached.point.contentEquals(point)) {
                cached
            } else null
        }
        if (cachedHit != null) {
            if (guard() !== original) keyFailure()
            return cachedHit
        }
        val actual = v2Binding.body()
        val signature = v2Binding.signature()
        try {
            val session = bindingSession(actual)
            val expected = SelfOwnedNativeInstallationWireV2.encodeBindingBody(expectedBindingBody(session, original, point))
            try { if (!expected.contentEquals(actual)) keyFailure() } finally { expected.fill(0) }
            val message = SelfOwnedNativeInstallationWireV2.bindingSigningMessage(actual)
            try { if (!JvmP256Primitives.verify(point, message, signature)) keyFailure() } finally { message.fill(0) }
            if (guard() !== original) keyFailure()
            return if (retain) VerifiedOriginalBinding(original, point.copyOf(), digest) else null
        } finally { actual.fill(0); signature.fill(0) }
    }

    override fun signJournalEnvelope(aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray {
        requireJournalFrame(aad, nonce, ciphertext)
        val message = SelfOwnedNativeInstallationWireV2.stateSignature(aad, nonce, ciphertext)
        return try { sign(message) } finally { message.fill(0) }
    }

    override fun signInterBranchTransferCommit(message: ByteArray): ByteArray {
        requireInterBranchCommitSigningMessage(message)
        return sign(message)
    }

    override fun openOriginalJournalState(aad: ByteArray, envelope: SelfOwnedOriginalJournalEnvelope,
        material: SelfOwnedOriginalDataKeys): SelfOwnedOriginalJournalState {
        val v2 = (envelope as? SelfOwnedOriginalJournalEnvelope.V2)?.value ?: keyFailure()
        requireJournalFrame(aad, v2.nonce, v2.ciphertext)
        val original = guard()
        val aadDigest = sha256(aad)
        val envelopeDigest = journalEnvelopeDigest(v2.nonce, v2.ciphertext, v2.signature)
        val cached = verifiedJournalObservation
        if (cached != null && cached.original === original && cached.aadDigest == aadDigest &&
            cached.envelopeDigest == envelopeDigest) {
            // Exact immutable journal envelope already authenticated with full live TPM/CNG
            // private-key possession in this active lifetime; verify live environment/work (#901).
            environment.requireCurrent()
            if (guard() !== original) keyFailure()
            return SelfOwnedOriginalJournalState.V2(cached.state)
        }
        val genBefore = clearGeneration.get()
        val point = checkedPoint()
        try {
            val message = SelfOwnedNativeInstallationWireV2.stateSignature(aad, v2.nonce, v2.ciphertext)
            try { if (!JvmP256Primitives.verify(point, message, v2.signature)) keyFailure() } finally { message.fill(0) }
            val plaintext = material.openJournal(aad, v2.nonce, v2.ciphertext)
            try {
                val state = desktopKnownData(SelfOwnedNativeInstallationWireV2.decodeState(plaintext))
                val canonical = SelfOwnedNativeInstallationWireV2.encodeState(state)
                try { if (!canonical.contentEquals(plaintext)) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) }
                finally { canonical.fill(0) }
                val verifiedBinding = checkNotNull(validateBindingAtPoint(state.originalBinding, original, point, retain = true))
                var published = false
                try {
                    val afterPoint = custody.p256Point(alias(original, role)) ?: keyFailure()
                    try { if (!afterPoint.contentEquals(point)) keyFailure() } finally { afterPoint.fill(0) }
                    if (guard() !== original) keyFailure()
                    material.assertOriginalPepperKey()
                    synchronized(cacheGate) {
                        if (clearGeneration.get() == genBefore) {
                            if (verifiedOriginalBinding !== verifiedBinding) {
                                verifiedOriginalBinding?.point?.fill(0)
                                verifiedOriginalBinding = verifiedBinding
                            }
                            verifiedJournalObservation = VerifiedJournalObservation(original, aadDigest, envelopeDigest, state)
                            published = true
                        }
                    }
                    return SelfOwnedOriginalJournalState.V2(state)
                } finally {
                    if (!published) {
                        synchronized(cacheGate) {
                            if (verifiedOriginalBinding !== verifiedBinding) verifiedBinding.point.fill(0)
                        }
                    }
                }
            } finally { plaintext.fill(0) }
        } finally { point.fill(0) }
    }

    private fun journalEnvelopeDigest(nonce: ByteArray, ciphertext: ByteArray, signature: ByteArray): PayloadDigest {
        val buf = ByteArray(12 + nonce.size + ciphertext.size + signature.size)
        return try {
            var pos = 0
            fun putInt(v: Int) {
                buf[pos++] = (v ushr 24).toByte()
                buf[pos++] = (v ushr 16).toByte()
                buf[pos++] = (v ushr 8).toByte()
                buf[pos++] = v.toByte()
            }
            putInt(nonce.size); nonce.copyInto(buf, pos); pos += nonce.size
            putInt(ciphertext.size); ciphertext.copyInto(buf, pos); pos += ciphertext.size
            putInt(signature.size); signature.copyInto(buf, pos)
            sha256(buf)
        } finally { buf.fill(0) }
    }

    override fun originalHistoryAllocation(binding: SelfOwnedNativeOriginalBinding,
        initial: AndroidOriginalCompanionInitialization?): OriginalAllocationCommitmentV2 {
        requireHistoryAcquisition(initial)
        validateOriginalBinding(binding)
        val original = guard()
        val point = checkedPoint()
        return try { historyAllocationData(binding, original, point) }
        finally { point.fill(0) }
    }

    override fun readHistoryEnvelope(
        binding: SelfOwnedNativeOriginalBinding,
        initial: AndroidOriginalCompanionInitialization?,
        ordinaryTransition: Boolean,
        captureEncodedDigest: Boolean,
        possessionBracketed: Boolean,
        readOriginalBytes: () -> ByteArray,
    ): OriginalHistoryEnvelopeRead {
        if (initial != null) {
            return super<SelfOwnedOriginalSigning>.readHistoryEnvelope(
                binding, initial, ordinaryTransition, captureEncodedDigest, possessionBracketed, readOriginalBytes,
            )
        }
        requireHistoryAcquisition(null)
        val original = guard()
        val point = if (possessionBracketed) verifiedCompletePoint(original) else checkedPoint()
        return try {
            validateBindingAtPoint(binding, original, point)
            val allocation = historyAllocationData(binding, original, point)
            readOriginalHistoryEnvelope(allocation, captureEncodedDigest, readOriginalBytes) { aad, envelope ->
                requireHistoryFrameAtPoint(original, point, allocation, aad, envelope.nonce, envelope.ciphertext)
                verifyHistoryEnvelopeData(point, aad, envelope)
                val current = custody.p256Point(alias(original, role)) ?: keyFailure()
                try {
                    if (!current.contentEquals(point) || guard() !== original) keyFailure()
                } finally { current.fill(0) }
            }
        } finally { point.fill(0) }
    }

    private fun historyAllocationData(
        binding: SelfOwnedNativeOriginalBinding,
        original: SelfOwnedNativeIntentV2,
        point: ByteArray,
    ): OriginalAllocationCommitmentV2 {
        val source = original.source
        val encoded = binding.copyWireBytes()
        return try {
            OriginalAllocationCommitmentV2(source.coordinates, sha256(encoded), PayloadDigest(source.rootDocumentDigest),
                PayloadDigest(source.delegationDigest), PayloadDigest(source.preparationDigest), point)
        } finally { encoded.fill(0) }
    }

    override fun signHistoryEnvelope(allocation: OriginalAllocationCommitmentV2, aad: ByteArray, nonce: ByteArray,
        ciphertext: ByteArray, initial: AndroidOriginalCompanionInitialization?): ByteArray {
        requireHistoryAcquisition(initial)
        val original = guard()
        val intent = original.key(role)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE || intent.security != security) keyFailure()
        val expectedPoint = intent.proof.copyBytes()
        try {
            requireHistoryFrameAtPoint(original, expectedPoint, allocation, aad, nonce, ciphertext)
        } finally { expectedPoint.fill(0) }
        val message = SelfOwnedNativeHistoryWireV2.envelopeSignatureMessage(aad, nonce, ciphertext)
        return try { sign(message) } finally { message.fill(0) }
    }

    override fun verifyHistoryEnvelope(allocation: OriginalAllocationCommitmentV2, aad: ByteArray,
        envelope: NativeHistoryEnvelopeV2, initial: AndroidOriginalCompanionInitialization?) {
        requireHistoryFrame(allocation, aad, envelope.nonce, envelope.ciphertext, initial)
        val point = checkedPoint()
        try { verifyHistoryEnvelopeData(point, aad, envelope) }
        finally { point.fill(0) }
        guard()
    }

    private fun verifyHistoryEnvelopeData(point: ByteArray, aad: ByteArray, envelope: NativeHistoryEnvelopeV2) {
        val message = SelfOwnedNativeHistoryWireV2.envelopeSignatureMessage(aad, envelope.nonce, envelope.ciphertext)
        try { if (!JvmP256Primitives.verify(point, message, envelope.signature)) keyFailure() }
        finally { message.fill(0) }
    }

    override fun verifyOriginalHumanApproval(snapshot: LocalBranchInstallationSnapshotV2, attempt: LocalInstallationAttemptFactsV2,
        proof: LocalInstallationSignedApprovalV2) {
        environment.requireExistingOriginalObservation()
        val source = guard().source
        val root = source.rootBody; val human = snapshot.definition.human
        if (human.rootId != root.rootId || human.rootKeyId != root.rootKeyId ||
            human.rootDocumentDigest.value != source.rootDocumentDigest ||
            snapshot.definition.allocation.p1DelegationDigest.value != source.delegationDigest ||
            snapshot.definition.allocation.p1PreparationDigest.value != source.preparationDigest) keyFailure()
        val nativeCoordinates = coordinateBytes(source.coordinates)
        val definedCoordinates = coordinateBytes(snapshot.definition.allocation.coordinates)
        try { if (!nativeCoordinates.contentEquals(definedCoordinates)) keyFailure() }
        finally { nativeCoordinates.fill(0); definedCoordinates.fill(0) }
        val message = LocalBranchInstallationWireV2.humanApprovalFrame(snapshot, attempt).copyWireBytes()
        var actual = ByteArray(0); var signature = ByteArray(0); var point = ByteArray(0)
        try {
            actual = proof.frame.copyWireBytes(); signature = proof.copySignature()
            point = snapshot.definition.human.copyHeadInstallationPublicKey()
            if (!message.contentEquals(actual) || !verifyStaticGenesisP256(point, message, signature)) keyFailure()
        } finally { message.fill(0); actual.fill(0); signature.fill(0); point.fill(0) }
        guard()
    }

    override fun verifyOriginalTargetApproval(snapshot: LocalBranchInstallationSnapshotV2, attempt: LocalInstallationAttemptFactsV2,
        human: LocalInstallationSignedApprovalV2, proof: LocalInstallationSignedApprovalV2) {
        verifyOriginalHumanApproval(snapshot, attempt, human)
        val point = checkedPoint()
        try { requireTargetApprovalFrame(snapshot, attempt, human, proof, point) } finally { point.fill(0) }
        guard()
    }

    override fun verifyRetainedHistoryTargetApproval(
        allocation: OriginalAllocationCommitmentV2,
        snapshot: LocalBranchInstallationSnapshotV2,
        attempt: LocalInstallationAttemptFactsV2,
        human: LocalInstallationSignedApprovalV2,
        proof: LocalInstallationSignedApprovalV2,
    ) {
        val original = guard()
        if (allocation.digest != snapshot.allocationDigest) keyFailure()
        verifyOriginalHumanApproval(snapshot, attempt, human)
        val point = allocation.copyTargetPublicKey()
        try {
            if (!original.key(role).proof.same(point)) keyFailure()
            requireTargetApprovalFrame(snapshot, attempt, human, proof, point)
        } finally { point.fill(0) }
        if (guard() !== original) keyFailure()
    }

    private fun requireTargetApprovalFrame(
        snapshot: LocalBranchInstallationSnapshotV2,
        attempt: LocalInstallationAttemptFactsV2,
        human: LocalInstallationSignedApprovalV2,
        proof: LocalInstallationSignedApprovalV2,
        point: ByteArray,
    ) {
        val message = LocalBranchInstallationWireV2.targetApprovalFrame(snapshot, attempt, human).copyWireBytes()
        var actual = ByteArray(0); var signature = ByteArray(0); var expectedPoint = ByteArray(0)
        try {
            actual = proof.frame.copyWireBytes(); signature = proof.copySignature()
            expectedPoint = snapshot.definition.allocation.copyTargetPublicKey()
            if (!point.contentEquals(expectedPoint) || !message.contentEquals(actual) ||
                !verifyStaticGenesisP256(point, message, signature)) keyFailure()
        } finally { message.fill(0); actual.fill(0); signature.fill(0); expectedPoint.fill(0) }
    }

    override fun signOriginalTargetApproval(anchor: AndroidSelfOwnedHistoryAnchor, attempt: OriginalInstallationAttempt,
        human: LocalInstallationSignedApprovalV2): LocalInstallationSignedApprovalV2 {
        anchor.requireIssuerParticipant(work, environment)
        anchor.requireOriginalAttemptForIssuance(attempt)
        verifyOriginalHumanApproval(attempt.snapshot, attempt.facts, human)
        val frame = LocalBranchInstallationWireV2.targetApprovalFrame(attempt.snapshot, attempt.facts, human)
        val message = frame.copyWireBytes()
        val signature = try { sign(message) } finally { message.fill(0) }
        return try {
            anchor.requireOriginalAttemptForIssuance(attempt)
            LocalBranchInstallationWireV2.signedApproval(frame, signature).also {
                verifyOriginalTargetApproval(attempt.snapshot, attempt.facts, human, it)
            }
        } finally { signature.fill(0) }
    }

    override fun verifyOriginalAcknowledgement(value: LocalInstallationSignedAcknowledgementV2) {
        environment.requireExistingOriginalObservation()
        val root = guard().source.rootBody
        if (value.frame.rootKeyId != root.rootKeyId) keyFailure()
        val message = value.frame.copyWireBytes(); var signature = ByteArray(0); var point = ByteArray(0)
        try {
            signature = value.copySignature(); point = root.rootPublicKey.copyBytes()
            if (!verifyStaticGenesisP256(point, message, signature)) keyFailure()
        } finally { message.fill(0); signature.fill(0); point.fill(0) }
        guard()
    }

    // Pure mathematical memoization of deterministic ECDSA_Verify(point, message, signature) -> true
    // for immutable genesis installation proofs only. Bounded to 16 entries per instance; any 1-bit
    // difference in key, message, or signature misses and runs full JvmP256Primitives.verify.
    private val verifiedGenesisSignatures = LinkedHashSet<String>(16)

    private fun verifyStaticGenesisP256(point: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        val binding = ByteArray(12 + point.size + message.size + signature.size)
        val digest: String = try {
            var pos = 0
            fun putInt(v: Int) {
                binding[pos++] = (v ushr 24).toByte()
                binding[pos++] = (v ushr 16).toByte()
                binding[pos++] = (v ushr 8).toByte()
                binding[pos++] = v.toByte()
            }
            putInt(point.size); point.copyInto(binding, pos); pos += point.size
            putInt(message.size); message.copyInto(binding, pos); pos += message.size
            putInt(signature.size); signature.copyInto(binding, pos)
            sha256(binding).value
        } finally { binding.fill(0) }
        synchronized(verifiedGenesisSignatures) {
            if (digest in verifiedGenesisSignatures) return true
        }
        val ok = JvmP256Primitives.verify(point, message, signature)
        if (ok) {
            synchronized(verifiedGenesisSignatures) {
                if (verifiedGenesisSignatures.size >= 16) {
                    val iter = verifiedGenesisSignatures.iterator()
                    if (iter.hasNext()) { iter.next(); iter.remove() }
                }
                verifiedGenesisSignatures.add(digest)
            }
        }
        return ok
    }

    // ---- internals ----

    private fun sign(message: ByteArray): ByteArray {
        val original = guard()
        val intent = original.key(role)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE || intent.security != security) keyFailure()
        // Single hardware/CNG sign + public-point check proves live private-key possession and
        // produces the actual canonical signature in 1 TPM/KSP operation instead of 2 (#901).
        val (point, raw) = try { custody.signP256WithPoint(alias(original, role), message) }
            catch (failure: SelfOwnedFailureV1) { throw failure } catch (_: Exception) { keyFailure() }
            ?: keyFailure()
        try {
            val signature = try {
                if (!intent.proof.same(point)) keyFailure()
                JvmP256Primitives.canonicalize(raw)
            } finally { raw.fill(0) }
            try {
                if (!JvmP256Primitives.verify(point, message, signature) || guard() !== original) keyFailure()
                return signature
            } catch (failure: Throwable) { signature.fill(0); throw failure }
        } finally { point.fill(0) }
    }

    /** Exact COMPLETE target key inside a caller-bracketed live possession window. */
    private fun verifiedCompletePoint(original: SelfOwnedNativeIntentV2): ByteArray {
        val intent = original.key(role)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE || intent.security != security) keyFailure()
        val point = custody.p256Point(alias(original, role)) ?: keyFailure()
        try {
            if (!intent.proof.same(point) || guard() !== original) keyFailure()
            return point
        } catch (failure: Throwable) { point.fill(0); throw failure }
    }

    /** Exact COMPLETE target key: present, same point as its retained proof, fresh possession. */
    private fun checkedPoint(): ByteArray {
        val original = guard(); val intent = original.key(role)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE || intent.security != security) keyFailure()
        val binding = SelfOwnedNativeInstallationWireV2.keyBinding(original, role)
        val nonce = JvmP256Primitives.randomBytes(32)
        val message = try {
            selfOwnedEncode(FRESH_POSSESSION, SelfOwnedNativeIdentityProfileV2.MAXIMUM_CONTROL_FRAME_BYTES) {
                field(binding); field(nonce)
            }
        } finally { binding.fill(0); nonce.fill(0) }
        val (point, raw) = try {
            try { custody.signP256WithPoint(alias(original, role), message) }
            catch (failure: SelfOwnedFailureV1) { throw failure } catch (_: Exception) { keyFailure() }
                ?: keyFailure()
        } catch (failure: Throwable) { message.fill(0); throw failure }
        try {
            try {
                if (!intent.proof.same(point)) keyFailure()
                val signature = JvmP256Primitives.canonicalize(raw)
                try { if (!JvmP256Primitives.verifyFresh(point, message, signature)) keyFailure() }
                finally { signature.fill(0) }
            } finally { raw.fill(0); message.fill(0) }
            if (guard() !== original) keyFailure()
            return point
        } catch (failure: Throwable) { point.fill(0); throw failure }
    }

    private fun prove(original: SelfOwnedNativeIntentV2, point: ByteArray) {
        val binding = SelfOwnedNativeInstallationWireV2.keyBinding(original, role)
        val nonce = JvmP256Primitives.randomBytes(32)
        val message = try {
            selfOwnedEncode(FRESH_POSSESSION, SelfOwnedNativeIdentityProfileV2.MAXIMUM_CONTROL_FRAME_BYTES) {
                field(binding); field(nonce)
            }
        } finally { binding.fill(0); nonce.fill(0) }
        try {
            val raw = try { custody.signP256(alias(original, role), message) }
            catch (failure: SelfOwnedFailureV1) { throw failure } catch (_: Exception) { keyFailure() }
            try {
                val signature = JvmP256Primitives.canonicalize(raw)
                try { if (!JvmP256Primitives.verifyFresh(point, message, signature)) keyFailure() }
                finally { signature.fill(0) }
            }
            finally { raw.fill(0) }
        } finally { message.fill(0) }
    }

    private fun bindingSession(body: ByteArray): SelfOwnedNativeBootSessionV2 {
        val decoded = desktopKnownData(SelfOwnedNativeInstallationWireV2.decodeBindingBody(body))
        val mark = environment.bootMark as? SelfOwnedBootMark.Session ?: keyFailure()
        val chain = SelfOwnedBootChainV2.verify(environment.bootLedgerChain(), mark.ledger) ?: keyFailure()
        if (chain.ordinalOf(decoded.bootSession) == null) keyFailure()
        return decoded.bootSession
    }

    private fun expectedBindingBody(session: SelfOwnedNativeBootSessionV2): SelfOwnedNativeBindingBodyV2 {
        val original = guard()
        val point = checkedPoint()
        return try { expectedBindingBody(session, original, point) } finally { point.fill(0) }
    }

    private fun expectedBindingBody(session: SelfOwnedNativeBootSessionV2, original: SelfOwnedNativeIntentV2,
        point: ByteArray): SelfOwnedNativeBindingBodyV2 {
        if (guard() !== original || !original.complete() || !original.bindingStarted) keyFailure()
        verifyOriginalSource()
        val source = original.source
        return SelfOwnedNativeBindingBodyV2(source.coordinates, source.installedTarget, original.namespace, session,
            source.rootDocumentDigest, source.delegationDigest, source.preparationDigest,
            SelfOwnedNativeInstallationWireV2.completedIntentDigest(original), SelfOwnedOctetsV1(point),
            source.protection, original.keys)
    }

    private fun requireJournalFrame(aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray) {
        val expected = SelfOwnedNativeInstallationWireV2.stateAad(guard())
        try { if (!expected.contentEquals(aad)) keyFailure() } finally { expected.fill(0) }
        if (nonce.size != 12 || ciphertext.size !in 17..SelfOwnedNativeIdentityProfileV2.MAXIMUM_STATE_PLAINTEXT_BYTES + 16) keyFailure()
        guard()
    }

    private fun requireHistoryAcquisition(initial: AndroidOriginalCompanionInitialization?) {
        if (initial == null) environment.requireExistingOriginalObservation()
        else { initial.requireSigning(this); environment.requireCurrent() }
    }

    private fun requireHistoryFrame(allocation: OriginalAllocationCommitmentV2, aad: ByteArray, nonce: ByteArray,
        ciphertext: ByteArray, initial: AndroidOriginalCompanionInitialization?) {
        requireHistoryAcquisition(initial)
        val point = checkedPoint()
        try { requireHistoryFrameAtPoint(guard(), point, allocation, aad, nonce, ciphertext) }
        finally { point.fill(0) }
    }

    private fun requireHistoryFrameAtPoint(
        original: SelfOwnedNativeIntentV2,
        point: ByteArray,
        allocation: OriginalAllocationCommitmentV2,
        aad: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
    ) {
        var expectedPoint = ByteArray(0)
        var actualCoordinates = ByteArray(0); var expectedCoordinates = ByteArray(0)
        try {
            expectedPoint = allocation.copyTargetPublicKey()
            actualCoordinates = coordinateBytes(allocation.coordinates)
            expectedCoordinates = coordinateBytes(original.source.coordinates)
            if (!point.contentEquals(expectedPoint) || !actualCoordinates.contentEquals(expectedCoordinates)) keyFailure()
        } finally { expectedPoint.fill(0); actualCoordinates.fill(0); expectedCoordinates.fill(0) }
        val expected = SelfOwnedNativeHistoryWireV2.envelopeAad(allocation)
        try { if (!expected.contentEquals(aad)) keyFailure() } finally { expected.fill(0) }
        if (nonce.size != 12 || ciphertext.size !in 17..SelfOwnedNativeHistoryWireV2.MAX_ANCHOR_BYTES + 16) keyFailure()
        guard()
    }

    private fun coordinateBytes(value: SelfOwnedAllocationCoordinatesV1): ByteArray {
        val writer = SelfOwnedWireWriterV1(LocalBranchInstallationWireV2.MAXIMUM_ALLOCATION_BYTES)
        return try { writer.coordinates(value); writer.finish() } finally { writer.clear() }
    }

    override fun toString(): String = "DesktopOriginalSigningV2([REDACTED])"

    private companion object { const val FRESH_POSSESSION = "native-target-fresh-possession/v2" }
}

/** Original V2 storage (AES-256-GCM) and pepper (HMAC-SHA256) keys over [DesktopKeyCustody]. */
internal class DesktopOriginalDataKeysV2(
    environment: SelfOwnedOriginalEnvironment,
    journal: AndroidSelfOwnedInstallationJournal,
    work: AndroidOwnedInstallationWork,
    custody: DesktopKeyCustody,
    security: SelfOwnedNativeSecurityV1,
) : DesktopOriginalKeyLifecycleV2(environment, journal, work, custody, security), SelfOwnedOriginalDataKeys {

    override fun prepareOriginalDataKey(role: SelfOwnedTargetKeyRoleV1) {
        if (role == SelfOwnedTargetKeyRoleV1.TARGET_SIGNING) keyFailure()
        if (guard().key(role).phase == SelfOwnedKeyIntentPhaseV1.COMPLETE) { checked(role); return }
        val original = startOrAdopt(role)
        val proof = createProof(original, role)
        try {
            verifyProof(original, role, proof)
            complete(original, role, proof)
        } finally { proof.fill(0) }
        checked(role)
    }

    override fun assertOriginalDataKeys() { checked(SelfOwnedTargetKeyRoleV1.STORAGE); checked(SelfOwnedTargetKeyRoleV1.PEPPER); guard() }
    override fun assertOriginalPepperKey() { checked(SelfOwnedTargetKeyRoleV1.PEPPER); guard() }
    override fun requireStorageKey() = checked(SelfOwnedTargetKeyRoleV1.STORAGE)
    override fun requirePepperKey() = checked(SelfOwnedTargetKeyRoleV1.PEPPER)

    private class CachedStorageProof(
        val original: SelfOwnedNativeIntentV2,
        val alias: String,
        val binding: ByteArray,
        val nonce: ByteArray,
        val ciphertext: ByteArray,
        val expectedHash: ByteArray,
    )

    private class CachedPepperProof(
        val original: SelfOwnedNativeIntentV2,
        val alias: String,
        val binding: ByteArray,
        val expectedProof: ByteArray,
    )

    @Volatile private var cachedStorageProof: CachedStorageProof? = null
    @Volatile private var cachedPepperProof: CachedPepperProof? = null

    private fun storageProof(original: SelfOwnedNativeIntentV2): CachedStorageProof {
        val existing = cachedStorageProof
        if (existing != null && existing.original === original) return existing
        val intent = original.key(SelfOwnedTargetKeyRoleV1.STORAGE)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE || intent.security != security) keyFailure()
        val proof = intent.proof.copyBytes()
        if (proof.size != 61 || proof[0].toInt() != 1) { proof.fill(0); keyFailure() }
        val binding = SelfOwnedNativeInstallationWireV2.keyBinding(original, SelfOwnedTargetKeyRoleV1.STORAGE)
        val expectedHash = JvmP256Primitives.hash(binding)
        val nonce = proof.copyOfRange(1, 13)
        val ciphertext = proof.copyOfRange(13, 61)
        proof.fill(0)
        return CachedStorageProof(original, alias(original, SelfOwnedTargetKeyRoleV1.STORAGE), binding, nonce, ciphertext, expectedHash)
            .also { cachedStorageProof = it }
    }

    private fun pepperProof(original: SelfOwnedNativeIntentV2): CachedPepperProof {
        val existing = cachedPepperProof
        if (existing != null && existing.original === original) return existing
        val intent = original.key(SelfOwnedTargetKeyRoleV1.PEPPER)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE || intent.security != security) keyFailure()
        val binding = SelfOwnedNativeInstallationWireV2.keyBinding(original, SelfOwnedTargetKeyRoleV1.PEPPER)
        val expectedProof = intent.proof.copyBytes()
        return CachedPepperProof(original, alias(original, SelfOwnedTargetKeyRoleV1.PEPPER), binding, expectedProof)
            .also { cachedPepperProof = it }
    }

    override fun sealStorage(aad: ByteArray, plaintext: ByteArray, contractFailure: SelfOwnedInstallationFailureV1): AndroidSelfOwnedCiphertext {
        val original = guard()
        val sp = storageProof(original)
        val (nonce, ciphertext) = custody.sealAesVerified(
            sp.alias, sp.binding, sp.nonce, sp.ciphertext, sp.expectedHash, aad, plaintext,
        )
        if (guard() !== original) {
            nonce.fill(0); ciphertext.fill(0); keyFailure()
        }
        if (nonce.size != ProtectedLocalStorageFormat.NONCE_BYTES || ciphertext.size != plaintext.size + ProtectedLocalStorageFormat.TAG_BYTES) {
            nonce.fill(0); ciphertext.fill(0); selfOwnedFail(contractFailure)
        }
        return AndroidSelfOwnedCiphertext(nonce, ciphertext)
    }

    override fun sealStorageBatch(
        items: List<Pair<ByteArray, ByteArray>>,
        contractFailure: SelfOwnedInstallationFailureV1,
    ): List<AndroidSelfOwnedCiphertext> {
        val original = guard()
        val sp = storageProof(original)
        val sealed = custody.sealAesBatchVerified(
            sp.alias, sp.binding, sp.nonce, sp.ciphertext, sp.expectedHash, items,
        )
        val output = ArrayList<AndroidSelfOwnedCiphertext>(sealed.size)
        try {
            if (guard() !== original || sealed.size != items.size) keyFailure()
            for (index in items.indices) {
                val (nonce, ciphertext) = sealed[index]
                val plaintextSize = items[index].second.size
                if (nonce.size != ProtectedLocalStorageFormat.NONCE_BYTES ||
                    ciphertext.size != plaintextSize + ProtectedLocalStorageFormat.TAG_BYTES) {
                    selfOwnedFail(contractFailure)
                }
                output += AndroidSelfOwnedCiphertext(nonce, ciphertext)
            }
            return output
        } catch (failure: Throwable) {
            sealed.forEach { (nonce, ciphertext) -> nonce.fill(0); ciphertext.fill(0) }
            output.forEach { it.clear() }
            throw failure
        }
    }

    override fun openStorage(aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray {
        val original = guard()
        val sp = storageProof(original)
        val plaintext = custody.openAesVerified(
            sp.alias, sp.binding, sp.nonce, sp.ciphertext, sp.expectedHash, aad, nonce, ciphertext,
        )
        if (guard() !== original) { plaintext.fill(0); keyFailure() }
        return plaintext
    }

    override fun openStorageBatch(items: List<Triple<ByteArray, ByteArray, ByteArray>>): List<ByteArray> {
        val original = guard()
        val sp = storageProof(original)
        val plaintexts = custody.openAesBatchVerified(
            sp.alias, sp.binding, sp.nonce, sp.ciphertext, sp.expectedHash, items,
        )
        if (guard() !== original) {
            plaintexts.forEach { it.fill(0) }
            keyFailure()
        }
        return plaintexts
    }

    override fun pepperTag(message: ByteArray): ByteArray {
        val original = guard()
        val pp = pepperProof(original)
        val tag = custody.hmacVerified(pp.alias, pp.binding, pp.expectedProof, message)
        if (guard() !== original) { tag.fill(0); keyFailure() }
        return tag
    }

    override fun keyConfiguration(): SelfOwnedDataKeyConfiguration {
        val coordinates = guard().source.coordinates
        return SelfOwnedDataKeyConfiguration(coordinates.installationId, coordinates.scope,
            ProtectedStorageKeyReference(coordinates.storageKeyId), ProtectedPepperReference(coordinates.pepperKeyId))
    }

    override fun sealJournal(aad: ByteArray, plaintext: ByteArray): AndroidSelfOwnedCiphertext {
        requireJournalAad(aad)
        if (plaintext.size !in 1..SelfOwnedNativeIdentityProfileV2.MAXIMUM_STATE_PLAINTEXT_BYTES) keyFailure()
        return sealStorage(aad, plaintext, SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
    }

    override fun openJournal(aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray {
        requireJournalAad(aad)
        if (nonce.size != 12 || ciphertext.size !in 17..SelfOwnedNativeIdentityProfileV2.MAXIMUM_STATE_PLAINTEXT_BYTES + 16) keyFailure()
        val original = guard()
        val sp = storageProof(original)
        val plaintext = try {
            custody.openAesVerified(sp.alias, sp.binding, sp.nonce, sp.ciphertext, sp.expectedHash, aad, nonce, ciphertext)
        } catch (failure: SelfOwnedFailureV1) { throw failure } catch (_: Exception) { keyFailure() }
        try {
            if (plaintext.size + 16 != ciphertext.size) keyFailure()
            if (guard() !== original) keyFailure()
            return plaintext
        } catch (failure: Throwable) { plaintext.fill(0); throw failure }
    }

    private fun requireJournalAad(supplied: ByteArray) {
        val expected = SelfOwnedNativeInstallationWireV2.stateAad(guard())
        try { if (!expected.contentEquals(supplied)) keyFailure() } finally { expected.fill(0) }
        guard()
    }

    private fun checked(role: SelfOwnedTargetKeyRoleV1) {
        val original = guard(); val intent = original.key(role)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE || intent.security != security) keyFailure()
        val proof = intent.proof.copyBytes()
        try { verifyProof(original, role, proof) } finally { proof.fill(0) }
        if (guard() !== original) keyFailure()
    }

    /** STORAGE: 0x01 || nonce(12) || AES-GCM(hash(binding), aad = binding); PEPPER: HMAC(binding). */
    private fun createProof(original: SelfOwnedNativeIntentV2, role: SelfOwnedTargetKeyRoleV1): ByteArray {
        val binding = SelfOwnedNativeInstallationWireV2.keyBinding(original, role)
        try {
            return when (role) {
                SelfOwnedTargetKeyRoleV1.STORAGE -> {
                    val expected = JvmP256Primitives.hash(binding)
                    val (nonce, encrypted) = try { custody.sealAes(alias(original, role), binding, expected) } finally { expected.fill(0) }
                    try {
                        if (nonce.size != 12 || encrypted.size != 48) keyFailure()
                        byteArrayOf(1) + nonce + encrypted
                    } finally { nonce.fill(0); encrypted.fill(0) }
                }
                SelfOwnedTargetKeyRoleV1.PEPPER -> custody.hmac(alias(original, role), binding).also { if (it.size != 32) keyFailure() }
                SelfOwnedTargetKeyRoleV1.TARGET_SIGNING -> keyFailure()
            }
        } finally { binding.fill(0) }
    }

    private fun verifyProof(original: SelfOwnedNativeIntentV2, role: SelfOwnedTargetKeyRoleV1, proof: ByteArray) {
        val binding = SelfOwnedNativeInstallationWireV2.keyBinding(original, role)
        try {
            when (role) {
                SelfOwnedTargetKeyRoleV1.STORAGE -> {
                    if (proof.size != 61 || proof[0].toInt() != 1) keyFailure()
                    val nonce = proof.copyOfRange(1, 13)
                    val ciphertext = proof.copyOfRange(13, 61)
                    val expected = JvmP256Primitives.hash(binding)
                    try {
                        val actual = try { custody.openAes(alias(original, role), binding, nonce, ciphertext) }
                        catch (failure: SelfOwnedFailureV1) { throw failure }
                        catch (_: Exception) { keyFailure() }
                        try { if (!JvmP256Primitives.same(expected, actual)) keyFailure() } finally { actual.fill(0) }
                    } finally {
                        nonce.fill(0); ciphertext.fill(0); expected.fill(0)
                    }
                }
                SelfOwnedTargetKeyRoleV1.PEPPER -> {
                    val actual = custody.hmac(alias(original, role), binding)
                    try { if (!JvmP256Primitives.same(proof, actual)) keyFailure() } finally { actual.fill(0) }
                }
                SelfOwnedTargetKeyRoleV1.TARGET_SIGNING -> keyFailure()
            }
        } finally { binding.fill(0) }
    }

    override fun clearTransientSessionMaterial() {
        cachedStorageProof?.let { sp ->
            cachedStorageProof = null
            sp.binding.fill(0)
            sp.nonce.fill(0)
            sp.ciphertext.fill(0)
            sp.expectedHash.fill(0)
        }
        cachedPepperProof?.let { pp ->
            cachedPepperProof = null
            pp.binding.fill(0)
            pp.expectedProof.fill(0)
        }
        custody.clearTransientSessionMaterial()
    }

    override fun toString(): String = "DesktopOriginalDataKeysV2([REDACTED])"
}

private fun <T> desktopKnownData(result: SelfOwnedInstalledIdentityResultV2<T>): T = when (result) {
    is SelfOwnedInstalledIdentityResultV2.Data -> result.value
    is SelfOwnedInstalledIdentityResultV2.Refused -> selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
}

package com.ukkera.pos.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.concurrent.atomic.AtomicLong

/** Original P2 signing identity. Only fixed native-binding/journal purposes, never arbitrary signing. */
internal class AndroidSelfOwnedInstallationSigning(
    private val environment: AndroidSelfOwnedEnvironment,
    private val journal: AndroidSelfOwnedInstallationJournal,
    private val work: AndroidOwnedInstallationWork,
): SelfOwnedOriginalSigning {
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null, null) }

    // Pure verification of immutable document bytes only. Never a currentness,
    // origin, private-key possession, native metadata or journal-state cache.
    @Volatile private var verifiedOriginalSource: SelfOwnedNativeSourceV1? = null

    // Pure signature/encoding verification of one immutable binding tuple. No
    // decrypted journal state, native key, lifetime, currentness or permission is cached.
    @Volatile private var verifiedOriginalBinding: VerifiedOriginalBinding? = null
    private class VerifiedOriginalBinding(
        val original: SelfOwnedNativeIntentV1,
        val point: SelfOwnedOctetsV1,
        val body: SelfOwnedOctetsV1,
        val signature: SelfOwnedOctetsV1,
    )
    private class VerifiedJournalObservation(
        val original: SelfOwnedNativeIntentV1,
        val aadDigest: PayloadDigest,
        val envelopeDigest: PayloadDigest,
        val state: SelfOwnedNativeJournalStateV1,
    )
    private class VerifiedSigningKey(
        val original: SelfOwnedNativeIntentV1,
        val key: PrivateKey,
        val security: SelfOwnedNativeSecurityV1,
        val point: SelfOwnedOctetsV1,
    )
    private val cacheGate = Any()
    private val clearGeneration = AtomicLong(0L)
    @Volatile private var verifiedJournalObservation: VerifiedJournalObservation? = null
    @Volatile private var verifiedSigningKey: VerifiedSigningKey? = null

    override fun clearVerifiedObservations() {
        synchronized(cacheGate) {
            clearGeneration.incrementAndGet()
            verifiedOriginalSource = null
            verifiedJournalObservation = null
            verifiedOriginalBinding = null
            verifiedSigningKey = null
        }
    }

    fun clearTransientSessionMaterial() = clearVerifiedObservations()

    /** Missing native intent cannot adopt any orphan target/storage/pepper alias as a new key. */
    override fun assertAliasNamespace() = environment.withCurrentBracket {
        work.requireActive()
        val original = journal.intentOrNull()
        val allowed = if (original == null) emptySet() else original.keys
            .filter { it.phase != SelfOwnedKeyIntentPhaseV1.NOT_STARTED }.map { aliasFor(original, it.role) }.toSet()
        val seen = mutableSetOf<String>(); val aliases = store.aliases(); var count = 0
        while (aliases.hasMoreElements()) {
            if (++count > 65_536) keyFailure()
            val value = aliases.nextElement()
            if (value.startsWith(environment.profile.p2SigningPrefix) || value.startsWith(environment.profile.p2DataPrefix)) {
                if (value !in allowed || !seen.add(value) || seen.size > 3) keyFailure()
            }
        }
        if (original != null) for (key in original.keys.filter { it.phase == SelfOwnedKeyIntentPhaseV1.COMPLETE }) {
            if (aliasFor(original, key.role) !in seen) keyFailure()
        }
        work.requireActive()
    }

    override fun prepareOriginalSigningKey() {
        environment.requireCurrentUncached()
        clearVerifiedObservations()
        assertAliasNamespace()
        var original = journal.intent(); var intent = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING)
        requireNativeSelfOwnedProtection(original.source.preparationBody.protection)
        if (intent.phase == SelfOwnedKeyIntentPhaseV1.COMPLETE) { checkedKey(allowCache = false); return }
        if (intent.phase == SelfOwnedKeyIntentPhaseV1.STARTED && environment.bootCount <= requireNotNull(intent.startedBoot)) keyFailure()
        val present = store.containsAlias(aliasFor(original, SelfOwnedTargetKeyRoleV1.TARGET_SIGNING))
        if (intent.phase == SelfOwnedKeyIntentPhaseV1.NOT_STARTED && present) keyFailure()
        if (!present) {
            val started = intent.copy(phase = SelfOwnedKeyIntentPhaseV1.STARTED, startedBoot = environment.bootCount,
                security = null, proof = SelfOwnedOctetsV1(ByteArray(0)))
            journal.retainIntent(original.replaceKey(started))
            original = journal.intent(); intent = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING)
            guard()
            if (store.containsAlias(aliasFor(original, SelfOwnedTargetKeyRoleV1.TARGET_SIGNING))) keyFailure()
            try { generate(original) } catch (_: Exception) { keyFailure() }
        }
        val key = load(original); val security = inspect(original, key)
        val point = nativePoint(original)
        try {
            prove(original, key, point)
            guard()
            val after = load(original)
            if (inspect(original, after) != security) keyFailure()
            prove(original, after, point)
            journal.retainIntent(original.replaceKey(intent.copy(phase = SelfOwnedKeyIntentPhaseV1.COMPLETE,
                security = security, proof = SelfOwnedOctetsV1(point))))
        } finally { point.fill(0) }
        checkedKey(allowCache = false)
    }

    override fun assertOriginalSigningKey() { checkedKey(allowCache = false); guard() }

    override fun originalPoint(): ByteArray {
        checkedKey()
        val point = journal.intent().key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).proof.copyBytes()
        try { checkedKey(); return point } catch (failure: Throwable) { point.fill(0); throw failure }
    }

    /** Crypto consistency alone is NOT imported-root origin; actual P1/journal origin is separate. */
    override fun verifyOriginalSource() {
        // intent() still performs the real namespace check on every invocation.
        val genBefore = clearGeneration.get()
        val source = journal.intent().source
        if (!source.preparationBody.target.same(environment.target)) keyFailure()
        if (verifiedOriginalSource !== source) {
            // SelfOwnedNativeSourceV1 and its signed documents own immutable copies.
            // A different parsed source (even equal bytes) must verify independently;
            // neither a digest nor caller-supplied equality can hit this cache.
            val rootPoint = source.rootBody.rootPublicKey.copyBytes()
            val issuerPoint = source.delegationBody.issuerPublicKey.copyBytes()
            try {
                if (!AndroidP256Primitives.verifyDocument(source.root, rootPoint) ||
                    !AndroidP256Primitives.verifyDocument(source.delegation, rootPoint) ||
                    !AndroidP256Primitives.verifyDocument(source.preparation, issuerPoint) ||
                    source.delegationBody.rootDocumentDigest != AndroidP256Primitives.documentDigest(source.root) ||
                    source.preparationBody.rootDocumentDigest != AndroidP256Primitives.documentDigest(source.root) ||
                    source.preparationBody.delegationDigest != AndroidP256Primitives.documentDigest(source.delegation)) keyFailure()
            } finally { rootPoint.fill(0); issuerPoint.fill(0) }
        }
        // Current installed identity, the original native journal/namespace and
        // admitted-work deadline are still observed on the cached path. Fresh
        // signing/storage/pepper possession is enforced by the unchanged callers.
        guard()
        synchronized(cacheGate) {
            if (clearGeneration.get() == genBefore) {
                verifiedOriginalSource = source // Publish only after every check returned.
            }
        }
    }

    override fun createOriginalBinding(): SelfOwnedNativeBindingV1 {
        val body = SelfOwnedNativeInstallationWireV1.encodeBindingBody(expectedBindingBody())
        val message = try { SelfOwnedNativeInstallationWireV1.bindingSigningMessage(body) }
        catch (failure: Throwable) { body.fill(0); throw failure }
        try {
            val signature = AndroidP256Primitives.sign(checkedKey(), message)
            try {
                checkedKey()
                return SelfOwnedNativeBindingV1(body, signature).also { validateOriginalBinding(it) }
            } finally { signature.fill(0) }
        } finally { body.fill(0); message.fill(0) }
    }

    /** Android verifies only its own V1 binding; any other binding is a key-state failure. */
    override fun validateOriginalBinding(binding: SelfOwnedNativeOriginalBinding) =
        validateOriginalBindingV1(binding as? SelfOwnedNativeBindingV1 ?: keyFailure())

    private fun validateOriginalBindingV1(binding: SelfOwnedNativeBindingV1) {
        val expected = SelfOwnedNativeInstallationWireV1.encodeBindingBody(expectedBindingBody())
        val actual = binding.body(); val signature = binding.signature()
        val point = originalPoint()
        try {
            if (!expected.contentEquals(actual)) keyFailure()
            val message = SelfOwnedNativeInstallationWireV1.bindingSigningMessage(actual)
            try { if (!AndroidP256Primitives.verify(point, message, signature)) keyFailure() }
            finally { message.fill(0) }
            checkedKey(); guard()
        } finally { expected.fill(0); actual.fill(0); signature.fill(0); point.fill(0) }
    }

    override fun signJournalEnvelope(aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray {
        requireJournalFrame(aad, nonce, ciphertext)
        val message = SelfOwnedNativeInstallationWireV1.stateSignature(aad, nonce, ciphertext)
        val signature = try { AndroidP256Primitives.sign(checkedKey(), message) } finally { message.fill(0) }
        try { guard(); return signature } catch (failure: Throwable) { signature.fill(0); throw failure }
    }

    override fun signInterBranchTransferCommit(message: ByteArray): ByteArray {
        requireInterBranchCommitSigningMessage(message)
        val signature = AndroidP256Primitives.sign(checkedKey(), message)
        return try { guard(); signature } catch (failure: Throwable) { signature.fill(0); throw failure }
    }

    /**
     * One fixed, non-suspending authenticated journal read. Standalone binding/point helpers
     * prove native possession themselves; composing those helpers used to repeat that proof
     * while verifying the SAME envelope and binding. Here a fresh native proof brackets the
     * whole verification instead. No proof object, plaintext buffer or key handle escapes.
     * The storage decrypt still performs its own native key checks before and after use.
     */
    override fun openOriginalJournalState(aad: ByteArray, envelope: SelfOwnedOriginalJournalEnvelope,
        material: SelfOwnedOriginalDataKeys): SelfOwnedOriginalJournalState = SelfOwnedOriginalJournalState.V1(
        openOriginalJournalStateV1(aad, (envelope as? SelfOwnedOriginalJournalEnvelope.V1)?.value ?: keyFailure(), material))

    private fun openOriginalJournalStateV1(aad: ByteArray, envelope: SelfOwnedRegistryEnvelopeV1,
        material: SelfOwnedOriginalDataKeys): SelfOwnedNativeJournalStateV1 {
        requireJournalFrame(aad, envelope.nonce, envelope.ciphertext)
        val original = journal.intent()
        val aadDigest = sha256(aad)
        val envelopeDigest = journalEnvelopeDigest(envelope.nonce, envelope.ciphertext, envelope.signature)
        val cached = verifiedJournalObservation
        if (cached != null && cached.original === original && cached.aadDigest == aadDigest &&
            cached.envelopeDigest == envelopeDigest) {
            // Exact immutable journal envelope already authenticated with full live AndroidKeyStore
            // private-key possession in this active lifetime; re-check active environment/work (#901).
            environment.requireCurrent()
            if (journal.intent() !== original) keyFailure()
            guard()
            return cached.state
        }
        val genBefore = clearGeneration.get()
        checkedKey() // Actual original private-key possession and native metadata, before read.
        material.assertOriginalPepperKey()
        val point = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).proof.copyBytes()
        try {
            val message = SelfOwnedNativeInstallationWireV1.stateSignature(aad, envelope.nonce, envelope.ciphertext)
            try { if (!AndroidP256Primitives.verify(point, message, envelope.signature)) keyFailure() }
            finally { message.fill(0) }
            val plaintext = material.openJournal(aad, envelope.nonce, envelope.ciphertext)
            try {
                val state = SelfOwnedNativeInstallationWireV1.decodeState(plaintext)
                val canonical = SelfOwnedNativeInstallationWireV1.encodeState(state)
                try { if (!canonical.contentEquals(plaintext)) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) }
                finally { canonical.fill(0) }
                // This point belongs to the native key proved above, not a wire-supplied key.
                // Exact immutable bytes may reuse their pure signature/encoding verification;
                // the original source, current namespace and every native key are still checked.
                val verifiedBinding = verifyOriginalBindingData(original, point, state.originalBinding)
                // No caller, suspension or mutable observation can carry this proof forward.
                // Re-check active native custody after ALL verification before releasing DATA
                // (TARGET_SIGNING, PEPPER, and STORAGE keys were each freshly proved in TEE above).
                if (journal.intent() !== original) keyFailure()
                guard()
                synchronized(cacheGate) {
                    if (clearGeneration.get() == genBefore) {
                        verifiedOriginalBinding = verifiedBinding // Publish only after the fresh native checks.
                        verifiedJournalObservation = VerifiedJournalObservation(original, aadDigest, envelopeDigest, state)
                    }
                }
                return state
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

    /** Actual original allocation, not hashes supplied by a caller or imported signature chain. */
    override fun originalHistoryAllocation(binding: SelfOwnedNativeOriginalBinding,
        initial: AndroidOriginalCompanionInitialization?): OriginalAllocationCommitmentV2 {
        requireHistoryAcquisition(initial)
        val genBefore = clearGeneration.get()
        val nativeBinding = binding as? SelfOwnedNativeBindingV1 ?: keyFailure()
        val original = guard()
        checkedKey(original)
        val source = original.source
        val point = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).proof.copyBytes()
        var encoded = ByteArray(0)
        return try {
            val verifiedBinding = verifyOriginalBindingData(original, point, nativeBinding)
            encoded = binding.copyWireBytes()
            val allocation = OriginalAllocationCommitmentV2(source.preparationBody.coordinates, sha256(encoded),
                PayloadDigest(AndroidP256Primitives.documentDigest(source.root)),
                PayloadDigest(AndroidP256Primitives.documentDigest(source.delegation)),
                PayloadDigest(AndroidP256Primitives.documentDigest(source.preparation)), point)
            checkedKey(original)
            if (guard() !== original) keyFailure()
            synchronized(cacheGate) {
                if (clearGeneration.get() == genBefore) {
                    verifiedOriginalBinding = verifiedBinding
                }
            }
            allocation
        } finally { point.fill(0); encoded.fill(0) }
    }

    /** V2 history is a distinct closed original-target domain. N-only methods are untouched. */
    override fun signHistoryEnvelope(allocation: OriginalAllocationCommitmentV2, aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray,
        initial: AndroidOriginalCompanionInitialization?): ByteArray {
        requireHistoryAcquisition(initial)
        val original = guard()
        requireHistoryFrame(original, allocation, aad, nonce, ciphertext)
        // Load + inspect + verify hardware public point, then sign the actual envelope directly
        // and verify against the retained proof point — proves live private-key possession in
        // 1 TEE/StrongBox sign instead of 2-3 (#901).
        val (signingKey, point) = loadVerifiedSigningKey(original)
        val message = SelfOwnedNativeHistoryWireV2.envelopeSignatureMessage(aad, nonce, ciphertext)
        val signature = try {
            AndroidP256Primitives.sign(signingKey, message)
        } catch (failure: Throwable) {
            point.fill(0)
            message.fill(0)
            throw failure
        }
        return try {
            if (!AndroidP256Primitives.verify(point, message, signature) || guard() !== original) keyFailure()
            signature
        } catch (failure: Throwable) {
            signature.fill(0)
            throw failure
        } finally {
            point.fill(0)
            message.fill(0)
        }
    }
    override fun readHistoryEnvelope(
        binding: SelfOwnedNativeOriginalBinding,
        initial: AndroidOriginalCompanionInitialization?,
        ordinaryTransition: Boolean,
        captureEncodedDigest: Boolean,
        possessionBracketed: Boolean,
        readOriginalBytes: () -> ByteArray,
    ): OriginalHistoryEnvelopeRead {
        if (initial != null || !possessionBracketed) {
            return super<SelfOwnedOriginalSigning>.readHistoryEnvelope(
                binding, initial, ordinaryTransition, captureEncodedDigest, possessionBracketed, readOriginalBytes,
            )
        }
        requireHistoryAcquisition(null)
        val genBefore = clearGeneration.get()
        val nativeBinding = binding as? SelfOwnedNativeBindingV1 ?: keyFailure()
        val original = guard()
        val source = original.source
        val point = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).proof.copyBytes()
        var encodedBinding = ByteArray(0)
        return try {
            val verifiedBinding = verifyOriginalBindingData(original, point, nativeBinding)
            encodedBinding = binding.copyWireBytes()
            val allocation = OriginalAllocationCommitmentV2(
                source.preparationBody.coordinates, sha256(encodedBinding),
                PayloadDigest(AndroidP256Primitives.documentDigest(source.root)),
                PayloadDigest(AndroidP256Primitives.documentDigest(source.delegation)),
                PayloadDigest(AndroidP256Primitives.documentDigest(source.preparation)), point.copyOf(),
            )
            synchronized(cacheGate) {
                if (clearGeneration.get() == genBefore) {
                    verifiedOriginalBinding = verifiedBinding
                }
            }
            readOriginalHistoryEnvelope(allocation, captureEncodedDigest, readOriginalBytes) { aad, envelope ->
                requireHistoryFrame(original, allocation, aad, envelope.nonce, envelope.ciphertext)
                val message = SelfOwnedNativeHistoryWireV2.envelopeSignatureMessage(aad, envelope.nonce, envelope.ciphertext)
                try {
                    if (!AndroidP256Primitives.verify(point, message, envelope.signature)) keyFailure()
                } finally { message.fill(0) }
                if (guard() !== original) keyFailure()
            }
        } finally {
            point.fill(0)
            encodedBinding.fill(0)
        }
    }

    override fun verifyHistoryEnvelope(allocation: OriginalAllocationCommitmentV2, aad: ByteArray, envelope: NativeHistoryEnvelopeV2,
        initial: AndroidOriginalCompanionInitialization?) {
        requireHistoryAcquisition(initial)
        val original = guard()
        checkedKey(original)
        requireHistoryFrame(original, allocation, aad, envelope.nonce, envelope.ciphertext)
        val point = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).proof.copyBytes()
        var message = ByteArray(0)
        try {
            message = SelfOwnedNativeHistoryWireV2.envelopeSignatureMessage(aad,envelope.nonce,envelope.ciphertext)
            if (!AndroidP256Primitives.verify(point,message,envelope.signature)) keyFailure()
        } finally { point.fill(0); message.fill(0) }
        if (guard() !== original) keyFailure()
    }
    private fun requireHistoryAcquisition(initial: AndroidOriginalCompanionInitialization?) {
        if(initial==null) environment.requireExistingOriginalObservation()
        else { initial.requireSigning(this); environment.requireCurrent() }
    }
    // Only used within one synchronous signing or verification call. Both callers
    // freshly prove this exact intent's key before the comparison and before returning.
    private fun requireHistoryFrame(original: SelfOwnedNativeIntentV1, allocation: OriginalAllocationCommitmentV2,
        aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray) {
        val point = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).proof.copyBytes()
        var expectedPoint = ByteArray(0)
        var actualCoordinates = ByteArray(0); var expectedCoordinates = ByteArray(0)
        try {
            expectedPoint = allocation.copyTargetPublicKey()
            // Coordinates are an ordinary class: compare all twelve canonical fields, not object identity.
            actualCoordinates = historyCoordinateBytes(allocation.coordinates)
            expectedCoordinates = historyCoordinateBytes(original.source.preparationBody.coordinates)
            if (!point.contentEquals(expectedPoint) || !actualCoordinates.contentEquals(expectedCoordinates)) keyFailure()
        } finally { point.fill(0); expectedPoint.fill(0); actualCoordinates.fill(0); expectedCoordinates.fill(0) }
        val expected = SelfOwnedNativeHistoryWireV2.envelopeAad(allocation)
        try { if (!expected.contentEquals(aad)) keyFailure() } finally { expected.fill(0) }
        if (nonce.size != 12 || ciphertext.size !in 17..SelfOwnedNativeHistoryWireV2.MAX_ANCHOR_BYTES+16) keyFailure()
        if (guard() !== original) keyFailure()
    }

    private fun historyCoordinateBytes(value: SelfOwnedAllocationCoordinatesV1): ByteArray {
        val writer = SelfOwnedWireWriterV1(LocalBranchInstallationWireV2.MAXIMUM_ALLOCATION_BYTES)
        return try { writer.coordinates(value); writer.finish() } finally { writer.clear() }
    }

    override fun verifyOriginalHumanApproval(snapshot: LocalBranchInstallationSnapshotV2, attempt: LocalInstallationAttemptFactsV2,
        proof: LocalInstallationSignedApprovalV2) {
        environment.requireExistingOriginalObservation()
        val source = journal.intent().source
        val root = source.rootBody; val human = snapshot.definition.human
        if (human.rootId != root.rootId || human.rootKeyId != root.rootKeyId ||
            human.rootDocumentDigest.value != AndroidP256Primitives.documentDigest(source.root) ||
            snapshot.definition.allocation.p1DelegationDigest.value != AndroidP256Primitives.documentDigest(source.delegation) ||
            snapshot.definition.allocation.p1PreparationDigest.value != AndroidP256Primitives.documentDigest(source.preparation)) keyFailure()
        val nativeCoordinates = historyCoordinateBytes(source.preparationBody.coordinates)
        val definedCoordinates = historyCoordinateBytes(snapshot.definition.allocation.coordinates)
        try { if (!nativeCoordinates.contentEquals(definedCoordinates)) keyFailure() }
        finally { nativeCoordinates.fill(0); definedCoordinates.fill(0) }
        // This checks the precise head-reference signature, not a self-authenticating founding
        // reference. Actual issuance checks P1's root-signed founding record; receipt delivery
        // additionally requires the ORIGINAL company root's retained ACK over this full D7.
        val expected = LocalBranchInstallationWireV2.humanApprovalFrame(snapshot,attempt)
        val message = expected.copyWireBytes(); var actual = ByteArray(0)
        var signature = ByteArray(0); var point = ByteArray(0)
        try {
            actual = proof.frame.copyWireBytes(); signature = proof.copySignature()
            point = snapshot.definition.human.copyHeadInstallationPublicKey()
            if (!message.contentEquals(actual) || !AndroidP256Primitives.verify(point,message,signature)) keyFailure()
        } finally { message.fill(0); actual.fill(0); signature.fill(0); point.fill(0) }
        guard()
    }
    override fun verifyOriginalTargetApproval(snapshot: LocalBranchInstallationSnapshotV2, attempt: LocalInstallationAttemptFactsV2,
        human: LocalInstallationSignedApprovalV2, proof: LocalInstallationSignedApprovalV2) {
        verifyOriginalHumanApproval(snapshot,attempt,human)
        val point = originalPoint()
        try { requireTargetApprovalFrame(snapshot, attempt, human, proof, point) } finally { point.fill(0) }
        checkedKey(); guard()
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
            if (!original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).proof.same(point)) keyFailure()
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
        val expected = LocalBranchInstallationWireV2.targetApprovalFrame(snapshot,attempt,human)
        val message = expected.copyWireBytes(); var actual = ByteArray(0)
        var signature = ByteArray(0); var expectedPoint = ByteArray(0)
        try {
            actual = proof.frame.copyWireBytes(); signature = proof.copySignature()
            expectedPoint = snapshot.definition.allocation.copyTargetPublicKey()
            if (!point.contentEquals(expectedPoint) || !message.contentEquals(actual) ||
                !AndroidP256Primitives.verify(point,message,signature)) keyFailure()
        } finally { message.fill(0); actual.fill(0); signature.fill(0); expectedPoint.fill(0) }
    }
    override fun signOriginalTargetApproval(anchor: AndroidSelfOwnedHistoryAnchor, attempt: OriginalInstallationAttempt,
        human: LocalInstallationSignedApprovalV2): LocalInstallationSignedApprovalV2 {
        anchor.requireIssuerParticipant(work,environment)
        anchor.requireOriginalAttemptForIssuance(attempt)
        verifyOriginalHumanApproval(attempt.snapshot,attempt.facts,human)
        val frame = LocalBranchInstallationWireV2.targetApprovalFrame(attempt.snapshot,attempt.facts,human)
        val message = frame.copyWireBytes()
        val signature = try { AndroidP256Primitives.sign(checkedKey(),message) } finally { message.fill(0) }
        return try {
            // Late native signing completion cannot revive a fenced/retiring attempt.
            anchor.requireOriginalAttemptForIssuance(attempt)
            LocalBranchInstallationWireV2.signedApproval(frame,signature).also {
                verifyOriginalTargetApproval(attempt.snapshot,attempt.facts,human,it)
            }
        } finally { signature.fill(0) }
    }
    override fun verifyOriginalAcknowledgement(value: LocalInstallationSignedAcknowledgementV2) {
        environment.requireExistingOriginalObservation()
        val root = journal.intent().source.rootBody
        if (value.frame.rootKeyId != root.rootKeyId) keyFailure()
        val message = value.frame.copyWireBytes(); var signature = ByteArray(0); var point = ByteArray(0)
        try {
            signature = value.copySignature(); point = root.rootPublicKey.copyBytes()
            if (!AndroidP256Primitives.verify(point,message,signature)) keyFailure()
        } finally { message.fill(0); signature.fill(0); point.fill(0) }
        guard()
    }

    private fun requireJournalFrame(aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray) {
        val expected = SelfOwnedNativeInstallationWireV1.stateAad(journal.intent())
        try { if (!expected.contentEquals(aad)) keyFailure() } finally { expected.fill(0) }
        if (nonce.size != 12 || ciphertext.size !in 17..SelfOwnedNativeInstallationFormatV1.MAXIMUM_STATE_PLAINTEXT_BYTES + 16) keyFailure()
        guard()
    }

    private fun expectedBindingBody(): SelfOwnedNativeBindingBodyV1 {
        val original = journal.intent()
        requireOriginalBindingSource(original)
        val point = originalPoint()
        return try { bindingBody(original, point) } finally { point.fill(0) }
    }

    /** Only called inside synchronous reads bracketed by fresh native proofs. */
    private fun verifyOriginalBindingData(original: SelfOwnedNativeIntentV1, point: ByteArray,
        binding: SelfOwnedNativeBindingV1): VerifiedOriginalBinding {
        requireOriginalBindingSource(original) // Also runs on an exact-byte cache hit.
        val body = binding.body()
        val signature = binding.signature()
        try {
            val retained = verifiedOriginalBinding
            if (retained != null && retained.original === original && retained.point.same(point) &&
                retained.body.same(body) && retained.signature.same(signature)) return retained
            // Any changed original object, public point, body or signature must verify anew.
            // This compares the full canonical body, never a caller-supplied digest/key.
            val expected = SelfOwnedNativeInstallationWireV1.encodeBindingBody(bindingBody(original, point))
            try { if (!expected.contentEquals(body)) keyFailure() } finally { expected.fill(0) }
            val message = SelfOwnedNativeInstallationWireV1.bindingSigningMessage(body)
            try { if (!AndroidP256Primitives.verify(point, message, signature)) keyFailure() }
            finally { message.fill(0) }
            return VerifiedOriginalBinding(original, SelfOwnedOctetsV1(point), SelfOwnedOctetsV1(body),
                SelfOwnedOctetsV1(signature))
        } finally { body.fill(0); signature.fill(0) }
    }

    private fun requireOriginalBindingSource(original: SelfOwnedNativeIntentV1) {
        if (journal.intent() !== original || !original.complete() || !original.bindingStarted) keyFailure()
        verifyOriginalSource()
    }

    /** Pure binding construction inside a currently proved signing operation; never public. */
    private fun bindingBody(original: SelfOwnedNativeIntentV1, point: ByteArray): SelfOwnedNativeBindingBodyV1 {
        val encoded = SelfOwnedNativeInstallationWireV1.encodeIntent(original)
        val intentDigest = try { AndroidP256Primitives.hashHex(encoded) } finally { encoded.fill(0) }
        return SelfOwnedNativeBindingBodyV1(original.source.preparationBody.coordinates, original.source.preparationBody.target,
            AndroidP256Primitives.documentDigest(original.source.root), AndroidP256Primitives.documentDigest(original.source.delegation),
            AndroidP256Primitives.documentDigest(original.source.preparation), intentDigest, SelfOwnedOctetsV1(point),
            original.source.preparationBody.protection, requireNotNull(original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).security),
            requireNotNull(original.key(SelfOwnedTargetKeyRoleV1.STORAGE).security), requireNotNull(original.key(SelfOwnedTargetKeyRoleV1.PEPPER).security))
    }

    private fun loadVerifiedSigningKey(original: SelfOwnedNativeIntentV1, allowCache: Boolean = true): Pair<PrivateKey, ByteArray> {
        val intent = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE) keyFailure()
        if (allowCache) {
            val cached = verifiedSigningKey
            if (cached != null && cached.original === original && cached.security == intent.security) {
                work.requireActive()
                return cached.key to cached.point.copyBytes()
            }
        }
        val genBefore = clearGeneration.get()
        val key = load(original)
        val security = inspect(original, key)
        if (security != intent.security) keyFailure()
        val point = nativePoint(original)
        try {
            if (!intent.proof.same(point)) keyFailure()
            work.requireActive()
            if (allowCache) {
                synchronized(cacheGate) {
                    if (clearGeneration.get() == genBefore) {
                        verifiedSigningKey = VerifiedSigningKey(original, key, security, SelfOwnedOctetsV1(point))
                    }
                }
            }
            return key to point
        } catch (failure: Throwable) {
            point.fill(0)
            throw failure
        }
    }

    private fun checkedKey(expected: SelfOwnedNativeIntentV1? = null, allowCache: Boolean = true): PrivateKey {
        val original = guard()
        if (expected != null && original !== expected) keyFailure()
        val intent = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.COMPLETE) keyFailure()
        if (allowCache) {
            val cached = verifiedSigningKey
            if (cached != null && cached.original === original && cached.security == intent.security) {
                work.requireActive()
                return cached.key
            }
        }
        val genBefore = clearGeneration.get()
        val key = load(original)
        val security = inspect(original, key)
        if (security != intent.security) keyFailure()
        val point = nativePoint(original)
        try {
            if (!intent.proof.same(point)) keyFailure()
            prove(original, key, point)
            synchronized(cacheGate) {
                if (clearGeneration.get() == genBefore) {
                    verifiedSigningKey = VerifiedSigningKey(original, key, security, SelfOwnedOctetsV1(point))
                }
            }
        } finally { point.fill(0) }
        work.requireActive()
        return key
    }

    private fun load(original: SelfOwnedNativeIntentV1): PrivateKey {
        val alias = aliasFor(original, SelfOwnedTargetKeyRoleV1.TARGET_SIGNING)
        // Existing-only lookup itself refuses a missing/wrong-kind entry. A preceding
        // containsAlias result cannot prove possession or reserve this same native key.
        val key = store.getKey(alias, null) as? PrivateKey ?: keyFailure()
        if (key.algorithm != KeyProperties.KEY_ALGORITHM_EC) keyFailure()
        return key
    }

    private fun nativePoint(original: SelfOwnedNativeIntentV1): ByteArray {
        val public = store.getCertificate(aliasFor(original, SelfOwnedTargetKeyRoleV1.TARGET_SIGNING))?.publicKey as? ECPublicKey ?: keyFailure()
        return AndroidP256Primitives.point(public)
    }

    private fun inspect(original: SelfOwnedNativeIntentV1, key: PrivateKey): SelfOwnedNativeSecurityV1 {
        requireNativeSelfOwnedProtection(original.source.preparationBody.protection)
        val info = KeyFactory.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").getKeySpec(key, KeyInfo::class.java)
        if (info.keystoreAlias != aliasFor(original, SelfOwnedTargetKeyRoleV1.TARGET_SIGNING) || info.keySize != 256 ||
            info.purposes != (KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY) || info.origin != KeyProperties.ORIGIN_GENERATED ||
            info.digests.toSet() != setOf(KeyProperties.DIGEST_SHA256) || info.blockModes.isNotEmpty() || info.encryptionPaddings.isNotEmpty() ||
            info.signaturePaddings.isNotEmpty() || AndroidNativeKeyInfo.hasServiceRestrictions(info)) keyFailure()
        val observed = try { AndroidNativeKeyInfo.observe(info) } catch (_: Exception) { keyFailure() }
        if (!AndroidNativeKeyPolicy.permits(original.source.preparationBody.protection, observed)) keyFailure()
        return observed.selfOwnedSecurity().originalWitness(original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING).security)
    }

    private fun generate(original: SelfOwnedNativeIntentV1) {
        val intent = original.key(SelfOwnedTargetKeyRoleV1.TARGET_SIGNING)
        if (intent.phase != SelfOwnedKeyIntentPhaseV1.STARTED || intent.startedBoot != environment.bootCount) keyFailure()
        val builder = KeyGenParameterSpec.Builder(aliasFor(original, intent.role), KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setKeySize(256).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256)
        AndroidNativeKeyInfo.configureService(builder, original.source.preparationBody.protection)
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply { initialize(builder.build()) }.generateKeyPair()
    }

    private fun prove(original: SelfOwnedNativeIntentV1, key: PrivateKey, point: ByteArray) {
        val binding = SelfOwnedNativeInstallationWireV1.keyBinding(original, SelfOwnedTargetKeyRoleV1.TARGET_SIGNING)
        val nonce = AndroidP256Primitives.randomBytes(32)
        val message = try {
            selfOwnedEncode("native-target-fresh-possession/v1", SelfOwnedNativeInstallationFormatV1.MAXIMUM_CONTROL_FRAME_BYTES) {
                field(binding); field(nonce)
            }
        } finally { binding.fill(0); nonce.fill(0) }
        val signature = try { AndroidP256Primitives.sign(key, message) }
        catch (failure: Throwable) { message.fill(0); throw failure }
        try { if (!AndroidP256Primitives.verify(point, message, signature)) keyFailure() }
        finally { signature.fill(0); message.fill(0) }
    }

    private fun aliasFor(original: SelfOwnedNativeIntentV1, role: SelfOwnedTargetKeyRoleV1): String {
        val coordinates = original.source.preparationBody.coordinates
        return when (role) {
            SelfOwnedTargetKeyRoleV1.TARGET_SIGNING -> "${environment.profile.p2SigningPrefix}${coordinates.installationId.value}.target.${coordinates.targetSigningKeyId.value}"
            SelfOwnedTargetKeyRoleV1.STORAGE -> "${environment.profile.p2DataPrefix}${coordinates.installationId.value}/storage/${coordinates.storageKeyId.value}"
            SelfOwnedTargetKeyRoleV1.PEPPER -> "${environment.profile.p2DataPrefix}${coordinates.installationId.value}/pepper/${coordinates.pepperKeyId.value}"
        }
    }
    private fun guard(): SelfOwnedNativeIntentV1 {
        work.requireActive()
        // Return this observation only to the synchronous caller. No key use or
        // suspension intervenes; post-use guards still reobserve namespace/app custody.
        val original = journal.intent()
        work.requireActive()
        return original
    }
    private fun keyFailure(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)

}

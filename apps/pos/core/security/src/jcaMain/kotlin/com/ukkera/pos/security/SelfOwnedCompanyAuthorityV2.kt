package com.ukkera.pos.security

/**
 * Windows/macOS seven-key company custody: the four original provisioner roles plus the three head
 * roles (policy, installation, pepper) of the retained [LocalCompanyAuthorityBootstrapV2]. Private
 * keys NEVER export. Platform contract: [prepareCompanyKeys] progresses the head key intents through
 * [SelfOwnedProvisionerRegistryStoreV2.retainCompanyBootstrapV2] exactly as [prepareOriginalKeys]
 * progresses the original roles (STARTED retained before key creation, COMPLETE with the public
 * point/key proof after, ordered only by the verified [SelfOwnedBootChainV2]); and every head key
 * is bound to the retained key ID/alias of THIS namespace.
 */
internal interface SelfOwnedCompanyNativeKeysV2 : SelfOwnedProvisionerNativeKeysV2 {
    fun prepareCompanyKeys()
    fun assertAllCompanyKeys()
    /** Uncompressed P-256 point of the POLICY or INSTALLATION head key (PEPPER has none). */
    fun headPoint(role: LocalCompanyHeadKeyRoleV1): ByteArray
    /** Head enrollment body from the actual retained company bootstrap, root key and head points. */
    fun headEnrollmentBodyV2(): LocalCompanyHeadEnrollmentBodyV1
    /** Root key signature over exactly `encodeHeadEnrollmentBody(headEnrollmentBodyV2())`. */
    fun signFreshHeadEnrollmentV2(): LocalCompanyHeadEnrollmentV1
    /** Native head-pepper HMAC-SHA256 tag (32 bytes). */
    fun headTag(message: ByteArray): ByteArray
    /**
     * Original ROOT key P-256 signature (64-byte r||s) over exactly [message]. The platform MUST call
     * [SelfOwnedNativeCompanyLedgerWireV2.requireRootEndorsementMessage] before touching the key, so
     * only a shared client-verified root endorsement is ever signed. Custody without this capability
     * refuses (UNSUPPORTED_PLATFORM).
     */
    fun signRootEndorsement(message: ByteArray): ByteArray = selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    /**
     * Original ROOT key P-256 signature (64-byte r||s) over exactly one canonical
     * [LocalInterBranchRouteCodecV1.signingMessage] connecting two enrolled branches of this company.
     */
    fun signInterBranchRouteAuthorization(message: ByteArray): ByteArray =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    /**
     * INSTALLATION head key signature (64-byte r||s) over exactly one HUMAN original-installation
     * approval frame whose signer is this company's INSTALLATION key. The caller re-checks its
     * retained claim and head approval before and after; the platform verifies before returning.
     */
    fun signInstallationApproval(frame: LocalInstallationApprovalFrameV2): ByteArray =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    /** Original ROOT key signature over exactly one retained original-installation commit acknowledgement frame. */
    fun signInstallationAcknowledgement(frame: LocalInstallationCommitAcknowledgementV2): ByteArray =
        selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    /**
     * Original ROOT key signature (64-byte r||s) over exactly one canonical purchasing delegation
     * body ([LocalCompanyPolicyWireV1.encodeDelegationBody]) whose issuer is this root and whose
     * subject is this company's POLICY head key. The caller re-checks its retained SIGNING_INTENT
     * record and head approval before and after; the platform verifies before returning.
     */
    fun signCompanyPolicyDelegation(body: ByteArray): ByteArray = selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
    /**
     * POLICY head key signature (64-byte r||s) over exactly one canonical purchasing policy body
     * ([LocalCompanyPolicyWireV1.encodePolicyBody]) authored by this company's POLICY head key under
     * this root. Same caller/platform obligations as [signCompanyPolicyDelegation].
     */
    fun signCompanyPolicy(body: ByteArray): ByteArray = selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)
}

/**
 * Core-side authenticated codec of the desktop company container, mirroring the Android V1
 * company registry: issuer signature over `registrySignature(companyRegistryAad(bootstrap), nonce,
 * ciphertext)` verified BEFORE decryption with the V2 registry key; canonical plaintext; the
 * embedded original registry validated exactly as [SelfOwnedProvisionerRegistryV2]; the head
 * account names the bootstrap head; the enrollment is the actual keys' body signed by the root key
 * over the V2 body frame. Company purchasing-policy records follow the Android V1 rules (canonical
 * bodies, structural cross-check, immutable predecessor chain, ROOT delegation and POLICY head
 * signatures verified on every read); mandatory serial custody follows the shared monotonic
 * transition and actual issuer-origin rules; original-installation claims/admission follow V1 rules.
 */
internal object SelfOwnedCompanyAuthorityV2 {
    fun requireCompanyKeys(keys: SelfOwnedOriginalProvisionerKeys): SelfOwnedCompanyNativeKeysV2 =
        (keys as? SelfOwnedCompanyNativeKeysV2)?.takeIf { it.originalKeysFormat == SelfOwnedOriginalFormat.V2 }
            ?: selfOwnedFail(SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM)

    /**
     * [bootOrdinal] is the verified current boot ordinal when a credential workflow reads the state
     * (the head throttle boot may not exceed it); null only for the original-preparation read.
     */
    fun read(company: LocalCompanyAuthorityBootstrapV2, envelopeBytes: ByteArray, keys: SelfOwnedCompanyNativeKeysV2,
        bootOrdinal: Int?): LocalCompanyAuthorityStateV2 = keys.withOperationVerificationScope {
        known(company.complete() && company.original.enrollmentStarted)
        keys.assertAllCompanyKeys()
        val envelope = when (val decoded = SelfOwnedNativeProvisionerWireV2.decodeRegistryEnvelope(envelopeBytes)) {
            is SelfOwnedInstalledIdentityResultV2.Data -> decoded.value
            is SelfOwnedInstalledIdentityResultV2.Refused -> selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        val aad = SelfOwnedNativeProvisionerWireV2.companyRegistryAad(company)
        try {
            SelfOwnedProvisionerRegistryV2.requireIssuerSignature(keys, aad, envelope)
            val plaintext = keys.openRegistryV2(aad, envelope)
            try {
                val state = when (val decoded = SelfOwnedNativeProvisionerWireV2.decodeCompanyState(plaintext)) {
                    is SelfOwnedInstalledIdentityResultV2.Data -> decoded.value
                    is SelfOwnedInstalledIdentityResultV2.Refused -> selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
                }
                val canonical = SelfOwnedNativeProvisionerWireV2.encodeCompanyState(state)
                try { known(canonical.contentEquals(plaintext)) } finally { canonical.fill(0) }
                validate(company, state, keys, bootOrdinal)
                keys.assertAllCompanyKeys()
                state
            } finally { plaintext.fill(0) }
        } finally { aad.fill(0); envelope.clear() }
    }

    /** Validates [state] first, then seals and re-verifies the produced envelope signature. */
    fun seal(company: LocalCompanyAuthorityBootstrapV2, state: LocalCompanyAuthorityStateV2, keys: SelfOwnedCompanyNativeKeysV2,
        bootOrdinal: Int?): ByteArray = keys.withOperationVerificationScope {
        known(company.complete() && company.original.enrollmentStarted)
        // Every company writer, including credential/throttle updates, must leave the
        // permanent serial marker's already reserved completion bytes/revisions available.
        if (state.serialCustody != null) requireCapacity(state)
        validate(company, state, keys, bootOrdinal)
        val bytes = sealUnchecked(company, state, keys)
        val aad = SelfOwnedNativeProvisionerWireV2.companyRegistryAad(company)
        try {
            val envelope = when (val decoded = SelfOwnedNativeProvisionerWireV2.decodeRegistryEnvelope(bytes)) {
                is SelfOwnedInstalledIdentityResultV2.Data -> decoded.value
                is SelfOwnedInstalledIdentityResultV2.Refused -> selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            try { SelfOwnedProvisionerRegistryV2.requireIssuerSignature(keys, aad, envelope) } finally { envelope.clear() }
        } catch (failure: Throwable) { bytes.fill(0); throw failure } finally { aad.fill(0) }
        bytes
    }

    internal fun sealUnchecked(company: LocalCompanyAuthorityBootstrapV2, state: LocalCompanyAuthorityStateV2,
        keys: SelfOwnedCompanyNativeKeysV2): ByteArray {
        val aad = SelfOwnedNativeProvisionerWireV2.companyRegistryAad(company)
        val plaintext = try { SelfOwnedNativeProvisionerWireV2.encodeCompanyState(state) }
        catch (_: IllegalArgumentException) { aad.fill(0); selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED) }
        try {
            val envelope = keys.sealRegistryV2(aad, plaintext)
            return try { SelfOwnedNativeProvisionerWireV2.encodeRegistryEnvelope(envelope) } finally { envelope.clear() }
        } finally { aad.fill(0); plaintext.fill(0) }
    }

    fun validate(company: LocalCompanyAuthorityBootstrapV2, state: LocalCompanyAuthorityStateV2, keys: SelfOwnedCompanyNativeKeysV2,
        bootOrdinal: Int?) {
        SelfOwnedProvisionerRegistryV2.validate(company.original, state.original, keys)
        val head = state.head
        known(head.headAuthorityId == company.headAuthorityId && head.headEnrollmentId == company.headEnrollmentId &&
            head.name == company.headName && head.login == company.headLogin)
        bootOrdinal?.let { known(head.throttleBoot <= it && state.original.installers.all { account -> account.throttleBoot <= it }) }
        // The marker is bound to the actual original issuer; policy records and
        // original installation claims (one D7/request across every attempt) follow the Android V1 rules.
        state.serialCustody?.let { requireSerialCustodyOrigin(it, state, company, keys) }
        validatePolicies(company, state, keys)
        val first = state.installationClaims.firstOrNull()
        for (claim in state.installationClaims) known(first != null && claim.originalRequestId == first.originalRequestId &&
            claim.allocationDigest == first.allocationDigest && claim.definitionDigest == first.definitionDigest)
        val body = state.enrollment.body
        known(body.rootId == company.original.rootId && body.rootKeyId == company.original.key(SelfOwnedNativeKeyRoleV1.ROOT).keyId &&
            body.organizationId == company.original.organizationId && body.companyId == company.original.companyId &&
            body.foundingActionId == company.original.actionId && body.headAuthorityId == company.headAuthorityId &&
            body.headEnrollmentId == company.headEnrollmentId && body.headName == company.headName && body.headLogin == company.headLogin &&
            body.policyKeyId == company.key(LocalCompanyHeadKeyRoleV1.POLICY).keyId &&
            body.installationKeyId == company.key(LocalCompanyHeadKeyRoleV1.INSTALLATION).keyId)
        val expected = SelfOwnedNativeProvisionerWireV2.encodeHeadEnrollmentBody(keys.headEnrollmentBodyV2())
        val retained = SelfOwnedNativeProvisionerWireV2.encodeHeadEnrollmentBody(body)
        val rootPoint = keys.originalPoint(SelfOwnedNativeKeyRoleV1.ROOT)
        val policyPoint = keys.headPoint(LocalCompanyHeadKeyRoleV1.POLICY)
        val installationPoint = keys.headPoint(LocalCompanyHeadKeyRoleV1.INSTALLATION)
        val signature = state.enrollment.signature.copyBytes()
        try {
            known(expected.contentEquals(retained) && body.policyPoint.same(policyPoint) &&
                body.installationPoint.same(installationPoint) && JvmP256Primitives.verify(rootPoint, retained, signature))
        } finally { expected.fill(0); retained.fill(0); rootPoint.fill(0); policyPoint.fill(0); installationPoint.fill(0); signature.fill(0) }
    }

    /** Android V1 company transition rules restricted to the records a desktop workflow can write. */
    fun requireTransition(previous: LocalCompanyAuthorityStateV2?, next: LocalCompanyAuthorityStateV2) {
        SelfOwnedProvisionerRegistryV2.requireTransition(previous?.original, next.original)
        if (previous == null) {
            val head = next.head
            known(head.accountRevision == 0L && head.credentialRevision == 0L && head.enabled &&
                head.policyRevision == 0L && head.policyEnabled && head.installationRevision == 0L && head.installationEnabled &&
                head.failedAttempts == 0 && head.reservationId == null && next.policies.isEmpty() &&
                next.installationClaims.isEmpty() && next.installationAdmission == null && next.serialCustody == null)
            return
        }
        val before = SelfOwnedNativeProvisionerWireV2.encodeHeadEnrollment(previous.enrollment)
        val after = SelfOwnedNativeProvisionerWireV2.encodeHeadEnrollment(next.enrollment)
        try { known(before.contentEquals(after)) } finally { before.fill(0); after.fill(0) }
        val a = previous.head; val b = next.head
        known(a.headAuthorityId == b.headAuthorityId && a.headEnrollmentId == b.headEnrollmentId && a.name == b.name &&
            a.login == b.login && a.credentialRevision == b.credentialRevision && a.salt == b.salt && a.verifier == b.verifier)
        known((a.enabled || !b.enabled) && (a.policyEnabled || !b.policyEnabled) && (a.installationEnabled || !b.installationEnabled))
        known(b.accountRevision == a.accountRevision + (if (a.enabled != b.enabled) 1L else 0L))
        known(b.policyRevision == a.policyRevision + (if (a.policyEnabled != b.policyEnabled) 1L else 0L))
        known(b.installationRevision == a.installationRevision + (if (a.installationEnabled != b.installationEnabled) 1L else 0L))
        known(b.throttleBoot >= a.throttleBoot)
        try { requireNativeCompanySerialCustodyTransitionV1(previous.serialCustody, next.serialCustody) }
        catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN) }
        known(next.policies.size in previous.policies.size..previous.policies.size + 1)
        for ((index, old) in previous.policies.withIndex()) {
            val updated = next.policies[index]
            known(old.originalActionId == updated.originalActionId && old.headAccountRevision == updated.headAccountRevision &&
                old.headCredentialRevision == updated.headCredentialRevision && old.purposeRevision == updated.purposeRevision &&
                old.keyRevision == updated.keyRevision && old.policyBody == updated.policyBody && old.delegationBody == updated.delegationBody &&
                updated.phase.ordinal in old.phase.ordinal..old.phase.ordinal + 1 &&
                (old.signedPolicy == null || old.signedPolicy == updated.signedPolicy))
        }
        if (next.policies.size > previous.policies.size) known(next.policies.last().phase == LocalCompanyPolicyPhaseV1.PREPARED &&
            previous.policies.all { it.phase == LocalCompanyPolicyPhaseV1.ISSUED } && previous.installationAdmission == null)
        known(next.installationClaims.size in previous.installationClaims.size..previous.installationClaims.size + 1)
        for ((index, old) in previous.installationClaims.withIndex()) {
            val updated = next.installationClaims[index]
            known(old.issuedAttemptId == updated.issuedAttemptId && old.attemptSequence == updated.attemptSequence &&
                old.originalRequestId == updated.originalRequestId && old.allocationDigest == updated.allocationDigest &&
                old.definitionDigest == updated.definitionDigest && old.approvalFrame == updated.approvalFrame &&
                (old.signedHumanApproval == null || old.signedHumanApproval == updated.signedHumanApproval) &&
                (old.acknowledgementFrame == null || old.acknowledgementFrame == updated.acknowledgementFrame) &&
                (old.signedAcknowledgement == null || old.signedAcknowledgement == updated.signedAcknowledgement) &&
                (old.retirementEvidence == null || old == updated))
        }
        if (next.installationClaims.size > previous.installationClaims.size) {
            val added = next.installationClaims.last()
            val admission = previous.installationAdmission ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            known(previous.installationClaims.all { it.retirementEvidence != null } && added.signedHumanApproval == null &&
                added.acknowledgementFrame == null && added.signedAcknowledgement == null && added.retirementEvidence == null &&
                added.originalRequestId == admission.originalRequestId && added.allocationDigest == admission.allocationDigest &&
                added.definitionDigest == admission.definitionDigest && added.attemptSequence == admission.nextAttemptSequence &&
                next.installationAdmission == null)
        } else {
            // A reservation cannot be dropped/replaced to reclaim space or manufacture a retry.
            previous.installationAdmission?.let { known(it == next.installationAdmission) }
            if (previous.installationAdmission == null && next.installationAdmission != null) {
                known(previous.installationClaims.all { it.retirementEvidence != null })
            }
        }
    }

    /**
     * Completion capacity of the desktop container (Android V1 accounting restricted to the records a
     * desktop workflow writes): an admitted installation must always be able to retain its claim,
     * human output, ACK intent and ACK output (or retirement) in bytes and revisions.
     */
    fun requireCapacity(value: LocalCompanyAuthorityStateV2) {
        val encoded = try { SelfOwnedNativeProvisionerWireV2.encodeCompanyState(value) }
        catch (_: IllegalArgumentException) { selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED) }
        val size = encoded.size.toLong(); encoded.fill(0)
        val terminal = maxOf(4L + LocalCompanyInstallationClaimV1.MAXIMUM_RETIREMENT_EVIDENCE_BYTES,
            8L + LocalBranchInstallationWireV2.MAXIMUM_ACKNOWLEDGEMENT_BYTES + LocalBranchInstallationWireV2.MAXIMUM_SIGNED_ACKNOWLEDGEMENT_BYTES)
        var reserved = if (value.head.reservationId == null) 40L else 0L
        var revisions = 0L
        value.serialCustody?.let { custody ->
            val marker = NativeCompanySerialAuthorityCustodyWireV1.encode(custody)
            try { reserved += NativeCompanySerialAuthorityCustodyWireV1.MAXIMUM_BYTES - marker.size }
            finally { marker.fill(0) }
            revisions += custody.reservedCompletionRevisions
            if (custody.reservedCompletionRevisions > (Long.MAX_VALUE - 1L) - custody.revision)
                selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED)
        }
        reserved += 40L * value.original.installers.count { it.reservationId == null }
        for (allocation in value.original.allocations) if (allocation.grant == null) {
            reserved += 4L + SelfOwnedInstallationProfileV1.MAXIMUM_AUTHORITY_DOCUMENT_BYTES
            revisions += if (allocation.phase == LocalProvisionerAllocationPhaseV1.ALLOCATED) 2L else 1L
        }
        for (record in value.policies) if (record.signedPolicy == null) {
            reserved += 4L + LocalCompanyPolicyFormatV1.MAX_ENVELOPE_BYTES
            // PREPARED -> SIGNING_INTENT uses six more ASCII bytes than PREPARED.
            if (record.phase == LocalCompanyPolicyPhaseV1.PREPARED) reserved += 6L
            revisions += if (record.phase == LocalCompanyPolicyPhaseV1.PREPARED) 2L else 1L
        }
        if (value.installationAdmission != null) {
            reserved += 2L * (4 + 36) + 8L + 2L * (4 + 64) + 4L + LocalBranchInstallationWireV2.MAXIMUM_APPROVAL_FRAME_BYTES + 4L
            reserved += 4L + LocalBranchInstallationWireV2.MAXIMUM_SIGNED_APPROVAL_BYTES + terminal
            revisions += 4L
        }
        for (claim in value.installationClaims) {
            if (claim.retirementEvidence != null || claim.signedAcknowledgement != null) continue
            if (claim.signedHumanApproval == null) reserved += 4L + LocalBranchInstallationWireV2.MAXIMUM_SIGNED_APPROVAL_BYTES
            if (claim.acknowledgementFrame != null) {
                reserved += 4L + LocalBranchInstallationWireV2.MAXIMUM_SIGNED_ACKNOWLEDGEMENT_BYTES; revisions += 1L
            } else {
                reserved += terminal; revisions += if (claim.signedHumanApproval == null) 3L else 2L
            }
        }
        if (size + reserved > SelfOwnedNativeCompanyProfileV2.MAXIMUM_COMPANY_STATE_BYTES ||
            revisions > (Long.MAX_VALUE - 1L) - value.original.revision) selfOwnedFail(SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED)
    }

    private fun requireSerialCustodyOrigin(custody: NativeCompanySerialAuthorityCustodyV1,
        state: LocalCompanyAuthorityStateV2, company: LocalCompanyAuthorityBootstrapV2, keys: SelfOwnedCompanyNativeKeysV2) {
        val origin = custody.authority.origin
        val allocation = state.original.allocations.singleOrNull { it.body.serial == 1L } ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        val coordinates = allocation.body.coordinates
        known(origin.company == CompanyScope(company.original.organizationId, company.original.companyId) &&
            origin.foundingActionId == company.original.actionId && origin.rootId == company.original.rootId &&
            origin.rootKeyId == company.original.key(SelfOwnedNativeKeyRoleV1.ROOT).keyId &&
            origin.rootDocumentDigest == PayloadDigest(JvmP256Primitives.documentDigest(state.original.root)) &&
            origin.rootFingerprint == JvmP256Primitives.rootFingerprint(keys.rootBody()) &&
            origin.headAuthorityId == company.headAuthorityId && origin.headEnrollmentId == company.headEnrollmentId &&
            origin.originalIssuerId == company.original.issuerId &&
            origin.originalIssuerKeyId == company.original.key(SelfOwnedNativeKeyRoleV1.ISSUER).keyId &&
            origin.originalIssuerDelegationDigest == PayloadDigest(JvmP256Primitives.documentDigest(state.original.delegation)) &&
            origin.originalScope == coordinates.scope && origin.originalAllocationId == coordinates.allocationId)
        // The actual target owner joins the complete P2 digest before every workflow use.
        val reserved = SelfOwnedDesktopCompanyPolicyPublicationV2.reservedIds(company, state)
        val own = listOf(custody.authority.authorityId, custody.authority.publicationId,
            custody.originalAuthorityActionId, custody.authoritySigningKeyId)
        known(own.distinct().size == own.size && own.none { it in reserved })
    }

    /**
     * Android V1 policy-record validation over the V2 container: every record is canonical and
     * structurally the original company's (root, head, POLICY key, single original branch), revisions
     * count from one, each successor chains to its ISSUED predecessor, and every retained envelope is
     * the canonical encoding of exactly these bodies with a valid ROOT delegation signature and a valid
     * POLICY head key signature.
     */
    private fun validatePolicies(company: LocalCompanyAuthorityBootstrapV2, state: LocalCompanyAuthorityStateV2,
        keys: SelfOwnedCompanyNativeKeysV2) {
        if (state.policies.isEmpty()) return
        val head = state.head
        val rootPoint = keys.originalPoint(SelfOwnedNativeKeyRoleV1.ROOT)
        val policyPoint = keys.headPoint(LocalCompanyHeadKeyRoleV1.POLICY)
        try {
            val fingerprint = JvmP256Primitives.rootFingerprint(keys.rootBody())
            var previous: LocalCompanyPolicyRecordV1? = null
            for ((index, record) in state.policies.withIndex()) {
                known(record.headAccountRevision <= head.accountRevision && record.purposeRevision <= head.policyRevision)
                val policy = try { record.policy() } catch (_: RuntimeException) { uncertain() }
                val delegation = try { record.delegation() } catch (_: RuntimeException) { uncertain() }
                try { requireOriginalCompanyPolicyV2(policy, delegation, state.original, company, fingerprint, policyPoint) }
                catch (_: IllegalArgumentException) { uncertain() }
                val policyBytes = LocalCompanyPolicyWireV1.encodePolicyBody(policy)
                val delegationBytes = LocalCompanyPolicyWireV1.encodeDelegationBody(delegation)
                try {
                    known(record.policyBody.same(policyBytes) && record.delegationBody.same(delegationBytes) &&
                        policy.revision.value == index.toLong() + 1L && delegation.revision == policy.revision &&
                        delegation.subject.accountRevision.value == record.headAccountRevision)
                    previous?.let { prior ->
                        val priorPolicy = prior.policy(); val priorDelegation = prior.delegation()
                        known(prior.phase == LocalCompanyPolicyPhaseV1.ISSUED && policy.policyId == priorPolicy.policyId &&
                            delegation.delegationId == priorDelegation.delegationId &&
                            policy.predecessor?.publicationId == priorPolicy.publicationId &&
                            policy.predecessor?.bodyDigest == LocalCompanyPolicyPublicationCore.digest(prior.policyBody) &&
                            delegation.predecessor?.publicationId == priorDelegation.publicationId &&
                            delegation.predecessor?.bodyDigest == LocalCompanyPolicyPublicationCore.digest(prior.delegationBody))
                    }
                    record.signedPolicy?.let { envelope ->
                        val result = try { record.result() } catch (_: RuntimeException) { uncertain() }
                        val signedDelegation = result.delegations.documents.singleOrNull() ?: run { uncertain() }
                        val rb = LocalCompanyPolicyWireV1.encodePolicyBody(result.body)
                        val db = LocalCompanyPolicyWireV1.encodeDelegationBody(signedDelegation.body)
                        val wire = LocalCompanyPolicyWireV1.encodeSignedPolicy(result)
                        val ps = result.signature.copyBytes(); val ds = signedDelegation.signature.copyBytes()
                        try {
                            known(policyBytes.contentEquals(rb) && delegationBytes.contentEquals(db) && envelope.same(wire) &&
                                JvmP256Primitives.verify(rootPoint, db, ds) && JvmP256Primitives.verify(policyPoint, rb, ps))
                        } finally { rb.fill(0); db.fill(0); wire.fill(0); ps.fill(0); ds.fill(0) }
                    }
                } finally { policyBytes.fill(0); delegationBytes.fill(0) }
                previous = record
            }
        } finally { rootPoint.fill(0); policyPoint.fill(0) }
    }

    private fun known(value: Boolean) { if (!value) uncertain() }
    private fun uncertain(): Nothing = selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
}

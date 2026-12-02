package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/**
 * Pure cryptographic verification helpers for inter-branch routes and transfer commit signatures.
 * Never confers authority by itself; callers must obtain the expected root point from their own
 * retained native custody and verify current local branch/employee permissions.
 */
public object InterBranchTransferCryptoV1 {
    public fun verifyRouteAuthorization(
        signed: SignedInterBranchRouteAuthorizationV1,
        expectedRootPublicKey: ByteArray,
        expectedRootId: DomainId,
        expectedRootDocumentDigest: PayloadDigest,
    ): Boolean {
        val auth = signed.authorization
        if (auth.rootId != expectedRootId || auth.rootDocumentDigest != expectedRootDocumentDigest) return false
        val message = LocalInterBranchRouteCodecV1.signingMessage(auth)
        val signature = signed.copySignatureBytes()
        return try {
            JvmP256Primitives.verify(expectedRootPublicKey, message, signature)
        } finally {
            message.fill(0)
            signature.fill(0)
        }
    }

    public fun verifyCommitSignature(
        writerPublicKeyHex: String,
        message: ByteArray,
        signatureHex: String,
    ): Boolean {
        if (writerPublicKeyHex.length != 130 || signatureHex.length != 128) return false
        return try {
            requireInterBranchCommitSigningMessage(message)
            val point = writerPublicKeyHex.hexToByteArray()
            val signature = signatureHex.hexToByteArray()
            try {
                JvmP256Primitives.verify(point, message, signature)
            } finally {
                point.fill(0)
                signature.fill(0)
            }
        } catch (_: Throwable) {
            false
        }
    }
}

public actual object InterBranchTransferSignatureVerifierV1 {
    public actual fun verifyRouteAuthorization(
        signed: SignedInterBranchRouteAuthorizationV1,
        expectedRootPublicKey: ByteArray,
        expectedRootId: DomainId,
        expectedRootDocumentDigest: PayloadDigest,
    ): Boolean = InterBranchTransferCryptoV1.verifyRouteAuthorization(
        signed, expectedRootPublicKey, expectedRootId, expectedRootDocumentDigest,
    )

    public actual fun verifyCommitSignature(
        writerPublicKeyHex: String,
        message: ByteArray,
        signatureHex: String,
    ): Boolean = InterBranchTransferCryptoV1.verifyCommitSignature(writerPublicKeyHex, message, signatureHex)
}

/**
 * Windows/macOS company-authority issuer for additional-branch installations (serial >= 2) and
 * company-authorized inter-branch transfer routes over the seven-key V2 company container.
 * Uses the real company INSTALLATION head key and ROOT key with durable head throttling.
 */
internal class SelfOwnedDesktopAdditionalBranchAuthorityV2(
    private val environment: SelfOwnedOriginalEnvironment,
    private val registry: SelfOwnedProvisionerRegistryStoreV2,
    keys: SelfOwnedOriginalProvisionerKeys,
    private val work: AndroidOwnedInstallationWork,
    private val issuance: AndroidLocalCompanyIssuanceGate = AndroidLocalCompanyIssuanceGate(),
) {
    private val keys: SelfOwnedCompanyNativeKeysV2 = SelfOwnedCompanyAuthorityV2.requireCompanyKeys(keys)
    private val head = SelfOwnedDesktopCompanyHeadV2(environment, registry, this.keys, work, issuance)

    fun readHumanReference(): LocalInstallationHumanReferenceV2 {
        val state = requireState()
        return humanReference(state)
    }

    fun approveAttempt(
        snapshot: LocalBranchInstallationSnapshotV2,
        facts: LocalInstallationAttemptFactsV2,
        headLogin: String,
        headSecret: CharArray,
    ): LocalInstallationSignedApprovalV2 {
        val secretCopy = headSecret.copyOf()
        headSecret.fill('\u0000')
        try {
            requireNewIssuance(LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE)
            val state = requireState()
            if (!state.head.purposeEnabled(LocalCompanyHeadPurposeV1.FULL_D7_INSTALLATION_APPROVE)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
            }
            val complete = requireAdditionalBranchSnapshot(snapshot, state)
            val approval = head.authenticate(
                SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                complete.definition.originalRequestId,
                complete.definitionDigest,
                headLogin,
                secretCopy,
                pendingDeadline(),
            )
            val refreshed = requireState()
            head.requireStillCurrent(
                approval,
                refreshed,
                SelfOwnedDesktopHeadCeremonyV2.FULL_D7_INSTALLATION_APPROVE,
                complete.definition.originalRequestId,
                complete.definitionDigest,
            )
            requireAdditionalBranchSnapshot(complete, refreshed)
            val frame = LocalBranchInstallationWireV2.humanApprovalFrame(complete, facts)
            if (frame.signerKeyId != requireBootstrap().key(LocalCompanyHeadKeyRoleV1.INSTALLATION).keyId) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            }
            val signature = keys.signInstallationApproval(frame)
            return try {
                val signed = LocalBranchInstallationWireV2.signedApproval(frame, signature)
                val frameBytes = signed.frame.copyWireBytes()
                val point = signed.frame.copySignerPublicKey()
                try {
                    if (!JvmP256Primitives.verify(point, frameBytes, signature)) {
                        selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
                    }
                } finally {
                    frameBytes.fill(0); point.fill(0)
                }
                signed
            } finally {
                signature.fill(0)
            }
        } finally {
            secretCopy.fill('\u0000')
        }
    }

    fun acknowledgeCompletion(
        snapshot: LocalBranchInstallationSnapshotV2,
        facts: LocalInstallationAttemptFactsV2,
        approvals: LocalInstallationOriginalApprovalsV2,
        receipt: LocalBranchInstallationReceiptV2,
        childFacts: LocalInstallationCompletedChildFactsV2,
    ): LocalInstallationSignedAcknowledgementV2 {
        val state = requireState()
        val complete = requireAdditionalBranchSnapshot(snapshot, state)
        val humanBytes = approvals.human.copyWireBytes()
        val human = try {
            LocalBranchInstallationWireV2.decodeSignedHumanApproval(humanBytes, complete, facts)
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally { humanBytes.fill(0) }
        val targetBytes = approvals.target.copyWireBytes()
        val target = try {
            LocalBranchInstallationWireV2.decodeSignedTargetApproval(targetBytes, complete, facts, human)
                ?: selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally { targetBytes.fill(0) }
        verifyApprovalSignature(human)
        verifyApprovalSignature(target)
        val frame = LocalBranchInstallationWireV2.acknowledgement(
            complete, facts, LocalInstallationOriginalApprovalsV2(human, target), receipt, childFacts,
        )
        if (frame.rootKeyId != requireBootstrap().original.key(SelfOwnedNativeKeyRoleV1.ROOT).keyId) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        val signature = keys.signInstallationAcknowledgement(frame)
        return try {
            val signed = LocalBranchInstallationWireV2.signedAcknowledgement(frame, signature)
            val rootPoint = keys.originalPoint(SelfOwnedNativeKeyRoleV1.ROOT)
            val frameBytes = signed.frame.copyWireBytes()
            try {
                if (!JvmP256Primitives.verify(rootPoint, frameBytes, signature)) {
                    selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
                }
            } finally {
                rootPoint.fill(0); frameBytes.fill(0)
            }
            signed
        } finally {
            signature.fill(0)
        }
    }

    fun authorizeInterBranchRoute(
        routeAuthorizationId: DomainId,
        sourceBranchId: DomainId,
        sourceAuthorityEpoch: Revision,
        sourceTargetPublicKeyHex: String,
        destinationBranchId: DomainId,
        destinationAuthorityEpoch: Revision,
        destinationTargetPublicKeyHex: String,
        headLogin: String,
        headSecret: CharArray,
    ): SignedInterBranchRouteAuthorizationV1 {
        val secretCopy = headSecret.copyOf()
        headSecret.fill('\u0000')
        try {
            requireNewIssuance(LocalCompanyHeadPurposeV1.POLICY_PUBLISH)
            val state = requireState()
            if (!state.head.purposeEnabled(LocalCompanyHeadPurposeV1.POLICY_PUBLISH)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.ISSUANCE_WITHDRAWN)
            }
            val sourceAllocation = state.original.allocations.singleOrNull {
                it.phase == LocalProvisionerAllocationPhaseV1.GRANT_RETAINED &&
                    it.body.coordinates.scope.branchId == sourceBranchId
            } ?: selfOwnedFail(SelfOwnedInstallationFailureV1.EXISTING_AUTHORITY_REQUIRED)
            val destinationAllocation = state.original.allocations.singleOrNull {
                it.phase == LocalProvisionerAllocationPhaseV1.GRANT_RETAINED &&
                    it.body.coordinates.scope.branchId == destinationBranchId
            } ?: selfOwnedFail(SelfOwnedInstallationFailureV1.EXISTING_AUTHORITY_REQUIRED)
            val sc = sourceAllocation.body.coordinates
            val dc = destinationAllocation.body.coordinates
            val authorization = LocalInterBranchRouteAuthorizationV1(
                routeAuthorizationId = routeAuthorizationId,
                rootId = requireBootstrap().original.rootId,
                rootDocumentDigest = PayloadDigest(selfOwnedPreparationDocumentDigest(state.original.root)),
                source = LocalInterBranchRouteMasterV1(
                    organizationId = sc.scope.organizationId,
                    companyId = sc.scope.companyId,
                    branchId = sc.scope.branchId,
                    assignmentId = sc.assignmentId,
                    authorityEpoch = sourceAuthorityEpoch,
                    targetPublicKeyHex = sourceTargetPublicKeyHex,
                ),
                destination = LocalInterBranchRouteMasterV1(
                    organizationId = dc.scope.organizationId,
                    companyId = dc.scope.companyId,
                    branchId = dc.scope.branchId,
                    assignmentId = dc.assignmentId,
                    authorityEpoch = destinationAuthorityEpoch,
                    targetPublicKeyHex = destinationTargetPublicKeyHex,
                ),
            )
            val message = LocalInterBranchRouteCodecV1.signingMessage(authorization)
            val digest = sha256(message)
            try {
                val approval = head.authenticate(
                    SelfOwnedDesktopHeadCeremonyV2.POLICY_PUBLISH,
                    routeAuthorizationId,
                    digest,
                    headLogin,
                    secretCopy,
                    pendingDeadline(),
                )
                val refreshed = requireState()
                head.requireStillCurrent(
                    approval,
                    refreshed,
                    SelfOwnedDesktopHeadCeremonyV2.POLICY_PUBLISH,
                    routeAuthorizationId,
                    digest,
                )
                val signature = keys.signInterBranchRouteAuthorization(message)
                return try {
                    val rootPoint = keys.originalPoint(SelfOwnedNativeKeyRoleV1.ROOT)
                    try {
                        if (!JvmP256Primitives.verify(rootPoint, message, signature)) {
                            selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
                        }
                    } finally { rootPoint.fill(0) }
                    SignedInterBranchRouteAuthorizationV1(authorization, signature.toHexString())
                } finally {
                    signature.fill(0)
                }
            } finally {
                message.fill(0)
            }
        } finally {
            secretCopy.fill('\u0000')
        }
    }

    private fun verifyApprovalSignature(value: LocalInstallationSignedApprovalV2) {
        val bytes = value.frame.copyWireBytes()
        val sig = value.copySignature()
        val point = value.frame.copySignerPublicKey()
        try {
            if (!JvmP256Primitives.verify(point, bytes, sig)) {
                selfOwnedFail(SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN)
            }
        } finally {
            bytes.fill(0); sig.fill(0); point.fill(0)
        }
    }

    private fun humanReference(state: LocalCompanyAuthorityStateV2): LocalInstallationHumanReferenceV2 {
        val body = state.enrollment.body
        val encoded = SelfOwnedNativeProvisionerWireV2.encodeHeadEnrollmentBody(body)
        val point = body.installationPoint.copyBytes()
        return try {
            LocalInstallationHumanReferenceV2(
                body.rootId, body.rootKeyId,
                PayloadDigest(selfOwnedPreparationDocumentDigest(state.original.root)),
                body.foundingActionId,
                PayloadDigest(AndroidP256Primitives.hashHex(encoded)),
                body.headAuthorityId, body.headEnrollmentId, body.installationKeyId, point,
            )
        } finally {
            encoded.fill(0); point.fill(0)
        }
    }

    private fun requireAdditionalBranchSnapshot(
        snapshot: LocalBranchInstallationSnapshotV2,
        state: LocalCompanyAuthorityStateV2,
    ): LocalBranchInstallationSnapshotV2 {
        val complete = LocalBranchInstallationWireV2.snapshotDefinition(snapshot.definition)
        val expectedBytes = complete.copyWireBytes()
        val retainedBytes = snapshot.copyWireBytes()
        try {
            if (!expectedBytes.contentEquals(retainedBytes) ||
                complete.definitionDigest != snapshot.definitionDigest ||
                complete.allocationDigest != snapshot.allocationDigest ||
                complete.originalTargetKeyDigest != snapshot.originalTargetKeyDigest
            ) selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        } finally {
            expectedBytes.fill(0); retainedBytes.fill(0)
        }
        val allocation = complete.definition.allocation
        val retained = state.original.allocations.singleOrNull {
            it.body.serial > 1L && it.body.coordinates.allocationId == allocation.coordinates.allocationId
        } ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val grant = retained.grant ?: selfOwnedFail(SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED)
        val grantBytes = grant.copyWireBytes()
        val grantDigest = try { sha256(grantBytes).value } finally { grantBytes.fill(0) }
        if (retained.phase != LocalProvisionerAllocationPhaseV1.GRANT_RETAINED ||
            !selfOwnedSameCoordinatesV1(allocation.coordinates, retained.body.coordinates) ||
            allocation.p1RootDocumentDigest.value != selfOwnedPreparationDocumentDigest(state.original.root) ||
            allocation.p1DelegationDigest.value != selfOwnedPreparationDocumentDigest(state.original.delegation) ||
            allocation.p1PreparationDigest.value != grantDigest
        ) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        val human = LocalBranchInstallationWireV2.encodeHumanReference(complete.definition.human)
        val originalHuman = LocalBranchInstallationWireV2.encodeHumanReference(humanReference(state))
        try {
            if (!human.contentEquals(originalHuman)) selfOwnedFail(SelfOwnedInstallationFailureV1.CONFLICT)
        } finally {
            human.fill(0); originalHuman.fill(0)
        }
        return complete
    }

    private fun requireBootstrap(): LocalCompanyAuthorityBootstrapV2 =
        registry.companyBootstrapRecordV2() ?: localCompanyRefuse(LocalCompanyAuthorityFailure.HEAD_ENROLLMENT_REQUIRED)

    private fun requireState(): LocalCompanyAuthorityStateV2 {
        work.requireActive(); environment.requireCurrent(); registry.assertContinuity()
        return head.readState() ?: selfOwnedFail(SelfOwnedInstallationFailureV1.AUTHORITY_UNAVAILABLE)
    }

    private fun requireNewIssuance(purpose: LocalCompanyHeadPurposeV1) {
        work.requireActive(); environment.requireCurrent(); registry.assertContinuity()
        issuance.requireIssuance(purpose)
    }

    private fun pendingDeadline(): Long {
        val now = work.clock()
        if (now > Long.MAX_VALUE - SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS) {
            selfOwnedFail(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
        return now + SelfOwnedInstallationProfileV1.PENDING_ACTION_MILLIS
    }
}

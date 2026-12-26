package com.ukkera.pos.database

import com.ukkera.pos.security.ActionBinding
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LimitUse
import com.ukkera.pos.security.LocalApprovalPolicy
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.NoMonetaryCeiling
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.OwnerConstraint
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.ProtectedLocalBinding
import com.ukkera.pos.security.ProtectedLocalRecordKey
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultiCurrencySecurityAndEvidenceCodecTest {
    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private val scope = BranchScope(id(1), id(2), id(3))
    private val actorId = id(4)
    private val sessionId = id(5)
    private val deviceId = id(6)
    private val documentId = id(7)
    private val issuerContextId = id(8)
    private val bootId = id(9)
    private val operationId = OperationId("00000000-0000-4000-8000-000000000010")
    private val digest = PayloadDigest("a".repeat(64))

    private fun policyBinding(revision: Revision = Revision(0)): ProtectedLocalBinding =
        ProtectedLocalBinding(ProtectedLocalRecordKey.EffectivePolicy(scope, actorId), revision)

    private fun sampleGrant(
        maximumAmount: Money? = null,
        delegationCeiling: PermissionLimits? = null,
        noMonetaryCeiling: NoMonetaryCeiling? = null,
        action: SecurityAction = SecurityAction.CASH_MOVE,
    ): PermissionGrant = PermissionGrant(
        permission = Permission(action, PermissionVerb.PERFORM),
        scope = scope,
        effect = GrantEffect.ALLOW,
        limits = PermissionLimits(maximumAmount, null, noMonetaryCeiling),
        ownerAccess = OwnerAccess.ANY_OWNER,
        namedSubjectId = null,
        targetIds = setOf(id(21), id(20)),
        delegationCeiling = delegationCeiling,
    )

    private fun samplePolicy(
        grants: List<PermissionGrant>,
        approvalPolicy: LocalApprovalPolicy? = null,
    ): ActivatedLocalPolicy = ActivatedLocalPolicy(
        scope = scope,
        actorId = actorId,
        revision = Revision(0),
        grants = grants,
        sessionPolicy = LocalSessionPolicy(),
        throttlePolicy = ThrottlePolicy(),
        approvalPolicy = approvalPolicy,
    )

    private fun sampleSnapshot(): RuntimeCommandAuthorizationSnapshotV1 = RuntimeCommandAuthorizationSnapshotV1(
        scope = scope,
        actorId = actorId,
        sessionId = sessionId,
        deviceId = deviceId,
        generation = SessionGeneration(1),
        principalKind = PrincipalKind.LOCAL_EMPLOYEE,
        authenticationPurpose = AuthenticationPurpose.INTERACTIVE,
        accountRevision = Revision(1),
        credentialRevision = Revision(1),
        admissionRevision = Revision(1),
        policyRevision = Revision(1),
        access = RuntimeCommandAccessWindowV1(
            issuerContextId = issuerContextId,
            issuedAt = MonotonicMoment(bootId, 1_000L),
            observedAt = MonotonicMoment(bootId, 2_000L),
            expiresAtElapsedMillis = 60_000L,
            credentialRevisionAtIssue = Revision(1),
            admissionRevisionAtIssue = Revision(1),
        ),
        dependencies = RuntimeCommandAuthorizationDependenciesV1(digest, digest, digest, digest),
    )

    private fun sampleEvidence(
        schema: String,
        limitUse: LimitUse,
        action: SecurityAction = SecurityAction.CASH_MOVE,
    ): RuntimeCommandAuthorizationEvidenceV1 {
        val requirement = AuthorizationRequirement(
            permission = Permission(action, PermissionVerb.PERFORM),
            scope = scope,
            binding = ActionBinding(documentId, Revision(1), digest, operationId, "multi_currency_test"),
            limitUse = limitUse,
            owner = OwnerConstraint.Unrestricted,
        )
        return RuntimeCommandAuthorizationEvidenceV1(
            schema = schema,
            purposeTag = RuntimeWritePurposeV2.COMMAND_APPLY.tag,
            operationId = operationId,
            commandName = "sales.cash.move",
            commandVersion = 2,
            semanticDigest = digest,
            requirement = RuntimeCommandRequirementV1.capture(requirement),
            authorization = sampleSnapshot(),
            actionApprovalId = null,
            nativeRecordDigest = digest,
            capturedChanges = 1,
        )
    }

    @Test
    fun policyV4RoundTripsUsdAndKwdWhileV1RejectsNonEgp() {
        for (money in listOf(Money(Currency.USD, 125_50), Money(Currency.KWD, 45_750))) {
            val policy = samplePolicy(
                grants = listOf(
                    sampleGrant(
                        maximumAmount = money,
                        delegationCeiling = PermissionLimits(Money(money.currency, money.minor / 2), 500),
                    ),
                    sampleGrant(
                        action = SecurityAction.DISCOUNT,
                        noMonetaryCeiling = NoMonetaryCeiling(money.currency),
                    ),
                ),
                approvalPolicy = LocalApprovalPolicy(60_000L, setOf(SecurityAction.CASH_MOVE)),
            )

            assertTrue(LocalEffectivePolicyCodec.hasNonEgpMaximumAmount(policy))
            assertTrue(LocalEffectivePolicyCodec.requiresExtension(policy))
            assertFailsWith<IllegalStateException> {
                ProtectedLocalSecurityCodec.encodePolicy(policy)
            }

            val encoded = LocalEffectivePolicyCodec.encodePolicy(policy)
            try {
                val text = encoded.decodeToString(throwOnInvalidSequence = true)
                assertTrue(text.startsWith("{\"schema\":\"ukkera.activated-local-policy/v4\","))
                val decoded = LocalEffectivePolicyCodec.decodePolicy(policyBinding(), encoded)
                assertEquals(2, decoded.grants.size)
                assertEquals(money, decoded.grants[0].limits.maximumAmount)
                assertEquals(Money(money.currency, money.minor / 2), decoded.grants[0].delegationCeiling?.maximumAmount)
                assertEquals(NoMonetaryCeiling(money.currency), decoded.grants[1].limits.noMonetaryCeiling)
                assertEquals(policy.approvalPolicy?.validForMillis, decoded.approvalPolicy?.validForMillis)
                assertEquals(policy.approvalPolicy?.namedSelfApprovalActions, decoded.approvalPolicy?.namedSelfApprovalActions)
            } finally {
                encoded.fill(0)
            }
        }
    }

    @Test
    fun policyV4RejectsEgpOnlyAliasingAndWrongBinding() {
        val usdPolicy = samplePolicy(grants = listOf(sampleGrant(maximumAmount = Money(Currency.USD, 5_00))))
        val v4Bytes = LocalEffectivePolicyCodec.encodePolicy(usdPolicy)
        try {
            val egpAliased = v4Bytes.decodeToString(throwOnInvalidSequence = true)
                .replace("\"currency\":\"USD\"", "\"currency\":\"EGP\"")
                .encodeToByteArray()
            try {
                assertFailsWith<IllegalStateException> {
                    LocalEffectivePolicyCodec.decodePolicy(policyBinding(), egpAliased)
                }
            } finally {
                egpAliased.fill(0)
            }
            assertFailsWith<IllegalStateException> {
                LocalEffectivePolicyCodec.decodePolicy(policyBinding(Revision(1)), v4Bytes)
            }
        } finally {
            v4Bytes.fill(0)
        }
    }

    @Test
    fun egpPolicyStillUsesV1ExactBytes() {
        val egpPolicy = samplePolicy(grants = listOf(sampleGrant(maximumAmount = Money(Currency.EGP, 500_00))))
        assertFalse(LocalEffectivePolicyCodec.hasNonEgpMaximumAmount(egpPolicy))
        assertFalse(LocalEffectivePolicyCodec.requiresExtension(egpPolicy))
        val encoded = LocalEffectivePolicyCodec.encodePolicy(egpPolicy)
        try {
            val text = encoded.decodeToString(throwOnInvalidSequence = true)
            assertTrue(text.startsWith("{\"schema\":\"ukkera.activated-local-policy/v1\","))
            val decoded = LocalEffectivePolicyCodec.decodePolicy(policyBinding(), encoded)
            assertEquals(Money(Currency.EGP, 500_00), decoded.grants.single().limits.maximumAmount)
        } finally {
            encoded.fill(0)
        }
    }

    @Test
    fun evidenceV2RoundTripsUsdAndKwdAndRejectsV1NonEgpAndV2EgpAliasing() {
        val usdEvidence = sampleEvidence(
            schema = RuntimeCommandAuthorizationEvidenceV1.PROFILE_V2,
            limitUse = LimitUse.Monetary(Money(Currency.USD, 99_95)),
        )
        val kwdEvidence = sampleEvidence(
            schema = RuntimeCommandAuthorizationEvidenceV1.PROFILE_V2,
            limitUse = LimitUse.Proportional(Money(Currency.KWD, 12_500), Money(Currency.KWD, 100_000)),
            action = SecurityAction.DISCOUNT,
        )
        for (evidence in listOf(usdEvidence, kwdEvidence)) {
            assertTrue(evidence.requirement.hasNonEgpCurrency())
            val encoded = RuntimeCommandAuthorizationEvidenceCodec.encode(evidence)
            try {
                assertTrue(RuntimeCommandAuthorizationEvidenceCodec.hasProfile(encoded))
                val decoded = RuntimeCommandAuthorizationEvidenceCodec.decode(encoded)
                assertEquals(evidence, decoded)
                assertEquals(
                    evidence.requirement.value(allowNonEgp = true),
                    decoded.requirement.value(allowNonEgp = true),
                )
            } finally {
                encoded.fill(0)
            }
        }

        // V1 must reject USD/KWD
        val v1WithUsd = sampleEvidence(
            schema = RuntimeCommandAuthorizationEvidenceV1.PROFILE,
            limitUse = LimitUse.Monetary(Money(Currency.USD, 10_00)),
        )
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeCommandAuthorizationEvidenceCodec.encode(v1WithUsd)
        }

        // V2 must reject EGP-only (no aliasing with V1)
        val v2WithEgp = sampleEvidence(
            schema = RuntimeCommandAuthorizationEvidenceV1.PROFILE_V2,
            limitUse = LimitUse.Monetary(Money(Currency.EGP, 10_00)),
        )
        assertFailsWith<RuntimeHistoryFormatRejectedV2> {
            RuntimeCommandAuthorizationEvidenceCodec.encode(v2WithEgp)
        }
    }
}

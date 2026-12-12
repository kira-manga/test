package com.ukkera.pos.database

import com.ukkera.pos.security.ActionBinding
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.OwnerConstraint
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Unit verification for [RuntimeHistoricalFinancialSources.checkpointAuthenticated] fail-closed default (#668). */
class RuntimeHistoricalFinancialSourcesCheckpointFlagTest {
    private fun sampleEvidence(): Pair<RetainedCommandEvidence, AuthorizationRequirement> {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actor = DomainId.random()
        val op = OperationId.random()
        val command = CommandKey("sales.collection.write", 3)
        val normalized = StoredBytes("{}".encodeToByteArray())
        val digest = semanticDigest(scope, actor, command, normalized)
        val result = StoredBytes("ok".encodeToByteArray())
        val evidence = RetainedCommandEvidence(
            scope = scope,
            operationId = op,
            originalActorId = actor,
            command = command,
            assignmentId = DomainId.random(),
            authorityEpoch = Revision(1),
            sequence = JournalSequence(1),
            recordedAt = UtcInstant.parseCanonical("2026-12-12T00:00:00Z"),
            authenticationId = DomainId.random(),
            policyRevision = Revision(1),
            semanticDigest = digest,
            code = "committed",
            normalized = normalized,
            result = result,
            resultHash = sha256(result.copyBytes()),
            previousJournalHash = PayloadDigest("0".repeat(64)),
            journalHash = PayloadDigest("a".repeat(64)),
            aggregateWrites = emptyList(),
            claimChanges = emptyList(),
            jobs = emptyList(),
        )
        val requirement = AuthorizationRequirement(
            permission = Permission(SecurityAction.COLLECTION_ATTEST, PermissionVerb.PERFORM),
            scope = scope,
            binding = ActionBinding(
                documentId = DomainId.random(),
                revision = Revision(0),
                payloadDigest = digest,
                operationId = op,
                reasonCode = "test.checkpoint.flag",
            ),
            owner = OwnerConstraint.OwnerPrivate(actor),
        )
        return evidence to requirement
    }

    @Test
    fun checkpointAuthenticatedDefaultsToFalseAndPreservesExplicitTrue() {
        val (evidence, requirement) = sampleEvidence()
        val defaultSources = RuntimeHistoricalFinancialSources(
            evidence = evidence,
            requirement = requirement,
            aggregates = emptyList(),
            claims = emptyList(),
            absentAggregates = emptySet(),
            absentClaims = emptySet(),
            mustCommitBefore = null,
        )
        assertFalse(defaultSources.checkpointAuthenticated)

        val rootedSources = RuntimeHistoricalFinancialSources(
            evidence = evidence,
            requirement = requirement,
            aggregates = emptyList(),
            claims = emptyList(),
            absentAggregates = emptySet(),
            absentClaims = emptySet(),
            mustCommitBefore = null,
            checkpointAuthenticated = true,
        )
        assertTrue(rootedSources.checkpointAuthenticated)
    }
}

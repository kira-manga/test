package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class DesktopMasterEmployeeAuditIpcCodecTest {
    @Test
    fun roundTripsRoleTemplatesAndEmployeeCreationIpcTypes() {
        val orgId = DomainId.random()
        val companyId = DomainId.random()
        val branchId = DomainId.random()
        val scope = BranchScope(orgId, companyId, branchId)
        val template = BranchRoleTemplateV1(
            templateId = DomainId.random(),
            displayName = "Senior Cashier",
            revision = Revision(3),
            grants = listOf(
                BranchRoleGrantTemplateV1(
                    action = SecurityAction.ORDER_CREATE,
                    verb = PermissionVerb.PERFORM,
                ),
            ),
            maximumConcurrentSessions = 1,
            approvalValidityMillis = 60_000L,
        )
        val listAvailable = LocalRoleTemplateListResult.Available(listOf(template), nextAfter = DomainId.random())
        assertEquals(listAvailable, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(listAvailable)))

        val listUnavailable = LocalRoleTemplateListResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
        assertEquals(listUnavailable, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(listUnavailable)))

        val saved = LocalRoleTemplateWriteResult.Saved(template)
        assertEquals(saved, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(saved)))

        val rejected = LocalRoleTemplateWriteResult.Rejected("DUPLICATE_NAME")
        assertEquals(rejected, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(rejected)))

        val policyApplied = LocalEmployeePolicyUpdateResult.Applied(DomainId.random(), Revision(7))
        assertEquals(policyApplied, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(policyApplied)))

        val target = LocalEmployeeCreationTargetV1(DomainId.random(), DomainId.random())
        assertEquals(target, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(target)))

        val receipt = LocalEmployeeCreationReceiptV1(
            scope = scope,
            requestId = DomainId.random(),
            originalOperatorId = DomainId.random(),
            actorId = DomainId.random(),
            contentDigest = sha256("employee-creation-receipt-test".encodeToByteArray()),
        )
        assertEquals(receipt, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(receipt)))

        val reviewRefused = LocalEmployeeCreationReviewV1.Refused(
            reason = LocalEmployeeCreationInputFailureV1.GRANT_DELEGATION,
            delegationFailure = LocalEmployeeDelegationFailureV1.GRANT_EXPANSION,
        )
        val decodedReviewRefused = assertIs<LocalEmployeeCreationReviewV1.Refused>(
            DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(reviewRefused)),
        )
        assertEquals(reviewRefused.reason, decodedReviewRefused.reason)
        assertEquals(reviewRefused.delegationFailure, decodedReviewRefused.delegationFailure)

        val controlResults = listOf(
            LocalEmployeeCreationControlResult.RemovedPrepared,
            LocalEmployeeCreationControlResult.AcknowledgedTerminal,
            LocalEmployeeCreationControlResult.NoLocalOriginal,
            LocalEmployeeCreationControlResult.NotPrepared(LocalServiceProblem.UNAVAILABLE),
            LocalEmployeeCreationControlResult.Unresolved(DomainId.random(), LocalServiceProblem.STORAGE_UNCERTAIN),
        )
        for (item in controlResults) {
            assertEquals(item, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(item)))
        }
        val controlRefused = LocalEmployeeCreationControlResult.Refused(DomainId.random(), reviewRefused)
        val decodedControlRefused = assertIs<LocalEmployeeCreationControlResult.Refused>(
            DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(controlRefused)),
        )
        assertEquals(controlRefused.requestId, decodedControlRefused.requestId)
        assertEquals(controlRefused.review.reason, decodedControlRefused.review.reason)
        assertEquals(controlRefused.review.delegationFailure, decodedControlRefused.review.delegationFailure)

        val recoveryNoOriginal = DesktopMasterEmployeeData.decode(
            DesktopMasterEmployeeData.encode(LocalEmployeeCreationRecoveryResult.NoLocalOriginal),
        )
        assertIs<LocalEmployeeCreationRecoveryResult.NoLocalOriginal>(recoveryNoOriginal)

        val recoveryNotObserved = LocalEmployeeCreationRecoveryResult.NotObserved(DomainId.random())
        assertEquals(recoveryNotObserved, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(recoveryNotObserved)))
    }
}

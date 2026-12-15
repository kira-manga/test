package com.ukkera.pos.app

import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchRoleTemplateV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision

/** Read result for Branch-Manager-customizable role templates (#730 / #715). */
sealed interface LocalRoleTemplateListResult {
    data class Available(
        val templates: List<BranchRoleTemplateV1>,
        val nextAfter: DomainId? = null,
    ) : LocalRoleTemplateListResult

    data class Unavailable(val problem: LocalServiceProblem) : LocalRoleTemplateListResult
}

/** Write result for creating, updating, or archiving a [BranchRoleTemplateV1]. */
sealed interface LocalRoleTemplateWriteResult {
    data class Saved(val template: BranchRoleTemplateV1) : LocalRoleTemplateWriteResult
    data class Rejected(val code: String) : LocalRoleTemplateWriteResult
    data class Unavailable(val problem: LocalServiceProblem) : LocalRoleTemplateWriteResult
}

/** Result for live Branch-Manager employee policy updates (`updateEmployeePolicy`, #728 / #730). */
sealed interface LocalEmployeePolicyUpdateResult {
    data class Applied(
        val eventId: DomainId,
        val resultingRevision: Revision,
    ) : LocalEmployeePolicyUpdateResult

    data class Unavailable(val problem: LocalServiceProblem) : LocalEmployeePolicyUpdateResult
}

/**
 * UI port for store-customizable Branch-Manager role templates and live employee policy updates.
 *
 * Every call delegates to the Master, which enforces current interactive
 * `LOCAL_ACCOUNT_ADMINISTRATION / ADMINISTER` authority and strict non-escalation
 * (`BranchEmployeePolicyUpdateReviewV1`). UI state never grants authority.
 */
interface LocalRoleTemplatesAndPoliciesUiGateway {
    val configured: Boolean

    suspend fun listTemplates(
        includeArchived: Boolean = false,
        after: DomainId? = null,
        limit: Int = 50,
    ): LocalRoleTemplateListResult

    suspend fun upsertTemplate(
        operationId: OperationId,
        template: BranchRoleTemplateV1,
        expectedRevision: Revision?,
    ): LocalRoleTemplateWriteResult

    suspend fun archiveTemplate(
        operationId: OperationId,
        templateId: DomainId,
        expectedRevision: Revision,
    ): LocalRoleTemplateWriteResult

    suspend fun updateEmployeePolicy(
        requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalEmployeePolicyUpdateResult
}

object UnavailableLocalRoleTemplatesAndPolicies : LocalRoleTemplatesAndPoliciesUiGateway {
    override val configured: Boolean = false

    override suspend fun listTemplates(
        includeArchived: Boolean,
        after: DomainId?,
        limit: Int,
    ): LocalRoleTemplateListResult = LocalRoleTemplateListResult.Unavailable(LocalServiceProblem.NOT_CONFIGURED)

    override suspend fun upsertTemplate(
        operationId: OperationId,
        template: BranchRoleTemplateV1,
        expectedRevision: Revision?,
    ): LocalRoleTemplateWriteResult = LocalRoleTemplateWriteResult.Unavailable(LocalServiceProblem.NOT_CONFIGURED)

    override suspend fun archiveTemplate(
        operationId: OperationId,
        templateId: DomainId,
        expectedRevision: Revision,
    ): LocalRoleTemplateWriteResult = LocalRoleTemplateWriteResult.Unavailable(LocalServiceProblem.NOT_CONFIGURED)

    override suspend fun updateEmployeePolicy(
        requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalEmployeePolicyUpdateResult = LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.NOT_CONFIGURED)
}

/** Bounded, non-secret UI presentation state for role templates & live employee policy editing. */
internal data class LocalRoleTemplatesWorkspace(
    val loaded: Boolean = false,
    val includeArchived: Boolean = false,
    val templates: List<BranchRoleTemplateV1> = emptyList(),
    val nextAfter: DomainId? = null,
    val problem: LocalServiceProblem? = null,
    val rejectedCode: String? = null,
    val lastSavedTemplateId: DomainId? = null,
    val lastPolicyUpdateEventId: DomainId? = null,
    val lastPolicyUpdateActorId: DomainId? = null,
    val lastPolicyUpdateRevision: Revision? = null,
) {
    fun retire(): LocalRoleTemplatesWorkspace = LocalRoleTemplatesWorkspace(includeArchived = includeArchived)
}

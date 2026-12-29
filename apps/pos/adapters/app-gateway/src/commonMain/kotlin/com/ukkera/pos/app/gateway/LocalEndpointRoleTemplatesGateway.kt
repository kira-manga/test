package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalEmployeePolicyUpdateResult
import com.ukkera.pos.app.LocalRoleTemplateListResult
import com.ukkera.pos.app.LocalRoleTemplateWriteResult
import com.ukkera.pos.app.LocalRoleTemplatesAndPoliciesUiGateway
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.database.DeferredReason
import com.ukkera.pos.database.LocalBranchRoleTemplateCommandV1
import com.ukkera.pos.database.LocalBranchRoleTemplateProfileV1
import com.ukkera.pos.database.LocalBranchRoleTemplateReadRequestV1
import com.ukkera.pos.database.LocalBranchRoleTemplateReadResponseV1
import com.ukkera.pos.database.LocalBranchRoleTemplateWriteResultV1
import com.ukkera.pos.database.LocalMasterAdministrationClient
import com.ukkera.pos.database.LocalMasterClientResultAcceptance
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadFailure
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchRoleTemplateV1
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Production gateway wiring Branch-Manager-customizable role templates (`LocalBranchRoleTemplateStoreV1`)
 * and live employee policy updates (`LocalMasterAdministrationClient.updateEmployeePolicy`) into
 * [LocalEndpointAdministrationGateway] (#730 / #715 / #728).
 *
 * Every read and write re-checks the current interactive session lease and delegates authority
 * enforcement unconditionally to the Master.
 */
internal class LocalEndpointRoleTemplatesGateway(
    private val connection: LocalMasterClientConnection,
    private val owner: LocalClientIdentity,
    private val endpoint: LocalMasterAdministrationClient,
    private val requests: Mutex,
    private val management: LocalManagementGatewayAccess,
) : LocalRoleTemplatesAndPoliciesUiGateway {
    override val configured: Boolean = true

    override suspend fun listTemplates(
        includeArchived: Boolean,
        after: DomainId?,
        limit: Int,
    ): LocalRoleTemplateListResult = requests.withLock {
        if (limit !in 1..50) {
            return@withLock LocalRoleTemplateListResult.Unavailable(LocalServiceProblem.INVALID_INPUT)
        }
        try {
            management.withAccess { access ->
                management.requireGrant(access.view, LocalAdministrationDirectory.ACCOUNTS)
                access.checkCurrent()
                val reqBytes = LocalBranchRoleTemplateProfileV1.json
                    .encodeToString<LocalBranchRoleTemplateReadRequestV1>(
                        LocalBranchRoleTemplateReadRequestV1.ListAll(
                            includeArchived = includeArchived,
                            after = after,
                            limit = limit,
                        ),
                    ).encodeToByteArray()
                val reply = connection.endpoint.read(
                    access.lease.credentials,
                    ReadRequest(LocalBranchRoleTemplateProfileV1.READ_QUERY, StoredBytes(reqBytes)),
                )
                when (reply) {
                    is ReadReply.Data -> {
                        val parsed = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateReadResponseV1>(
                            reply.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
                        )
                        LocalRoleTemplateListResult.Available(parsed.templates, parsed.nextAfter)
                    }
                    is ReadReply.Unavailable -> LocalRoleTemplateListResult.Unavailable(mapReadFailure(reply.reason))
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: GatewayFailure) {
            LocalRoleTemplateListResult.Unavailable(failure.problem)
        } catch (failure: Exception) {
            logGatewayException("gateway.roles", "listTemplates", failure)
            LocalRoleTemplateListResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
        }
    }

    override suspend fun upsertTemplate(
        operationId: OperationId,
        template: BranchRoleTemplateV1,
        expectedRevision: Revision?,
    ): LocalRoleTemplateWriteResult = executeTemplateCommand(
        operationId = operationId,
        command = LocalBranchRoleTemplateCommandV1.Upsert(template, expectedRevision),
    )

    override suspend fun archiveTemplate(
        operationId: OperationId,
        templateId: DomainId,
        expectedRevision: Revision,
    ): LocalRoleTemplateWriteResult = executeTemplateCommand(
        operationId = operationId,
        command = LocalBranchRoleTemplateCommandV1.Archive(templateId, expectedRevision),
    )

    override suspend fun updateEmployeePolicy(
        requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalEmployeePolicyUpdateResult = requests.withLock {
        if (nextPolicy.scope != owner.scope || nextPolicy.revision.value == 0L) {
            return@withLock LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.INVALID_INPUT)
        }
        if (nextPolicy.actorId == owner.actorId) {
            return@withLock LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.DENIED)
        }
        try {
            management.withAccess { access ->
                management.requireGrant(access.view, LocalAdministrationDirectory.ACCOUNTS)
                access.checkCurrent()
                when (val result = endpoint.updateEmployeePolicy(access.lease.credentials, requestId, nextPolicy)) {
                    is LocalCredentialAdministrationResult.Applied -> {
                        if (result.eventId != requestId) {
                            LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
                        } else {
                            LocalEmployeePolicyUpdateResult.Applied(result.eventId, nextPolicy.revision)
                        }
                    }
                    LocalCredentialAdministrationResult.Denied ->
                        LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.DENIED)
                    LocalCredentialAdministrationResult.Busy ->
                        LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.RETRY_LATER)
                    LocalCredentialAdministrationResult.StorageUncertain ->
                        LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
                    LocalCredentialAdministrationResult.Unavailable ->
                        LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: GatewayFailure) {
            LocalEmployeePolicyUpdateResult.Unavailable(failure.problem)
        } catch (failure: Exception) {
            logGatewayException("gateway.roles", "updateEmployeePolicy", failure)
            LocalEmployeePolicyUpdateResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
        }
    }

    private suspend fun executeTemplateCommand(
        operationId: OperationId,
        command: LocalBranchRoleTemplateCommandV1,
    ): LocalRoleTemplateWriteResult = requests.withLock {
        try {
            management.withAccess { access ->
                management.requireGrant(access.view, LocalAdministrationDirectory.ACCOUNTS)
                access.checkCurrent()
                val payload = StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json
                        .encodeToString<LocalBranchRoleTemplateCommandV1>(command)
                        .encodeToByteArray(),
                )
                val request = MutationRequest(operationId, LocalBranchRoleTemplateProfileV1.WRITE_COMMAND, payload)
                val reply = when (val client = connection.endpoint) {
                    is LocalMasterClientResultAcceptance -> client.executeAccepting(access.lease.credentials, request) { }
                    else -> client.execute(access.lease.credentials, request)
                }
                when (reply) {
                    is MutationReply.Recorded -> {
                        if (reply.operationId != operationId || reply.originalActorId != owner.actorId) {
                            LocalRoleTemplateWriteResult.Unavailable(LocalServiceProblem.STORAGE_UNCERTAIN)
                        } else if (!reply.committed) {
                            LocalRoleTemplateWriteResult.Rejected(reply.code)
                        } else {
                            val result = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateWriteResultV1>(
                                reply.result.copyBytes().decodeToString(throwOnInvalidSequence = true),
                            )
                            LocalRoleTemplateWriteResult.Saved(result.template)
                        }
                    }
                    is MutationReply.Deferred -> LocalRoleTemplateWriteResult.Unavailable(mapDeferredReason(reply.reason))
                    is MutationReply.IdentityConflict -> LocalRoleTemplateWriteResult.Unavailable(LocalServiceProblem.INVALID_INPUT)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: GatewayFailure) {
            LocalRoleTemplateWriteResult.Unavailable(failure.problem)
        } catch (failure: Exception) {
            logGatewayException("gateway.roles", "executeTemplateCommand", failure)
            LocalRoleTemplateWriteResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
        }
    }

    private fun mapReadFailure(reason: ReadFailure): LocalServiceProblem = when (reason) {
        ReadFailure.AUTHORIZATION_DENIED -> LocalServiceProblem.DENIED
        ReadFailure.SERVICE_BUSY -> LocalServiceProblem.RETRY_LATER
        ReadFailure.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
        ReadFailure.MALFORMED_REQUEST, ReadFailure.WRONG_SCOPE -> LocalServiceProblem.INVALID_INPUT
        ReadFailure.UNKNOWN_QUERY, ReadFailure.WRITER_NOT_QUALIFIED -> LocalServiceProblem.UNAVAILABLE
    }

    private fun mapDeferredReason(reason: DeferredReason): LocalServiceProblem = when (reason) {
        DeferredReason.AUTHORIZATION_DENIED -> LocalServiceProblem.DENIED
        DeferredReason.SERVICE_BUSY -> LocalServiceProblem.RETRY_LATER
        DeferredReason.STORAGE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
        DeferredReason.MALFORMED_REQUEST, DeferredReason.WRONG_SCOPE -> LocalServiceProblem.INVALID_INPUT
        else -> LocalServiceProblem.UNAVAILABLE
    }
}

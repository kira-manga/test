package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Durable Master-side command & read handlers for Branch-Manager-customizable role templates
 * (#300 / #715).
 *
 * Stored in `aggregate_state` under kind [AGGREGATE_KIND] (zero Room schema migration; survives
 * cold Master reopen). Authorization is enforced purely by the current employee's activated
 * [SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION] / [PermissionVerb.ADMINISTER] grant — never by
 * hardcoded job titles.
 */
public object LocalBranchRoleTemplateProfileV1 {
    public val WRITE_COMMAND: CommandKey = CommandKey("local.security.role-template.write", 1)
    public val READ_QUERY: ReadKey = ReadKey("local.security.role-template.read", 1)
    public const val AGGREGATE_KIND: String = "local.security.role_template"
    public const val SCHEMA_TAG: String = "local.security.role_template/v1"
    public val json: Json = Json { ignoreUnknownKeys = false; encodeDefaults = true }
}

@Serializable
public sealed interface LocalBranchRoleTemplateCommandV1 {
    public val templateId: DomainId

    @Serializable
    @SerialName("UPSERT_TEMPLATE")
    public data class Upsert(
        public val template: BranchRoleTemplateV1,
        public val expectedRevision: Revision?,
    ) : LocalBranchRoleTemplateCommandV1 {
        override val templateId: DomainId get() = template.templateId
    }

    @Serializable
    @SerialName("ARCHIVE_TEMPLATE")
    public data class Archive(
        override val templateId: DomainId,
        public val expectedRevision: Revision,
    ) : LocalBranchRoleTemplateCommandV1
}

@Serializable
public sealed interface LocalBranchRoleTemplateReadRequestV1 {
    @Serializable
    @SerialName("GET_BY_ID")
    public data class GetById(public val templateId: DomainId) : LocalBranchRoleTemplateReadRequestV1

    @Serializable
    @SerialName("LIST_ALL")
    public data class ListAll(
        public val includeArchived: Boolean = false,
        public val after: DomainId? = null,
        public val limit: Int = 50,
    ) : LocalBranchRoleTemplateReadRequestV1 {
        init {
            require(limit in 1..50) { "limit must be in 1..50" }
        }
    }
}

@Serializable
public data class LocalBranchRoleTemplateReadResponseV1(
    public val templates: List<BranchRoleTemplateV1>,
    public val nextAfter: DomainId? = null,
)

@Serializable
public data class LocalBranchRoleTemplateWriteResultV1(
    public val template: BranchRoleTemplateV1,
    public val updatedBy: DomainId,
    public val updatedAt: UtcInstant,
)

public class LocalBranchRoleTemplateCommandHandlerV1 : MasterCommandHandler {
    override val key: CommandKey = LocalBranchRoleTemplateProfileV1.WRITE_COMMAND
    override val writableKinds: Set<String> = setOf(LocalBranchRoleTemplateProfileV1.AGGREGATE_KIND)
    override val claimNamespaces: Set<String> = emptySet()

    override fun normalize(input: StoredBytes): StoredBytes {
        val text = input.copyBytes().decodeToString(throwOnInvalidSequence = true)
        val cmd = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateCommandV1>(text)
        return StoredBytes(LocalBranchRoleTemplateProfileV1.json.encodeToString(cmd).encodeToByteArray())
    }

    override suspend fun prepare(
        normalized: StoredBytes,
        view: CommandReadView,
        context: CommandContext,
    ): PreparedMutation {
        val cmd = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateCommandV1>(
            normalized.copyBytes().decodeToString(throwOnInvalidSequence = true),
        )
        val aggregateKey = AggregateKey(LocalBranchRoleTemplateProfileV1.AGGREGATE_KIND, cmd.templateId)
        val existing = view.aggregate(aggregateKey)
        val existingTemplate = existing?.let {
            LocalBranchRoleTemplateProfileV1.json.decodeFromString<BranchRoleTemplateV1>(
                it.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
            )
        }
        val expectedRev = when (cmd) {
            is LocalBranchRoleTemplateCommandV1.Upsert -> cmd.expectedRevision
            is LocalBranchRoleTemplateCommandV1.Archive -> cmd.expectedRevision
        }
        val bindingRev = expectedRev ?: Revision(0)
        val reason = when (cmd) {
            is LocalBranchRoleTemplateCommandV1.Upsert -> "security.role_template.upsert"
            is LocalBranchRoleTemplateCommandV1.Archive -> "security.role_template.archive"
        }

        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = AuthorizationRequirement(
                permission = Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                scope = view.scope,
                binding = ActionBinding(cmd.templateId, bindingRev, context.semanticDigest, context.operationId, reason),
            )
            override val affectedResources: Set<RecoveryResourceKey> = setOf(
                RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
            )

            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                if (existing == null) {
                    if (cmd !is LocalBranchRoleTemplateCommandV1.Upsert || expectedRev != null) {
                        return ProposedOutcome.Reject(
                            "role_template.revision_conflict",
                            StoredBytes("role_template.revision_conflict".encodeToByteArray()),
                        )
                    }
                    if (cmd.template.revision != Revision(1)) {
                        return ProposedOutcome.Reject(
                            "role_template.initial_revision_invalid",
                            StoredBytes("role_template.initial_revision_invalid".encodeToByteArray()),
                        )
                    }
                    val storedPayload = StoredBytes(
                        LocalBranchRoleTemplateProfileV1.json.encodeToString(cmd.template).encodeToByteArray(),
                    )
                    val resultPayload = StoredBytes(
                        LocalBranchRoleTemplateProfileV1.json.encodeToString(
                            LocalBranchRoleTemplateWriteResultV1(cmd.template, authorization.actorId, recordedAt),
                        ).encodeToByteArray(),
                    )
                    return ProposedOutcome.Apply(
                        resultPayload,
                        listOf(AggregateChange(aggregateKey, null, LocalBranchRoleTemplateProfileV1.SCHEMA_TAG, storedPayload)),
                    )
                }

                if (expectedRev == null || existing.revision != expectedRev || existingTemplate == null) {
                    return ProposedOutcome.Reject(
                        "role_template.revision_conflict",
                        StoredBytes("role_template.revision_conflict".encodeToByteArray()),
                    )
                }
                val nextTemplate = when (cmd) {
                    is LocalBranchRoleTemplateCommandV1.Upsert -> {
                        if (cmd.template.revision != existing.revision.next()) {
                            return ProposedOutcome.Reject(
                                "role_template.next_revision_mismatch",
                                StoredBytes("role_template.next_revision_mismatch".encodeToByteArray()),
                            )
                        }
                        cmd.template
                    }
                    is LocalBranchRoleTemplateCommandV1.Archive -> existingTemplate.copy(
                        revision = existing.revision.next(),
                        archived = true,
                    )
                }
                val storedPayload = StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json.encodeToString(nextTemplate).encodeToByteArray(),
                )
                val resultPayload = StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json.encodeToString(
                        LocalBranchRoleTemplateWriteResultV1(nextTemplate, authorization.actorId, recordedAt),
                    ).encodeToByteArray(),
                )
                return ProposedOutcome.Apply(
                    resultPayload,
                    listOf(AggregateChange(aggregateKey, existing.revision, LocalBranchRoleTemplateProfileV1.SCHEMA_TAG, storedPayload)),
                )
            }
        }
    }
}

public class LocalBranchRoleTemplateReadHandlerV1 : MasterReadHandler {
    override val key: ReadKey = LocalBranchRoleTemplateProfileV1.READ_QUERY

    override fun normalize(input: StoredBytes): StoredBytes {
        val text = input.copyBytes().decodeToString(throwOnInvalidSequence = true)
        val req = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateReadRequestV1>(text)
        return StoredBytes(LocalBranchRoleTemplateProfileV1.json.encodeToString(req).encodeToByteArray())
    }

    override suspend fun prepare(
        normalized: StoredBytes,
        view: CommandReadView,
        context: ReadContext,
    ): PreparedRead {
        val req = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateReadRequestV1>(
            normalized.copyBytes().decodeToString(throwOnInvalidSequence = true),
        )
        val (templates, nextAfter) = when (req) {
            is LocalBranchRoleTemplateReadRequestV1.GetById -> {
                val row = view.aggregate(AggregateKey(LocalBranchRoleTemplateProfileV1.AGGREGATE_KIND, req.templateId))
                val found = if (row == null) emptyList() else listOf(
                    LocalBranchRoleTemplateProfileV1.json.decodeFromString<BranchRoleTemplateV1>(
                        row.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
                    ),
                )
                found to null
            }
            is LocalBranchRoleTemplateReadRequestV1.ListAll -> {
                val collected = mutableListOf<BranchRoleTemplateV1>()
                var cursor: DomainId? = req.after
                var scannedPages = 0
                var resumeAfter: DomainId? = null
                val maxScanPages = 4
                while (scannedPages < maxScanPages) {
                    val page = view.aggregateKeys(LocalBranchRoleTemplateProfileV1.AGGREGATE_KIND, after = cursor, limit = 50)
                    scannedPages++
                    if (page.keys.isEmpty()) {
                        resumeAfter = null
                        break
                    }
                    val ids = page.keys.map { it.id }
                    val rows = view.aggregates(LocalBranchRoleTemplateProfileV1.AGGREGATE_KIND, ids)
                    var hitLimit = false
                    for (idx in ids.indices) {
                        val id = ids[idx]
                        val stored = rows[id] ?: continue
                        val parsed = LocalBranchRoleTemplateProfileV1.json.decodeFromString<BranchRoleTemplateV1>(
                            stored.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
                        )
                        if (req.includeArchived || !parsed.archived) {
                            collected += parsed
                            if (collected.size == req.limit) {
                                val hasMoreInPage = idx + 1 < ids.size
                                resumeAfter = if (hasMoreInPage || page.nextAfter != null) id else null
                                hitLimit = true
                                break
                            }
                        }
                    }
                    if (hitLimit) break
                    cursor = page.nextAfter
                    resumeAfter = cursor
                    if (cursor == null) break
                }
                collected.toList() to resumeAfter
            }
        }
        val targetId = when (req) {
            is LocalBranchRoleTemplateReadRequestV1.GetById -> req.templateId
            is LocalBranchRoleTemplateReadRequestV1.ListAll -> context.scope.branchId
        }
        val required = AuthorizationRequirement(
            permission = Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
            scope = view.scope,
            binding = ActionBinding(
                documentId = targetId,
                revision = Revision(0),
                payloadDigest = context.semanticDigest,
                operationId = null,
                reasonCode = "security.role_template.read",
            ),
        )
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = listOf(required)

            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(
                    authorizations.size == 1 &&
                        authorizations.single().principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                        authorizations.single().isBoundTo(required, context.actorId),
                )
                return StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json.encodeToString(
                        LocalBranchRoleTemplateReadResponseV1(templates, nextAfter),
                    ).encodeToByteArray(),
                )
            }
        }
    }
}

/**
 * Signed runtime-history restart/reopen producer for [LocalBranchRoleTemplateProfileV1.WRITE_COMMAND].
 * Verifies the exact retained employee requirement (`LOCAL_ACCOUNT_ADMINISTRATION / ADMINISTER`),
 * canonical command normalization, before-cut revision linkage, and exact immutable aggregate/result
 * pair so cold reopen on self-owned native-history Masters joins role-template writes cleanly.
 */
public class LocalBranchRoleTemplateHistoryProducerV1 : RuntimeHistoryBusinessProducer {
    override val commands: Set<CommandKey> = setOf(LocalBranchRoleTemplateProfileV1.WRITE_COMMAND)

    override suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        if (command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND) return false
        val evidence = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (evidence.nativeOriginalProvenance != null ||
            evidence.command != LocalBranchRoleTemplateProfileV1.WRITE_COMMAND
        ) {
            return false
        }
        val normalizedBytes = evidence.normalized.copyBytes()
        val cmd = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateCommandV1>(
            normalizedBytes.decodeToString(throwOnInvalidSequence = true),
        )
        val canonicalNormalized = LocalBranchRoleTemplateProfileV1.json.encodeToString(cmd).encodeToByteArray()
        if (!normalizedBytes.contentEquals(canonicalNormalized)) return false

        val aggregateKey = AggregateKey(LocalBranchRoleTemplateProfileV1.AGGREGATE_KIND, cmd.templateId)
        val existing = command.aggregate(aggregateKey)
        val expectedRev = when (cmd) {
            is LocalBranchRoleTemplateCommandV1.Upsert -> cmd.expectedRevision
            is LocalBranchRoleTemplateCommandV1.Archive -> cmd.expectedRevision
        }
        val bindingRev = expectedRev ?: Revision(0)
        val reason = when (cmd) {
            is LocalBranchRoleTemplateCommandV1.Upsert -> "security.role_template.upsert"
            is LocalBranchRoleTemplateCommandV1.Archive -> "security.role_template.archive"
        }

        val expectedOutcome: ProposedOutcome = if (existing == null) {
            if (cmd !is LocalBranchRoleTemplateCommandV1.Upsert || expectedRev != null) {
                ProposedOutcome.Reject(
                    "role_template.revision_conflict",
                    StoredBytes("role_template.revision_conflict".encodeToByteArray()),
                )
            } else if (cmd.template.revision != Revision(1)) {
                ProposedOutcome.Reject(
                    "role_template.initial_revision_invalid",
                    StoredBytes("role_template.initial_revision_invalid".encodeToByteArray()),
                )
            } else {
                val storedPayload = StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json.encodeToString(cmd.template).encodeToByteArray(),
                )
                val resultPayload = StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json.encodeToString(
                        LocalBranchRoleTemplateWriteResultV1(cmd.template, command.actorId, command.recordedAt),
                    ).encodeToByteArray(),
                )
                ProposedOutcome.Apply(
                    resultPayload,
                    listOf(AggregateChange(aggregateKey, null, LocalBranchRoleTemplateProfileV1.SCHEMA_TAG, storedPayload)),
                )
            }
        } else {
            val existingTemplate = LocalBranchRoleTemplateProfileV1.json.decodeFromString<BranchRoleTemplateV1>(
                existing.payload.copyBytes().decodeToString(throwOnInvalidSequence = true),
            )
            if (expectedRev == null || existing.revision != expectedRev) {
                ProposedOutcome.Reject(
                    "role_template.revision_conflict",
                    StoredBytes("role_template.revision_conflict".encodeToByteArray()),
                )
            } else {
                val nextTemplate = when (cmd) {
                    is LocalBranchRoleTemplateCommandV1.Upsert -> {
                        if (cmd.template.revision != existing.revision.next()) null else cmd.template
                    }
                    is LocalBranchRoleTemplateCommandV1.Archive -> existingTemplate.copy(
                        revision = existing.revision.next(),
                        archived = true,
                    )
                }
                if (nextTemplate == null) {
                    ProposedOutcome.Reject(
                        "role_template.next_revision_mismatch",
                        StoredBytes("role_template.next_revision_mismatch".encodeToByteArray()),
                    )
                } else {
                    val storedPayload = StoredBytes(
                        LocalBranchRoleTemplateProfileV1.json.encodeToString(nextTemplate).encodeToByteArray(),
                    )
                    val resultPayload = StoredBytes(
                        LocalBranchRoleTemplateProfileV1.json.encodeToString(
                            LocalBranchRoleTemplateWriteResultV1(nextTemplate, command.actorId, command.recordedAt),
                        ).encodeToByteArray(),
                    )
                    ProposedOutcome.Apply(
                        resultPayload,
                        listOf(AggregateChange(aggregateKey, existing.revision, LocalBranchRoleTemplateProfileV1.SCHEMA_TAG, storedPayload)),
                    )
                }
            }
        }

        val resources = setOf(RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, command.actorId))
        command.requireRequirement(
            AuthorizationRequirement(
                permission = Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                scope = command.scope,
                binding = ActionBinding(cmd.templateId, bindingRev, command.semanticDigest, command.operationId, reason),
            ),
        )
        when (expectedOutcome) {
            is ProposedOutcome.Apply -> {
                if (!evidence.committed) return false
                command.requireLegacyEffects(expectedOutcome, resources)
            }
            is ProposedOutcome.Reject -> {
                if (evidence.committed) return false
                check(evidence.aggregateWrites.isEmpty() && evidence.claimChanges.isEmpty() && evidence.jobs.isEmpty())
                command.requireRoleTemplateRejection(expectedOutcome, resources)
            }
        }
        return true
    }
}

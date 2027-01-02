package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.AggregateChange
import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.BusinessFactRead
import com.ukkera.pos.database.ClaimChange
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.CommandContext
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.MasterCommandHandler
import com.ukkera.pos.database.MasterReadHandler
import com.ukkera.pos.database.PreparedMutation
import com.ukkera.pos.database.PreparedRead
import com.ukkera.pos.database.ProposedOutcome
import com.ukkera.pos.database.ReadContext
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.RetainedOriginalV2
import com.ukkera.pos.database.RuntimeHistoricalAuthority
import com.ukkera.pos.database.RuntimeHistoricalCommand
import com.ukkera.pos.database.RuntimeHistoryBusinessProducer
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.database.queryDigest
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.store.LocalCommerceOriginalRead
import com.ukkera.pos.sales.store.LocalSalesQuoteUnavailable
import com.ukkera.pos.sales.store.LocalSalesQuoteUnavailableReason
import com.ukkera.pos.security.ActionBinding
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.AuthorizedAction
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.serialization.Serializable
import kotlin.coroutines.cancellation.CancellationException

/**
 * Signed company-to-branch promotion catalog services (#870 Part 2).
 * Installs activation handler, protected read handler, and exact native-BEFORE history producer.
 */
public class LocalPromotionCatalogServices(signatures: CompanyPublicationSignatureVerifier) {
    private val commandValues: List<MasterCommandHandler> = listOf(LocalPromotionCatalogHandler(signatures))
    private val readValues: List<MasterReadHandler> = listOf(LocalPromotionCatalogReadHandler(signatures))
    public val commands: List<MasterCommandHandler> get() = commandValues.toList()
    public val reads: List<MasterReadHandler> get() = readValues.toList()
    internal val history: RuntimeHistoryBusinessProducer = LocalPromotionCatalogHistoryProducer(signatures)
}

@Serializable
internal data class PromotionCatalogRecordV1(
    val scope: BranchScope,
    val kind: String,
    val id: DomainId,
    val storageRevision: Revision,
    val operationId: OperationId,
    val activatedBy: DomainId,
    val policyRevision: Revision,
    val recordedAt: UtcInstant,
    val publication: LocalSignedPromotionCatalogV1,
) {
    override fun toString(): String = "PromotionCatalogRecordV1([REDACTED])"
}

internal data class LoadedPromotionCatalogV1(
    val storageRevision: Revision,
    val record: PromotionCatalogRecordV1,
    val resources: Set<RecoveryResourceKey>,
)

internal fun promotionCatalogResource(id: DomainId): RecoveryResourceKey =
    RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, id)

internal fun promotionCatalogPublicationClaim(publicationId: DomainId): ClaimKey =
    ClaimKey(LocalPromotionCatalogProfileV1.PUBLICATION_CLAIM, publicationId.value)

internal fun promotionCatalogSourceResources(signed: LocalSignedPromotionCatalogV1): Set<RecoveryResourceKey> {
    val def = signed.definition
    return buildSet {
        add(promotionCatalogResource(def.targetBranchId))
        add(promotionCatalogResource(def.catalogId))
        add(promotionCatalogResource(def.publicationId))
        add(promotionCatalogResource(signed.signingKeyId))
        for (group in def.groups) {
            add(promotionCatalogResource(group.groupId))
            group.compatibleGroupIds.forEach { add(promotionCatalogResource(it)) }
        }
        for (rule in def.rules) {
            add(promotionCatalogResource(rule.ruleId))
            add(promotionCatalogResource(rule.groupId))
            rule.eligibility.items.includedSkuIds.forEach { add(promotionCatalogResource(it)) }
            rule.eligibility.items.includedCategoryIds.forEach { add(promotionCatalogResource(it)) }
            rule.eligibility.items.excludedSkuIds.forEach { add(promotionCatalogResource(it)) }
            when (val benefit = rule.benefit) {
                is LocalPromotionBenefitV1.FixedPriceBundle -> {
                    add(promotionCatalogResource(benefit.disclosure.termsId))
                    benefit.requirements.forEach { add(promotionCatalogResource(it.skuId)) }
                }
                is LocalPromotionBenefitV1.BuyXGetY -> {
                    add(promotionCatalogResource(benefit.skuId))
                    add(promotionCatalogResource(benefit.disclosure.termsId))
                }
                else -> Unit
            }
        }
    }
}

internal fun promotionCatalogRecordResources(record: PromotionCatalogRecordV1): Set<RecoveryResourceKey> =
    promotionCatalogSourceResources(record.publication) + setOf(
        promotionCatalogResource(record.scope.branchId),
        promotionCatalogResource(record.id),
        promotionCatalogResource(record.activatedBy),
        promotionCatalogResource(DomainId(record.operationId.value)),
    )

internal fun promotionCatalogCommandResources(
    scope: BranchScope,
    actorId: DomainId,
    operationId: OperationId,
    signed: LocalSignedPromotionCatalogV1,
): Set<RecoveryResourceKey> =
    promotionCatalogSourceResources(signed) + setOf(
        promotionCatalogResource(scope.branchId),
        promotionCatalogResource(actorId),
        promotionCatalogResource(DomainId(operationId.value)),
    )

internal fun decodePromotionCatalogRecord(
    scope: BranchScope,
    key: AggregateKey,
    generation: Revision,
    schema: String,
    payload: StoredBytes,
    digest: PayloadDigest,
): PromotionCatalogRecordV1 {
    check(key.kind in setOf(LocalPromotionCatalogProfileV1.ACTIVE, LocalPromotionCatalogProfileV1.PUBLICATION) &&
        schema == LocalPromotionCatalogProfileV1.schema(key.kind) &&
        generation.value >= 1L &&
        promotionCatalogDigest(payload) == digest)
    val record = promotionCatalogDecode(payload, PromotionCatalogRecordV1.serializer())
    val def = record.publication.definition
    check(record.scope == scope && record.kind == key.kind && record.id == key.id &&
        record.storageRevision == generation &&
        def.company == scope.company() &&
        def.targetBranchId == scope.branchId)
    if (key.kind == LocalPromotionCatalogProfileV1.ACTIVE) {
        check(record.id == scope.branchId)
    } else {
        check(record.storageRevision == Revision(1) && record.id == def.publicationId)
    }
    return record
}

internal suspend fun readActivePromotionCatalog(
    view: BusinessFactRead,
    signatures: CompanyPublicationSignatureVerifier,
): LoadedPromotionCatalogV1? {
    val key = LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.ACTIVE, view.scope.branchId)
    val row = view.aggregate(key) ?: return null
    val record = decodePromotionCatalogRecord(view.scope, row.key, row.revision, row.schema, row.payload, row.digest)
    if (!LocalPromotionCatalogCodecV1.verify(record.publication, signatures)) {
        throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.ORIGINAL_PUBLICATION_UNAVAILABLE)
    }
    return LoadedPromotionCatalogV1(row.revision, record, promotionCatalogRecordResources(record))
}

/**
 * Unconditionally reads the branch's active promotion catalog key on the original source cut so
 * [com.ukkera.pos.sales.store.CommerceProof.requireSourceComplement] always accounts for either
 * the present catalog row or its explicit `CurrentAbsent` observation.
 */
internal suspend fun readOriginalActivePromotionCatalog(
    source: LocalCommerceOriginalRead,
    signatures: CompanyPublicationSignatureVerifier,
): LoadedPromotionCatalogV1? {
    val key = LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.ACTIVE, source.scope.branchId)
    val row = source.aggregate(key) ?: return null
    val record = decodePromotionCatalogRecord(source.scope, row.key, row.generation, row.schema, row.payload, row.digest)
    if (!LocalPromotionCatalogCodecV1.verify(record.publication, signatures)) {
        throw LocalSalesQuoteUnavailable(LocalSalesQuoteUnavailableReason.ORIGINAL_PUBLICATION_UNAVAILABLE)
    }
    return LoadedPromotionCatalogV1(row.generation, record, promotionCatalogRecordResources(record))
}

internal fun promotionCatalogActivationRequirement(
    scope: BranchScope,
    expectedActiveStorageRevision: Revision?,
    operationId: OperationId,
    semanticDigest: PayloadDigest,
): AuthorizationRequirement = AuthorizationRequirement(
    Permission(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER),
    scope,
    ActionBinding(
        scope.branchId,
        expectedActiveStorageRevision ?: Revision(0),
        semanticDigest,
        operationId,
        "catalog.promotions.activate",
    ),
)

internal fun promotionCatalogReject(
    code: String,
    definition: LocalPromotionCatalogV1,
): ProposedOutcome.Reject = ProposedOutcome.Reject(
    code,
    LocalPromotionCatalogCodecV1.encodeResult(
        LocalPromotionCatalogResultV1(code, definition.catalogId, definition.publicationId, null),
    ),
)

internal fun evaluatePromotionCatalogActivation(
    scope: BranchScope,
    operationId: OperationId,
    actorId: DomainId,
    policyRevision: Revision,
    recordedAt: UtcInstant,
    request: LocalPromotionCatalogRequestV1.Activate,
    signatureValid: Boolean,
    previousActiveRevision: Revision?,
    previousActive: PromotionCatalogRecordV1?,
    publicationAlreadyExists: Boolean,
    cursor: Pair<StoredAggregate, ConfigurationRecord>?,
): ProposedOutcome {
    val signed = request.publication
    val def = signed.definition
    return when {
        def.company != scope.company() ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.WRONG_COMPANY, def)
        def.targetBranchId != scope.branchId ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.WRONG_BRANCH, def)
        !signatureValid ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.SIGNATURE_INVALID, def)
        previousActiveRevision != request.expectedActiveStorageRevision ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.STALE_REVISION, def)
        publicationAlreadyExists ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.DUPLICATE_PUBLICATION, def)
        previousActive != null && def.revision <= previousActive.publication.definition.revision ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.NON_MONOTONIC_REVISION, def)
        recordedAt < def.effectiveFrom ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.NOT_YET_EFFECTIVE, def)
        def.effectiveUntil != null && recordedAt >= def.effectiveUntil ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.EXPIRED, def)
        previousActiveRevision?.value == Long.MAX_VALUE || cursor?.first?.revision?.value == Long.MAX_VALUE ->
            promotionCatalogReject(LocalPromotionCatalogProfileV1.CAPACITY_REQUIRED, def)
        else -> {
            val nextActiveRevision = previousActiveRevision?.next() ?: Revision(1)
            val activeRecord = PromotionCatalogRecordV1(
                scope = scope,
                kind = LocalPromotionCatalogProfileV1.ACTIVE,
                id = scope.branchId,
                storageRevision = nextActiveRevision,
                operationId = operationId,
                activatedBy = actorId,
                policyRevision = policyRevision,
                recordedAt = recordedAt,
                publication = signed,
            )
            val publicationRecord = PromotionCatalogRecordV1(
                scope = scope,
                kind = LocalPromotionCatalogProfileV1.PUBLICATION,
                id = def.publicationId,
                storageRevision = Revision(1),
                operationId = operationId,
                activatedBy = actorId,
                policyRevision = policyRevision,
                recordedAt = recordedAt,
                publication = signed,
            )
            val activePayload = boundedPromotionCatalogEncode(activeRecord, PromotionCatalogRecordV1.serializer())
                ?: return promotionCatalogReject(LocalPromotionCatalogProfileV1.CAPACITY_REQUIRED, def)
            val publicationPayload = boundedPromotionCatalogEncode(publicationRecord, PromotionCatalogRecordV1.serializer())
                ?: return promotionCatalogReject(LocalPromotionCatalogProfileV1.CAPACITY_REQUIRED, def)
            val activeChange = AggregateChange(
                LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.ACTIVE, scope.branchId),
                previousActiveRevision,
                LocalPromotionCatalogProfileV1.schema(LocalPromotionCatalogProfileV1.ACTIVE),
                activePayload,
            )
            val publicationChange = AggregateChange(
                LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.PUBLICATION, def.publicationId),
                null,
                LocalPromotionCatalogProfileV1.schema(LocalPromotionCatalogProfileV1.PUBLICATION),
                publicationPayload,
            )
            val cursorChange = cursor?.let { (cursorRow, cursorRec) ->
                val cursorPayload = boundedConfigurationRecord(
                    cursorRec.copy(
                        revision = cursorRec.revision.next(),
                        authorizedBy = actorId,
                        policyRevision = policyRevision,
                        recordedAt = recordedAt,
                    ),
                ) ?: return promotionCatalogReject(LocalPromotionCatalogProfileV1.CAPACITY_REQUIRED, def)
                AggregateChange(
                    cursorRow.key,
                    cursorRow.revision,
                    cursorRow.schema,
                    cursorPayload,
                )
            }
            val changes = (listOf(activeChange, publicationChange) + listOfNotNull(cursorChange))
                .sortedWith(compareBy<AggregateChange> { it.key.kind }.thenBy { it.key.id.value })
            val claims = listOf(
                ClaimChange.Acquire(promotionCatalogPublicationClaim(def.publicationId), def.publicationId),
            )
            val result = LocalPromotionCatalogCodecV1.encodeResult(
                LocalPromotionCatalogResultV1(
                    code = LocalPromotionCatalogProfileV1.ACTIVATED,
                    catalogId = def.catalogId,
                    publicationId = def.publicationId,
                    activeStorageRevision = nextActiveRevision,
                ),
            )
            ProposedOutcome.Apply(
                result = result,
                changes = changes,
                claims = claims,
                mustCommitBefore = def.effectiveUntil,
            )
        }
    }
}

public class LocalPromotionCatalogHandler(
    private val signatures: CompanyPublicationSignatureVerifier,
) : MasterCommandHandler {
    override val key: CommandKey = LocalPromotionCatalogProfileV1.COMMAND
    override val writableKinds: Set<String> = setOf(
        LocalPromotionCatalogProfileV1.ACTIVE,
        LocalPromotionCatalogProfileV1.PUBLICATION,
        LocalConfigurationProfile.CATALOG_CURSOR,
    )
    override val insertOnceKinds: Set<String> = setOf(LocalPromotionCatalogProfileV1.PUBLICATION)
    override val claimNamespaces: Set<String> = setOf(LocalPromotionCatalogProfileV1.PUBLICATION_CLAIM)

    override fun normalize(input: StoredBytes): StoredBytes = LocalPromotionCatalogCodecV1.normalize(input)

    override suspend fun prepare(
        normalized: StoredBytes,
        view: CommandReadView,
        context: CommandContext,
    ): PreparedMutation {
        check(context.scope == view.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalPromotionCatalogCodecV1.decode(normalized) as LocalPromotionCatalogRequestV1.Activate
        val signed = request.publication
        val def = signed.definition
        val activeKey = LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.ACTIVE, view.scope.branchId)
        val previousActiveRow = view.aggregate(activeKey)
        val previousActiveRecord = previousActiveRow?.let {
            decodePromotionCatalogRecord(view.scope, it.key, it.revision, it.schema, it.payload, it.digest).also { record ->
                check(LocalPromotionCatalogCodecV1.verify(record.publication, signatures)) {
                    "Stored active promotion catalog signature unavailable"
                }
            }
        }
        val pubKey = LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.PUBLICATION, def.publicationId)
        val existingPublication = view.aggregate(pubKey)
        val existingClaim = view.claim(promotionCatalogPublicationClaim(def.publicationId))
        val publicationExists = existingPublication != null || existingClaim != null
        val cursorKey = LocalConfigurationProfile.key(LocalConfigurationProfile.CATALOG_CURSOR, view.scope.branchId)
        val cursorRow = view.aggregate(cursorKey)
        val cursorRecord = cursorRow?.let {
            decodeRecord(view.scope, it).also { rec -> check(rec.body is ConfigurationBody.CatalogCursor) }
        }
        val cursorPair = if (cursorRow != null && cursorRecord != null) cursorRow to cursorRecord else null
        val signatureValid = def.company == context.scope.company() &&
            def.targetBranchId == context.scope.branchId &&
            LocalPromotionCatalogCodecV1.verify(signed, signatures)
        val required = promotionCatalogActivationRequirement(
            context.scope, request.expectedActiveStorageRevision, context.operationId, context.semanticDigest,
        )
        val footprint = promotionCatalogCommandResources(context.scope, context.originalActorId, context.operationId, signed) +
            previousActiveRecord?.let(::promotionCatalogRecordResources).orEmpty() +
            cursorRecord?.let { setOf(promotionCatalogResource(it.id), promotionCatalogResource(it.authorizedBy)) }.orEmpty()
        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = required
            override val affectedResources: Set<RecoveryResourceKey> = footprint.toSet()
            override val allowsActionApproval: Boolean = false

            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE &&
                    authorization.approvalId == null &&
                    authorization.isBoundTo(required, context.originalActorId))
                return evaluatePromotionCatalogActivation(
                    scope = context.scope,
                    operationId = context.operationId,
                    actorId = authorization.actorId,
                    policyRevision = authorization.policyRevision,
                    recordedAt = recordedAt,
                    request = request,
                    signatureValid = signatureValid,
                    previousActiveRevision = previousActiveRow?.revision,
                    previousActive = previousActiveRecord,
                    publicationAlreadyExists = publicationExists,
                    cursor = cursorPair,
                )
            }
        }
    }
}

public class LocalPromotionCatalogReadHandler(
    private val signatures: CompanyPublicationSignatureVerifier,
) : MasterReadHandler {
    override val key: ReadKey = LocalPromotionCatalogProfileV1.QUERY

    override fun normalize(input: StoredBytes): StoredBytes =
        LocalPromotionCatalogCodecV1.query(LocalPromotionCatalogCodecV1.decodeQuery(input))

    override suspend fun prepare(
        normalized: StoredBytes,
        view: CommandReadView,
        context: ReadContext,
    ): PreparedRead {
        check(context.scope == view.scope && context.key == key &&
            queryDigest(context.scope, context.actorId, key, normalized) == context.semanticDigest)
        val query = LocalPromotionCatalogCodecV1.decodeQuery(normalized)
        val (kind, id) = when (query) {
            is LocalPromotionCatalogQueryV1.Active -> LocalPromotionCatalogProfileV1.ACTIVE to view.scope.branchId
            is LocalPromotionCatalogQueryV1.Publication -> LocalPromotionCatalogProfileV1.PUBLICATION to query.publicationId
        }
        val row = view.aggregate(LocalPromotionCatalogProfileV1.key(kind, id))
        val loaded = row?.let {
            try {
                val record = decodePromotionCatalogRecord(view.scope, it.key, it.revision, it.schema, it.payload, it.digest)
                val authentic = LocalPromotionCatalogCodecV1.verify(record.publication, signatures)
                record to authentic
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null to false
            }
        }
        val required = AuthorizationRequirement(
            Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
            view.scope,
        )
        return object : PreparedRead() {
            override val requirements: List<AuthorizationRequirement> = listOf(required)

            override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes {
                check(authorizations.size == 1 && authorizations.single().isBoundTo(required, context.actorId))
                val reply = when {
                    row == null -> LocalPromotionCatalogReadReplyV1("ABSENT", null)
                    loaded == null || loaded.first == null || !loaded.second ->
                        LocalPromotionCatalogReadReplyV1("SOURCE_UNAVAILABLE", null)
                    else -> {
                        val record = checkNotNull(loaded.first)
                        val def = record.publication.definition
                        val effectiveNow = observedAt >= def.effectiveFrom &&
                            (def.effectiveUntil == null || observedAt < def.effectiveUntil)
                        val status = if (query is LocalPromotionCatalogQueryV1.Active) "ACTIVE" else "PUBLICATION"
                        LocalPromotionCatalogReadReplyV1(
                            status = status,
                            catalog = LocalPromotionCatalogViewV1(
                                catalogId = def.catalogId,
                                publicationId = def.publicationId,
                                revision = def.revision,
                                activeStorageRevision = record.storageRevision,
                                currency = def.currency,
                                effectiveFrom = def.effectiveFrom,
                                effectiveUntil = def.effectiveUntil,
                                groups = def.groups.toList(),
                                rules = def.rules.toList(),
                                automaticStackingPairs = def.automaticStackingPairs.toList(),
                                manualStackingGroupIds = def.manualStackingGroupIds.toList(),
                                activatedBy = record.activatedBy,
                                activatedAt = record.recordedAt,
                                effectiveNow = effectiveNow,
                            ),
                        )
                    }
                }
                return LocalPromotionCatalogCodecV1.encodeReadReply(reply)
            }
        }
    }
}

internal class LocalPromotionCatalogHistoryProducer(
    private val signatures: CompanyPublicationSignatureVerifier,
) : RuntimeHistoryBusinessProducer {
    override val commands: Set<CommandKey> = setOf(LocalPromotionCatalogProfileV1.COMMAND)

    override suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        if (command.command !in commands || command.authority != RuntimeHistoricalAuthority.EMPLOYEE_COMMAND ||
            command.supervisorReview != null) return false
        val retained = (command.original as? RetainedOriginalV2.Legacy)?.evidence ?: return false
        if (retained.nativeOriginalProvenance != null || !retained.committed) return false
        check(semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)
        val request = LocalPromotionCatalogCodecV1.decode(command.normalized) as? LocalPromotionCatalogRequestV1.Activate
            ?: return false
        val signed = request.publication
        val def = signed.definition
        val signatureValid = def.company == command.scope.company() &&
            def.targetBranchId == command.scope.branchId &&
            LocalPromotionCatalogCodecV1.verify(signed, signatures)
        if (!signatureValid) return false
        val activeKey = LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.ACTIVE, command.scope.branchId)
        val previousActiveRow = command.aggregate(activeKey)
        val previousActiveRecord = previousActiveRow?.let {
            decodePromotionCatalogRecord(command.scope, it.key, it.revision, it.schema, it.payload, it.digest).also { record ->
                if (!LocalPromotionCatalogCodecV1.verify(record.publication, signatures)) return false
            }
        }
        val pubKey = LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.PUBLICATION, def.publicationId)
        val publicationExists = command.aggregate(pubKey) != null ||
            command.claim(promotionCatalogPublicationClaim(def.publicationId)) != null
        val cursorKey = LocalConfigurationProfile.key(LocalConfigurationProfile.CATALOG_CURSOR, command.scope.branchId)
        val cursorRow = command.aggregate(cursorKey)
        val cursorRecord = cursorRow?.let {
            decodeRecord(command.scope, it).also { rec -> check(rec.body is ConfigurationBody.CatalogCursor) }
        }
        val cursorPair = if (cursorRow != null && cursorRecord != null) cursorRow to cursorRecord else null
        val required = promotionCatalogActivationRequirement(
            command.scope, request.expectedActiveStorageRevision, command.operationId, command.semanticDigest,
        )
        val resources = promotionCatalogCommandResources(command.scope, command.actorId, command.operationId, signed) +
            previousActiveRecord?.let(::promotionCatalogRecordResources).orEmpty() +
            cursorRecord?.let { setOf(promotionCatalogResource(it.id), promotionCatalogResource(it.authorizedBy)) }.orEmpty()
        command.requireRequirement(required)
        val outcome = evaluatePromotionCatalogActivation(
            scope = command.scope,
            operationId = command.operationId,
            actorId = command.actorId,
            policyRevision = command.policyRevision,
            recordedAt = command.recordedAt,
            request = request,
            signatureValid = true,
            previousActiveRevision = previousActiveRow?.revision,
            previousActive = previousActiveRecord,
            publicationAlreadyExists = publicationExists,
            cursor = cursorPair,
        ) as? ProposedOutcome.Apply ?: return false
        command.requireLegacyEffects(outcome, resources)
        return true
    }
}

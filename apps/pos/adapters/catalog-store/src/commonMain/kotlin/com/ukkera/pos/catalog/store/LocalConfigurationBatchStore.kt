package com.ukkera.pos.catalog.store

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.serialization.Serializable

/**
 * Additive bounded batch SKU activation contract (`local.configuration.batch.write/v1`).
 * Installs up to [MAX_SKUS_PER_BATCH] head-signed SKUs atomically inside one Room transaction
 * using O(1) indexed unit consistency (`local.catalog.unit-index`) instead of O(N) full-table
 * scans, while writing the exact canonical `SKU`, `PUBLICATION`, `CATALOG_CURSOR`, price-history,
 * and identifier-claim rows consumed by every existing retail, food, stock, and lookup path.
 */
public object LocalConfigurationBatchProfileV1 {
    public const val MAX_SKUS_PER_BATCH: Int = 20
    internal const val MAX_BATCH_EFFECTS: Int = 128
}

@Serializable
public data class LocalConfigurationBatchRequestV1(
    public val publications: List<LocalSignedSkuV1>,
) {
    init {
        require(publications.size in 1..LocalConfigurationBatchProfileV1.MAX_SKUS_PER_BATCH)
        require(publications.map { it.definition.skuId }.distinct().size == publications.size)
        require(publications.map { it.definition.publicationId }.distinct().size == publications.size)
    }
}

@Serializable
public data class LocalConfigurationBatchResultV1(
    public val code: String,
    public val installedCount: Int,
    public val catalogRevision: Revision?,
)

public object LocalConfigurationBatchCodec {
    public fun encode(request: LocalConfigurationBatchRequestV1): StoredBytes =
        encodeValue(request, LocalConfigurationBatchRequestV1.serializer())

    public fun decode(bytes: StoredBytes): LocalConfigurationBatchRequestV1 =
        decodeValue(bytes, LocalConfigurationBatchRequestV1.serializer())

    public fun decodeResult(bytes: StoredBytes): LocalConfigurationBatchResultV1 =
        decodeValue(bytes, LocalConfigurationBatchResultV1.serializer())

    public fun command(operationId: OperationId, request: LocalConfigurationBatchRequestV1): MutationRequest =
        MutationRequest(operationId, LocalConfigurationProfile.BATCH_COMMAND, encode(request))
}

/** O(1) persisted branch unit-definition index preventing unit/code mutation or legacy reuse. */
@Serializable
internal data class CatalogUnitIndexRecordV1(
    val scope: BranchScope,
    val unitId: DomainId,
    val isLegacy: Boolean,
    val definition: @Serializable(with = LocalCatalogUnitSerializer::class) CatalogUnit? = null,
) {
    init {
        if (isLegacy) require(definition == null) else require(definition != null && definition.id == unitId)
    }
}

internal fun decodeCatalogUnitIndex(scope: BranchScope, row: StoredAggregate): CatalogUnitIndexRecordV1 {
    check(row.key.kind == LocalConfigurationProfile.UNIT_INDEX &&
        row.schema == LocalConfigurationProfile.schema(LocalConfigurationProfile.UNIT_INDEX) &&
        row.revision == Revision(1))
    val record = decodeValue(row.payload, CatalogUnitIndexRecordV1.serializer())
    check(record.scope == scope && record.unitId == row.key.id &&
        encodeValue(record, CatalogUnitIndexRecordV1.serializer()) == row.payload)
    return record
}

internal fun unitCodeClaim(unit: CatalogUnit): ClaimKey =
    ClaimKey(LocalConfigurationProfile.SOURCE_CLAIM, "unit-code/${unit.code.normalizedKey}")

/**
 * Branch-level sentinel claim proving that every catalog publication on this branch was
 * installed through the O(1) indexed batch path from the first publication onward. Prevents
 * mixed V1 <-> batch catalog sequences from bypassing unit immutability, code uniqueness,
 * or legacy raw-unit identity checks.
 */
internal val BATCH_UNIT_INDEX_MODE_CLAIM: ClaimKey =
    ClaimKey(LocalConfigurationProfile.SOURCE_CLAIM, "unit-index/batch-mode")

/**
 * Genuine Master command handler for bounded batch SKU activation. Enforces current Master
 * `CATALOG_ACTIVATE` authorization, Ed25519 signature verification via [signatures], O(1) unit
 * consistency via [LocalConfigurationProfile.UNIT_INDEX], identifier uniqueness, and company
 * price history atomically in one transaction.
 */
public class LocalConfigurationBatchHandler(
    private val signatures: CompanyPublicationSignatureVerifier,
    private val publications: LocalCompanyBusinessPublications? = null,
) : MasterCommandHandler {
    override val key: CommandKey = LocalConfigurationProfile.BATCH_COMMAND
    override val writableKinds: Set<String> = setOf(
        LocalConfigurationProfile.SKU,
        LocalConfigurationProfile.PUBLICATION,
        LocalConfigurationProfile.CATALOG_CURSOR,
        LocalConfigurationProfile.UNIT_INDEX,
    ) + LocalPricingProfile.historyKinds
    override val claimNamespaces: Set<String> = setOf(
        LocalConfigurationProfile.SOURCE_CLAIM,
        LocalPricingProfile.VERSION_CLAIM,
    )
    override val insertOnceKinds: Set<String> = setOf(
        LocalConfigurationProfile.PUBLICATION,
        LocalConfigurationProfile.UNIT_INDEX,
    )

    override fun normalize(input: StoredBytes): StoredBytes =
        LocalConfigurationBatchCodec.encode(LocalConfigurationBatchCodec.decode(input))

    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(context.scope == view.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalConfigurationBatchCodec.decode(normalized)
        val resources = mutableSetOf(
            RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
            RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, view.scope.branchId),
        )
        val cursorKey = LocalConfigurationProfile.key(LocalConfigurationProfile.CATALOG_CURSOR, view.scope.branchId)
        val cursorRow = view.aggregate(cursorKey)
        val oldCursor = cursorRow?.let { decodeRecord(view.scope, it) }
        check(oldCursor == null || oldCursor.body is ConfigurationBody.CatalogCursor)
        oldCursor?.let {
            resources += priceResource(it.id)
            resources += priceResource(it.authorizedBy)
        }
        val cursorRevision = oldCursor?.revision ?: Revision(0)
        val required = AuthorizationRequirement(
            Permission(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER),
            context.scope,
            ActionBinding(view.scope.branchId, cursorRevision, context.semanticDigest, context.operationId, "local.configuration.batch"),
            LimitUse.NotApplicable,
        )

        val sharedPriceIndex = readPriceHistoryIndex(view)
        val batchModeOwner = view.claim(BATCH_UNIT_INDEX_MODE_CLAIM)
        val hasRetainedPublications = if (sharedPriceIndex == null || batchModeOwner == null) {
            val page = view.aggregateKeys(LocalConfigurationProfile.PUBLICATION, limit = 1)
            page.keys.isNotEmpty() || page.nextAfter != null
        } else false
        val hasExistingUnitIndex = if (batchModeOwner == null) {
            val page = view.aggregateKeys(LocalConfigurationProfile.UNIT_INDEX, limit = 1)
            page.keys.isNotEmpty() || page.nextAfter != null
        } else false
        var rejection: String? = when {
            batchModeOwner != null && batchModeOwner != view.scope.branchId -> "catalog.unit_index_required"
            batchModeOwner == null && (oldCursor != null || hasRetainedPublications || hasExistingUnitIndex) -> "catalog.unit_index_required"
            else -> null
        }

        val inBatchUnits = mutableMapOf<DomainId, CatalogUnitIndexRecordV1>()
        val inBatchUnitCodes = mutableMapOf<String, DomainId>()
        val inBatchClaims = mutableMapOf<ClaimKey, DomainId>()
        val newUnitChanges = mutableListOf<AggregateChange>()
        val newClaims = mutableListOf<ClaimChange>()
        if (batchModeOwner == null && rejection == null) {
            inBatchClaims[BATCH_UNIT_INDEX_MODE_CLAIM] = view.scope.branchId
            newClaims += ClaimChange.Acquire(BATCH_UNIT_INDEX_MODE_CLAIM, view.scope.branchId)
        }

        data class PreparedSkuItem(
            val signed: LocalSignedSkuV1,
            val oldRow: StoredAggregate?,
            val previous: ConfigurationRecord?,
            val priceHistory: PreparedCompanyPriceHistory,
        )

        val preparedItems = mutableListOf<PreparedSkuItem>()
        var emittedPriceIndexInit = false

        for (signed in request.publications) {
            val sku = signed.definition
            val skuKey = LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, sku.skuId)
            val oldRow = view.aggregate(skuKey)
            val previous = oldRow?.let { decodeRecord(view.scope, it) }
            val oldSku = (previous?.body as? ConfigurationBody.Sku)?.value?.definition
            if (previous != null && oldSku == null) error("Invalid catalog storage")
            previous?.let {
                resources += priceResource(it.id)
                resources += priceResource(it.authorizedBy)
                resources += companySourceResources(it, emptyList())
            }

            val bytes = LocalConfigurationCodec.canonicalPublication(sku)
            val publicationAuthenticated = try {
                sku.company == view.scope.company() &&
                    (publications == null || publications.trust.isCatalogBatchKey(sku.company, signed.signingKeyId)) &&
                    signatures.verify(sku.company, signed.signingKeyId, bytes, signed.signatureHex)
            } finally {
                bytes.fill(0)
            }

            var unitRejection = localCatalogUnitShapeRejection(sku)
            // Dimensional unit conversions require the V1 conversion authority path (no O(1) conversion index yet).
            if (unitRejection == null && (sku.conversions.isNotEmpty() || oldSku?.conversions.orEmpty().isNotEmpty())) {
                unitRejection = "catalog.conversion_definition_required"
            }
            if (unitRejection == null) {
                if (sku.unitDefinitions == null) {
                    if (oldSku?.unitDefinitions != null) {
                        unitRejection = "catalog.unit_definitions_required"
                    } else {
                        val legacyKey = LocalConfigurationProfile.key(LocalConfigurationProfile.UNIT_INDEX, sku.baseUnitId)
                        val existing = inBatchUnits[sku.baseUnitId] ?: view.aggregate(legacyKey)?.let { decodeCatalogUnitIndex(view.scope, it) }
                        if (existing != null) {
                            inBatchUnits[sku.baseUnitId] = existing
                            if (!existing.isLegacy) unitRejection = "catalog.legacy_unit_identity"
                        } else {
                            val rec = CatalogUnitIndexRecordV1(view.scope, sku.baseUnitId, isLegacy = true, definition = null)
                            inBatchUnits[sku.baseUnitId] = rec
                            newUnitChanges += AggregateChange(
                                legacyKey, null,
                                LocalConfigurationProfile.schema(LocalConfigurationProfile.UNIT_INDEX),
                                encodeValue(rec, CatalogUnitIndexRecordV1.serializer()),
                            )
                        }
                    }
                } else {
                    for (unit in sku.unitDefinitions) {
                        val unitKey = LocalConfigurationProfile.key(LocalConfigurationProfile.UNIT_INDEX, unit.id)
                        val existing = inBatchUnits[unit.id] ?: view.aggregate(unitKey)?.let { decodeCatalogUnitIndex(view.scope, it) }
                        if (existing != null) {
                            inBatchUnits[unit.id] = existing
                            if (existing.isLegacy) {
                                unitRejection = "catalog.legacy_unit_identity"
                                break
                            }
                            if (existing.definition != unit) {
                                unitRejection = "catalog.unit_definition_conflict"
                                break
                            }
                        } else {
                            val codeClaim = unitCodeClaim(unit)
                            val existingCodeOwner = inBatchUnitCodes[unit.code.normalizedKey] ?: view.claim(codeClaim)
                            if (existingCodeOwner != null && existingCodeOwner != unit.id) {
                                unitRejection = "catalog.unit_definition_conflict"
                                break
                            }
                            val rec = CatalogUnitIndexRecordV1(view.scope, unit.id, isLegacy = false, definition = unit)
                            inBatchUnits[unit.id] = rec
                            inBatchUnitCodes[unit.code.normalizedKey] = unit.id
                            newUnitChanges += AggregateChange(
                                unitKey, null,
                                LocalConfigurationProfile.schema(LocalConfigurationProfile.UNIT_INDEX),
                                encodeValue(rec, CatalogUnitIndexRecordV1.serializer()),
                            )
                            if (existingCodeOwner == null && codeClaim !in inBatchClaims) {
                                inBatchClaims[codeClaim] = unit.id
                                newClaims += ClaimChange.Acquire(codeClaim, unit.id)
                            }
                        }
                    }
                }
            }

            // Product definitions with variant matrices require the V1 product authority path.
            val productRejection = if (sku.productDefinition != null || sku.variantValues != null ||
                oldSku?.productDefinition != null || oldSku?.variantValues != null) {
                "catalog.product_definition_required"
            } else null

            // Price history per SKU, deduplicating the branch-wide HISTORY_INDEX creation across items in the batch.
            val append = preparePriceHistoryAppend(view, sku.skuId, context, eventId = sku.publicationId)
            if (sharedPriceIndex?.second?.state == PriceHistoryIndexState.COMPLETE && oldSku != null &&
                view.aggregate(LocalPricingProfile.key(LocalPricingProfile.HISTORY_HEAD, sku.skuId)) == null) {
                error("Completed company-price index lost SKU history")
            }
            val rules = (sku.prices + oldSku?.prices.orEmpty()).distinctBy { it.ruleId }.map { rule ->
                CompanyPriceHistoryRuleSources(
                    rule.ruleId,
                    readPricePolicy(view, sku.skuId, rule.ruleId, signatures),
                    readBranchPrice(view, sku.skuId, rule.ruleId),
                )
            }
            val prices = sku.prices.map { price ->
                CompanyPriceHistoryPriceSources(
                    price,
                    preparePriceVersion(view, sku.skuId, sku.publicationId, price, signatures),
                    readPriceHighWater(view, sku.skuId, price.ruleId, signatures),
                )
            }
            val priceHistory = prepareCompanyPriceHistory(
                view.scope, signed, oldSku,
                CompanyPriceHistoryInputs(sharedPriceIndex, append, hasRetainedPublications, rules, prices),
                skipIndexInit = emittedPriceIndexInit,
            )
            if (sharedPriceIndex == null && !emittedPriceIndexInit && priceHistory.rejection == null) {
                emittedPriceIndexInit = true
            }
            resources += priceHistory.resources
            for (c in priceHistory.claims) {
                if (c is ClaimChange.Acquire) {
                    val prevOwner = inBatchClaims.put(c.key, c.ownerId)
                    if (prevOwner != null && prevOwner != c.ownerId) {
                        rejection = "catalog.price_history_conflict"
                    } else if (prevOwner == null) {
                        newClaims += c
                    }
                } else {
                    newClaims += c
                }
            }

            val publicationKey = LocalConfigurationProfile.key(LocalConfigurationProfile.PUBLICATION, sku.publicationId)
            val alreadyInstalled = view.aggregate(publicationKey) != null
            val identities = listOf("sku-code/${sku.code}") + sku.barcodes.map { "barcode/$it" }
            val identifierOwners = mutableListOf<DomainId?>()
            for (identity in identities) {
                val claim = ClaimKey(LocalConfigurationProfile.SOURCE_CLAIM, identity)
                val owner = inBatchClaims[claim] ?: view.claim(claim)
                identifierOwners += owner
                if (owner == null) {
                    inBatchClaims[claim] = sku.skuId
                    newClaims += ClaimChange.Acquire(claim, sku.skuId)
                }
            }

            val itemRejection = localCompanySkuPreparationRejection(
                sku, oldSku, publicationAuthenticated, unitRejection, priceHistory.rejection,
                alreadyInstalled, identifierOwners, productRejection,
            )
            if (rejection == null && itemRejection != null) {
                rejection = itemRejection
            }

            resources += RecoveryResourceKey(RecoveryResourceKind.STOCK, sku.skuId)
            resources += priceResource(sku.skuId)
            resources += priceResource(sku.productId)
            resources += priceResource(sku.publicationId)
            resources += localCatalogUnitResources(sku)
            oldSku?.let {
                resources += localCatalogUnitResources(it)
                resources += priceResource(it.publicationId)
            }
            for (promise in listOfNotNull(sku.returnPromise, oldSku?.returnPromise)) {
                resources += priceResource(promise.policyId)
            }
            for (price in sku.prices + oldSku?.prices.orEmpty()) {
                resources += priceResource(price.ruleId)
                resources += priceResource(price.tax.policyId)
            }

            preparedItems += PreparedSkuItem(signed, oldRow, previous, priceHistory)
        }

        return object : PreparedMutation() {
            override val requirement: AuthorizationRequirement = required
            override val affectedResources: Set<RecoveryResourceKey> = resources.toSet()

            override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
                check(authorization.isBoundTo(required, context.originalActorId))
                if (rejection != null) return batchReject(rejection!!)
                if (cursorRow?.revision?.value == Long.MAX_VALUE) return batchReject("configuration.capacity_required")
                val changes = mutableListOf<AggregateChange>()
                changes += newUnitChanges
                var maxCompanyRevision = (oldCursor?.body as? ConfigurationBody.CatalogCursor)?.latestObservedCompanyRevision
                for (item in preparedItems) {
                    if (item.oldRow?.revision?.value == Long.MAX_VALUE) return batchReject("configuration.capacity_required")
                    val sku = item.signed.definition
                    val nextRev = item.previous?.revision?.next() ?: Revision(0)
                    val record = ConfigurationRecord(
                        context.scope, LocalConfigurationProfile.SKU, sku.skuId, nextRev,
                        ConfigurationBody.Sku(item.signed), authorization.actorId, authorization.policyRevision, recordedAt,
                    )
                    val encodedSku = boundedConfigurationRecord(record) ?: return batchReject("configuration.capacity_required")
                    val encodedPub = boundedConfigurationRecord(
                        record.copy(kind = LocalConfigurationProfile.PUBLICATION, id = sku.publicationId, revision = Revision(0)),
                    ) ?: return batchReject("configuration.capacity_required")
                    changes += AggregateChange(
                        LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, sku.skuId),
                        item.oldRow?.revision,
                        LocalConfigurationProfile.schema(LocalConfigurationProfile.SKU),
                        encodedSku,
                    )
                    changes += AggregateChange(
                        LocalConfigurationProfile.key(LocalConfigurationProfile.PUBLICATION, sku.publicationId),
                        null,
                        LocalConfigurationProfile.schema(LocalConfigurationProfile.PUBLICATION),
                        encodedPub,
                    )
                    changes += item.priceHistory.changes(context, authorization, recordedAt)
                    if (maxCompanyRevision == null || sku.catalogRevision > maxCompanyRevision) {
                        maxCompanyRevision = sku.catalogRevision
                    }
                }
                val nextCursorRev = oldCursor?.revision?.next() ?: Revision(0)
                val cursor = ConfigurationRecord(
                    view.scope, LocalConfigurationProfile.CATALOG_CURSOR, cursorKey.id, nextCursorRev,
                    ConfigurationBody.CatalogCursor(checkNotNull(maxCompanyRevision)),
                    authorization.actorId, authorization.policyRevision, recordedAt,
                )
                changes += AggregateChange(
                    cursorKey, cursorRow?.revision,
                    LocalConfigurationProfile.schema(LocalConfigurationProfile.CATALOG_CURSOR),
                    encodeValue(cursor, ConfigurationRecord.serializer()),
                )
                if (changes.size > LocalConfigurationBatchProfileV1.MAX_BATCH_EFFECTS ||
                    newClaims.size > LocalConfigurationBatchProfileV1.MAX_BATCH_EFFECTS) {
                    return batchReject("configuration.capacity_required")
                }
                val result = encodeValue(
                    LocalConfigurationBatchResultV1("configuration.batch.applied", preparedItems.size, nextCursorRev),
                    LocalConfigurationBatchResultV1.serializer(),
                )
                return ProposedOutcome.Apply(result, changes, newClaims)
            }
        }
    }
}

private fun batchReject(code: String): ProposedOutcome.Reject = ProposedOutcome.Reject(
    code,
    encodeValue(LocalConfigurationBatchResultV1(code, 0, null), LocalConfigurationBatchResultV1.serializer()),
)

/**
 * Cold-reopen history producer for `local.configuration.batch.write/v1`. Reconstructs and verifies
 * every batch SKU install in O(1) per SKU from exact native BEFORE point sources, with zero
 * full-table scans.
 */
internal class LocalConfigurationBatchHistoryProducer(
    private val signatures: CompanyPublicationSignatureVerifier,
    private val publications: LocalCompanyBusinessPublications? = null,
) : RuntimeHistoryBusinessProducer {
    private val priceHistory = LocalCompanyPriceHistory()
    override val commands: Set<CommandKey> = setOf(LocalConfigurationProfile.BATCH_COMMAND)

    override suspend fun join(command: RuntimeHistoricalCommand): Boolean {
        val original = command.original as? RetainedOriginalV2.Legacy ?: return false
        if (command.command !in commands || original.evidence.nativeOriginalProvenance != null) return false
        if (!original.evidence.committed) {
            val request = LocalConfigurationBatchCodec.decode(command.normalized)
            check(LocalConfigurationBatchCodec.encode(request) == command.normalized)
            return false
        }
        val request = LocalConfigurationBatchCodec.decode(command.normalized)
        return joinCommitted(NativeBusinessOriginalProgram(command), request)
    }

    internal suspend fun joinCommitted(
        command: BusinessOriginalProgram,
        request: LocalConfigurationBatchRequestV1 = LocalConfigurationBatchCodec.decode(command.normalized),
    ): Boolean {
        check(command.command == LocalConfigurationProfile.BATCH_COMMAND && command.evidence.committed &&
            command.evidence.nativeOriginalProvenance == null &&
            LocalConfigurationBatchCodec.encode(request) == command.normalized &&
            semanticDigest(command.scope, command.actorId, command.command, command.normalized) == command.semanticDigest)

        val resources = mutableSetOf(
            priceResource(command.actorId),
            priceResource(command.scope.branchId),
        )
        val cursorKey = LocalConfigurationProfile.key(LocalConfigurationProfile.CATALOG_CURSOR, command.scope.branchId)
        val cursorRow = command.aggregate(cursorKey)
        val oldCursor = cursorRow?.let { decodeRecord(command.scope, it) }
        check(oldCursor == null || oldCursor.body is ConfigurationBody.CatalogCursor)
        oldCursor?.let {
            resources += priceResource(it.id)
            resources += priceResource(it.authorizedBy)
        }
        command.requireRequirement(
            AuthorizationRequirement(
                Permission(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER),
                command.scope,
                ActionBinding(
                    command.scope.branchId, oldCursor?.revision ?: Revision(0),
                    command.semanticDigest, command.operationId, "local.configuration.batch",
                ),
                LimitUse.NotApplicable,
            ),
        )
        check(cursorRow?.revision?.value != Long.MAX_VALUE)

        val sources = LocalPricingSourceReader.original(command)
        val prefetchAggregates = ArrayList<AggregateKey>(1 + request.publications.size * 3)
        val prefetchClaims = ArrayList<ClaimKey>(1 + request.publications.size)
        prefetchAggregates += LocalPricingProfile.key(LocalPricingProfile.HISTORY_INDEX, command.scope.branchId)
        prefetchClaims += BATCH_UNIT_INDEX_MODE_CLAIM
        val companyScope = command.scope.company()
        for (signed in request.publications) {
            val sku = signed.definition
            if (sku.unitDefinitions == null) {
                prefetchAggregates += LocalConfigurationProfile.key(LocalConfigurationProfile.UNIT_INDEX, sku.baseUnitId)
            } else {
                for (unit in sku.unitDefinitions) {
                    prefetchAggregates += LocalConfigurationProfile.key(LocalConfigurationProfile.UNIT_INDEX, unit.id)
                    prefetchClaims += unitCodeClaim(unit)
                }
            }
            for (price in sku.prices) {
                val contextId = priceContextId(companyScope, sku.skuId, price.ruleId)
                prefetchAggregates += LocalPricingProfile.key(LocalPricingProfile.POLICY_CURRENT, contextId)
                prefetchAggregates += LocalPricingProfile.key(LocalPricingProfile.OVERRIDE_CURRENT, contextId)
            }
        }
        val expected = command.withBeforePrefetch(prefetchAggregates, prefetchClaims) {
            val sharedPriceIndex = command.aggregate(
                LocalPricingProfile.key(LocalPricingProfile.HISTORY_INDEX, command.scope.branchId),
            )?.let { row ->
                decodePricingValue(row, PriceHistoryIndexV1.serializer()).also {
                    requirePriceHistoryIndex(command.scope, it.second)
                }
            }
            val batchModeOwner = command.claim(BATCH_UNIT_INDEX_MODE_CLAIM)
            val hasRetainedPublications = (sharedPriceIndex == null || batchModeOwner == null) &&
                sources.publicationPage(null).key != null
            if (batchModeOwner == null) {
                var hasExistingUnitIndex = false
                command.forEachAggregate(LocalConfigurationProfile.UNIT_INDEX) { hasExistingUnitIndex = true }
                check(oldCursor == null && !hasRetainedPublications && !hasExistingUnitIndex)
            } else {
                check(batchModeOwner == command.scope.branchId)
            }

            val inBatchUnits = mutableMapOf<DomainId, CatalogUnitIndexRecordV1>()
            val inBatchUnitCodes = mutableMapOf<String, DomainId>()
            val inBatchClaims = mutableMapOf<ClaimKey, DomainId>()
            val changes = mutableListOf<AggregateChange>()
            val claims = mutableListOf<ClaimChange>()
            if (batchModeOwner == null) {
                inBatchClaims[BATCH_UNIT_INDEX_MODE_CLAIM] = command.scope.branchId
                claims += ClaimChange.Acquire(BATCH_UNIT_INDEX_MODE_CLAIM, command.scope.branchId)
            }
            val skuChanges = mutableListOf<AggregateChange>()
            var emittedPriceIndexInit = false
            var maxCompanyRevision = (oldCursor?.body as? ConfigurationBody.CatalogCursor)?.latestObservedCompanyRevision

            for (signed in request.publications) {
                val sku = signed.definition
                val bytes = LocalConfigurationCodec.canonicalPublication(sku)
                try {
                    check(sku.company == command.scope.company() &&
                        (publications == null || publications.trust.isCatalogBatchKey(sku.company, signed.signingKeyId)) &&
                        signatures.verify(sku.company, signed.signingKeyId, bytes, signed.signatureHex))
                } finally {
                    bytes.fill(0)
                }
                val skuKey = LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, sku.skuId)
                val before = command.aggregate(skuKey)
                val previous = before?.let { decodeRecord(command.scope, it) }
                val priorSigned = (previous?.body as? ConfigurationBody.Sku)?.value
                val prior = priorSigned?.definition
                check(previous == null || prior != null)
                previous?.let {
                    resources += priceResource(it.id)
                    resources += priceResource(it.authorizedBy)
                    resources += companySourceResources(it, emptyList())
                }
                check(before?.revision?.value != Long.MAX_VALUE)
                check(!incompatibleLocalPriceRules(sku.prices))
                check(command.aggregate(LocalConfigurationProfile.key(LocalConfigurationProfile.PUBLICATION, sku.publicationId)) == null)
                check(localCatalogUnitShapeRejection(sku) == null)
                check(sku.conversions.isEmpty() && prior?.conversions.orEmpty().isEmpty())
                check(sku.productDefinition == null && sku.variantValues == null &&
                    prior?.productDefinition == null && prior?.variantValues == null)

                if (prior != null) {
                    val oldPrices = prior.prices.associateBy { it.ruleId }
                    for (price in sku.prices) {
                        val oldPrice = oldPrices[price.ruleId] ?: continue
                        check(price.revision >= oldPrice.revision && (price.revision != oldPrice.revision || price == oldPrice))
                    }
                    check(sku.skuRevision > prior.skuRevision && sku.catalogRevision >= prior.catalogRevision)
                    check(sku.productId == prior.productId && sku.baseUnitId == prior.baseUnitId &&
                        sku.quantityScale == prior.quantityScale && sku.tracking == prior.tracking &&
                        sku.fulfillment == prior.fulfillment)
                    check(prior.unitDefinitions == null || sku.unitDefinitions != null)
                }

                if (sku.unitDefinitions == null) {
                    val legacyKey = LocalConfigurationProfile.key(LocalConfigurationProfile.UNIT_INDEX, sku.baseUnitId)
                    val existing = inBatchUnits[sku.baseUnitId] ?: command.aggregate(legacyKey)?.let { decodeCatalogUnitIndex(command.scope, it) }
                    if (existing != null) {
                        inBatchUnits[sku.baseUnitId] = existing
                        check(existing.isLegacy)
                    } else {
                        val rec = CatalogUnitIndexRecordV1(command.scope, sku.baseUnitId, isLegacy = true, definition = null)
                        inBatchUnits[sku.baseUnitId] = rec
                        changes += AggregateChange(
                            legacyKey, null,
                            LocalConfigurationProfile.schema(LocalConfigurationProfile.UNIT_INDEX),
                            encodeValue(rec, CatalogUnitIndexRecordV1.serializer()),
                        )
                    }
                } else {
                    for (unit in sku.unitDefinitions) {
                        val unitKey = LocalConfigurationProfile.key(LocalConfigurationProfile.UNIT_INDEX, unit.id)
                        val existing = inBatchUnits[unit.id] ?: command.aggregate(unitKey)?.let { decodeCatalogUnitIndex(command.scope, it) }
                        if (existing != null) {
                            inBatchUnits[unit.id] = existing
                            check(!existing.isLegacy && existing.definition == unit)
                        } else {
                            val codeClaim = unitCodeClaim(unit)
                            val existingCodeOwner = inBatchUnitCodes[unit.code.normalizedKey] ?: command.claim(codeClaim)
                            check(existingCodeOwner == null || existingCodeOwner == unit.id)
                            val rec = CatalogUnitIndexRecordV1(command.scope, unit.id, isLegacy = false, definition = unit)
                            inBatchUnits[unit.id] = rec
                            inBatchUnitCodes[unit.code.normalizedKey] = unit.id
                            changes += AggregateChange(
                                unitKey, null,
                                LocalConfigurationProfile.schema(LocalConfigurationProfile.UNIT_INDEX),
                                encodeValue(rec, CatalogUnitIndexRecordV1.serializer()),
                            )
                            if (existingCodeOwner == null && codeClaim !in inBatchClaims) {
                                inBatchClaims[codeClaim] = unit.id
                                claims += ClaimChange.Acquire(codeClaim, unit.id)
                            }
                        }
                    }
                }

                val append = sources.append(sku.skuId, LocalPricingIdentity.original(command), eventId = sku.publicationId)
                val rules = (sku.prices + prior?.prices.orEmpty()).distinctBy { it.ruleId }.map { rule ->
                    CompanyPriceHistoryRuleSources(
                        rule.ruleId,
                        sources.policy(sku.skuId, rule.ruleId),
                        sources.branch(sku.skuId, rule.ruleId),
                    )
                }
                val prices = sku.prices.map { price ->
                    CompanyPriceHistoryPriceSources(
                        price,
                        sources.version(sku.skuId, sku.publicationId, price),
                        sources.high(sku.skuId, price.ruleId),
                    )
                }
                val preparedPrice = prepareCompanyPriceHistory(
                    command.scope, signed, prior,
                    CompanyPriceHistoryInputs(sharedPriceIndex, append, hasRetainedPublications, rules, prices),
                    skipIndexInit = emittedPriceIndexInit,
                )
                if (preparedPrice.rejection != null) return@withBeforePrefetch null
                if (sharedPriceIndex == null && !emittedPriceIndexInit) emittedPriceIndexInit = true
                resources += preparedPrice.resources
                for (c in preparedPrice.claims) {
                    if (c is ClaimChange.Acquire) {
                        val prevOwner = inBatchClaims.put(c.key, c.ownerId)
                        check(prevOwner == null || prevOwner == c.ownerId)
                        if (prevOwner == null) claims += c
                    } else {
                        claims += c
                    }
                }

                for (identity in listOf("sku-code/${sku.code}") + sku.barcodes.map { "barcode/$it" }) {
                    val claim = ClaimKey(LocalConfigurationProfile.SOURCE_CLAIM, identity)
                    val owner = inBatchClaims[claim] ?: command.claim(claim)
                    check(owner == null || owner == sku.skuId)
                    if (owner == null) {
                        inBatchClaims[claim] = sku.skuId
                        claims += ClaimChange.Acquire(claim, sku.skuId)
                    }
                }

                resources += RecoveryResourceKey(RecoveryResourceKind.STOCK, sku.skuId)
                resources += priceResource(sku.skuId)
                resources += priceResource(sku.productId)
                resources += priceResource(sku.publicationId)
                resources += localCatalogUnitResources(sku)
                prior?.let {
                    resources += localCatalogUnitResources(it)
                    resources += priceResource(it.publicationId)
                }
                for (promise in listOfNotNull(sku.returnPromise, prior?.returnPromise)) resources += priceResource(promise.policyId)
                for (price in sku.prices + prior?.prices.orEmpty()) {
                    resources += priceResource(price.ruleId)
                    resources += priceResource(price.tax.policyId)
                }

                val nextRev = previous?.revision?.next() ?: Revision(0)
                val record = ConfigurationRecord(
                    command.scope, LocalConfigurationProfile.SKU, sku.skuId, nextRev,
                    ConfigurationBody.Sku(signed), command.actorId, command.policyRevision, command.recordedAt,
                )
                skuChanges += AggregateChange(
                    skuKey, before?.revision, LocalConfigurationProfile.schema(LocalConfigurationProfile.SKU),
                    encodeValue(record, ConfigurationRecord.serializer()),
                )
                skuChanges += AggregateChange(
                    LocalConfigurationProfile.key(LocalConfigurationProfile.PUBLICATION, sku.publicationId), null,
                    LocalConfigurationProfile.schema(LocalConfigurationProfile.PUBLICATION),
                    encodeValue(record.copy(kind = LocalConfigurationProfile.PUBLICATION, id = sku.publicationId, revision = Revision(0)), ConfigurationRecord.serializer()),
                )
                skuChanges += preparedPrice.changes(
                    LocalPricingIdentity.original(command),
                    LocalPricingActorAudit(command.actorId, command.policyRevision, null),
                    command.recordedAt,
                )
                if (maxCompanyRevision == null || sku.catalogRevision > maxCompanyRevision) {
                    maxCompanyRevision = sku.catalogRevision
                }
            }

            changes += skuChanges
            val nextCursorRev = oldCursor?.revision?.next() ?: Revision(0)
            val cursor = ConfigurationRecord(
                command.scope, LocalConfigurationProfile.CATALOG_CURSOR, cursorKey.id, nextCursorRev,
                ConfigurationBody.CatalogCursor(checkNotNull(maxCompanyRevision)),
                command.actorId, command.policyRevision, command.recordedAt,
            )
            changes += AggregateChange(
                cursorKey, cursorRow?.revision,
                LocalConfigurationProfile.schema(LocalConfigurationProfile.CATALOG_CURSOR),
                encodeValue(cursor, ConfigurationRecord.serializer()),
            )
            ProposedOutcome.Apply(
                encodeValue(
                    LocalConfigurationBatchResultV1("configuration.batch.applied", request.publications.size, nextCursorRev),
                    LocalConfigurationBatchResultV1.serializer(),
                ),
                changes,
                claims,
            )
        } ?: return false
        command.requireLegacyEffects(expected, resources)
        return true
    }
}

@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.ukkera.pos.catalog.store

import com.ukkera.pos.catalog.store.setup.catalogEffectFromCommand
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.builtins.serializer
import kotlin.test.*

class Wave19CatalogStoreHardeningTest {
    private fun id(suffix: String): DomainId =
        DomainId("019ad919-a190-7000-8000-${suffix.padStart(12, '0')}")

    private val scope = BranchScope(id("1"), id("2"), id("3"))
    private val company = CompanyScope(id("1"), id("2"))
    private val actorId = id("10")
    private val unitEach = id("20")
    private val tax = TaxSnapshot(id("30"), Revision(1), "VAT", PercentageRate.parse("14"))
    private val at = UtcInstant.parseCanonical("2026-12-30T12:00:00Z")

    private fun qty(count: Long = 1L): Quantity = Quantity(unitEach, count, 0)

    private suspend fun authorize(requirement: AuthorizationRequirement): AuthorizedAction {
        val branch = requirement.scope as BranchScope
        val identity = VerifiedLocalIdentity(
            actorId, branch, id("901"), id("902"), SessionGeneration(1), Revision(2), AuthenticationPurpose.INTERACTIVE,
        )
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity = identity
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        val principal = checkNotNull(
            TrustedPrincipalFactory(verifier).authenticateLocal(
                LocalGatewayCredentials(id("903"), OpaqueCredential(ByteArray(32) { 7 })),
            ),
        )
        val limits = when (val use = requirement.limitUse) {
            is LimitUse.Monetary -> PermissionLimits(maximumAmount = use.amount)
            else -> PermissionLimits()
        }
        val snapshot = AuthorizationSnapshot(
            actorId, principal.kind, branch, identity.sessionId, identity.sessionGeneration,
            identity.deviceId, identity.admissionRevision, Revision(3), true, true, true, identity.purpose,
            listOf(
                PermissionGrant(
                    requirement.permission,
                    branch,
                    GrantEffect.ALLOW,
                    limits,
                    OwnerAccess.ANY_OWNER,
                ),
            ),
        )
        return assertIs<AuthorizationDecision.Allowed>(
            AuthorizationEvaluator.evaluate(principal, snapshot, requirement),
        ).authorization
    }

    private fun makeSku(
        skuId: DomainId,
        publicationId: DomainId,
        prices: List<LocalPriceV1>,
        returnPromise: LocalRetailReturnPromiseV1? = null,
    ): LocalPublishedSkuV1 = LocalPublishedSkuV1(
        company = company,
        publicationId = publicationId,
        skuId = skuId,
        productId = id("40"),
        catalogRevision = Revision(1),
        skuRevision = Revision(1),
        names = LocalNamesV1("Test Item", "صنف اختبار"),
        code = "SKU-${skuId.value.takeLast(6)}",
        barcodes = emptyList(),
        baseUnitId = unitEach,
        quantityScale = 0,
        tracking = LocalTrackingV1.QUANTITY,
        fulfillment = LocalFulfillmentV1.RETAIL,
        requiresExpiry = false,
        canPurchase = true,
        canSell = true,
        active = true,
        conversions = emptyList(),
        prices = prices,
        returnPromise = returnPromise,
    )

    private fun makePrice(
        ruleId: DomainId,
        effectiveFrom: UtcInstant,
        effectiveUntil: UtcInstant? = null,
        amount: String = "10.00",
        priority: Int = 0,
        currency: Currency = Currency.EGP,
    ): LocalPriceV1 = LocalPriceV1(
        ruleId = ruleId,
        revision = Revision(1),
        channel = null,
        priority = priority,
        minimumQuantity = qty(1),
        effectiveFrom = effectiveFrom,
        effectiveUntil = effectiveUntil,
        unitPrice = UnitPrice.parse(currency, amount),
        inclusion = TaxInclusion.INCLUSIVE,
        tax = tax,
    )

    private fun storedRow(key: AggregateKey, revision: Revision, schema: String, payload: StoredBytes): StoredAggregate =
        StoredAggregate(key, revision, schema, payload, sha256(payload.copyBytes()))

    private fun mapReadView(
        aggregates: Map<AggregateKey, StoredAggregate>,
        claims: Map<ClaimKey, DomainId> = emptyMap(),
        retained: Map<OperationId, RetainedCommandEvidence> = emptyMap(),
    ): CommandReadView = object : CommandReadView {
        override val scope: BranchScope = this@Wave19CatalogStoreHardeningTest.scope
        override suspend fun aggregate(key: AggregateKey): StoredAggregate? = aggregates[key]
        override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
        override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = retained[operationId]
        override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
            val matching = aggregates.keys
                .filter { it.kind == kind && (after == null || it.id.value > after.value) }
                .sortedBy { it.id.value }
            val page = matching.take(limit)
            return AggregateKeyPage(page, if (matching.size > limit) page.lastOrNull()?.id else null)
        }
    }

    @Test
    fun batchInstalledSkuWithReturnPromisePassesRequireRetailPublicationProducerAndSetupCatalogEffect() {
        val skuId = id("101")
        val pubId = id("102")
        val ruleId = id("103")
        val opId = OperationId(id("104").value)
        val policyRev = Revision(3)
        val promise = LocalRetailReturnPromiseV1(
            policyId = id("105"),
            policyRevision = Revision(1),
            categoryCode = "electronics",
            englishTerms = "14 days change of mind, 30 days defective.",
            arabicTerms = "١٤ يوم استبدال و٣٠ يوم عيوب صناعة.",
            changeOfMindReceiptWindowDays = 14,
            defectiveReceiptWindowDays = 30,
            defectiveResolutionDays = 7,
        )
        val sku = makeSku(
            skuId = skuId,
            publicationId = pubId,
            prices = listOf(makePrice(ruleId, at)),
            returnPromise = promise,
        )
        val signed = LocalSignedSkuV1(sku, id("106"), "a".repeat(128))
        val batchRequest = LocalConfigurationBatchRequestV1(listOf(signed))
        val normalized = LocalConfigurationBatchCodec.encode(batchRequest)
        val digest = semanticDigest(scope, actorId, LocalConfigurationProfile.BATCH_COMMAND, normalized)

        val pubKey = LocalConfigurationProfile.key(LocalConfigurationProfile.PUBLICATION, pubId)
        val pubRecord = ConfigurationRecord(scope, pubKey.kind, pubKey.id, Revision(0), ConfigurationBody.Sku(signed), actorId, policyRev, at)
        val pubPayload = encodeValue(pubRecord, ConfigurationRecord.serializer())
        val pubDigest = sha256(pubPayload.copyBytes())

        val skuKey = LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, skuId)
        val skuRecord = pubRecord.copy(kind = skuKey.kind, id = skuKey.id, revision = Revision(0))
        val skuPayload = encodeValue(skuRecord, ConfigurationRecord.serializer())
        val skuDigest = sha256(skuPayload.copyBytes())

        val eventKey = LocalPricingProfile.key(LocalPricingProfile.HISTORY_EVENT, pubId)
        val event = PriceHistoryEventV1(
            scope = scope,
            skuId = skuId,
            eventId = pubId,
            number = Revision(1),
            priorEventId = null,
            priorEventDigest = null,
            kind = PriceHistoryEventKind.COMPANY_PUBLICATION,
            companyPublicationId = pubId,
            policyPublicationId = null,
            branchChange = null,
            operationId = opId,
            actorId = actorId,
            actorPolicyRevision = policyRev,
            actionApprovalId = null,
            recordedAt = at,
        )
        val eventPayload = encodeValue(event, PriceHistoryEventV1.serializer())
        val eventDigest = sha256(eventPayload.copyBytes())

        val headKey = LocalPricingProfile.key(LocalPricingProfile.HISTORY_HEAD, skuId)
        val headPayload = encodeValue(PriceHistoryHeadV1(scope, skuId, pubId, eventDigest, Revision(1)), PriceHistoryHeadV1.serializer())
        val headDigest = sha256(headPayload.copyBytes())

        val cursorKey = LocalConfigurationProfile.key(LocalConfigurationProfile.CATALOG_CURSOR, scope.branchId)
        val cursorRecord = ConfigurationRecord(
            scope, cursorKey.kind, cursorKey.id, Revision(0),
            ConfigurationBody.CatalogCursor(sku.catalogRevision), actorId, policyRev, at,
        )
        val cursorPayload = encodeValue(cursorRecord, ConfigurationRecord.serializer())
        val cursorDigest = sha256(cursorPayload.copyBytes())

        val batchResult = encodeValue(
            LocalConfigurationBatchResultV1("configuration.batch.applied", 1, Revision(0)),
            LocalConfigurationBatchResultV1.serializer(),
        )
        val producer = RetainedCommandEvidence(
            scope = scope,
            operationId = opId,
            originalActorId = actorId,
            command = LocalConfigurationProfile.BATCH_COMMAND,
            assignmentId = id("108"),
            authorityEpoch = Revision(1),
            sequence = JournalSequence(1),
            recordedAt = at,
            authenticationId = id("107"),
            policyRevision = policyRev,
            semanticDigest = digest,
            code = "committed",
            normalized = normalized,
            result = batchResult,
            resultHash = sha256(batchResult.copyBytes()),
            previousJournalHash = PayloadDigest("0".repeat(64)),
            journalHash = PayloadDigest("d".repeat(64)),
            aggregateWrites = listOf(
                RetainedAggregateWrite(pubKey, Revision(1), LocalConfigurationProfile.schema(pubKey.kind), pubPayload, pubDigest),
                RetainedAggregateWrite(eventKey, Revision(1), LocalPricingProfile.schema(eventKey.kind), eventPayload, eventDigest),
                RetainedAggregateWrite(headKey, Revision(1), LocalPricingProfile.schema(headKey.kind), headPayload, headDigest),
                RetainedAggregateWrite(skuKey, Revision(1), LocalConfigurationProfile.schema(skuKey.kind), skuPayload, skuDigest),
                RetainedAggregateWrite(cursorKey, Revision(1), LocalConfigurationProfile.schema(cursorKey.kind), cursorPayload, cursorDigest),
            ),
            claimChanges = emptyList(),
            jobs = emptyList(),
        )

        // Must validate batch result cleanly instead of crashing against LocalConfigurationResultV1.
        requireRetailPublicationProducer(
            producer = producer,
            scope = scope,
            key = pubKey,
            generation = Revision(1),
            schema = LocalConfigurationProfile.schema(pubKey.kind),
            payload = pubPayload,
            digest = pubDigest,
            eventPayload = eventPayload,
            eventDigest = eventDigest,
        )

        // Setup catalog checkpoint provenance must also accept batch-installed SKUs.
        val setupEffect = catalogEffectFromCommand(producer, scope, skuId)
        assertNotNull(setupEffect)
        assertEquals(pubId, setupEffect.publicationId)
        assertEquals(skuDigest, setupEffect.digest)
        assertEquals(Revision(1), setupEffect.revision)
        assertEquals(actorId, setupEffect.actorId)
    }

    @Test
    fun configurationStoreDefaultSellingPriceRespectsEffectiveBoundariesAndBranchOverrideDisposition() = runTest {
        val skuId = id("201")
        val pubId = id("202")
        val oldRuleId = id("203")
        val newRuleId = id("204")
        val beforeStart = UtcInstant.parseCanonical("2026-12-29T23:59:59Z")
        val dayStart = UtcInstant.parseCanonical("2026-12-30T00:00:00Z")
        val beforeMidnight = UtcInstant.parseCanonical("2026-12-30T23:59:59Z")
        val atMidnight = UtcInstant.parseCanonical("2026-12-31T00:00:00Z")

        val oldPrice = makePrice(oldRuleId, effectiveFrom = dayStart, effectiveUntil = atMidnight, amount = "10.00", priority = 1)
        // Higher priority future-dated rule starting at midnight: must NOT be picked before midnight.
        val newPrice = makePrice(newRuleId, effectiveFrom = atMidnight, effectiveUntil = null, amount = "15.00", priority = 10)
        val sku = makeSku(skuId, pubId, prices = listOf(oldPrice, newPrice))
        val signed = LocalSignedSkuV1(sku, id("205"), "b".repeat(128))
        val skuKey = LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, skuId)
        val skuRecord = ConfigurationRecord(scope, skuKey.kind, skuKey.id, Revision(0), ConfigurationBody.Sku(signed), actorId, Revision(1), dayStart)
        val skuRow = storedRow(skuKey, Revision(1), LocalConfigurationProfile.schema(skuKey.kind), encodeValue(skuRecord, ConfigurationRecord.serializer()))

        val verifier = CompanyPublicationSignatureVerifier { _, _, _, _ -> true }
        val readHandler = LocalConfigurationRepository(verifier).readHandler()
        val queryBytes = readHandler.normalize(
            encodeValue(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU), LocalConfigurationQueryV1.serializer()),
        )
        val readCtx = ReadContext(scope, actorId, readHandler.key, queryDigest(scope, actorId, readHandler.key, queryBytes))

        val preparedNoOverride = readHandler.prepare(queryBytes, mapReadView(mapOf(skuKey to skuRow)), readCtx)
        val auths = preparedNoOverride.requirements.map { authorize(it) }

        val pageBeforeStart = decodeValue(preparedNoOverride.project(auths, beforeStart), LocalConfigurationPageV1.serializer())
        assertNull(pageBeforeStart.items.single().defaultSellingPriceMinor)
        assertNull(pageBeforeStart.items.single().defaultSellingPrice)

        val pageBeforeMidnight = decodeValue(preparedNoOverride.project(auths, beforeMidnight), LocalConfigurationPageV1.serializer())
        assertEquals(1_000L, pageBeforeMidnight.items.single().defaultSellingPriceMinor)
        assertEquals("10", pageBeforeMidnight.items.single().defaultSellingPrice)

        val pageAtMidnight = decodeValue(preparedNoOverride.project(auths, atMidnight), LocalConfigurationPageV1.serializer())
        assertEquals(1_500L, pageAtMidnight.items.single().defaultSellingPriceMinor)
        assertEquals("15", pageAtMidnight.items.single().defaultSellingPrice)

        // Now attach an active policy + branch override on oldRuleId expiring at 2026-12-30T18:00:00Z.
        val overrideExpiry = UtcInstant.parseCanonical("2026-12-30T18:00:00Z")
        val policyPubId = id("210")
        val policyEntryId = id("211")
        val policyEventId = id("212")
        val overrideEventId = id("213")
        val policyDef = LocalPricePolicyEntryV1(
            company = company,
            publicationId = policyPubId,
            entryId = policyEntryId,
            revision = Revision(1),
            skuId = skuId,
            ruleId = oldRuleId,
            branchOverridesEnabled = true,
            authorizationReferenceQuantity = qty(1),
            effectiveFrom = dayStart,
            effectiveUntil = atMidnight,
        )
        val signedPolicy = LocalSignedPricePolicyEntryV1(policyDef, id("214"), "c".repeat(128))
        val policyPub = PricePolicyPublicationV1(scope, signedPolicy, OperationId(policyEventId.value), actorId, Revision(1), dayStart)
        val policyPubKey = LocalPricingProfile.key(LocalPricingProfile.POLICY_PUBLICATION, policyPubId)
        val policyPubRow = storedRow(policyPubKey, Revision(1), LocalPricingProfile.schema(policyPubKey.kind), encodeValue(policyPub, PricePolicyPublicationV1.serializer()))

        val policyDigest = sha256(LocalPricingCodec.canonicalPolicy(policyDef))
        val policyEvent = PriceHistoryEventV1(
            scope = scope, skuId = skuId, eventId = policyEventId, number = Revision(1),
            priorEventId = null, priorEventDigest = null, kind = PriceHistoryEventKind.POLICY_ACTIVATION,
            companyPublicationId = null, policyPublicationId = policyPubId, branchChange = null,
            operationId = OperationId(policyEventId.value), actorId = actorId, actorPolicyRevision = Revision(1),
            actionApprovalId = null, recordedAt = dayStart,
        )
        val policyEventKey = LocalPricingProfile.key(LocalPricingProfile.HISTORY_EVENT, policyEventId)
        val policyEventRow = storedRow(policyEventKey, Revision(1), LocalPricingProfile.schema(policyEventKey.kind), encodeValue(policyEvent, PriceHistoryEventV1.serializer()))

        val contextId = priceContextId(company, skuId, oldRuleId)
        val policyAct = PricePolicyActivationV1(scope, skuId, oldRuleId, policyPubId, policyDigest, policyEventId, actorId, dayStart)
        val policyActKey = LocalPricingProfile.key(LocalPricingProfile.POLICY_CURRENT, contextId)
        val policyActRow = storedRow(policyActKey, Revision(1), LocalPricingProfile.schema(policyActKey.kind), encodeValue(policyAct, PricePolicyActivationV1.serializer()))

        val branchChange = PriceBranchChangeV1(
            ruleId = oldRuleId,
            overrideRevision = Revision(1),
            companyPriceRevision = oldPrice.revision,
            companyPriceDigest = localPriceDigest(oldPrice),
            companyPublicationId = pubId,
            policyEntryId = policyEntryId,
            policyEntryRevision = policyDef.revision,
            policyPublicationId = policyPubId,
            policyEntryDigest = policyDigest,
            unitPrice = UnitPrice.parse(Currency.EGP, "8.00"),
            authorizationReferenceQuantity = qty(1),
            authorizationBase = Money(Currency.EGP, 1_000L),
            authorizationDeviation = Money(Currency.EGP, 200L),
            effectiveFrom = dayStart,
            effectiveUntil = overrideExpiry,
            reasonCode = "promo.override",
        )
        val overrideEvent = PriceHistoryEventV1(
            scope = scope, skuId = skuId, eventId = overrideEventId, number = Revision(2),
            priorEventId = policyEventId, priorEventDigest = policyEventRow.digest, kind = PriceHistoryEventKind.BRANCH_CHANGE,
            companyPublicationId = null, policyPublicationId = null, branchChange = branchChange,
            operationId = OperationId(overrideEventId.value), actorId = actorId, actorPolicyRevision = Revision(1),
            actionApprovalId = null, recordedAt = dayStart,
        )
        val overrideEventKey = LocalPricingProfile.key(LocalPricingProfile.HISTORY_EVENT, overrideEventId)
        val overrideEventRow = storedRow(overrideEventKey, Revision(1), LocalPricingProfile.schema(overrideEventKey.kind), encodeValue(overrideEvent, PriceHistoryEventV1.serializer()))

        val overrideHead = BranchPriceHeadV1(scope, skuId, oldRuleId, overrideEventId, overrideEventRow.digest, Revision(1))
        val overrideHeadKey = LocalPricingProfile.key(LocalPricingProfile.OVERRIDE_CURRENT, contextId)
        val overrideHeadRow = storedRow(overrideHeadKey, Revision(1), LocalPricingProfile.schema(overrideHeadKey.kind), encodeValue(overrideHead, BranchPriceHeadV1.serializer()))

        val preparedWithOverride = readHandler.prepare(
            queryBytes,
            mapReadView(
                mapOf(
                    skuKey to skuRow,
                    policyPubKey to policyPubRow,
                    policyEventKey to policyEventRow,
                    policyActKey to policyActRow,
                    overrideEventKey to overrideEventRow,
                    overrideHeadKey to overrideHeadRow,
                ),
            ),
            readCtx,
        )
        val authsWithOverride = preparedWithOverride.requirements.map { authorize(it) }

        val duringOverride = decodeValue(
            preparedWithOverride.project(authsWithOverride, UtcInstant.parseCanonical("2026-12-30T17:59:59Z")),
            LocalConfigurationPageV1.serializer(),
        )
        assertEquals(800L, duringOverride.items.single().defaultSellingPriceMinor)
        assertEquals("8", duringOverride.items.single().defaultSellingPrice)

        // At overrideExpiry (18:00:00Z), override is expired -> must fall back to company rule 10.00!
        val afterOverrideExpiry = decodeValue(
            preparedWithOverride.project(authsWithOverride, overrideExpiry),
            LocalConfigurationPageV1.serializer(),
        )
        assertEquals(1_000L, afterOverrideExpiry.items.single().defaultSellingPriceMinor)
        assertEquals("10", afterOverrideExpiry.items.single().defaultSellingPrice)
    }

    @Test
    fun boundedPurchasingEncodeAndBoundedPreparationAvoidIllegalArgumentAndStockCapacityCrashes() = runTest {
        // Pre-check size before StoredBytes throws IllegalArgumentException.
        val oversized = "x".repeat(70_000)
        assertNull(boundedPurchasingEncode(oversized, String.serializer(), 65_536))
        val small = boundedPurchasingEncode("ok", String.serializer(), 65_536)
        assertNotNull(small)

        // boundedPurchasingPreparation must catch LocalStockHydrationCapacityUnavailable cleanly.
        val docId = id("301")
        val opId = OperationId(id("302").value)
        val normalized = StoredBytes("{}".encodeToByteArray())
        val ctx = CommandContext(
            scope = scope,
            originalActorId = actorId,
            operationId = opId,
            key = LocalPurchasingProfile.APPROVE_ORDER,
            semanticDigest = semanticDigest(scope, actorId, LocalPurchasingProfile.APPROVE_ORDER, normalized),
        )
        val prepared = boundedPurchasingPreparation(
            context = ctx,
            id = docId,
            revision = Revision(0),
            amount = Money(Currency.EGP, 500L),
            reason = "test.capacity",
            refusalResources = emptySet(),
        ) {
            throw LocalStockHydrationCapacityUnavailable()
        }
        val auth = authorize(prepared.requirement)
        val outcome = assertIs<ProposedOutcome.Reject>(prepared.evaluate(auth, at))
        assertEquals("purchasing.capacity_unavailable", outcome.code)
    }

    @Test
    fun supplierReturnsProducesCleanRejectionsForStockFailuresAndReplacementCapacity() = runTest {
        val supplierId = id("401")
        val warehouseId = id("402")
        val skuId = id("403")
        val receiptId = id("404")
        val receiptLineId = id("405")
        val returnId = id("406")
        val opId = OperationId(id("407").value)

        val supplier = LocalSupplierV1(supplierId, LocalNamesV1("Sup", "مورد"), true)
        val warehouse = LocalWarehouseV1(warehouseId, LocalNamesV1("WH", "مخزن"), true)
        val supKey = LocalConfigurationProfile.key(LocalConfigurationProfile.SUPPLIER, supplierId)
        val whKey = LocalConfigurationProfile.key(LocalConfigurationProfile.WAREHOUSE, warehouseId)
        val supPayload = encodeValue(
            ConfigurationRecord(scope, supKey.kind, supKey.id, Revision(0), ConfigurationBody.Supplier(supplier), actorId, Revision(1), at),
            ConfigurationRecord.serializer(),
        )
        val whPayload = encodeValue(
            ConfigurationRecord(scope, whKey.kind, whKey.id, Revision(0), ConfigurationBody.Warehouse(warehouse), actorId, Revision(1), at),
            ConfigurationRecord.serializer(),
        )

        val receiptOpId = OperationId(id("409").value)
        val receiptProducer = StockProducerWire(
            operationId = receiptOpId,
            command = LocalStockStoreProfile.RECEIVE.name,
            version = LocalStockStoreProfile.RECEIVE.version,
            actorId = actorId,
            digest = sha256("receipt".encodeToByteArray()).value,
        )
        val receiptWire = StockReceiptWire(
            receiptId = receiptId,
            basisId = id("408"),
            basisRevision = Revision(1),
            basisKind = LocalStockBasisKind.LOCAL_PURCHASE.name,
            supplierId = supplierId,
            approvedBy = actorId,
            policyId = id("413"),
            recordedBy = actorId,
            receivedAt = at,
            lines = listOf(
                StockReceivedLineWire(
                    request = StockReceiptLineWire(
                        lineId = receiptLineId,
                        allocationId = id("411"),
                        sourceId = id("410"),
                        skuId = skuId,
                        warehouseId = warehouseId,
                        quantity = qty(10),
                        conversion = null,
                        lotId = null,
                        expiresAt = null,
                        disposition = LocalReceiptDisposition.RELEASED.name,
                        originalValue = Money(Currency.EGP, 10_000L),
                    ),
                    baseQuantity = qty(10),
                    conversion = null,
                    releasedFromQuarantine = qty(0),
                ),
            ),
            sources = emptyList(),
            reasonCode = "receive.test",
        )
        val receiptRecordWire = StockRecordWire(
            version = 1,
            scope = StockScopeWire.from(scope),
            kind = LocalStockStoreProfile.RECEIPT_DOCUMENT,
            id = receiptId,
            storageRevision = Revision(1),
            producer = receiptProducer,
            previous = null,
            body = stockEncode(receiptWire, StockReceiptWire.serializer()).copyBytes().decodeToString(),
        )
        val receiptKey = AggregateKey(LocalStockStoreProfile.RECEIPT_DOCUMENT, receiptId)
        val receiptPayload = stockEncode(receiptRecordWire, StockRecordWire.serializer())
        val receiptRow = LocalStockCompanionRow(
            receiptKey,
            Revision(1),
            LocalStockStoreProfile.schema(LocalStockStoreProfile.RECEIPT_DOCUMENT),
            receiptPayload,
            sha256(receiptPayload.copyBytes()),
        )

        val activationKey = LocalStockRelationalProfileV2.activationKey(scope.branchId)
        val activationBody = StockRelationalBody.Activation(
            migrationId = id("412"),
            legacyAggregateCount = 0L,
            normalizedAggregateCount = 2L,
            legacyCommitment = sha256("empty".encodeToByteArray()),
            sourceProfile = STOCK_FRESH_PROFILE_V2,
            targetProfile = "local.stock.relational/v2",
        )
        val activationProducer = StreamedProducerIdentityV2(
            operationId = OperationId(id("412").value),
            command = LocalStockStoreProfile.RECEIVE,
            originalActorId = actorId,
            semanticDigest = sha256("act".encodeToByteArray()),
        )
        val dummyBytes = StoredBytes("{}".encodeToByteArray())
        val activationRecord = StockRelationalRecordV2(
            key = activationKey,
            generation = Revision(1),
            schema = "${activationKey.kind}/v2",
            payload = dummyBytes,
            digest = sha256(dummyBytes.copyBytes()),
            producer = activationProducer,
            previous = null,
            body = activationBody,
        )

        fun buildAccess(
            companions: Map<AggregateKey, LocalStockCompanionRow>,
            claims: Map<ClaimKey, DomainId> = emptyMap(),
            onStockLookup: (AggregateKey) -> Unit = {},
            onRange: (StockQueryV2) -> Unit = {},
        ): LocalStockProductionAccess = LocalStockProductionAccess(
            object : ProductionStockAccess {
                override val scope: BranchScope = this@Wave19CatalogStoreHardeningTest.scope
                override val operationId: OperationId = opId
                override val actorId: DomainId = this@Wave19CatalogStoreHardeningTest.actorId
                override val now: UtcInstant = at
                override val producer: StockProducerWire = receiptProducer
                override suspend fun companionAggregate(key: AggregateKey): LocalStockCompanionRow? = companions[key]
                override suspend fun normal(key: AggregateKey): StockRelationalRecordV2? {
                    if (key == activationKey) return activationRecord
                    onStockLookup(key)
                    return null
                }
                override suspend fun document(key: AggregateKey): StoredAggregate? = null
                override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
                override suspend fun current(stamp: LocalStockSourceStamp) = Unit
                override suspend fun absent(key: AggregateKey) = Unit
                override suspend fun arrivalV2NegativeProfile(): Boolean = false
                override suspend fun range(query: StockQueryV2, consume: suspend (StockRelationalRecordV2) -> Unit) {
                    onRange(query)
                }
            },
        )

        val baseCompanions = mapOf(
            supKey to LocalStockCompanionRow(supKey, Revision(1), LocalConfigurationProfile.schema(supKey.kind), supPayload, sha256(supPayload.copyBytes())),
            whKey to LocalStockCompanionRow(whKey, Revision(1), LocalConfigurationProfile.schema(whKey.kind), whPayload, sha256(whPayload.copyBytes())),
            receiptKey to receiptRow,
        )

        // 1. Dispatch catching LocalStockRejected(BOUND_EXCEEDED) -> CAPACITY_REQUIRED (never throws).
        val dispatchRequest = LocalSupplierReturnRequestV1.Dispatch(
            supplierReturnId = returnId,
            supplierId = supplierId,
            originalReceiptId = receiptId,
            originalReceiptLineId = receiptLineId,
            skuId = skuId,
            warehouseId = warehouseId,
            custodyBasis = LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
            quantity = qty(2),
            claimedAmount = Money(Currency.EGP, 2_000L),
            reason = "Damaged items",
        )
        val boundOutcome = assertIs<LocalStockProductionPlanOutcome.Reject>(
            planSupplierReturn(
                access = buildAccess(baseCompanions, onStockLookup = { throw LocalStockRejected(LocalStockFailure.BOUND_EXCEEDED) }),
                request = dispatchRequest,
            ),
        )
        assertEquals(
            LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED,
            assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(boundOutcome.result)).reason,
        )

        // 2. Dispatch catching LocalStockRejected(STOCK_MISSING) -> INSUFFICIENT_AVAILABLE_STOCK.
        val missingOutcome = assertIs<LocalStockProductionPlanOutcome.Reject>(
            planSupplierReturn(
                access = buildAccess(baseCompanions, onStockLookup = { throw LocalStockRejected(LocalStockFailure.STOCK_MISSING) }),
                request = dispatchRequest,
            ),
        )
        assertEquals(
            LocalSupplierReturnRefusalV1.INSUFFICIENT_AVAILABLE_STOCK,
            assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(missingOutcome.result)).reason,
        )

        // 3. ReceiveReplacement at MAX_REPLACEMENTS cap -> clean CAPACITY_REQUIRED without throwing or crediting stock.
        val maxReplacements = (1..LocalSupplierReturnCodec.MAX_REPLACEMENTS).map { i ->
            LocalSupplierReturnReplacementReceiptV1(
                replacementReceiptId = id((500 + i).toString()),
                warehouseId = warehouseId,
                quantity = qty(1),
                terms = LocalSupplierReplacementTermsV1.FREE_REPLACEMENT,
                replacementCost = Money(Currency.EGP, 0L),
                disposition = LocalSupplierReplacementDispositionV1.RELEASED,
                recordedByActorId = actorId,
                recordedAt = at,
                note = "r$i",
            )
        }
        val existingReturn = LocalSupplierReturnV1(
            supplierReturnId = returnId,
            revision = Revision(1),
            supplierId = supplierId,
            originalReceiptId = receiptId,
            originalReceiptLineId = receiptLineId,
            skuId = skuId,
            warehouseId = warehouseId,
            custodyBasis = LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
            dispatchedQuantity = qty(100),
            originalReceiptTotalValue = Money(Currency.EGP, 100_000L),
            dispatchedCarryingValue = Money(Currency.EGP, 100_000L),
            claimedAmount = Money(Currency.EGP, 100_000L),
            status = LocalSupplierReturnStatusV1.PARTIALLY_REPLACED,
            dispatchedByActorId = actorId,
            dispatchedAt = at,
            dispatchReason = "Bulk return",
            replacements = maxReplacements,
            replacementReceivedQuantity = qty(LocalSupplierReturnCodec.MAX_REPLACEMENTS.toLong()),
        )
        val returnKey = LocalSupplierReturnCodec.key(returnId)
        val returnPayload = LocalSupplierReturnCodec.encodeRecord(SupplierReturnStoredRecordV1(scope, existingReturn))
        val replacementCompanions = baseCompanions + (
            returnKey to LocalStockCompanionRow(returnKey, Revision(1), LocalSupplierReturnCodec.SCHEMA, returnPayload, sha256(returnPayload.copyBytes()))
        )
        val replacementClaims = mapOf(LocalSupplierReturnCodec.idClaim(returnId) to returnId)
        var stockTouched = false
        val capOutcome = assertIs<LocalStockProductionPlanOutcome.Reject>(
            planSupplierReturn(
                access = buildAccess(replacementCompanions, replacementClaims) { stockTouched = true },
                request = LocalSupplierReturnRequestV1.ReceiveReplacement(
                    supplierReturnId = returnId,
                    expectedRevision = Revision(1),
                    replacementReceiptId = id("699"),
                    warehouseId = warehouseId,
                    quantity = qty(1),
                    terms = LocalSupplierReplacementTermsV1.FREE_REPLACEMENT,
                    replacementCost = Money(Currency.EGP, 0L),
                    disposition = LocalSupplierReplacementDispositionV1.RELEASED,
                    note = "exceeds replacement cap",
                ),
                enforceReplacementSkuRules = false,
            ),
        )
        assertFalse(stockTouched, "Capacity refusal must occur before crediting stock")
        assertEquals(
            LocalSupplierReturnRefusalV1.CAPACITY_REQUIRED,
            assertIs<LocalSupplierReturnResultV1.Refused>(LocalSupplierReturnCodec.decodeResult(capOutcome.result)).reason,
        )
    }

    @Test
    fun pricingHistoryReadHandlesMismatchedAfterEventIdCleanly() = runTest {
        val skuA = id("701")
        val skuB = id("702")
        val eventIdB = id("703")
        val eventB = PriceHistoryEventV1(
            scope = scope,
            skuId = skuB,
            eventId = eventIdB,
            number = Revision(1),
            priorEventId = null,
            priorEventDigest = null,
            kind = PriceHistoryEventKind.COMPANY_PUBLICATION,
            companyPublicationId = eventIdB,
            policyPublicationId = null,
            branchChange = null,
            operationId = OperationId(eventIdB.value),
            actorId = actorId,
            actorPolicyRevision = Revision(1),
            actionApprovalId = null,
            recordedAt = at,
        )
        val eventKeyB = LocalPricingProfile.key(LocalPricingProfile.HISTORY_EVENT, eventIdB)
        val eventRowB = storedRow(eventKeyB, Revision(1), LocalPricingProfile.schema(eventKeyB.kind), encodeValue(eventB, PriceHistoryEventV1.serializer()))

        var eventReads = 0
        val countingView = object : CommandReadView {
            override val scope: BranchScope = this@Wave19CatalogStoreHardeningTest.scope
            override suspend fun aggregate(key: AggregateKey): StoredAggregate? {
                if (key == eventKeyB) {
                    eventReads++
                    return eventRowB
                }
                return null
            }
            override suspend fun claim(key: ClaimKey): DomainId? = null
            override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = null
        }

        val handler = LocalPricingReadHandler(CompanyPublicationSignatureVerifier { _, _, _, _ -> true })
        val queryBytes = handler.normalize(
            LocalPricingCodec.query(LocalPricingQueryV1.History(skuA, afterEventId = eventIdB, limit = 10)),
        )
        val ctx = ReadContext(scope, actorId, handler.key, queryDigest(scope, actorId, handler.key, queryBytes))
        val prepared = handler.prepare(queryBytes, countingView, ctx)
        assertEquals(1, eventReads, "Cursor event must be read once, not three times")
        val auths = prepared.requirements.map { authorize(it) }
        val page = decodeValue(prepared.project(auths, at), LocalPricingPageV1.serializer())
        assertEquals(emptyList(), page.history)
        assertNull(page.nextEventId)
    }

    @Test
    fun boundedEncodeHelpersReturnNullInsteadOfThrowingOnOversizedPayloads() {
        val huge = "z".repeat(70_000)
        val strSer = String.serializer()
        assertNull(boundedPromotionCatalogEncode(huge, strSer))
        assertNull(boundedBranchActivityEncode(huge, strSer))
        assertNull(boundedReturnRightsEncode(huge, strSer))
        assertNull(boundedCatalogReleaseEncode(huge, strSer))
        assertNull(boundedSerialRegistrationEncode(huge, strSer))
    }
}

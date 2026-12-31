package com.ukkera.pos.sales.store

import com.ukkera.pos.database.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.recovery.*
import com.ukkera.pos.sales.FoodCollectionStatus
import com.ukkera.pos.sales.FoodPreparationState
import com.ukkera.pos.sales.FoodPreparationStatus
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class Wave13SalesStoreHardeningTest {
    private fun id(suffix: String): DomainId =
        DomainId("019ad900-a130-7000-8000-${suffix.padStart(12, '0')}")

    private val scope = BranchScope(id("1"), id("2"), id("3"))
    private val actorId = id("10")
    private val otherActorId = id("11")
    private val delegateActorId = id("12")
    private val unitEach = id("20")
    private val itemId = id("30")
    private val recipeId = id("31")
    private val choiceId = id("32")
    private val at = UtcInstant.parseCanonical("2026-12-30T12:00:00Z")

    private fun qty(count: Long = 1L): Quantity = Quantity(unitEach, count, 0)

    private fun digest(label: String): String = sha256(label.encodeToByteArray()).value

    private fun emptyReadView(
        aggregates: Map<AggregateKey, StoredAggregate> = emptyMap(),
        claims: Map<ClaimKey, DomainId> = emptyMap(),
    ): CommandReadView = object : CommandReadView {
        override val scope: BranchScope get() = this@Wave13SalesStoreHardeningTest.scope
        override suspend fun aggregate(key: AggregateKey): StoredAggregate? = aggregates[key]
        override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
            val matching = aggregates.keys
                .filter { it.kind == kind && (after == null || it.id.value > after.value) }
                .sortedBy { it.id.value }
            val page = matching.take(limit)
            val next = if (matching.size > limit) page.lastOrNull()?.id else null
            return AggregateKeyPage(page, next)
        }
        override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
        override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage =
            ClaimKeyPage(emptyList(), null)
        override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = null
    }

    private suspend fun authorize(requirement: AuthorizationRequirement, actor: DomainId = actorId): AuthorizedAction {
        val branch = requirement.scope as BranchScope
        val identity = VerifiedLocalIdentity(
            actor, branch, id("901"), id("902"), SessionGeneration(1), Revision(2), AuthenticationPurpose.INTERACTIVE,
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
        val snapshot = AuthorizationSnapshot(
            actor, principal.kind, branch, identity.sessionId, identity.sessionGeneration,
            identity.deviceId, identity.admissionRevision, Revision(3), true, true, true, identity.purpose,
            listOf(
                PermissionGrant(
                    requirement.permission,
                    branch,
                    GrantEffect.ALLOW,
                    PermissionLimits(),
                    OwnerAccess.ANY_OWNER,
                ),
            ),
        )
        return assertIs<AuthorizationDecision.Allowed>(
            AuthorizationEvaluator.evaluate(principal, snapshot, requirement),
        ).authorization
    }

    // ── 1. Cross-module fix (W1A): multi-batch splitByPortions uses per-batch movedIds ──

    @Test
    fun multiBatchSplitCheckPassesPerBatchPortionIdsToSplitByPortions() = runTest {
        val floorId = id("99")
        val tableId = id("100")
        val sourceOrderId = id("101")
        val targetOrderId = id("102")
        val batchA = id("110")
        val batchB = id("111")
        val pA1 = id("120")
        val pA2 = id("121")
        val pB1 = id("122")
        val pB2 = id("123")
        val seedOp = OperationId(id("130").value)
        val splitOp = OperationId(id("131").value)
        val tax = TaxSnapshot(id("140"), Revision(1), "VAT14", PercentageRate.parse("14"))

        fun buildQuote(snapshotId: DomainId, portions: List<DomainId>, unitPriceText: String): PricingSnapshot =
            OperationalPricingEngine.calculate(
                PricingRequest(
                    snapshotId = snapshotId,
                    revision = Revision(0),
                    currency = Currency.EGP,
                    lines = portions.map { pid ->
                        ResolvedPriceLine(
                            lineId = pid,
                            portionId = pid,
                            priceRevision = Revision(1),
                            quantity = qty(1),
                            unitPrice = UnitPrice.parse(Currency.EGP, unitPriceText),
                            inclusion = TaxInclusion.EXCLUSIVE,
                            tax = tax,
                        )
                    },
                ),
            )

        val quoteA = buildQuote(batchA, listOf(pA1, pA2), "10.00")
        val quoteB = buildQuote(batchB, listOf(pB1, pB2), "25.00")

        // Confirm StoredPricingSnapshotCodec.splitByPortions fails closed on order-wide moveSet containing foreign IDs.
        val orderWideMoveSet = setOf(pA1, pB1)
        assertNull(StoredPricingSnapshotCodec.splitByPortions(quoteA, orderWideMoveSet, id("199")))
        assertNull(StoredPricingSnapshotCodec.splitByPortions(quoteB, orderWideMoveSet, id("198")))

        fun foodBefore(kind: String, docId: DomainId, body: FoodBodyV1, schema: String = LocalFoodProfileV1.schema(kind)): FloorFoodBefore {
            val env = FoodEnvelopeV1(scope, kind, docId, Revision(1), seedOp, body)
            val bytes = foodStoredEnvelopeBytes(env, schema)
            val key = LocalFoodProfileV1.key(kind, docId)
            return FloorFoodBefore(key, Revision(1), schema, sha256(bytes.copyBytes()), env)
        }

        fun selection(pid: DomainId) = LocalFoodPortionSelectionV1(
            portionId = pid,
            itemId = itemId,
            recipeId = recipeId,
            expectedRecipeRevision = Revision(1),
            choiceId = choiceId,
            modifierIds = emptyList(),
            quantity = qty(1),
        )

        val tableState = LocalFloorTableStateV1(
            tableId = tableId,
            revision = Revision(0),
            floorId = floorId,
            occupancy = LocalTableOccupancyStateV1.SEATED,
            guestCount = 4,
            checks = listOf(
                LocalTableCheckRecordV1(
                    orderId = sourceOrderId,
                    currency = Currency.EGP,
                    channel = LocalSalesChannel.DINE_IN,
                    portionIds = listOf(pA1, pA2, pB1, pB2),
                    paymentLocked = false,
                ),
            ),
            ownerActorId = actorId,
            lastUpdatedAt = at,
        )
        val foodDocs = mutableMapOf<AggregateKey, FloorFoodBefore>()
        foodDocs[LocalFoodProfileV1.key(LocalFoodProfileV1.ORDER, sourceOrderId)] = foodBefore(
            LocalFoodProfileV1.ORDER,
            sourceOrderId,
            FoodBodyV1.Order(
                creatorId = actorId,
                ownerId = actorId,
                activity = LocalSalesActivity.RESTAURANT,
                service = LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "T-01"),
                portionIds = listOf(pA1, pA2, pB1, pB2),
                batchIds = listOf(batchA, batchB),
                originalQuotedTotal = quoteA.payable + quoteB.payable,
            ),
        )
        foodDocs[LocalFoodProfileV1.key(LocalFoodProfileV1.OWNER_INDEX, actorId)] = foodBefore(
            LocalFoodProfileV1.OWNER_INDEX,
            actorId,
            FoodBodyV1.OwnerIndex(listOf(sourceOrderId)),
        )
        val publicationId = id("145")
        val routeKeyId = id("146")
        val signingKeyId = id("147")
        val ingredientComponentId = id("148")
        val ingredientSkuId = id("149")
        val foodPubRef = LocalFoodSourceReferenceV1(
            kind = "local.food.publication",
            id = publicationId,
            revision = Revision(1),
            digest = PayloadDigest(digest("food-pub")),
            authorizedBy = actorId,
            signingKeyId = signingKeyId,
            operationId = seedOp,
        )
        val catalogPubRef = LocalFoodSourceReferenceV1(
            kind = "local.catalog.publication",
            id = itemId,
            revision = Revision(1),
            digest = PayloadDigest(digest("catalog-pub")),
            authorizedBy = actorId,
            signingKeyId = signingKeyId,
            operationId = null,
        )
        val ingredient = LocalFoodIngredientV1(
            componentId = ingredientComponentId,
            skuId = ingredientSkuId,
            skuRevision = Revision(1),
            quantityPerYield = qty(1),
            requiredBaseQuantity = qty(1),
        )
        for ((pid, bid) in listOf(pA1 to batchA, pA2 to batchA, pB1 to batchB, pB2 to batchB)) {
            val qId = LocalFoodQuotationProfileV1.quotationId(pid, publicationId)
            foodDocs[LocalFoodProfileV1.key(LocalFoodProfileV1.PORTION, pid)] = foodBefore(
                LocalFoodProfileV1.PORTION,
                pid,
                FoodBodyV1.QuotedPortion(
                    orderId = sourceOrderId,
                    selection = selection(pid),
                    priceBatchId = bid,
                    quotationId = qId,
                    preparation = FoodPreparationState(pid, Revision(0), FoodPreparationStatus.NOT_SENT),
                ),
                schema = FoodQuotationStorageV1.QUOTED_PORTION_SCHEMA,
            )
            val quotation = LocalFoodRecipeQuotationV1(
                quotationId = qId,
                portionId = pid,
                activity = LocalSalesActivity.RESTAURANT,
                channel = LocalSalesChannel.DINE_IN,
                recipeId = recipeId,
                recipeRevision = Revision(1),
                publicationId = publicationId,
                outputSkuId = itemId,
                outputSkuRevision = Revision(1),
                choiceId = choiceId,
                selectedModifiers = emptyList(),
                description = "Dish",
                yieldQuantity = qty(1),
                portionQuantity = qty(1),
                pricingSkuId = itemId,
                selectedIngredients = listOf(ingredient),
                requiredRouteKeys = listOf(routeKeyId),
                signedPublication = "{}",
                publicationSources = listOf(foodPubRef, catalogPubRef),
            )
            val qEnv = FoodEnvelopeV1(scope, FoodQuotationStorageV1.RECIPE_QUOTATION, qId, Revision(1), seedOp,
                FoodBodyV1.RecipeQuotation(sourceOrderId, bid, quotation))
            val qSchema = FoodQuotationStorageV1.RECIPE_QUOTATION_SCHEMA
            val qBytes = foodStoredEnvelopeBytes(qEnv, qSchema)
            val qKey = LocalFoodProfileV1.key(FoodQuotationStorageV1.RECIPE_QUOTATION, qId)
            foodDocs[qKey] = FloorFoodBefore(qKey, Revision(1), qSchema, sha256(qBytes.copyBytes()), qEnv)
        }
        fun priceSources(portions: List<DomainId>, unitPriceText: String): List<LocalSalesPriceSourceV2> {
            val unitPrice = UnitPrice.parse(Currency.EGP, unitPriceText)
            return portions.map { pid ->
                LocalSalesPriceSourceV2(
                    scope = scope,
                    lineId = pid,
                    portionId = pid,
                    skuId = itemId,
                    companyPublicationId = publicationId,
                    companyPriceRuleId = id("150"),
                    companyPriceRevision = Revision(1),
                    companyPriceDigest = PayloadDigest(digest("price-${pid.value}")),
                    companyUnitPrice = unitPrice,
                    effectiveUnitPrice = unitPrice,
                    policyEntryId = null,
                    policyEntryRevision = null,
                    policyPublicationId = null,
                    policyEntryDigest = null,
                    branchOverrideEventId = null,
                    branchOverrideRevision = null,
                )
            }
        }
        foodDocs[LocalFoodProfileV1.key(LocalFoodProfileV1.PRICE_BATCH, batchA)] = foodBefore(
            LocalFoodProfileV1.PRICE_BATCH,
            batchA,
            FoodBodyV1.PriceBatch(
                sourceOrderId,
                StoredPricingSnapshotCodec.encode(quoteA),
                priceSources(listOf(pA1, pA2), "10.00"),
                floorSplitQuotedOrigin = true,
            ),
        )
        foodDocs[LocalFoodProfileV1.key(LocalFoodProfileV1.PRICE_BATCH, batchB)] = foodBefore(
            LocalFoodProfileV1.PRICE_BATCH,
            batchB,
            FoodBodyV1.PriceBatch(
                sourceOrderId,
                StoredPricingSnapshotCodec.encode(quoteB),
                priceSources(listOf(pB1, pB2), "25.00"),
                floorSplitQuotedOrigin = true,
            ),
        )

        val access = object : FloorTableOpsAccess {
            override val scope: BranchScope get() = this@Wave13SalesStoreHardeningTest.scope
            override suspend fun readTable(tableId: DomainId): FloorTableBefore? =
                if (tableId == tableState.tableId) FloorTableBefore(Revision(1), tableState) else null
            override suspend fun findActiveTableHoldingCheck(orderId: DomainId): DomainId? =
                if (orderId == sourceOrderId) tableId else null
            override suspend fun readFood(kind: String, id: DomainId): FloorFoodBefore? =
                foodDocs[LocalFoodProfileV1.key(kind, id)]
            override suspend fun readFoodCollectionStatus(collectionId: DomainId): FoodCollectionStatus? = null
            override suspend fun readClaim(claim: ClaimKey): DomainId? = null
        }

        val plan = planFloorTableOps(
            access = access,
            actorId = actorId,
            operationId = splitOp,
            request = LocalFloorTableOpsRequestV1.SplitCheck(
                tableId = tableId,
                expectedRevision = Revision(0),
                sourceOrderId = sourceOrderId,
                targetOrderId = targetOrderId,
                movePortionIds = listOf(pA1, pB1),
            ),
            recordedAt = at,
        )

        val applied = assertIs<FloorTableOpsPlan.Apply>(plan)
        assertEquals(2, applied.table.checks.size)
        val sourceCheck = applied.table.checks.single { it.orderId == sourceOrderId }
        val targetCheck = applied.table.checks.single { it.orderId == targetOrderId }
        assertEquals(listOf(pA2, pB2), sourceCheck.portionIds)
        assertEquals(listOf(pA1, pB1), targetCheck.portionIds)

        val movedBatchA = foodId("floor-split-batch", "${splitOp.value}/${batchA.value}")
        val movedBatchB = foodId("floor-split-batch", "${splitOp.value}/${batchB.value}")
        assertTrue(applied.writes.any { it.key == LocalFoodProfileV1.key(LocalFoodProfileV1.PRICE_BATCH, movedBatchA) })
        assertTrue(applied.writes.any { it.key == LocalFoodProfileV1.key(LocalFoodProfileV1.PRICE_BATCH, movedBatchB) })
    }

    // ── 2. DistributedPhysicalNativeAcquisition.close() FD/lock leak fix (R6-P1-6) ──

    @Test
    fun closeDistributedAcquisitionResourcesAlwaysClosesCatalogueAndNamespaceEvenWhenUnreturnedOrJournalHeld() = runTest {
        var catalogueCloseCalls = 0
        var namespaceCloseCalls = 0
        var qualificationReleaseCalls = 0
        var onClosedCalls = 0

        val fakeNamespace = object : OriginalPhysicalNativeNamespace {
            override fun prepare() = Unit
            override fun requireCurrent() = Unit
            override fun requireCensus(owner: LocalPhysicalCatalogueBinding, census: LocalPhysicalCatalogueNativeCensus) = Unit
            override fun close(): LocalPhysicalSpoolClose {
                namespaceCloseCalls += 1
                return LocalPhysicalSpoolClose.CLOSED
            }
        }

        // Case A: unreturnedNativeOwner == true -> must STILL close namespace unconditionally,
        // return HELD, and must NOT call releaseQualification or onClosed.
        val doneWork = CompletableDeferred(Unit)
        val rootJobA = Job()
        val outcomeA = closeDistributedAcquisitionResources(
            work = doneWork,
            root = rootJobA,
            closeOwnerProvider = { null },
            unreturnedNativeOwner = { true },
            journals = emptyList(),
            catalogue = { null },
            namespace = fakeNamespace,
            releaseQualification = {
                qualificationReleaseCalls += 1
                true
            },
            onClosed = { onClosedCalls += 1 },
        )
        assertEquals(LocalPhysicalSpoolClose.HELD, outcomeA)
        assertEquals(1, namespaceCloseCalls, "Namespace must be closed even when unreturnedNativeOwner=true")
        assertEquals(0, qualificationReleaseCalls, "Qualification must remain held on incomplete close")
        assertEquals(0, onClosedCalls, "Registry entry must remain held on incomplete close")

        // Case B: clean close -> closes namespace, releases qualification, invokes onClosed, returns CLOSED.
        val rootJobB = Job()
        val outcomeB = closeDistributedAcquisitionResources(
            work = doneWork,
            root = rootJobB,
            closeOwnerProvider = { null },
            unreturnedNativeOwner = { false },
            journals = emptyList(),
            catalogue = {
                catalogueCloseCalls += 1
                null
            },
            namespace = fakeNamespace,
            releaseQualification = {
                qualificationReleaseCalls += 1
                true
            },
            onClosed = { onClosedCalls += 1 },
        )
        assertEquals(LocalPhysicalSpoolClose.CLOSED, outcomeB)
        assertEquals(1, catalogueCloseCalls)
        assertEquals(2, namespaceCloseCalls)
        assertEquals(1, qualificationReleaseCalls)
        assertEquals(1, onClosedCalls)
        assertTrue(rootJobB.isCancelled)
    }

    // ── 3. LocalAuthorityHandover RBAC, Delegate Impersonation & Divergence Eviction (R6-P1-2 & #3) ──

    @Test
    fun authorityHandoverRequiresDeviceAdminReadBlocksDelegateImpersonationAndRefusesDivergenceEviction() = runTest {
        val recordId = id("200")
        val readHandler = LocalAuthorityHandoverReadHandler()
        val normalizedQuery = readHandler.normalize(LocalAuthorityHandoverCodec.read(recordId).payload)
        val readCtx = ReadContext(
            scope = scope,
            actorId = actorId,
            key = LocalAuthorityHandoverCodec.READ,
            semanticDigest = queryDigest(scope, actorId, LocalAuthorityHandoverCodec.READ, normalizedQuery),
        )
        val preparedRead = readHandler.prepare(normalizedQuery, emptyReadView(), readCtx)
        val req = preparedRead.requirements.single()
        assertEquals(SecurityAction.DEVICE_ADMINISTRATION, req.permission.action)
        assertEquals(OwnerConstraint.Unrestricted, req.owner)

        // Provision with delegateActorId (!= actorId)
        val oldMaster = AuthorityIdentity(id("201"), id("202"), Revision(1))
        val newMaster = AuthorityIdentity(id("203"), id("204"), Revision(2))
        val provisioned = assertIs<ProposedOutcome.Apply>(
            proposeAuthorityHandover(
                scope = scope,
                actorId = actorId,
                request = LocalAuthorityHandoverRequestV1.ProvisionAuthority(
                    recordId = recordId,
                    initialAuthority = oldMaster,
                    initialDelegateActorId = delegateActorId,
                    delegateKeyFingerprintSha256 = digest("delegate-key"),
                ),
                currentRecord = null,
                recordedAt = at,
            ),
        )
        val state = assertIs<LocalAuthorityHandoverResultV1.Recorded>(
            LocalAuthorityHandoverCodec.decodeResult(provisioned.result),
        ).state
        val row = LocalSalesRow(
            StoredAggregate(
                AggregateKey(LocalAuthorityHandoverCodec.KIND, recordId),
                Revision(1),
                LocalAuthorityHandoverCodec.SCHEMA,
                provisioned.changes.single().payload,
                sha256(provisioned.changes.single().payload.copyBytes()),
            ),
            state,
        )

        // Caller actorId != delegateActorId cannot impersonate delegateActorId on PreparePlannedHandover
        val binding = AuthorityTransferBinding(scope.branchId, id("205"), id("206"), oldMaster, newMaster)
        val impersonated = assertIs<ProposedOutcome.Reject>(
            proposeAuthorityHandover(
                scope = scope,
                actorId = actorId,
                request = LocalAuthorityHandoverRequestV1.PreparePlannedHandover(
                    recordId = recordId,
                    expectedRevision = state.revision,
                    proposal = PrepareHandover(
                        binding,
                        delegateActorId,
                        RecoveryEvidenceRef(id("207"), digest("ev1")),
                        RecoveryEvidenceRef(id("208"), digest("ev2")),
                    ),
                ),
                currentRecord = row,
                recordedAt = at,
            ),
        )
        assertEquals(
            "named_recovery_delegate_required",
            assertIs<LocalAuthorityHandoverResultV1.Refused>(LocalAuthorityHandoverCodec.decodeResult(impersonated.result)).reason,
        )

        // Refuses 65th returning device instead of evicting an active DIVERGENCE_ESCALATED_HOLD
        val retiredMaster = AuthorityIdentity(id("209"), id("210"), Revision(0))
        val activeHold = LocalReturningOldDeviceRecordV1(
            returnRecordId = id("211"),
            returningAuthority = retiredMaster,
            observedLastSequence = 50L,
            sealedCheckpointSequence = 40L,
            missingTailOperationIds = listOf(OperationId(id("212").value)),
            uncertainObligationIds = listOf(id("213")),
            status = LocalOldDeviceReturnStatusV1.DIVERGENCE_ESCALATED_HOLD,
            writerAuthorityGranted = false,
            silentReplayForbidden = true,
            registeredBy = actorId,
            registeredAt = at,
        )
        val fullReturning = listOf(activeHold) + (1..63).map { idx ->
            activeHold.copy(
                returnRecordId = id((220 + idx).toString()),
                status = LocalOldDeviceReturnStatusV1.RECONCILED_NO_DIVERGENCE,
                missingTailOperationIds = emptyList(),
                uncertainObligationIds = emptyList(),
            )
        }
        val fullState = state.copy(returningDevices = fullReturning)
        val fullRow = row.copy(value = fullState)
        val capacityReject = assertIs<ProposedOutcome.Reject>(
            proposeAuthorityHandover(
                scope = scope,
                actorId = actorId,
                request = LocalAuthorityHandoverRequestV1.RegisterReturningOldDevice(
                    recordId = recordId,
                    expectedRevision = fullState.revision,
                    returnRecordId = id("299"),
                    returningAuthority = retiredMaster,
                    observedLastSequence = 40L,
                    sealedCheckpointSequence = 40L,
                    missingTailOperationIds = emptyList(),
                    uncertainObligationIds = emptyList(),
                ),
                currentRecord = fullRow,
                recordedAt = at,
            ),
        )
        assertEquals(
            "returning_device_capacity_exceeded",
            assertIs<LocalAuthorityHandoverResultV1.Refused>(LocalAuthorityHandoverCodec.decodeResult(capacityReject.result)).reason,
        )
    }

    // ── 4. Peripheral Output & Configurable Kit RBAC + Overflow-Safe Allocation (R6-P1-2 & #10) ──

    @Test
    fun peripheralAndKitRbacAndOverflowSafeKitChargeAllocation() = runTest {
        val routeId = id("300")
        val drawerId = id("301")
        val jobId = id("302")

        fun peripheralAggregate(recId: DomainId, body: PeripheralOutputStoredBodyV1): StoredAggregate {
            val bytes = localSalesEncode(
                PeripheralOutputStoredRecordV1(LocalSalesScope.from(scope), body),
                PeripheralOutputStoredRecordV1.serializer(),
                32_768,
            )
            return StoredAggregate(
                AggregateKey(LocalPeripheralOutputCodec.KIND, recId),
                Revision(1),
                LocalPeripheralOutputCodec.SCHEMA,
                bytes,
                sha256(bytes.copyBytes()),
            )
        }

        val routeAgg = peripheralAggregate(
            routeId,
            PeripheralOutputStoredBodyV1.Route(
                LocalOutputRouteViewV1(
                    routeId = routeId,
                    revision = Revision(0),
                    role = LocalPeripheralRoleV1.RECEIPT_PRINTER,
                    transport = LocalPeripheralTransportV1.LAN,
                    osCapabilityProfile = "escpos-80mm",
                    stationCode = "FRONT-1",
                    ownerDeviceId = id("310"),
                    active = true,
                    updatedBy = actorId,
                    updatedAt = at,
                ),
            ),
        )
        val drawerAgg = peripheralAggregate(
            drawerId,
            PeripheralOutputStoredBodyV1.Drawer(
                LocalDrawerHardwareAuditViewV1(
                    drawerId = drawerId,
                    revision = Revision(0),
                    assignedRouteId = routeId,
                    assignedCustodianId = actorId,
                    openCount = 1,
                    repeatOpenCount = 0,
                    jamCount = 0,
                    lastOutcome = LocalDrawerHardwareOutcomeV1.OPENED,
                    events = emptyList(),
                    cashCustodyBalanceDeltaMinor = 0L,
                    updatedAt = at,
                ),
            ),
        )
        val jobAgg = peripheralAggregate(
            jobId,
            PeripheralOutputStoredBodyV1.Job(
                LocalPeripheralOutputJobViewV1(
                    jobId = jobId,
                    revision = Revision(0),
                    routeId = routeId,
                    sourceKind = LocalOutputSourceKindV1.PAID_SALE_RECEIPT,
                    sourceDocumentId = id("311"),
                    sourceCommitOperationId = OperationId(id("312").value),
                    copyKind = LocalOutputCopyKindV1.ORIGINAL,
                    reprintSequence = 0,
                    parentJobId = null,
                    copyBannerLabel = "ORIGINAL",
                    reprintReason = null,
                    payloadDigest = PayloadDigest(digest("receipt")),
                    status = LocalOutputJobStatusV1.QUEUED,
                    dispatchAttemptCount = 0,
                    adapterAckReference = null,
                    uncertainCause = null,
                    preDispatchFailureReason = null,
                    resolutionNote = null,
                    createdBy = otherActorId,
                    updatedBy = otherActorId,
                    createdAt = at,
                    updatedAt = at,
                ),
            ),
        )

        val peripheralView = emptyReadView(
            mapOf(
                routeAgg.key to routeAgg,
                drawerAgg.key to drawerAgg,
                jobAgg.key to jobAgg,
            ),
        )
        val peripheralReadHandler = LocalPeripheralOutputReadHandler()
        suspend fun readReqFor(recId: DomainId): AuthorizationRequirement {
            val q = peripheralReadHandler.normalize(LocalPeripheralOutputCodec.read(recId).payload)
            val ctx = ReadContext(scope, actorId, LocalPeripheralOutputCodec.READ, queryDigest(scope, actorId, LocalPeripheralOutputCodec.READ, q))
            return peripheralReadHandler.prepare(q, peripheralView, ctx).requirements.single()
        }
        assertEquals(SecurityAction.DEVICE_ADMINISTRATION, readReqFor(routeId).permission.action)
        assertEquals(SecurityAction.CASH_READ, readReqFor(drawerId).permission.action)
        val jobReadReq = readReqFor(jobId)
        assertEquals(SecurityAction.ORDER_READ, jobReadReq.permission.action)
        assertEquals(OwnerConstraint.OwnerPrivate(otherActorId), jobReadReq.owner)

        // Job mutation binds job.createdBy (otherActorId), not caller actorId
        val mutateReq = peripheralOutputAuthorizationRequirement(
            scope = scope,
            request = LocalPeripheralOutputRequestV1.MarkDispatching(jobId, Revision(0)),
            actorId = actorId,
            operationId = OperationId(id("313").value),
            semanticDigest = PayloadDigest(digest("dispatch")),
            existingJobCreator = otherActorId,
        )
        assertEquals(OwnerConstraint.OwnerPrivate(otherActorId), mutateReq.owner)

        // Marked reprint binds parentJob.createdBy (otherActorId), not caller actorId
        val reprintHandler = LocalPeripheralOutputHandler()
        val reprintReqPayload = reprintHandler.normalize(
            LocalPeripheralOutputCodec.encode(
                LocalPeripheralOutputRequestV1.IssueMarkedReprint(
                    reprintJobId = id("314"),
                    parentJobId = jobId,
                    routeId = routeId,
                    reprintSequence = 1,
                    reason = "Customer requested marked reprint",
                ),
            ),
        )
        val reprintOpId = OperationId(id("315").value)
        val reprintCtx = CommandContext(
            scope = scope,
            originalActorId = actorId,
            operationId = reprintOpId,
            key = reprintHandler.key,
            semanticDigest = semanticDigest(scope, actorId, reprintHandler.key, reprintReqPayload),
        )
        val preparedReprint = reprintHandler.prepare(reprintReqPayload, peripheralView, reprintCtx)
        assertEquals(OwnerConstraint.OwnerPrivate(otherActorId), preparedReprint.requirement.owner)

        // Configurable kit read handler requires ORDER_READ for KitOrder
        val kitOrderId = id("320")
        val kitOrderBody = ConfigurableKitStoredBodyV1.Order(
            LocalKitOrderViewV1(
                kitOrderId = kitOrderId,
                revision = Revision(0),
                kitDefinitionId = id("321"),
                orderId = id("322"),
                virtualParentStockAllowed = false,
                parentCharge = Money(Currency.USD, 10_000L),
                selectedChoiceOptionIds = emptyList(),
                children = emptyList(),
                parentPaid = false,
                paymentOperationId = null,
                paymentReissueCount = 0,
                allocatedAt = at,
                paidAt = null,
            ),
        )
        val kitBytes = localSalesEncode(
            ConfigurableKitRecordV1(LocalSalesScope.from(scope), kitOrderBody),
            ConfigurableKitRecordV1.serializer(),
            32_768,
        )
        val kitAgg = StoredAggregate(
            LocalConfigurableKitCodec.key(kitOrderId),
            Revision(1),
            LocalConfigurableKitCodec.SCHEMA,
            kitBytes,
            sha256(kitBytes.copyBytes()),
        )
        val kitReadHandler = LocalConfigurableKitReadHandler()
        val kitQuery = kitReadHandler.normalize(LocalConfigurableKitCodec.read(kitOrderId).payload)
        val kitCtx = ReadContext(scope, actorId, LocalConfigurableKitCodec.QUERY, queryDigest(scope, actorId, LocalConfigurableKitCodec.QUERY, kitQuery))
        val kitView = emptyReadView(
            aggregates = mapOf(kitAgg.key to kitAgg),
            claims = mapOf(LocalConfigurableKitCodec.idClaim(kitOrderId) to kitOrderId),
        )
        assertEquals(
            SecurityAction.ORDER_READ,
            kitReadHandler.prepare(kitQuery, kitView, kitCtx).requirements.single().permission.action,
        )

        // Overflow-safe allocateParentChargeExact for huge 64-bit parent charge
        val hugeMinor = Long.MAX_VALUE / 2L
        val slots = listOf(3333, 3333, 3334).mapIndexed { idx, w ->
            LocalKitComponentSlotV1(
                slotId = id((330 + idx).toString()),
                componentSkuId = id((340 + idx).toString()),
                fulfillmentKind = LocalKitChildFulfillmentKindV1.RETAIL_STOCKED,
                quantity = qty(1),
                expectedUnitId = unitEach,
                expectedScale = 0,
                allocationWeightBasisPoints = w,
            )
        }
        val shares = allocateParentChargeExact(Money(Currency.USD, hugeMinor), slots)
        assertEquals(3, shares.size)
        assertTrue(shares.all { it.minor > 0L && it.currency == Currency.USD })
        assertEquals(hugeMinor, shares.sumOf { it.minor })
    }

    // ── 5. Fulfillment partial delivery failure & Fiscal overflow + byte-budget trimming (R6-P1-5, #10, #15) ──

    @Test
    fun partialDeliveryFailurePreservesRemainingUnitsAndFiscalExportTrimsWithin64KiB() = runTest {
        val fid = id("400")
        val partialDelivery = LocalFulfillmentViewV1(
            fulfillmentId = fid,
            revision = Revision(1),
            sourceDocumentId = id("401"),
            channel = LocalFulfillmentChannelV1.DELIVERY,
            state = LocalFulfillmentStateV1.OUT_FOR_DELIVERY,
            preparedFood = false,
            totalQuantity = 2L,
            outForDeliveryQuantity = 2L,
            deliveredOrServedQuantity = 0L,
            failedQuantity = 0L,
            destination = LocalDeliveryDestinationV1("Customer", "0100000", "Cairo"),
            courierActorId = actorId,
            courierCodEnabled = true,
            codExpectedAmount = Money(Currency.USD, 50_00L),
            codState = LocalCodCustodyStateV1.AWAITING_COURIER_COLLECTION,
            ownerActorId = actorId,
            createdAt = at,
            lastUpdatedAt = at,
        )
        val storedFulfill = StoredAggregate(
            LocalFulfillmentCodec.key(fid),
            Revision(2),
            LocalFulfillmentCodec.SCHEMA,
            localSalesEncode(FulfillmentRecordV1(LocalSalesScope.from(scope), partialDelivery), FulfillmentRecordV1.serializer(), 16_384),
            PayloadDigest(digest("f")),
        )
        val partialFail = assertIs<ProposedOutcome.Apply>(
            proposeFulfillment(
                scope = scope,
                actorId = actorId,
                request = LocalFulfillmentRequestV1.RecordFailure(
                    fulfillmentId = fid,
                    expectedRevision = Revision(1),
                    abandonedPickup = false,
                    failedQuantity = 1L,
                    disposition = LocalFailedGoodsDispositionV1.PACKAGED_INSPECT_REQUIRED,
                    feeRefundDecision = "WAIVE_PARTIAL",
                    reason = "One item damaged in transit",
                ),
                current = LocalSalesRow(storedFulfill, partialDelivery),
                recordedAt = at,
                codReferenceAlreadyClaimed = false,
            ),
        )
        val afterFail = assertIs<LocalFulfillmentResultV1.Recorded>(
            LocalFulfillmentCodec.decodeResult(partialFail.result),
        ).fulfillment
        assertEquals(LocalFulfillmentStateV1.OUT_FOR_DELIVERY, afterFail.state)
        assertEquals(1L, afterFail.outForDeliveryQuantity)
        assertEquals(1L, afterFail.failedQuantity)

        // Delivery failure with 0 outForDeliveryQuantity must be refused
        val undispatched = partialDelivery.copy(state = LocalFulfillmentStateV1.PENDING_HANDOVER, outForDeliveryQuantity = 0L)
        val badFail = assertIs<ProposedOutcome.Reject>(
            proposeFulfillment(
                scope = scope,
                actorId = actorId,
                request = LocalFulfillmentRequestV1.RecordFailure(
                    fulfillmentId = fid,
                    expectedRevision = Revision(1),
                    abandonedPickup = false,
                    failedQuantity = 1L,
                    disposition = LocalFailedGoodsDispositionV1.PACKAGED_INSPECT_REQUIRED,
                    feeRefundDecision = "NONE",
                    reason = "Not yet dispatched",
                ),
                current = LocalSalesRow(storedFulfill, undispatched),
                recordedAt = at,
                codReferenceAlreadyClaimed = false,
            ),
        )
        assertEquals(
            LocalFulfillmentRefusalV1.INVALID_TRANSITION,
            assertIs<LocalFulfillmentResultV1.Refused>(LocalFulfillmentCodec.decodeResult(badFail.result)).reason,
        )

        // Fiscal QueueOriginal rejects Long.MAX_VALUE + 1 signed overflow
        assertFailsWith<IllegalArgumentException> {
            LocalFiscalDocumentRequestV1.QueueOriginal(
                fiscalDocumentId = id("410"),
                kind = LocalFiscalDocumentKindV1.SALE_RECEIPT,
                sourceDocumentId = id("411"),
                debitAccountCode = "1100",
                creditAccountCode = "4100",
                taxClassificationCode = "VAT14",
                netAmount = Money(Currency.USD, Long.MAX_VALUE),
                taxAmount = Money(Currency.USD, 1L),
                totalAmount = Money(Currency.USD, Long.MIN_VALUE),
            )
        }

        // Accounting export read handler trims 100 entries cleanly within 65,536 bytes without throwing
        val aggMap = linkedMapOf<AggregateKey, StoredAggregate>()
        val claimMap = linkedMapOf<ClaimKey, DomainId>()
        for (i in 1..100) {
            val docId = id((500 + i).toString())
            val doc = LocalFiscalDocumentViewV1(
                fiscalDocumentId = docId,
                revision = Revision(0),
                fiscalNumber = "FISC-BRANCH-SYNTHETIC-LONG-INVOICE-SERIES-2026-${i.toString().padStart(12, '0')}",
                sequenceNumber = i.toLong(),
                kind = LocalFiscalDocumentKindV1.SUPPLIED_UNPAID_INVOICE,
                sourceDocumentId = id((700 + i).toString()),
                referenceDocumentId = id((900 + i).toString()),
                debitAccountCode = "1100-CASH-ACCOUNTS-RECEIVABLE-01",
                creditAccountCode = "4100-RETAIL-SALES-REVENUE-USD-01",
                taxClassificationCode = "VAT-STANDARD-14-PERCENT-CLASS-01",
                netAmount = Money(Currency.USD, 100_000_000_000L),
                taxAmount = Money(Currency.USD, 14_000_000_000L),
                totalAmount = Money(Currency.USD, 114_000_000_000L),
                syntheticProfile = true,
                state = LocalFiscalSubmissionStateV1.SUBMITTED_PENDING_CONFIRMATION,
                queuedByActorId = actorId,
                queuedOperationId = OperationId(id((1100 + i).toString()).value),
                queuedAt = at,
                lastUpdatedAt = at,
            )
            val bytes = localSalesEncode(
                FiscalDocumentRecordV1(LocalSalesScope.from(scope), doc),
                FiscalDocumentRecordV1.serializer(),
                16_384,
            )
            val key = LocalFiscalDocumentCodec.key(docId)
            aggMap[key] = StoredAggregate(key, Revision(1), LocalFiscalDocumentCodec.SCHEMA, bytes, sha256(bytes.copyBytes()))
            claimMap[LocalFiscalDocumentCodec.idClaim(docId)] = docId
        }
        val exportHandler = LocalAccountingExportReadHandler()
        val exportQuery = exportHandler.normalize(
            localSalesEncode(
                LocalAccountingExportQueryV1(after = null, limit = 100, delivery = LocalBranchReportDeliveryV1.VIEW),
                LocalAccountingExportQueryV1.serializer(),
                1_024,
            ),
        )
        val exportCtx = ReadContext(
            scope = scope,
            actorId = actorId,
            key = LocalFiscalDocumentCodec.QUERY,
            semanticDigest = queryDigest(scope, actorId, LocalFiscalDocumentCodec.QUERY, exportQuery),
        )
        val preparedExport = exportHandler.prepare(exportQuery, emptyReadView(aggMap, claimMap), exportCtx)
        val auth = authorize(preparedExport.requirements.single())
        val encodedPage = preparedExport.project(listOf(auth), at)
        assertTrue(encodedPage.size <= 65_536)
        val decodedPage = localSalesDecode(encodedPage, LocalAccountingExportPageV1.serializer(), 65_536)
        assertTrue(decodedPage.entries.isNotEmpty() && decodedPage.entries.size < 100)
        assertEquals(decodedPage.entries.last().fiscalDocumentId, decodedPage.nextAfter)
    }
}

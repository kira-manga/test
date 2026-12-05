package com.ukkera.pos.database

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlin.test.*
import org.junit.Assume.assumeTrue

/**
 * Self-authored native supporting test for the retail customer receipt checkpoint crosswalk
 * and the held scratch-free checkpoint-rooted operational receipt membership path.
 *
 * Uses genuine Linux SOFTWARE native custody, real Room/SQLite storage, real paid sale
 * finalization and real `sales.customer-receipt.write` commands. Shortened RUN admission
 * remains disabled; the existing full-audit scratch route stays active and verified.
 */
class RuntimeRetailCustomerReceiptCheckpointNativeSupportingTest {
    @Test fun fullAuditCrosswalkAndHeldScratchFreeCheckpointPathOperateWithoutScratchIndex(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("receipt-checkpoint-native")
            try {
                val prepared = preparePaidSaleWithFirstReceipt(fixture)
                val masterRoot = fixture.root.resolve("master")

                // Step A: Standard full-audit reopen STILL runs the scratch route AND closes the
                // receipt checkpoint crosswalk cleanly against the settled checkpoint root.
                fixture.master.openExisting()
                try {
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, fixture.master.service.mode.value)
                    assertEquals(1, receiptIndexes(masterRoot).size, "Full-audit route must preserve scratch index")
                    fixture.master.withOwner { endpoint, credentials ->
                        val head = readReceiptHead(endpoint, credentials, prepared.saleId)
                        assertEquals(1, head.eventCount)
                        assertEquals(Revision(1), head.headRevision)
                        assertEquals(prepared.firstReceiptOperationId, head.latestEventOperationId)
                    }
                } finally { fixture.master.close() }
                assertTrue(receiptIndexes(masterRoot).isEmpty())

                // Step B: Held scratch-free CheckpointRoot operational route (full closed scan
                // with receiptMembershipFactory = null + verified crosswalk binding -> ZERO scratch
                // index created on disk; reads, committed writes and rollbacks use settled root).
                val op2 = OperationId.random()
                val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
                    DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(masterRoot), SelfOwnedNativeProfileV1.LIVE)).context
                val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                    context.readOriginalBusinessPublications()).value
                val registry = LocalBranchCommerceRegistry(
                    NativeCompanyPublicationSignatureVerifier(publications.trust),
                    UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity,
                    UnavailableSalesPhysicalRecordingCapacityV2,
                    retailParticipants = UnavailableRetailJournalParticipantsSource,
                    nativePublications = publications,
                )
                val custody = try {
                    assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                        DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context)).custody
                } catch (failure: Throwable) {
                    withContext(NonCancellable) { context.close() }
                    throw failure
                }
                var composed: RoomSelfOwnedMasterComposition? = null
                var owner: RoomRuntimeHistoryOwner? = null
                var tokens: LocalSessionTokens? = null
                try {
                    val classifier = assertNotNull(registry.historyProducer.retailCustomerReceiptEventClassifier)
                    val bounded = RuntimeHistoryCheckpointLedgerVerifier.verifySettledCheckpoint(custody, classifier)
                    val boundedMembership = assertNotNull(bounded.receiptMembership)
                    assertSame(classifier, boundedMembership.classifier)
                    assertEquals(bounded.originalRecordDigest, boundedMembership.recordDigest)
                    assertEquals(bounded.stateRoot, boundedMembership.stateRoot)
                    assertTrue(receiptIndexes(masterRoot).isEmpty())

                    val admission = custody.runRoomWork(block = {
                        custody.recoverOriginalRollbackPager()
                        val session = custody.openOriginalReadOnly()
                        var closeStarted = false
                        try {
                            val selected = RuntimeHistoryScanner.scanOriginal(
                                session, registry.historyProducer, registry.stockProjection,
                                receiptMembershipFactory = null,
                            )
                            assertTrue(selected.holds.isEmpty(), "Unexpected holds: ${selected.holds}")
                            assertNull(selected.retailCustomerReceiptMembership)
                            val (root, nodes) = RuntimeHistoryStartup.requireSettledCheckpoint(session)
                            val binding = assertNotNull(selected.retailCustomerReceiptCrosswalk)
                                .verifyAgainstSettledCheckpoint(session, root, nodes)
                            assertEquals(1L, binding.verifiedReceiptCount)
                            assertEquals(binding.stateRoot, boundedMembership.stateRoot)
                            closeStarted = true
                            val closed = withContext(NonCancellable) { session.closeOriginalRead() }
                            val after = custody.reobserveAfterActualClose(closed)
                            val admitted = RoomOriginalHistoryAdmission.afterClosedScanWithCheckpointReceiptRoot(
                                selected, after, binding,
                            )
                            custody.admitOriginalRoomAfterClosedRead(after, null)
                            admitted
                        } catch (failure: Throwable) {
                            if (!closeStarted) withContext(NonCancellable) { session.closeOriginalRead() }
                            throw failure
                        }
                    }, discard = { custody.denyDataUse() })

                    assertTrue(receiptIndexes(masterRoot).isEmpty(), "Checkpoint-rooted admission must create zero scratch index")
                    val openedOwner = AndroidRuntimeHistoryStartup.openAdmitted(
                        fixture.master.factory.owner.platform, custody, admission,
                    )
                    owner = openedOwner
                    assertTrue(receiptIndexes(masterRoot).isEmpty(), "Opened checkpoint-rooted Room must have zero scratch index")

                    val actualPeer = custody.originalLocalPeer()
                    val runtime = RoomSelfOwnedMasterComposition(openedOwner, custody.runtimeSecurity, actualPeer)
                    composed = runtime
                    val endpoint = runtime.openOperational(
                        registry.commands, registry.reads,
                        object : SerialRegistrationMasterClock {
                            override fun now(): UtcInstant = UtcInstant(Clock.System.now())
                            override fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? = null
                        },
                        LocalMasterRetirement { runtime.deny() },
                        Dispatchers.IO, Dispatchers.Default,
                        UnavailablePhysicalRecordingExecutionGate,
                        registry.nativeOriginalImports,
                        registry.stockProjection,
                        registry.historyProducer,
                    )
                    val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                        endpoint.signIn(actualPeer.connectionId, LocalLoginIdentifier("owner.one"),
                            "synthetic-owner-pass-2026".toCharArray()))
                    tokens = auth.tokens
                    val credentials = LocalGatewayCredentials(actualPeer.connectionId, auth.tokens.access)

                    // 1. Operational read uses authoritative settled per-sale root with zero scratch.
                    val headBefore = readReceiptHead(endpoint, credentials, prepared.saleId)
                    assertEquals(1, headBefore.eventCount)
                    assertEquals(Revision(1), headBefore.headRevision)
                    assertEquals(prepared.firstReceiptOperationId, headBefore.latestEventOperationId)
                    assertTrue(receiptIndexes(masterRoot).isEmpty())

                    // 2. Operational write passes requireRetailCustomerReceiptMembershipDelta and
                    // advances expectedRoot in settleReceiptMembership with zero scratch.
                    val secondReceipt = LocalRetailCustomerReceiptRequestV1(
                        saleId = prepared.saleId,
                        expectedHeadRevision = Revision(1),
                        receivedAt = headBefore.original.paidFinalizeAt,
                        receiptTimeZoneId = LocalRetailCustomerReceiptProfileV1.RECEIPT_TIME_ZONE_ID,
                        observation = LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                        portions = listOf(LocalRetailCustomerReceiptPortionV1(prepared.portionId, Quantity(prepared.eachId, 1, 0))),
                    )
                    val applied = assertIs<MutationReply.Recorded>(
                        endpoint.execute(credentials, LocalRetailCustomerReceiptCodec.command(op2, secondReceipt)))
                    assertTrue(applied.committed, "Second receipt write failed: ${applied.code}")
                    assertTrue(receiptIndexes(masterRoot).isEmpty())

                    val headAfter = readReceiptHead(endpoint, credentials, prepared.saleId)
                    assertEquals(2, headAfter.eventCount)
                    assertEquals(Revision(2), headAfter.headRevision)
                    assertEquals(op2, headAfter.latestEventOperationId)

                    // 3. Stale expectedHeadRevision rejects cleanly without losing checkpoint root tracking.
                    val staleWrite = assertIs<MutationReply.Recorded>(
                        endpoint.execute(
                            credentials,
                            LocalRetailCustomerReceiptCodec.command(
                                OperationId.random(),
                                secondReceipt.copy(expectedHeadRevision = Revision(0)),
                            ),
                        ),
                    )
                    assertFalse(staleWrite.committed)
                    val headAfterReject = readReceiptHead(endpoint, credentials, prepared.saleId)
                    assertEquals(2, headAfterReject.eventCount)
                    assertEquals(Revision(2), headAfterReject.headRevision)
                    assertEquals(op2, headAfterReject.latestEventOperationId)
                    assertTrue(receiptIndexes(masterRoot).isEmpty())
                } finally {
                    withContext(NonCancellable) {
                        tokens?.destroy()
                        val activeComposition = composed
                        val activeOwner = owner
                        if (activeComposition != null) activeComposition.close()
                        else if (activeOwner != null) activeOwner.close()
                        else custody.close()
                    }
                }

                // Step C: Standard full-audit reopen sees both E1 and E2 and passes receipt crosswalk.
                fixture.master.openExisting()
                try {
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, fixture.master.service.mode.value)
                    fixture.master.withOwner { endpoint, credentials ->
                        val head = readReceiptHead(endpoint, credentials, prepared.saleId)
                        assertEquals(2, head.eventCount)
                        assertEquals(Revision(2), head.headRevision)
                        assertEquals(op2, head.latestEventOperationId)
                    }
                } finally { fixture.master.close() }
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    @Test fun checkpointRootAdmissionRejectsMismatchedClassifierOnBindStore(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("receipt-checkpoint-classifier-mismatch")
            try {
                preparePaidSaleWithFirstReceipt(fixture)
                val masterRoot = fixture.root.resolve("master")

                val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
                    DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(masterRoot), SelfOwnedNativeProfileV1.LIVE)).context
                val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                    context.readOriginalBusinessPublications()).value
                val registry = LocalBranchCommerceRegistry(
                    NativeCompanyPublicationSignatureVerifier(publications.trust),
                    UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity,
                    UnavailableSalesPhysicalRecordingCapacityV2,
                    retailParticipants = UnavailableRetailJournalParticipantsSource,
                    nativePublications = publications,
                )
                val custody = try {
                    assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                        DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context)).custody
                } catch (failure: Throwable) {
                    withContext(NonCancellable) { context.close() }
                    throw failure
                }
                var owner: RoomRuntimeHistoryOwner? = null
                try {
                    val admission = custody.runRoomWork(block = {
                        custody.recoverOriginalRollbackPager()
                        val session = custody.openOriginalReadOnly()
                        var closeStarted = false
                        try {
                            val selected = RuntimeHistoryScanner.scanOriginal(
                                session, registry.historyProducer, registry.stockProjection,
                                receiptMembershipFactory = null,
                            )
                            assertTrue(selected.holds.isEmpty())
                            val (root, nodes) = RuntimeHistoryStartup.requireSettledCheckpoint(session)
                            val binding = assertNotNull(selected.retailCustomerReceiptCrosswalk)
                                .verifyAgainstSettledCheckpoint(session, root, nodes)
                            closeStarted = true
                            val closed = withContext(NonCancellable) { session.closeOriginalRead() }
                            val after = custody.reobserveAfterActualClose(closed)
                            val admitted = RoomOriginalHistoryAdmission.afterClosedScanWithCheckpointReceiptRoot(
                                selected, after, binding,
                            )
                            custody.admitOriginalRoomAfterClosedRead(after, null)
                            admitted
                        } catch (failure: Throwable) {
                            if (!closeStarted) withContext(NonCancellable) { session.closeOriginalRead() }
                            throw failure
                        }
                    }, discard = { custody.denyDataUse() })

                    val openedOwner = AndroidRuntimeHistoryStartup.openAdmitted(
                        fixture.master.factory.owner.platform, custody, admission,
                    )
                    owner = openedOwner
                    val actualPeer = custody.originalLocalPeer()
                    val runtime = RoomSelfOwnedMasterComposition(openedOwner, custody.runtimeSecurity, actualPeer)
                    val differentClassifier = RuntimeRetailCustomerReceiptEventClassifier { _, _, _ -> DomainId.random() }
                    val mismatchedProducer = object : RuntimeHistoryBusinessProducer by registry.historyProducer {
                        override val retailCustomerReceiptEventClassifier: RuntimeRetailCustomerReceiptEventClassifier =
                            differentClassifier
                    }
                    assertFailsWith<IllegalStateException> {
                        runtime.openOperational(
                            registry.commands, registry.reads,
                            object : SerialRegistrationMasterClock {
                                override fun now(): UtcInstant = UtcInstant(Clock.System.now())
                                override fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? = null
                            },
                            LocalMasterRetirement { runtime.deny() },
                            Dispatchers.IO, Dispatchers.Default,
                            UnavailablePhysicalRecordingExecutionGate,
                            registry.nativeOriginalImports,
                            registry.stockProjection,
                            mismatchedProducer,
                        )
                    }
                } finally {
                    withContext(NonCancellable) {
                        val activeOwner = owner
                        if (activeOwner != null) activeOwner.close() else custody.close()
                    }
                }
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    private data class PreparedSaleReceipt(
        val saleId: DomainId,
        val portionId: DomainId,
        val eachId: DomainId,
        val firstReceiptOperationId: OperationId,
    )

    private suspend fun preparePaidSaleWithFirstReceipt(
        fixture: DeviceReadmissionNativeEffectsSupportingTest.Fixture,
    ): PreparedSaleReceipt {
        fixture.master.installAndOpen(
            additionalOwnerActions = setOf(
                SecurityAction.CUSTOMER_RECEIPT_RECORD,
                SecurityAction.RETURN_RECEIPT_LOOKUP,
                SecurityAction.CASH_MOVE,
                SecurityAction.CASH_READ,
                SecurityAction.ORDER_CREATE,
                SecurityAction.COLLECTION_BEGIN,
                SecurityAction.COLLECTION_FINALIZE,
                SecurityAction.COLLECTION_FINALIZE_ZERO,
            ),
            administrativeOwnerActions = setOf(
                SecurityAction.DEVICE_ADMINISTRATION,
                SecurityAction.CATALOG_ACTIVATE,
                SecurityAction.WAREHOUSE_CONFIGURE,
                SecurityAction.OPENING_INVENTORY_APPROVE,
                SecurityAction.CASH_CONFIGURE,
                SecurityAction.INVENTORY_ADJUST,
            ),
        )
        val scope = fixture.master.coordinates.scope
        val actor = fixture.master.coordinates.firstActorId
        val publications = assertNotNull(fixture.original().originalBusinessPublications())
        val each = DomainId.random()
        val sku = DomainId.random()
        val warehouse = DomainId.random()
        val drawer = DomainId.random()
        val cashSession = DomainId.random()
        val order = DomainId.random()
        val portion = DomainId.random()
        val sale = DomainId.random()
        val firstReceiptOp = OperationId.random()

        val publishedSku = LocalPublishedSkuV1(
            company = CompanyScope(scope.organizationId, scope.companyId),
            publicationId = DomainId.random(),
            skuId = sku,
            productId = DomainId.random(),
            catalogRevision = Revision(1),
            skuRevision = Revision(1),
            names = LocalNamesV1("Synthetic receipt SKU", "صنف إيصال"),
            code = "RECEIPT-TEST-SKU",
            barcodes = emptyList(),
            baseUnitId = each,
            quantityScale = 0,
            tracking = LocalTrackingV1.QUANTITY,
            fulfillment = LocalFulfillmentV1.RETAIL,
            requiresExpiry = false,
            canPurchase = true,
            canSell = true,
            active = true,
            conversions = emptyList(),
            prices = listOf(LocalPriceV1(
                ruleId = DomainId.random(),
                revision = Revision(1),
                channel = null,
                priority = 0,
                minimumQuantity = Quantity(each, 1, 0),
                effectiveFrom = TEST_TIME,
                unitPrice = UnitPrice.parse(Currency.EGP, "0"),
                inclusion = TaxInclusion.EXCLUSIVE,
                tax = TaxSnapshot(DomainId.random(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")),
            )),
            unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            containerDeposit = null,
        )
        val proposal = CompanyBusinessPublicationProposal(
            publishedSku.company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            publishedSku.publicationId, publishedSku.skuId,
            LocalConfigurationCodec.canonicalPublication(publishedSku),
        )
        val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            publications.prepare(proposal)).value
        val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            publications.review(action.originalActionId)).value
        val signedSku = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()))
            .value.readNativeCompanySku()

        fixture.master.withOwner { endpoint, credentials ->
            suspend fun apply(request: MutationRequest) {
                val reply = assertIs<MutationReply.Recorded>(endpoint.execute(credentials, request))
                assertTrue(reply.committed, "${request.command}: ${reply.code}")
            }
            apply(LocalStockRelationalCommandsV2.initializeFresh(OperationId.random(), DomainId.random(), "synthetic.receipt"))
            apply(MutationRequest(OperationId.random(), LocalConfigurationProfile.COMMAND,
                LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku))))
            apply(MutationRequest(OperationId.random(), LocalConfigurationProfile.COMMAND,
                LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null,
                    LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic warehouse", "مخزن اختبار"), true)))))
            val basis = DomainId.random(); val allocation = DomainId.random()
            apply(MutationRequest(OperationId.random(), LocalConfigurationProfile.COMMAND,
                LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, TEST_TIME, null,
                    listOf(LocalApprovedStockLineV1(allocation, sku, warehouse, Quantity(each, 4, 0), Money(Currency.EGP, 200), false)))))))
            apply(MutationRequest(OperationId.random(), LocalConfigurationProfile.COMMAND,
                LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null,
                    LocalSalesRouteV1(DomainId.random(), LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, warehouse, true)))))
            apply(LocalStockRelationalCommandsV2.opening(OperationId.random(), LocalGoodsReceiptRequest(
                DomainId.random(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
                listOf(LocalGoodsReceiptLine(DomainId.random(), allocation, DomainId.random(), sku, warehouse,
                    Quantity(each, 4, 0), null, null, null, LocalReceiptDisposition.RELEASED, Money(Currency.EGP, 200))),
                "synthetic.receipt")))
            apply(MutationRequest(OperationId.random(), LocalSalesStoreProfile.CASH_COMMAND,
                LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic drawer", Currency.EGP))))
            apply(MutationRequest(OperationId.random(), LocalSalesStoreProfile.CASH_COMMAND,
                LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureCustodian(actor))))
            apply(MutationRequest(OperationId.random(), LocalSalesStoreProfile.CASH_COMMAND,
                LocalCashCommandCodec.encode(LocalCashRequestV1.Open(cashSession, drawer, Revision(0), Revision(0),
                    BusinessDate(LocalDate(2026, 10, 23)), DomainId.random(), Money(Currency.EGP, 1_000),
                    LocalCashEvidenceV1(DomainId.random(), TEST_TIME)))))
            apply(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.CreateOrder(
                order, LocalOrderSelectionV1(LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP,
                    Revision(0), listOf(LocalOrderLineV1(DomainId.random(), portion, sku, Quantity(each, 2, 0)))))))
            val collection = DomainId.random(); val reservation = DomainId.random()
            apply(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Begin(
                order, Revision(0), cashSession, Revision(0), collection, reservation)))
            apply(LocalCollectionStockCodecV2.command(OperationId.random(), LocalCollectionStockRequestV2.Finalize(
                order, Revision(1), collection, Revision(0), Revision(1), sale, DomainId.random())))

            val beforeRead = assertIs<ReadReply.Data>(
                endpoint.read(credentials, LocalRetailCustomerReceiptReadCodec.request(LocalRetailCustomerReceiptQueryV1.Head(sale))))
            val notRecorded = assertIs<LocalRetailCustomerReceiptReadResultV1.NotRecorded>(
                LocalRetailCustomerReceiptReadCodec.decode(beforeRead.payload))
            apply(LocalRetailCustomerReceiptCodec.command(
                firstReceiptOp,
                LocalRetailCustomerReceiptRequestV1(
                    saleId = sale,
                    expectedHeadRevision = Revision(0),
                    receivedAt = notRecorded.original.paidFinalizeAt,
                    receiptTimeZoneId = LocalRetailCustomerReceiptProfileV1.RECEIPT_TIME_ZONE_ID,
                    observation = LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                    portions = listOf(LocalRetailCustomerReceiptPortionV1(portion, Quantity(each, 1, 0))),
                ),
            ))
        }
        fixture.master.close()
        return PreparedSaleReceipt(sale, portion, each, firstReceiptOp)
    }

    private suspend fun readReceiptHead(
        endpoint: LocalMasterClient,
        credentials: LocalGatewayCredentials,
        saleId: DomainId,
    ): LocalRetailCustomerReceiptHeadViewV1 {
        val reply = assertIs<ReadReply.Data>(
            endpoint.read(credentials, LocalRetailCustomerReceiptReadCodec.request(LocalRetailCustomerReceiptQueryV1.Head(saleId))))
        return assertIs<LocalRetailCustomerReceiptReadResultV1.Head>(
            LocalRetailCustomerReceiptReadCodec.decode(reply.payload)).value
    }

    private fun receiptIndexes(masterRoot: Path): List<Path> = Files.list(masterRoot.resolve("native-data")).use { paths ->
        paths.filter { it.fileName.toString().startsWith("ukkera-native-receipt-data-v1-") }.toList()
    }
}

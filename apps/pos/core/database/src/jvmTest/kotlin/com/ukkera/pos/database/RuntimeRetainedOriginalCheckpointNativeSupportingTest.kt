package com.ukkera.pos.database

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.UnavailableRetailJournalParticipantsSource
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.*
import org.junit.Assume.assumeTrue

/**
 * Self-authored native supporting test for settled checkpoint root verification of kernel
 * execute idempotency and lookup in an admitted native frame without a stock codec.
 * The same endpoint continues to deny new requests after the owner enters POLICY_HELD.
 */
class RuntimeRetainedOriginalCheckpointNativeSupportingTest {
    @Test fun executeIdempotencyAndLookupVerifySettledRootWithoutStockCodecAndRespectPolicyHold(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("retained-original-checkpoint-native")
            try {
                fixture.master.installAndOpen(
                    administrativeOwnerActions = setOf(
                        SecurityAction.DEVICE_ADMINISTRATION,
                        SecurityAction.CATALOG_ACTIVATE,
                    ),
                )
                val scope = fixture.master.coordinates.scope
                val actor = fixture.master.coordinates.firstActorId
                val publications = assertNotNull(fixture.original().originalBusinessPublications())
                val each = DomainId.random()
                val sku = DomainId.random()
                val publishedSku = LocalPublishedSkuV1(
                    company = CompanyScope(scope.organizationId, scope.companyId),
                    publicationId = DomainId.random(),
                    skuId = sku,
                    productId = DomainId.random(),
                    catalogRevision = Revision(1),
                    skuRevision = Revision(1),
                    names = LocalNamesV1("Synthetic retained SKU", "صنف محفوظ"),
                    code = "RETAINED-ROOT-SKU",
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
                    prices = listOf(
                        LocalPriceV1(
                            ruleId = DomainId.random(),
                            revision = Revision(1),
                            channel = null,
                            priority = 0,
                            minimumQuantity = Quantity(each, 1, 0),
                            effectiveFrom = TEST_TIME,
                            unitPrice = UnitPrice.parse(Currency.EGP, "0"),
                            inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(DomainId.random(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    containerDeposit = null,
                )
                val proposal = CompanyBusinessPublicationProposal(
                    publishedSku.company,
                    CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publishedSku.publicationId,
                    publishedSku.skuId,
                    LocalConfigurationCodec.canonicalPublication(publishedSku),
                )
                val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
                    publications.prepare(proposal),
                ).value
                val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
                    publications.review(action.originalActionId),
                ).value
                val signedSku = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value.readNativeCompanySku()

                val committedOpId = OperationId.random()
                val installPayload = LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku))
                val committedCmd = MutationRequest(committedOpId, LocalConfigurationProfile.COMMAND, installPayload)
                val committedIdentity = OperationIdentity(
                    scope.branchId,
                    committedOpId,
                    actor,
                    1,
                    semanticDigest(scope, actor, committedCmd.command, committedCmd.payload).value,
                )
                val absentOpId = OperationId.random()
                val absentCmd = MutationRequest(absentOpId, LocalConfigurationProfile.COMMAND, installPayload)
                val absentIdentity = OperationIdentity(
                    scope.branchId,
                    absentOpId,
                    actor,
                    1,
                    semanticDigest(scope, actor, absentCmd.command, absentCmd.payload).value,
                )

                var recordedInstall: MutationReply.Recorded? = null
                fixture.master.withOwner { endpoint, credentials ->
                    val reply = assertIs<MutationReply.Recorded>(endpoint.execute(credentials, committedCmd))
                    assertTrue(reply.committed, "InstallCompanySku failed: ${reply.code}")
                    assertFalse(reply.replayed)
                    recordedInstall = reply
                }
                val committedReply = assertNotNull(recordedInstall)
                fixture.master.close()

                // Reopen as an admitted native frame with NO stock codec installed (`stockProjection = null`).
                val masterRoot = fixture.root.resolve("master")
                val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
                    DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(masterRoot), SelfOwnedNativeProfileV1.LIVE),
                ).context
                val reopenedPublications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                    context.readOriginalBusinessPublications(),
                ).value
                val registry = LocalBranchCommerceRegistry(
                    NativeCompanyPublicationSignatureVerifier(reopenedPublications.trust),
                    UnavailableSalesReturnPolicy,
                    UnavailableSalesRecordingCapacity,
                    UnavailableSalesPhysicalRecordingCapacityV2,
                    retailParticipants = UnavailableRetailJournalParticipantsSource,
                    nativePublications = reopenedPublications,
                )
                val custody = try {
                    assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                        DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context),
                    ).custody
                } catch (failure: Throwable) {
                    withContext(NonCancellable) { context.close() }
                    throw failure
                }
                var composed: RoomSelfOwnedMasterComposition? = null
                var owner: RoomRuntimeHistoryOwner? = null
                var tokens: LocalSessionTokens? = null
                try {
                    val admission = custody.runRoomWork(block = {
                        custody.recoverOriginalRollbackPager()
                        val session = custody.openOriginalReadOnly()
                        var closeStarted = false
                        try {
                            val selected = RuntimeHistoryScanner.scanOriginal(
                                session,
                                registry.historyProducer,
                                registry.stockProjection,
                                receiptMembershipFactory = null,
                            )
                            assertTrue(selected.holds.isEmpty(), "Unexpected holds: ${selected.holds}")
                            RuntimeHistoryStartup.requireSettledCheckpoint(session)
                            closeStarted = true
                            val closed = withContext(NonCancellable) { session.closeOriginalRead() }
                            val after = custody.reobserveAfterActualClose(closed)
                            val admitted = RoomOriginalHistoryAdmission.afterClosedScan(selected, after)
                            custody.admitOriginalRoomAfterClosedRead(after, null)
                            admitted
                        } catch (failure: Throwable) {
                            if (!closeStarted) withContext(NonCancellable) { session.closeOriginalRead() }
                            throw failure
                        }
                    }, discard = { custody.denyDataUse() })

                    val openedOwner = AndroidRuntimeHistoryStartup.openAdmitted(
                        fixture.master.factory.owner.platform,
                        custody,
                        admission,
                    )
                    owner = openedOwner
                    val actualPeer = custody.originalLocalPeer()
                    val runtime = RoomSelfOwnedMasterComposition(openedOwner, custody.runtimeSecurity, actualPeer)
                    composed = runtime
                    val endpoint = runtime.openOperational(
                        // This composition exercises the genuine configuration handler without
                        // installing unrelated streaming handlers that require their stock codec.
                        listOf(registry.commands.single { it.key == committedCmd.command }),
                        emptyList(),
                        object : SerialRegistrationMasterClock {
                            override fun now(): UtcInstant = UtcInstant(Clock.System.now())
                            override fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? = null
                        },
                        LocalMasterRetirement { runtime.deny() },
                        Dispatchers.IO,
                        Dispatchers.Default,
                        UnavailablePhysicalRecordingExecutionGate,
                        emptyList(),
                        stockProjection = null,
                        historyProducer = registry.historyProducer,
                    )
                    val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                        endpoint.signIn(
                            actualPeer.connectionId,
                            LocalLoginIdentifier("owner.one"),
                            "synthetic-owner-pass-2026".toCharArray(),
                        ),
                    )
                    tokens = auth.tokens
                    val credentials = LocalGatewayCredentials(actualPeer.connectionId, auth.tokens.access)

                    // 1. OPERATIONAL with stockProjection = null: execute replay, present lookup, absent lookup.
                    val replayedOperational = assertIs<MutationReply.Recorded>(endpoint.execute(credentials, committedCmd))
                    assertTrue(replayedOperational.replayed)
                    assertEquals(committedReply.sequence, replayedOperational.sequence)
                    assertEquals(committedReply.result, replayedOperational.result)

                    val foundOperational = assertIs<LookupReply.Found>(endpoint.lookup(credentials, committedIdentity))
                    assertEquals(committedReply.sequence, foundOperational.result.sequence)
                    assertEquals(committedReply.result, foundOperational.result.result)

                    val absentOperational = assertIs<LookupReply.AbsentAtCurrentWriter>(endpoint.lookup(credentials, absentIdentity))
                    assertEquals(absentOpId, absentOperational.operationId)

                    // POLICY_HELD keeps the recorded result but prevents the public worker
                    // from admitting a new lookup or execute, including an exact retry.
                    openedOwner.denyBusiness()
                    assertFalse(openedOwner.operational)
                    assertTrue(openedOwner.permitsHeldResults)
                    assertEquals(DeferredReason.STORAGE_UNCERTAIN,
                        assertIs<MutationReply.Deferred>(endpoint.execute(credentials, committedCmd)).reason)
                    assertEquals(DeferredReason.STORAGE_UNCERTAIN,
                        assertIs<LookupReply.Deferred>(endpoint.lookup(credentials, committedIdentity)).reason)
                    assertEquals(DeferredReason.STORAGE_UNCERTAIN,
                        assertIs<MutationReply.Deferred>(endpoint.execute(credentials, absentCmd)).reason)
                    assertEquals(DeferredReason.STORAGE_UNCERTAIN,
                        assertIs<LookupReply.Deferred>(endpoint.lookup(credentials, absentIdentity)).reason)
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
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }
}

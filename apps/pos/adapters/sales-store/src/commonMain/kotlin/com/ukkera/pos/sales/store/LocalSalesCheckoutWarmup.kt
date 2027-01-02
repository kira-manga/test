package com.ukkera.pos.sales.store

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.inventory.store.warmInventoryCheckoutCodecs
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.warmSalesSnapshotCodecs
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private val salesCheckoutCodecsWarmed = MutableStateFlow(false)

/**
 * Pure in-memory JVM warmup executing real encode/decode round-trips for all retail checkout
 * command, result, physical-journal, customer-receipt, read, snapshot, pricing, inventory, and
 * timezone paths once per process on operational open. Performs zero DB/file IO, zero mutation,
 * and retains no authority or business state.
 */
public fun warmSalesCheckoutCodecs() {
    if (!salesCheckoutCodecsWarmed.compareAndSet(false, true)) return
    warmSalesSnapshotCodecs()
    warmInventoryCheckoutCodecs()
    val cairoTz = TimeZone.of(LocalRetailCustomerReceiptProfileV1.RECEIPT_TIME_ZONE_ID)
    val id1 = DomainId("019ad62c-d830-7000-8000-000000000101")
    val id2 = DomainId("019ad62c-d830-7000-8000-000000000102")
    val id3 = DomainId("019ad62c-d830-7000-8000-000000000103")
    val id4 = DomainId("019ad62c-d830-7000-8000-000000000104")
    val id5 = DomainId("019ad62c-d830-7000-8000-000000000105")
    val op1 = OperationId(id1.value)
    val op2 = OperationId(id2.value)
    val op3 = OperationId(id3.value)
    val scope = BranchScope(id1, id2, id3)
    val salesScope = LocalSalesScope.from(scope)
    val digest = PayloadDigest("a".repeat(64))
    val at = UtcInstant.parseCanonical("2026-08-01T08:00:00Z")
    val selection = LocalOrderSelectionV1(
        LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
        listOf(LocalOrderLineV1(id2, id3, id4, Quantity(id5, 1, 0))),
    )
    val createReq = LocalCollectionStockRequestV2.CreateOrder(id1, selection)
    val beginReq = LocalCollectionStockRequestV2.Begin(id1, Revision(0), id2, Revision(0), id3, id4)
    val finalizeReq = LocalCollectionStockRequestV2.Finalize(id1, Revision(1), id2, Revision(1), Revision(1), id3, id4)
    val atomicCashReq = LocalCollectionStockRequestV2.AtomicCounterCheckout(
        id1, Revision(0), id2, Revision(0), id3, id4, id5, id1,
        LocalAtomicCounterPaymentV2.Cash(id2, Money(Currency.EGP, 2_000), Money(Currency.EGP, 100), LocalCashEvidenceV1(id5, at)),
    )
    val atomicExternalReq = LocalCollectionStockRequestV2.AtomicCounterCheckout(
        id1, Revision(0), id2, Revision(0), id3, id4, id5, id1,
        LocalAtomicCounterPaymentV2.External(id2, id3, Revision(0), LocalCashEvidenceV1(id5, at), "TERM-W", "REF-W"),
    )
    LocalCollectionStockCodecV2.decode(LocalCollectionStockCodecV2.encode(atomicCashReq))
    LocalCollectionStockCodecV2.decode(LocalCollectionStockCodecV2.encode(atomicExternalReq))
    val startReq = LocalCollectionRequestV3.Start(
        id1, Revision(0), id2, Revision(0), Revision(1),
        listOf(LocalSalesStockRevisionV1(id3, Revision(1))),
        id4, LocalTenderSelectionV1.Cash, Money(Currency.EGP, 1_000), null,
        op1, op2, id4, id5,
    )
    val target = LocalJournalTargetV3(SalesRecordingKind.PAYMENT_ATTESTATION, id1, id2, id4, op1, op2, op3)
    val recordCashReq = LocalCollectionRequestV3.RecordOriginal(
        target,
        LocalPaymentOutcomeV3.CashReceived(
            Money(Currency.EGP, 2_000), Money(Currency.EGP, 100), LocalCashEvidenceV1(id5, at),
        ),
    )
    val recordCardReq = LocalCollectionRequestV3.RecordOriginal(
        target,
        LocalPaymentOutcomeV3.ExternalAttested(LocalCashEvidenceV1(id5, at), "TERM-W", "REF-W"),
    )
    val applyReq = LocalCollectionRequestV3.ApplyObservation(op2, LocalJournalFactPhaseV3.ORIGINAL)
    val finStarted = LocalFinancialResultV3.AttemptStarted(
        target, Money(Currency.EGP, 1_900), digest.value, digest.value, null,
        listOf(LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, id1, Revision(1))),
        listOf(LocalSalesStockRevisionV1(id3, Revision(1))),
    )
    val finPending = LocalFinancialResultV3.Pending(
        target, LocalJournalFactPhaseV3.ORIGINAL, LocalJournalPendingReasonV3.AWAITING_FINANCIAL_APPLICATION,
    )
    val finApplied = LocalFinancialResultV3.Applied(
        target, LocalJournalFactPhaseV3.ORIGINAL, op3, LocalSalesAction.PAYMENT_RECORDED,
        listOf(LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, id1, Revision(2))),
    )
    val finHeld = LocalFinancialResultV3.StockHeld(
        id1, id2, Revision(1), digest.value, at,
        listOf(LocalSalesStockRevisionV1(id3, Revision(1))),
    )
    val retailOwnerV3 = LocalRetailJournalOwnerV3(id1, id1, id3, id4)
    val retailDomainReq = LocalRetailDomainRequirementV3(
        schemaVersion = 3,
        target = target,
        amount = Money(Currency.EGP, 1_900),
        tender = LocalTenderViewV1("CASH"),
        documentRevision = Revision(0),
        sessionRevision = Revision(0),
        authority = AuthorityIdentity(id1, id1, Revision(1)),
        masterOwner = retailOwnerV3,
        clientOwner = LocalRetailJournalOwnerV3(id1, id1, id2, id4),
        financialResources = listOf(RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, id1)),
    )
    val sourceRefV3 = LocalRetailSourceReferenceV3(id4, digest.value, digest.value, digest.value, 0)
    val retailSlotV3 = LocalRetailJournalSlotV3(
        schemaVersion = 3,
        scope = salesScope,
        actorId = id4,
        intentSemanticDigest = digest.value,
        domain = retailDomainReq,
        masterAllocationId = id4,
        clientAllocationId = id5,
        masterStorageProfile = LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1.name,
        clientStorageProfile = LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1.name,
        masterSource = sourceRefV3,
        clientSource = sourceRefV3,
    )
    val retailFactV3 = LocalRetailJournalFactV3(
        schemaVersion = 3,
        scope = salesScope,
        target = target,
        phase = LocalJournalFactPhaseV3.ORIGINAL,
        originalActorId = id4,
        recordingActorId = id4,
        normalizedBody = "{}",
        bodyDigest = digest.value,
        semanticDigest = digest.value,
        slotDigest = digest.value,
        originalBodyDigest = null,
        recordedAt = at,
    )
    val retailBeforeV3 = LocalRetailBeforeV3(
        scope = salesScope,
        capturingOperationId = op1,
        role = "collection",
        sourceKind = LocalSalesStoreProfile.COLLECTION_KIND,
        sourceId = id1,
        storageRevision = Revision(1),
        sourceSchema = "sales.collection/v1",
        sourceDigest = digest.value,
        sourceBody = "{}",
    )
    val retailAppV3 = LocalRetailJournalApplicationV3(
        schemaVersion = 3,
        scope = salesScope,
        target = target,
        phase = LocalJournalFactPhaseV3.ORIGINAL,
        actorId = id4,
        revision = Revision(1),
        state = LocalJournalApplicationStateV3.APPLIED,
        reason = null,
        updatedAt = at,
        lastApplicationOperationId = op3,
        appliedAction = LocalSalesAction.PAYMENT_RECORDED,
        financialRevisions = listOf(LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, id1, Revision(2))),
        financialProof = LocalRetailApplicationProofV3(listOf(retailBeforeV3), LocalRetailParentApplicationV3(op2, Revision(1), digest.value)),
    )
    val receiptPortion = LocalRetailCustomerReceiptPortionV1(id2, Quantity(id3, 1, 0))
    val receiptReq = LocalRetailCustomerReceiptRequestV1(
        id1, Revision(0), at, LocalRetailCustomerReceiptProfileV1.RECEIPT_TIME_ZONE_ID,
        LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
        listOf(receiptPortion),
    )
    val receiptApplied = LocalRetailCustomerReceiptResultV1.Applied(
        id1, op1, Revision(1), at, LocalRetailCustomerReceiptProfileV1.RECEIPT_TIME_ZONE_ID, at,
    )
    val receiptSource = LocalRetailCustomerReceiptSaleSourceV1(
        LocalRetailCustomerReceiptProfileV1.SOURCE_SCHEMA, salesScope, id1, id2, id4,
        Revision(1), "sales.sale/v1", digest, op1, id4, "sales.collection.stock", 2, digest,
        id5, Revision(1), JournalSequence(1), at,
    )
    val receiptHead = LocalRetailCustomerReceiptHeadV1(
        LocalRetailCustomerReceiptProfileV1.HEAD_SCHEMA, receiptSource, Revision(1),
        listOf(op2), listOf(receiptPortion), op2,
    )
    val receiptEvent = LocalRetailCustomerReceiptEventV1(
        LocalRetailCustomerReceiptProfileV1.EVENT_SCHEMA, op2, id4,
        digest, LocalRetailCustomerReceiptAuthorizationV1(id4, id5, SessionGeneration(1), Revision(1)),
        LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER, listOf(receiptPortion),
        at, LocalRetailCustomerReceiptProfileV1.RECEIPT_TIME_ZONE_ID, at, null, null, null, null,
        listOf(RecoveryResourceKey(RecoveryResourceKind.ORDER_CUSTODY, id1)), receiptHead, receiptApplied,
    )
    val salesApplied = LocalSalesResultV1.Applied(
        LocalSalesAction.SALE_FINALIZED, id1,
        listOf(LocalSalesRevision(LocalSalesStoreProfile.SALE_KIND, id1, Revision(1))),
        Money(Currency.EGP, 1_900),
    )
    val unavailable = LocalSalesResultV1.Unavailable(LocalSalesUnavailable.UNSUPPORTED_ACTIVITY)
    val link = CommerceRowLinkV2(scope, LocalSalesStoreProfile.SALE_KIND, id1, Revision(1), digest, op1, id4, "sales.collection.stock", 2, digest)
    val effect = CommerceRowEffectV2(LocalSalesStoreProfile.ORDER_KIND, id1, null, null, digest)
    val workState = LocalWorkState(salesScope, id4, Revision(1), listOf(id1), emptyList(), emptyList())
    val orderContext = LocalOrderContext(salesScope, id1, Revision(0), Revision(0), selection)
    val cashMovement = LocalCashMovementFact(
        salesScope, id1, op1, id4, id2, "SALE_CASH_PAYMENT",
        Money(Currency.EGP, 1_900), Money(Currency.EGP, 2_000), Money(Currency.EGP, 100),
        LocalCashEvidenceV1(id5, at), "sale.payment", at,
    )
    val journalReq = LocalPhysicalJournalRequirementV1(
        scope, id4, op1, digest, op2, op3, id4, "retail.collection.payment/v3",
        CommandKey("sales.collection.v3", 3), digest, id4, id5, id1, id2,
        LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
        LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1,
        StoredBytes(byteArrayOf(1, 2, 3, 4)),
    )
    val journalOwner = LocalPhysicalCatalogueBinding(
        scope = scope,
        installationId = id1,
        deviceId = id1,
        catalogueId = id3,
        role = LocalPhysicalSpoolRole.MASTER,
        keyId = id4,
    )
    val clientJournalOwner = LocalPhysicalCatalogueBinding(
        scope = scope,
        installationId = id1,
        deviceId = id1,
        catalogueId = id2,
        role = LocalPhysicalSpoolRole.CLIENT,
        keyId = id4,
    )
    val discoveryRoot = LocalPhysicalDiscoveryRootV1(
        indexGeneration = 1L,
        scope = scope,
        installationId = id1,
        installationGenesisDigest = digest,
        authorityAssignmentId = id1,
        authorityDeviceId = id1,
        authorityEpoch = Revision(1),
        foundingActorId = id4,
        masterCatalogue = journalOwner,
        clientCatalogue = clientJournalOwner,
        watermark = LocalPhysicalDiscoveryCatalogueWatermark(0, digest, 0, digest),
        anchorObservedHead = NativeHistoryRecordedHeadV2(1L, digest, digest, 1L, 1L, digest, digest, digest),
        anchorObservedStateRootDigest = digest,
        activeEntries = listOf(
            LocalPhysicalDiscoveryActiveEntry(
                clientAllocationId = id5,
                masterAllocationId = id4,
                masterGeneration = 0,
                clientGeneration = 0,
                masterSlotIndex = 0,
                clientSlotIndex = 0,
                requirementDigest = digest,
                state = LocalPhysicalDiscoveryActiveState.PENDING_IMPORT,
            ),
        ),
        recentSettled = emptyList(),
        totalSettledCount = 0L,
        sealedSettledGenerationWatermark = -1,
        sealedSettledChainDigest = LocalPhysicalDiscoveryIndexFormatV1.EMPTY_SEALED_CHAIN_DIGEST,
    )
    val journalBinding = LocalPhysicalJournalBinding(journalReq, journalOwner, 0, id4)
    val journalNative = LocalPhysicalSpoolNativeIdentity(
        LocalPhysicalSpoolStorageProfileV1.JVM_POSIX_FULL_WRITE_FORCE_V1, "dir", "file", "owner", "crypto",
    )
    val journalReceipt = LocalPhysicalJournalReceipt(journalBinding, journalNative, digest)
    val colQuery = LocalCollectionQueryV1.Collection(id1)
    val stockCutQuery = LocalCollectionQueryV1.StockCut(id1)
    val paidSaleQuery = LocalCollectionQueryV1.PaidSale(id1)
    val cashQuery = LocalCashQueryV1.Session(id2)
    val orderQuery = LocalOrderQueryV1.Order(id1)
    val receiptHeadQuery = LocalRetailCustomerReceiptQueryV1.Head(id1)
    val receiptEventQuery = LocalRetailCustomerReceiptQueryV1.Event(id1, op2)
    val returnReceiptQuery = LocalReturnQueryV1.Receipt(id1)
    val warmupCipher = object : PhysicalSpoolCipher {
        override val identity: String = "warmup.memory.only"
        override fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray =
            ByteArray(plaintext.size + PHYSICAL_SPOOL_ENVELOPE_BYTES).also { out -> plaintext.copyInto(out, PHYSICAL_SPOOL_ENVELOPE_BYTES) }
        override fun open(envelope: ByteArray, aad: ByteArray): ByteArray =
            envelope.copyOfRange(PHYSICAL_SPOOL_ENVELOPE_BYTES, envelope.size)
    }
    val journalCellSample = ByteArray(256) { it.toByte() }
    repeat(128) {
        val sealed = journalSeal(warmupCipher, "warmup.cell", digest, 0, 1024, digest, journalCellSample)
        journalOpen(warmupCipher, "warmup.cell", digest, 0, 1024, digest, sealed)
    }
    repeat(256) {
        at.value.toLocalDateTime(cairoTz)
        LocalCollectionStockCodecV2.decode(LocalCollectionStockCodecV2.encode(createReq))
        LocalCollectionStockCodecV2.decode(LocalCollectionStockCodecV2.encode(beginReq))
        LocalCollectionStockCodecV2.decode(LocalCollectionStockCodecV2.encode(finalizeReq))
        LocalCollectionCommandCodecV3.decode(LocalCollectionCommandCodecV3.encode(startReq))
        LocalCollectionCommandCodecV3.decode(LocalCollectionCommandCodecV3.encode(recordCashReq))
        LocalCollectionCommandCodecV3.decode(LocalCollectionCommandCodecV3.encode(recordCardReq))
        LocalCollectionCommandCodecV3.decode(LocalCollectionCommandCodecV3.encode(applyReq))
        LocalFinancialResultCodecV3.decode(LocalFinancialResultCodecV3.encode(finStarted))
        LocalFinancialResultCodecV3.decode(LocalFinancialResultCodecV3.encode(finPending))
        LocalFinancialResultCodecV3.decode(LocalFinancialResultCodecV3.encode(finApplied))
        LocalFinancialResultCodecV3.decode(LocalFinancialResultCodecV3.encode(finHeld))
        localSalesDecode(localSalesEncode(retailDomainReq, LocalRetailDomainRequirementV3.serializer()), LocalRetailDomainRequirementV3.serializer())
        localSalesDecode(localSalesEncode(retailSlotV3, LocalRetailJournalSlotV3.serializer()), LocalRetailJournalSlotV3.serializer())
        localSalesDecode(localSalesEncode(retailFactV3, LocalRetailJournalFactV3.serializer()), LocalRetailJournalFactV3.serializer())
        localSalesDecode(localSalesEncode(retailBeforeV3, LocalRetailBeforeV3.serializer()), LocalRetailBeforeV3.serializer())
        localSalesDecode(localSalesEncode(retailAppV3, LocalRetailJournalApplicationV3.serializer()), LocalRetailJournalApplicationV3.serializer())
        LocalRetailCustomerReceiptCodec.decode(LocalRetailCustomerReceiptCodec.encode(receiptReq))
        LocalRetailCustomerReceiptCodec.decodeResult(LocalRetailCustomerReceiptCodec.result(receiptApplied))
        localSalesDecode(localSalesEncode(receiptHead, LocalRetailCustomerReceiptHeadV1.serializer()), LocalRetailCustomerReceiptHeadV1.serializer())
        localSalesDecode(localSalesEncode(receiptEvent, LocalRetailCustomerReceiptEventV1.serializer()), LocalRetailCustomerReceiptEventV1.serializer())
        LocalSalesResultCodec.decode(LocalSalesResultCodec.encode(salesApplied))
        localSalesDecode(localSalesEncode(unavailable, LocalSalesResultV1.serializer()), LocalSalesResultV1.serializer())
        localSalesDecode(localSalesEncode(link, CommerceRowLinkV2.serializer()), CommerceRowLinkV2.serializer())
        localSalesDecode(localSalesEncode(effect, CommerceRowEffectV2.serializer()), CommerceRowEffectV2.serializer())
        localSalesDecode(localSalesEncode(workState, LocalWorkState.serializer()), LocalWorkState.serializer())
        localSalesDecode(localSalesEncode(orderContext, LocalOrderContext.serializer()), LocalOrderContext.serializer())
        localSalesDecode(localSalesEncode(cashMovement, LocalCashMovementFact.serializer()), LocalCashMovementFact.serializer())
        journalReadRequirement(journalRequirementBytes(journalReq))
        journalReadOwner(journalOwnerBytes(journalOwner))
        journalReadBinding(journalBindingBytes(journalBinding), journalOwner)
        journalReadReceipt(journalReceiptBytes(journalReceipt), journalOwner)
        journalGeometryBytes()
        journalDigestBytes(digest)
        LocalPhysicalDiscoveryIndexCodecV1.decode(LocalPhysicalDiscoveryIndexCodecV1.encode(discoveryRoot))
        LocalCollectionReadCodec.encode(colQuery)
        LocalCollectionReadCodec.encode(stockCutQuery)
        LocalCollectionReadCodec.encode(paidSaleQuery)
        LocalCashReadCodec.encode(cashQuery)
        LocalOrderReadCodec.encode(orderQuery)
        LocalRetailCustomerReceiptReadCodec.encode(receiptHeadQuery)
        LocalRetailCustomerReceiptReadCodec.encode(receiptEventQuery)
        LocalReturnReadCodec.encode(returnReceiptQuery)
    }
}

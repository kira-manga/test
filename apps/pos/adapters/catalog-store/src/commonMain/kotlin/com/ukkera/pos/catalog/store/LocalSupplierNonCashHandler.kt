package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.LocalStockHydrationCapacityUnavailable
import com.ukkera.pos.inventory.store.LocalStockRepository
import com.ukkera.pos.recovery.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*

/**
 * Durable Master command handler for non-cash supplier settlements (cheque, bank transfer,
 * InstaPay/wallet transfer), delegating economic conservation and clearance rules directly to
 * [NonCashSupplierSettlementEngine] (#152 / #427).
 */
internal class RecordNonCashSupplierSettlementHandler(private val stock: LocalStockRepository) : MasterCommandHandler {
    override val key: CommandKey = LocalSupplierSettlementProfile.RECORD_NON_CASH
    override val writableKinds: Set<String> = setOf(
        LocalSupplierSettlementProfile.NON_CASH,
        LocalSupplierSettlementProfile.ALLOCATION,
        LocalSupplierSettlementProfile.ADVANCE,
        LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS,
        LocalSupplierSettlementProfile.EVENT,
        LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS,
    )
    override val claimNamespaces: Set<String> = setOf(
        LocalPurchasingProfile.DOCUMENT_CLAIM,
        LocalSupplierSettlementProfile.NON_CASH_ADVANCE_RESERVE,
    )

    override fun normalize(input: StoredBytes): StoredBytes = purchasingNormalize(key, input)

    override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS && normalize(normalized) == normalized

    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(context.key == key && context.scope == view.scope &&
            semanticDigest(view.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalSupplierSettlementCodec.recordNonCash(normalized)
        val reader = PurchasingReader(view)
        val selected = reader.row(LocalPurchasingProfile.INVOICE, request.invoice.invoiceId) ?: run {
            check(reader.invoice(request.invoice.invoiceId) == null)
            return missingNonCashInvoice(context, request.invoice.invoiceId, request.invoice.expectedInvoiceRevision,
                request.settlementId, request.reasonCode, listOfNotNull(request.allocationId, request.newAdvanceIdForExcess))
        }
        if (selected.value.body is PurchasingBody.InvoiceCapture) {
            val captureCut = try { reader.invoice(request.invoice.invoiceId) }
                catch (_: PurchasingInvoiceCaptureUnqualified) { null }
                catch (_: PurchasingHydrationCapacityUnavailable) { null }
                catch (_: LocalStockHydrationCapacityUnavailable) { null }
            if (captureCut == null || !purchasingCaptureSettlementEligible(captureCut)) {
                return unqualifiedCaptureFinancialDeferral(
                    context, reader, selected, request.invoice.expectedProgressRevision, request.reasonCode,
                    setOf(supplierSettlementResource(request.settlementId),
                        supplierSettlementResource(DomainId(context.operationId.value))) +
                        listOfNotNull(request.allocationId, request.newAdvanceIdForExcess).map(::supplierSettlementResource),
                )
            }
        }
        val document = purchasingInvoiceClaim(selected)
        val refusalResources = setOf(
            supplierSettlementResource(document.id),
            supplierSettlementResource(document.supplierId),
            supplierSettlementResource(request.settlementId),
            supplierSettlementResource(request.evidenceId),
        ) + listOfNotNull(request.allocationId, request.newAdvanceIdForExcess).map(::supplierSettlementResource)
        return boundedPurchasingPreparation(context, document.id, request.invoice.expectedProgressRevision,
            request.amount, request.reasonCode, refusalResources) {
            val cut = reader.invoice(document.id) ?: error("Purchasing non-cash invoice unavailable")
            requirePurchasingCrossAccounts(reader, cut, stock, view)
            val supplier = supplierSettlementSupplier(view, document.supplierId)
            val existingNonCash = reader.row(LocalSupplierSettlementProfile.NON_CASH, request.settlementId)
            val existingAllocation = request.allocationId?.let { reader.row(LocalSupplierSettlementProfile.ALLOCATION, it) }
            val existingAdvance = request.newAdvanceIdForExcess?.let { reader.row(LocalSupplierSettlementProfile.ADVANCE, it) }
            val existingAdvanceAlloc = request.newAdvanceIdForExcess?.let { reader.row(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, it) }
            val existingAdvanceReserve = request.newAdvanceIdForExcess?.let { view.claim(nonCashAdvanceReserveClaim(it)) }
            val existingEvent = reader.row(LocalSupplierSettlementProfile.EVENT, DomainId(context.operationId.value))
            val resources = supplierNonCashResources(cut, supplier, request.settlementId, request.evidenceId,
                listOfNotNull(request.allocationId, request.newAdvanceIdForExcess)) + reader.supplierRecoveryResources
            preparedPurchasing(context, document.id, request.invoice.expectedProgressRevision, request.amount, request.reasonCode, resources) { auth, at ->
                val actualSupplier = supplier ?: throw PurchaseRejected("purchasing.supplier_required")
                purchaseRequire(actualSupplier.value.active && request.invoice.supplierId == document.supplierId,
                    "purchasing.non_cash.supplier_mismatch")
                purchaseRequire(cut.payable != null, "purchasing.recognized_payable_required")
                purchaseRequire(purchasingSupplierSelectionMatches(request.invoice, purchasingSupplierCashBasis(actualSupplier.row, cut)),
                    "purchasing.stale_revision")
                purchaseRequire(existingEvent == null, "purchasing.identity_already_used")
                val ledgerState = buildNonCashLedgerState(
                    scope = view.scope,
                    supplierId = document.supplierId,
                    cut = cut,
                    conflictingSettlement = existingNonCash,
                    conflictingAdvanceId = request.newAdvanceIdForExcess.takeIf { existingAdvance != null || existingAdvanceAlloc != null || existingAdvanceReserve != null },
                )
                val engineRequest = NonCashSettlementRequest(
                    settlementId = request.settlementId,
                    operationId = context.operationId,
                    scope = InventoryScope(view.scope.companyId, view.scope.branchId),
                    supplierId = request.invoice.supplierId,
                    invoiceId = request.invoice.invoiceId,
                    instrument = request.instrument,
                    documentaryReference = request.documentaryReference,
                    evidenceId = request.evidenceId,
                    paymentAmount = request.amount,
                    allowExcessAsAdvance = request.allowExcessAsAdvance,
                    newAdvanceIdForExcess = request.newAdvanceIdForExcess,
                    requireExternalClearance = request.requireExternalClearance,
                    recordedAt = at,
                )
                val entry = when (val outcome = NonCashSupplierSettlementEngine.settle(ledgerState, engineRequest)) {
                    is SupplierSettlementResult.Rejected -> throw PurchaseRejected("purchasing.non_cash.${outcome.reason.name.lowercase()}")
                    is SupplierSettlementResult.Updated -> outcome.entry
                }
                if (entry.amountAppliedToInvoice.minor > 0L) {
                    purchaseRequire(request.allocationId != null, "purchasing.non_cash.missing_allocation_id")
                    purchaseRequire(existingAllocation == null, "purchasing.identity_already_used")
                }
                val isCleared = entry.status == SettlementClearanceStatus.CLEARED
                requireSupplierInvoiceCapacity(
                    cut = cut,
                    addAllocation = isCleared && entry.amountAppliedToInvoice.minor > 0L,
                    addNonCash = true,
                    addNonCashPending = !isCleared,
                    addNonCashPendingHasAllocation = !isCleared && entry.amountAppliedToInvoice.minor > 0L,
                )
                reader.requireSupplierHydrationCapacity()
                supplierNonCashRecordEffects(SupplierSettlementWrites(context, at, auth), context.operationId, at,
                    request, actualSupplier, cut, entry)
            }
        }
    }
}

/**
 * Durable Master command handler for explicit clearance or bounce of a previously recorded
 * `PENDING_CLEARANCE` cheque or bank transfer, delegating to [NonCashSupplierSettlementEngine.resolvePendingClearance].
 */
internal class ResolveNonCashSupplierSettlementHandler(private val stock: LocalStockRepository) : MasterCommandHandler {
    override val key: CommandKey = LocalSupplierSettlementProfile.RESOLVE_NON_CASH
    override val writableKinds: Set<String> = setOf(
        LocalSupplierSettlementProfile.NON_CASH,
        LocalSupplierSettlementProfile.ALLOCATION,
        LocalSupplierSettlementProfile.ADVANCE,
        LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS,
        LocalSupplierSettlementProfile.EVENT,
        LocalSupplierSettlementProfile.INVOICE_SETTLEMENTS,
    )
    override val claimNamespaces: Set<String> = setOf(
        LocalPurchasingProfile.DOCUMENT_CLAIM,
        LocalSupplierSettlementProfile.NON_CASH_ADVANCE_RESERVE,
    )

    override fun normalize(input: StoredBytes): StoredBytes = purchasingNormalize(key, input)

    override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS && normalize(normalized) == normalized

    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(context.key == key && context.scope == view.scope &&
            semanticDigest(view.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalSupplierSettlementCodec.resolveNonCash(normalized)
        val reader = PurchasingReader(view)
        val selected = reader.row(LocalPurchasingProfile.INVOICE, request.invoice.invoiceId) ?: run {
            check(reader.invoice(request.invoice.invoiceId) == null)
            return missingNonCashInvoice(context, request.invoice.invoiceId, request.invoice.expectedInvoiceRevision,
                request.settlementId, request.reasonCode, listOf(request.evidenceId))
        }
        if (selected.value.body is PurchasingBody.InvoiceCapture) {
            val captureCut = try { reader.invoice(request.invoice.invoiceId) }
                catch (_: PurchasingInvoiceCaptureUnqualified) { null }
                catch (_: PurchasingHydrationCapacityUnavailable) { null }
                catch (_: LocalStockHydrationCapacityUnavailable) { null }
            if (captureCut == null || !purchasingCaptureSettlementEligible(captureCut)) {
                return unqualifiedCaptureFinancialDeferral(
                    context, reader, selected, request.invoice.expectedProgressRevision, request.reasonCode,
                    setOf(supplierSettlementResource(request.settlementId),
                        supplierSettlementResource(request.evidenceId),
                        supplierSettlementResource(DomainId(context.operationId.value))),
                )
            }
        }
        val document = purchasingInvoiceClaim(selected)
        val existingRow = reader.row(LocalSupplierSettlementProfile.NON_CASH, request.settlementId)
        val existingValue = existingRow?.value?.body as? PurchasingBody.NonCashSettlement
        val authAmount = existingValue?.value?.amount ?: document.total()
        val refusalResources = setOf(
            supplierSettlementResource(document.id),
            supplierSettlementResource(document.supplierId),
            supplierSettlementResource(request.settlementId),
            supplierSettlementResource(request.evidenceId),
        ) + listOfNotNull(existingValue?.value?.allocationId, existingValue?.value?.excessAdvanceId).map(::supplierSettlementResource)
        return boundedPurchasingPreparation(context, document.id, request.invoice.expectedProgressRevision,
            authAmount, request.reasonCode, refusalResources) {
            val cut = reader.invoice(document.id) ?: error("Purchasing non-cash invoice unavailable")
            requirePurchasingCrossAccounts(reader, cut, stock, view)
            val supplier = supplierSettlementSupplier(view, document.supplierId)
            val targetRow = cut.settlements.nonCashSettlements.singleOrNull { it.row.key.id == request.settlementId }
            val target = targetRow?.let { (it.value.body as PurchasingBody.NonCashSettlement).value }
            val existingAllocation = target?.allocationId?.let { reader.row(LocalSupplierSettlementProfile.ALLOCATION, it) }
            val existingAdvance = target?.excessAdvanceId?.let { reader.row(LocalSupplierSettlementProfile.ADVANCE, it) }
            val existingAdvanceAlloc = target?.excessAdvanceId?.let { reader.row(LocalSupplierSettlementProfile.ADVANCE_ALLOCATIONS, it) }
            val existingAdvanceReserve = target?.excessAdvanceId?.let { view.claim(nonCashAdvanceReserveClaim(it)) }
            val existingEvent = reader.row(LocalSupplierSettlementProfile.EVENT, DomainId(context.operationId.value))
            val resources = supplierNonCashResources(cut, supplier, request.settlementId, request.evidenceId,
                listOfNotNull(target?.allocationId, target?.excessAdvanceId)) + reader.supplierRecoveryResources
            preparedPurchasing(context, document.id, request.invoice.expectedProgressRevision, authAmount, request.reasonCode, resources) { auth, at ->
                val actualSupplier = supplier ?: throw PurchaseRejected("purchasing.supplier_required")
                purchaseRequire(actualSupplier.value.active && request.invoice.supplierId == document.supplierId,
                    "purchasing.non_cash.supplier_mismatch")
                purchaseRequire(cut.payable != null, "purchasing.recognized_payable_required")
                purchaseRequire(purchasingSupplierSelectionMatches(request.invoice, purchasingSupplierCashBasis(actualSupplier.row, cut)),
                    "purchasing.stale_revision")
                purchaseRequire(existingEvent == null, "purchasing.identity_already_used")
                val row = targetRow ?: throw PurchaseRejected("purchasing.non_cash.settlement_not_found_or_already_final")
                val before = checkNotNull(target)
                purchaseRequire(before.invoiceId == document.id && before.supplierId == document.supplierId,
                    "purchasing.non_cash.invoice_mismatch")
                purchaseRequire(row.row.revision == request.expectedSettlementRevision, "purchasing.stale_revision")
                val ledgerState = buildNonCashLedgerState(
                    scope = view.scope,
                    supplierId = document.supplierId,
                    cut = cut,
                    conflictingSettlement = null,
                    conflictingAdvanceId = before.excessAdvanceId.takeIf { existingAdvance != null || existingAdvanceAlloc != null },
                )
                when (val outcome = NonCashSupplierSettlementEngine.resolvePendingClearance(
                    state = ledgerState,
                    settlementId = request.settlementId,
                    operationId = context.operationId,
                    cleared = request.cleared,
                    resolvedAt = at,
                )) {
                    is SupplierSettlementResult.Rejected -> throw PurchaseRejected("purchasing.non_cash.${outcome.reason.name.lowercase()}")
                    is SupplierSettlementResult.Updated -> Unit
                }
                if (before.excessAdvanceId != null) {
                    purchaseRequire(existingAdvanceReserve == before.id, "purchasing.non_cash.advance_reserve_mismatch")
                }
                if (request.cleared && before.amountAppliedToInvoice.minor > 0L) {
                    purchaseRequire(existingAllocation == null, "purchasing.identity_already_used")
                }
                requireSupplierInvoiceCapacity(
                    cut = cut,
                    resolvingNonCash = before,
                    resolvingNonCashCleared = request.cleared,
                )
                reader.requireSupplierHydrationCapacity()
                supplierNonCashResolveEffects(SupplierSettlementWrites(context, at, auth), context.operationId, at,
                    request, actualSupplier, cut, row)
            }
        }
    }
}

internal class SupplierNonCashRead(private val stock: LocalStockRepository) : MasterReadHandler {
    override val key: ReadKey = LocalSupplierSettlementProfile.READ_NON_CASH
    override fun normalize(input: StoredBytes): StoredBytes = LocalSupplierSettlementCodec.nonCash(
        purchasingDecode(input, LocalNonCashSupplierSettlementQueryV1.serializer()),
    )
    override fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS &&
            !purchasingDecode(normalized, LocalNonCashSupplierSettlementQueryV1.serializer()).export &&
            normalize(normalized) == normalized

    override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: ReadContext): PreparedRead {
        requirePurchasingReadContext(view, context, key, normalized)
        val query = purchasingDecode(normalized, LocalNonCashSupplierSettlementQueryV1.serializer())
        val reader = PurchasingReader(view)
        val matchedKeys = mutableListOf<DomainId>()
        var nextAfter: DomainId? = null
        if (query.id != null) {
            matchedKeys += query.id
        } else if (query.supplierId == null && query.invoiceId == null) {
            val page = view.aggregateKeys(LocalSupplierSettlementProfile.NON_CASH, query.after, query.limit)
            check(page.keys.size <= query.limit && page.keys.distinct().size == page.keys.size)
            matchedKeys += page.keys.map { it.id }
            nextAfter = page.nextAfter
        } else {
            var cursor = query.after
            var scanned = 0
            while (matchedKeys.size < query.limit && scanned < 500) {
                val keyPage = view.aggregateKeys(LocalSupplierSettlementProfile.NON_CASH, cursor, 32)
                if (keyPage.keys.isEmpty()) {
                    nextAfter = null
                    break
                }
                var hitLimit = false
                for (index in keyPage.keys.indices) {
                    val aggKey = keyPage.keys[index]
                    scanned++
                    val rawRow = view.aggregate(aggKey) ?: error("Purchasing non-cash aggregate vanished during read")
                    val rawBody = decodePurchasingRecord(rawRow.payload).body as PurchasingBody.NonCashSettlement
                    val rawValue = rawBody.value
                    val supplierOk = query.supplierId == null || query.supplierId == rawValue.supplierId
                    val invoiceOk = query.invoiceId == null || query.invoiceId == rawValue.invoiceId
                    if (supplierOk && invoiceOk) {
                        matchedKeys += aggKey.id
                        if (matchedKeys.size == query.limit) {
                            val hasMoreInBatch = index + 1 < keyPage.keys.size
                            nextAfter = if (hasMoreInBatch || keyPage.nextAfter != null) aggKey.id else null
                            hitLimit = true
                            break
                        }
                    }
                    if (scanned >= 500) {
                        val hasMoreInBatch = index + 1 < keyPage.keys.size
                        nextAfter = if (hasMoreInBatch || keyPage.nextAfter != null) aggKey.id else null
                        hitLimit = true
                        break
                    }
                }
                if (hitLimit) break
                cursor = keyPage.nextAfter
                nextAfter = cursor
                if (cursor == null) break
            }
        }
        val selected = matchedKeys.mapNotNull { id ->
            reader.row(LocalSupplierSettlementProfile.NON_CASH, id).also { check(it != null || query.id != null) }
        }
        val bindings = selected.map { it.row.key.id to it.row.revision }
            .ifEmpty { listOf((query.id ?: query.invoiceId ?: query.supplierId ?: view.scope.branchId) to Revision(0)) }
        val projected = try {
            val verifiedInvoices = mutableSetOf<DomainId>()
            val items = selected.mapNotNull { row ->
                val value = (row.value.body as PurchasingBody.NonCashSettlement).value
                if (query.supplierId != null && query.supplierId != value.supplierId) return@mapNotNull null
                if (query.invoiceId != null && query.invoiceId != value.invoiceId) return@mapNotNull null
                if (verifiedInvoices.add(value.invoiceId)) {
                    val cut = reader.invoice(value.invoiceId) ?: error("Purchasing non-cash settlement lost its invoice")
                    requirePurchasingCrossAccounts(reader, cut, stock, view)
                    check(cut.settlements.nonCashSettlements.any { it.row.key.id == value.id && it.row.revision == row.row.revision })
                }
                LocalNonCashSupplierSettlementViewV1(
                    id = value.id,
                    revision = row.row.revision,
                    supplierId = value.supplierId,
                    invoiceId = value.invoiceId,
                    instrument = value.instrument,
                    documentaryReference = value.documentaryReference,
                    evidenceId = value.evidenceId,
                    amount = value.amount,
                    amountAppliedToInvoice = value.amountAppliedToInvoice,
                    excessRecordedAsAdvance = value.excessRecordedAsAdvance,
                    status = value.status,
                    allocationId = if (value.status == SettlementClearanceStatus.CLEARED) value.allocationId else null,
                    excessAdvanceId = if (value.status == SettlementClearanceStatus.CLEARED) value.excessAdvanceId else null,
                    recordedAt = value.recordedAt,
                    resolvedAt = value.resolvedAt,
                    resolutionEvidenceId = value.resolutionEvidenceId,
                )
            }
            LocalNonCashSupplierSettlementPageV1(items, nextAfter)
        } catch (_: PurchasingHydrationCapacityUnavailable) {
            LocalNonCashSupplierSettlementPageV1(null, null, "purchasing.capacity_unavailable")
        } catch (_: LocalStockHydrationCapacityUnavailable) {
            LocalNonCashSupplierSettlementPageV1(null, null, "purchasing.capacity_unavailable")
        } catch (_: PurchasingInvoiceCaptureUnqualified) {
            LocalNonCashSupplierSettlementPageV1(null, null, "purchasing.invoice_capture_unqualified")
        }
        return supplierPreparedRead(context, bindings, null, null,
            { purchasingEncode(projected, LocalNonCashSupplierSettlementPageV1.serializer()) }, query.export)
    }
}

internal fun buildNonCashLedgerState(
    scope: BranchScope,
    supplierId: DomainId,
    cut: PurchasingInvoiceCut,
    conflictingSettlement: PurchasingRow?,
    conflictingAdvanceId: DomainId?,
): SupplierSettlementLedgerState {
    val invoiceId = cut.invoice.value.id
    val existingEntries = cut.settlements.nonCashSettlements.associate { row ->
        val nc = (row.value.body as PurchasingBody.NonCashSettlement).value
        nc.id to NonCashSettlementEntry(
            settlementId = nc.id,
            operationId = nc.recordOperationId,
            supplierId = nc.supplierId,
            invoiceId = nc.invoiceId,
            instrument = nc.instrument,
            documentaryReference = nc.documentaryReference,
            evidenceId = nc.evidenceId,
            amountAppliedToInvoice = nc.amountAppliedToInvoice,
            excessRecordedAsAdvance = nc.excessRecordedAsAdvance,
            status = nc.status,
            recordedAt = nc.recordedAt,
            resolvedAt = nc.resolvedAt,
            excessAdvanceId = nc.excessAdvanceId,
        )
    }.toMutableMap()
    if (conflictingSettlement != null && conflictingSettlement.row.key.id !in existingEntries) {
        val nc = (conflictingSettlement.value.body as PurchasingBody.NonCashSettlement).value
        existingEntries[nc.id] = NonCashSettlementEntry(
            settlementId = nc.id,
            operationId = nc.recordOperationId,
            supplierId = nc.supplierId,
            invoiceId = nc.invoiceId,
            instrument = nc.instrument,
            documentaryReference = nc.documentaryReference,
            evidenceId = nc.evidenceId,
            amountAppliedToInvoice = nc.amountAppliedToInvoice,
            excessRecordedAsAdvance = nc.excessRecordedAsAdvance,
            status = nc.status,
            recordedAt = nc.recordedAt,
            resolvedAt = nc.resolvedAt,
            excessAdvanceId = nc.excessAdvanceId,
        )
    }
    val available = checkNotNull(purchasingAvailableToAllocate(cut))
    val activeNonCash = existingEntries.values
        .filter { it.invoiceId == invoiceId && it.status != SettlementClearanceStatus.BOUNCED_REVERSED }
    var eligiblePayable = available
    for (entry in activeNonCash) {
        if (entry.amountAppliedToInvoice.currency != available.currency) {
            throw PurchaseRejected("purchasing.non_cash.currency_mismatch")
        }
        eligiblePayable = try {
            eligiblePayable + entry.amountAppliedToInvoice
        } catch (_: ArithmeticException) {
            throw PurchaseRejected("purchasing.capacity_required")
        }
    }
    val obligations = mapOf(
        invoiceId to SupplierObligationRecord(
            invoiceId = invoiceId,
            supplierId = supplierId,
            eligiblePayable = eligiblePayable,
            hasUnresolvedCharges = false,
            hasUnmatchedGoods = false,
        ),
    )
    val advances = if (conflictingAdvanceId != null) {
        mapOf(conflictingAdvanceId to SupplierAdvanceRecord(conflictingAdvanceId, supplierId, Money(available.currency, 1L)))
    } else emptyMap()
    return SupplierSettlementLedgerState(
        scope = InventoryScope(scope.companyId, scope.branchId),
        obligations = obligations,
        credits = emptyMap(),
        advances = advances,
        entries = existingEntries.toMap(),
        committedOpDigests = emptyMap(),
    )
}

internal fun supplierNonCashResources(
    cut: PurchasingInvoiceCut,
    supplier: PurchasingSupplierCut?,
    settlementId: DomainId,
    evidenceId: DomainId,
    extraIds: List<DomainId>,
): Set<RecoveryResourceKey> {
    val invoice = purchasingInvoiceClaim(cut.invoice)
    val order = (cut.order.value.body as PurchasingBody.Order).value
    return purchasingResources(order) + setOf(
        supplierSettlementResource(invoice.id),
        supplierSettlementResource(invoice.supplierId),
        supplierSettlementResource(settlementId),
        supplierSettlementResource(evidenceId),
        RecoveryResourceKey(RecoveryResourceKind.PURCHASE_CUSTODY, invoice.sourceEvidenceId),
    ) + extraIds.map(::supplierSettlementResource) + listOfNotNull(
        supplier?.actorId, cut.invoice.value.producer.actorId, cut.order.value.producer.actorId,
    ).map { RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, it) }
}

private fun missingNonCashInvoice(
    context: CommandContext,
    invoiceId: DomainId,
    expectedRevision: Revision,
    settlementId: DomainId,
    reasonCode: String,
    extraIds: List<DomainId>,
): PreparedMutation = object : PreparedMutation() {
    override val requirement: AuthorizationRequirement = AuthorizationRequirement(
        Permission(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM),
        context.scope,
        ActionBinding(invoiceId, expectedRevision, context.semanticDigest, context.operationId, reasonCode),
    )
    override val allowsActionApproval: Boolean = false
    override val affectedResources: Set<RecoveryResourceKey> = setOf(
        supplierSettlementResource(invoiceId),
        supplierSettlementResource(settlementId),
        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
    ) + extraIds.map(::supplierSettlementResource)
    override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = purchasingRecoveryBarriers
    override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
        check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.approvalId == null &&
            authorization.isBoundTo(requirement, context.originalActorId))
        return ProposedOutcome.Reject("purchasing.invoice_required", purchasingResult("purchasing.invoice_required", invoiceId))
    }
}

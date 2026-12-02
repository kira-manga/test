package com.ukkera.pos.database

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/**
 * Self-authored native supporting tests for #279 FPH-010 held-source classification,
 * read-only current-authority SOURCE_UNAVAILABLE / CURRENT_SOURCE_UNAVAILABLE responses
 * with literal zero writes across restart, and strict distinction from corruption and
 * misbound native deadline witnesses.
 */
class FinitePurchaseApprovalHeldSourceNativeSupportingTest {
    private var seq = 50_000
    private fun nextId(): DomainId = DomainId("75000000-0000-4000-8000-${(++seq).toString().padStart(12, '0')}")
    private fun op(): OperationId = OperationId(nextId().value)
    private fun egp(minor: Long): Money = Money(Currency.EGP, minor)
    private val sku = DomainId("75000000-0000-4000-8000-000000000101")
    private val product = DomainId("75000000-0000-4000-8000-000000000102")
    private val warehouse = DomainId("75000000-0000-4000-8000-000000000103")
    private val each = DomainId("75000000-0000-4000-8000-000000000104")
    private val priceId = DomainId("75000000-0000-4000-8000-000000000105")
    private val taxId = DomainId("75000000-0000-4000-8000-000000000106")
    private val fixedTime = UtcInstant.parseCanonical("2026-11-19T10:00:00Z")

    private fun applied(reply: MutationReply, step: String = "unknown"): StoredBytes {
        val value = assertIs<MutationReply.Recorded>(reply, "[$step] Expected committed mutation, got $reply")
        if (!value.committed) {
            val body = runCatching { value.result.copyBytes().decodeToString() }.getOrDefault("<binary>")
            fail("[$step] Expected committed outcome: code=${value.code} body=$body")
        }
        return value.result
    }

    private data class C22FixtureState(
        val approveOp: OperationId,
        val orderId: DomainId,
        val allocationId: DomainId,
        val receiptId: DomainId,
        val acceptedLineId: DomainId,
        val originalDocumentId: DomainId,
        val invoiceId: DomainId,
        val invoiceLineId: DomainId,
        val matchQuery: LocalCapturedSupplierInvoiceMatchSourceQueryV2,
        val matchCommand: MutationRequest,
    )

    private suspend fun setupIntactC22(
        f: LanBusinessNativeFixture,
        omitWitness: Boolean = false,
        misbindWitness: Boolean = false,
    ): C22FixtureState {
        f.install()
        val initial = assertIs<LocalAdministrationReadResult.Available>(
            f.administration.readAdministration(
                f.credentials,
                LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, f.actor),
            ),
        ).view.accountDetail!!.policy
        val extraPermissions = listOf(
            Permission(SecurityAction.SUPPLIER_ADMINISTRATION, PermissionVerb.ADMINISTER) to PermissionLimits(egp(60_000), 24),
            Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.PERFORM) to PermissionLimits(egp(60_000), 24),
            Permission(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM) to PermissionLimits(egp(60_000), 24),
            Permission(SecurityAction.PURCHASING_DOCUMENT_CAPTURE, PermissionVerb.PERFORM) to PermissionLimits(egp(60_000), 24),
            Permission(SecurityAction.PURCHASING_DOCUMENT_READ, PermissionVerb.PERFORM) to PermissionLimits(egp(60_000), 24),
            Permission(SecurityAction.PURCHASING_INVOICE_CAPTURE, PermissionVerb.PERFORM) to PermissionLimits(egp(60_000), 24),
            Permission(SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE, PermissionVerb.PERFORM) to PermissionLimits(egp(55_000), 24),
        )
        f.activatePolicy(
            ActivatedLocalPolicy(
                f.scope, f.actor, initial.revision.next(),
                initial.grants + extraPermissions.map { (permission, limits) ->
                    PermissionGrant(permission, f.scope, GrantEffect.ALLOW, limits, OwnerAccess.OWN_ONLY, f.actor)
                },
                initial.sessionPolicy, initial.throttlePolicy, initial.approvalPolicy, initial.employeeCreationConfiguration,
            ),
        )

        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), nextId(), "synthetic.c22.init")), "initFresh")
        val published = LocalPublishedSkuV1(
            CompanyScope(f.scope.organizationId, f.scope.companyId), nextId(), sku,
            product, Revision(0), Revision(0), LocalNamesV1("Synthetic C22 SKU", "صنف اختبار"),
            "C22-SYNTH", emptyList(), each, 0, LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL,
            false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    priceId, Revision(0), null, 0, Quantity(each, 1, 0),
                    effectiveFrom = fixedTime, unitPrice = UnitPrice.parse(Currency.EGP, "25"),
                    inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(taxId, Revision(0), "SYNTHETIC_ZERO", PercentageRate.parse("0")),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            productDefinition = LocalPublishedProductV1(
                product, Revision(0), LocalNamesV1("Synthetic C22 Product", "منتج اختبار"),
                emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
            ),
            variantValues = emptyList(),
        )
        val proposal = CompanyBusinessPublicationProposal(
            published.company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            published.publicationId, sku, LocalConfigurationCodec.canonicalPublication(published),
        )
        val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
        val signed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            f.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value.readNativeCompanySku()
        suspend fun configure(request: LocalConfigurationRequestV1, step: String) = applied(
            f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))),
            step,
        )
        configure(LocalConfigurationRequestV1.InstallCompanySku(signed), "installSku")
        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic C22 Warehouse", "مخزن اختبار"), true)), "warehouse")

        val supplier = nextId()
        configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplier, LocalNamesV1("Synthetic C22 Supplier", "مورد اختبار"), true)), "supplier")
        val supplierPage = LocalConfigurationCodec.decodePage(
            assertIs<ReadReply.Data>(
                f.read(ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SUPPLIER, id = supplier)))),
            ).payload,
        )
        val supplierRevision = supplierPage.items.single().storageRevision

        val price = UnitPrice.parse(Currency.EGP, "25")
        val units = PurchaseUnitsV1(product, each, each, 0, null, null, UnitConversionRate.ratio(1, 1))
        val zeroTax = PurchaseTaxV1(taxId, Revision(1), "ZERO", PercentageRate.parse("0"))
        val orderedGoods = PurchaseGoodsV1(sku, "C22-01", units, Quantity(each, 24, 0), price, PercentageRate.parse("0"), zeroTax, egp(60_000), egp(0))
        val orderId = nextId()
        val allocationId = nextId()
        val now = Clock.System.now()
        val validUntil = UtcInstant(now + 10.minutes)
        val order = PurchaseOrderV1(
            orderId, supplier, "SYNTH-C22-PO", BusinessDate(LocalDate(2026, 11, 19)),
            null, "Synthetic terms", UtcInstant(now - 1.minutes), validUntil,
            listOf(PurchaseOrderLineV1(allocationId, warehouse, PurchaseReceiptCostBasisV1.NET_GOODS_ONLY, false, null, orderedGoods)),
            emptyList(),
        )
        val approveOp = op()
        if (omitWitness) f.omitFiniteApprovalDeadlineFor = approveOp
        if (misbindWitness) f.mismatchedFiniteApprovalDeadline = approveOp to UtcInstant(now + 5.minutes)
        applied(f.execute(LocalPurchasingCommands.approve(approveOp, LocalApprovePurchaseOrderV1(order, supplierRevision, "synthetic.c22.approve"))), "approveOrder")
        if (omitWitness) assertEquals(1, f.omittedApprovalDeadlineCount)

        val receiptId = nextId()
        val acceptedLineId = nextId()
        val damagedLineId = nextId()
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.receivePo(
                    op(),
                    LocalPoReceiptRequestV1(
                        receiptId, orderId, Revision(1), Revision(0),
                        listOf(LocalStockItemVersion(sku, null)),
                        listOf(LocalPoAllowanceVersionV1(allocationId, null)),
                        listOf(
                            LocalPoReceiptLineV1(acceptedLineId, allocationId, nextId(), sku, warehouse, Quantity(each, 22, 0), null, null, LocalReceiptDisposition.RELEASED),
                            LocalPoReceiptLineV1(damagedLineId, allocationId, nextId(), sku, warehouse, Quantity(each, 2, 0), null, null, LocalReceiptDisposition.REJECTED_HELD),
                        ),
                        "synthetic.c22.receive",
                    ),
                ),
            ),
            "receivePo",
        )

        val pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\ntrailer\n<<>>\n%%EOF\n".encodeToByteArray()
        val content = LocalPurchasingDocumentCodecV1.content(pdfBytes)
        val documentId = nextId()
        val beginDocOp = op()
        applied(
            f.execute(
                LocalPurchasingDocumentCodecV1.begin(
                    beginDocOp,
                    LocalBeginPurchasingDocumentV1(
                        documentId, supplier, supplierRevision, "SUP-INV-C22", BusinessDate(LocalDate(2026, 11, 19)),
                        PurchasingEvidencePurposeV1.SUPPLIER_INVOICE, PurchasingEvidenceMediaV1.PDF, "c22-invoice.pdf",
                        content.byteLength, content.exactBytesDigest, content.chunkDigests,
                    ),
                ),
            ),
            "beginDoc",
        )
        applied(
            f.execute(
                LocalPurchasingDocumentCodecV1.writeChunk(
                    op(),
                    LocalWritePurchasingDocumentChunkV1(documentId, beginDocOp, 0, LocalPurchasingDocumentCodecV1.hex(pdfBytes)),
                ),
            ),
            "writeChunk",
        )
        applied(
            f.execute(
                LocalPurchasingDocumentCodecV1.complete(
                    op(),
                    LocalCompletePurchasingDocumentV1(documentId, beginDocOp),
                ),
            ),
            "completeDoc",
        )

        val invoiceId = nextId()
        val invoiceLineId = nextId()
        val claimedGoods = PurchaseGoodsV1(sku, "C22-01", units, Quantity(each, 22, 0), price, PercentageRate.parse("0"), zeroTax, egp(55_000), egp(0))
        val invoiceCapture = PurchaseInvoiceCaptureV2(
            invoiceId, supplier, "SUP-INV-C22", BusinessDate(LocalDate(2026, 11, 19)),
            BusinessDate(LocalDate(2026, 12, 19)), documentId,
            listOf(PurchaseInvoiceCaptureLineV2(invoiceLineId, claimedGoods, PurchaseInvoiceEntryProvenanceV2.SELECTED_ORDER_LINE, allocationId)),
            emptyList(), PurchaseInvoiceOrderLinkV2(orderId, Revision(1)), "SYNTH-C22-PO",
        )
        applied(f.execute(LocalPurchasingCommands.captureInvoice(op(), LocalCaptureSupplierInvoiceV2(invoiceCapture, supplierRevision, "synthetic.c22.capture"))), "captureInvoice")

        val matchQuery = LocalCapturedSupplierInvoiceMatchSourceQueryV2(
            invoiceId, invoiceLineId, Revision(1), documentId, Revision(1),
            orderId, Revision(1), allocationId, receiptId, acceptedLineId, Revision(1),
            Quantity(each, 22, 0),
        )
        val matchOp = op()
        val matchCommand = LocalPurchasingCommands.matchCapturedInvoice(
            matchOp,
            LocalMatchCapturedSupplierInvoiceV2(
                nextId(), invoiceId, invoiceLineId, Revision(1), documentId, Revision(1),
                orderId, Revision(1), allocationId, receiptId, acceptedLineId, Revision(1),
                null, Revision(1), Revision(1), null, null,
                Quantity(each, 22, 0), "synthetic.c22.match",
            ),
        )
        return C22FixtureState(approveOp, orderId, allocationId, receiptId, acceptedLineId, documentId, invoiceId, invoiceLineId, matchQuery, matchCommand)
    }

    @Test
    fun intactC22WithMissingFiniteApprovalWitnessClassifiesHeldAndDefersUnderCurrentAuthorityWithZeroWrites(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        val untouched = mapOf("operation_result" to 0L, "journal_envelope" to 0L, "audit_event" to 0L, "outbox_intent" to 0L)
        try {
            val state = setupIntactC22(f, omitWitness = true)
            val preBootCredentials = f.credentials
            val dbPath = f.databasePath()
            val query = ReadRequest(LocalPurchasingProfile.READ_CAPTURED_MATCH_SOURCE, LocalPurchasingCodec.capturedMatchSource(state.matchQuery))
            val ownerLogin = LocalLoginIdentifier("owner.one")

            // First reopen after omitting the native final-deadline witness.
            f.tryReopenWithoutExpectingOperational()
            val shaBefore = f.databaseSha256At(dbPath)

            suspend fun verifyHeldRound(stage: String, held: AndroidSelfOwnedMasterService) {
                assertEquals(LocalMasterLifecycleMode.UNRESOLVED, held.mode.value, stage)
                assertNull(held.client, stage)
                assertEquals(
                    LocalMasterHeldSourceClassification.FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE,
                    held.heldSourceClassification,
                    stage,
                )

                // Authorized current-authority read returns bounded SOURCE_UNAVAILABLE.
                val readReply = assertIs<ReadReply.Data>(
                    held.readHeldUnavailableSource(ownerLogin, "synthetic-owner-pass-2026".toCharArray(), query),
                    "$stage authorized read",
                )
                val source = LocalPurchasingCodec.capturedMatchSourceResult(readReply.payload)
                assertEquals(state.matchQuery, source.query)
                assertEquals("purchasing.captured_match_source_unavailable", source.code)
                assertEquals(LocalPurchasingReadAvailabilityV1.SOURCE_UNAVAILABLE, source.availability)
                assertTrue(
                    listOf(
                        source.sourcePresent, source.sourceAndTermsCompatible, source.invoiceRevision,
                        source.originalRevision, source.orderRevision, source.receiptRevision,
                        source.progressRevision, source.orderMatchRevision, source.orderBillingRevision,
                        source.receiptBillingRevision, source.payableRevision, source.sourceId,
                        source.invoiceRemaining, source.orderRemaining, source.acceptedReceiptRemaining,
                        source.originalInvoiceClaim, source.incrementNet, source.incrementTax,
                        source.recognizedPayable,
                    ).all { it == null },
                )

                // Same-ID retries defer as CURRENT_SOURCE_UNAVAILABLE with zero retained terminal rows.
                repeat(2) {
                    val defer = held.deferHeldUnavailableSourceMutation(
                        ownerLogin,
                        "synthetic-owner-pass-2026".toCharArray(),
                        state.matchCommand,
                    )
                    assertTrue(
                        defer is MutationReply.Deferred && defer.reason == DeferredReason.CURRENT_SOURCE_UNAVAILABLE,
                        "$stage authorized defer: $defer",
                    )
                }

                // Prior-boot credentials and wrong password are denied with zero writes.
                assertIs<ReadReply.Unavailable>(held.readHeldUnavailableSource(preBootCredentials, query))
                val staleCreds = held.deferHeldUnavailableSourceMutation(preBootCredentials, state.matchCommand)
                assertTrue(
                    staleCreds is MutationReply.Deferred && staleCreds.reason == DeferredReason.AUTHORIZATION_DENIED,
                    "$stage stale credentials: $staleCreds",
                )
                assertIs<ReadReply.Unavailable>(
                    held.readHeldUnavailableSource(ownerLogin, "wrong-owner-pass-2026".toCharArray(), query),
                )
                val wrongPassword = held.deferHeldUnavailableSourceMutation(
                    ownerLogin,
                    "wrong-owner-pass-2026".toCharArray(),
                    state.matchCommand,
                )
                assertTrue(
                    wrongPassword is MutationReply.Deferred && wrongPassword.reason == DeferredReason.AUTHORIZATION_DENIED,
                    "$stage wrong password: $wrongPassword",
                )

                // Unrelated operational reads remain redacted/unavailable on a held Master.
                assertIs<ReadReply.Unavailable>(
                    held.readHeldUnavailableSource(
                        ownerLogin,
                        "synthetic-owner-pass-2026".toCharArray(),
                        LocalStockCommands.quantities(sku),
                    ),
                )

                // Zero writes: zero rows for the match operation AND bit-for-bit identical SQLite file.
                assertEquals(untouched, f.operationCountsAt(dbPath, state.matchCommand.operationId))
                assertEquals(shaBefore, f.databaseSha256At(dbPath), "$stage must perform zero SQLite writes")
                println("POS_279_FPH010_HELD_SOURCE $stage classification=FINITE_PURCHASE_APPROVAL_FINAL_DECISION_UNAVAILABLE deferrals=2 denied=2 zero_writes=true")
            }

            verifyHeldRound("first-reopen", checkNotNull(f.activeService))
            val secondHeld = f.reopenHeldAgain()
            verifyHeldRound("second-reopen", secondHeld)
        } finally {
            withContext(NonCancellable) { f.close() }
        }
    }

    @Test
    fun corruptedIntactC22WithMissingFiniteApprovalWitnessRefusesAsUncertainNeverHeldSource(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            val state = setupIntactC22(f, omitWitness = true)
            f.corruptAggregateAndRequireUncertain(LocalPurchasingProfile.INVOICE, state.invoiceId)
            assertNull(f.activeService, "Corrupted C22 history must fail closed as STATE_UNCERTAIN")
            println("POS_279_FPH010_CORRUPTION_DISTINCTION refused=STATE_UNCERTAIN held_source=false")
        } finally {
            withContext(NonCancellable) { f.close() }
        }
    }

    @Test
    fun misboundFiniteApprovalWitnessRefusesAsUncertainNeverHeldSource(): Unit = runBlocking {
        val f = LanBusinessNativeFixture()
        try {
            val state = setupIntactC22(f, misbindWitness = true)
            val counts = f.reopenRefusingMismatchedApprovalDecision(state.matchCommand.operationId)
            assertEquals(mapOf("operation_result" to 0L, "journal_envelope" to 0L, "audit_event" to 0L, "outbox_intent" to 0L), counts)
            assertNull(f.activeService, "Misbound deadline witness must fail closed as STATE_UNCERTAIN, not held-source")
            println("POS_279_FPH010_MISBOUND_DISTINCTION refused=STATE_UNCERTAIN held_source=false")
        } finally {
            withContext(NonCancellable) { f.close() }
        }
    }
}

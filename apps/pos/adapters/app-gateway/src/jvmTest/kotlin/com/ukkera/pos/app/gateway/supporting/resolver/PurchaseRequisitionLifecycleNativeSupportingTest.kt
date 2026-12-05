package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.*

/**
 * Native Room/SQLite integration verification for #21 (Blueprint 4.8 pre-PO purchase requisition
 * and reorder proposal lifecycle):
 * - Requester with PURCHASING_APPROVE/REQUEST (no PERFORM) submits both PURCHASE_REQUISITION
 *   and REORDER_PROPOSAL through the real purchasing gateway workflow.
 * - Master authoritatively stamps requester actor ID; requester is DENIED review/approval.
 * - Approver with PURCHASING_APPROVE/PERFORM (no REQUEST) reviews proposals as APPROVED_FOR_PO
 *   or REJECTED, and cannot submit without REQUEST.
 * - Already-reviewed and stale-revision reviews are durably refused (and survive cold reopen).
 * - Zero stock, purchase order, supplier invoice, payable, or cash effects occur.
 * - LAN_BUSINESS RPC admits read/submit/review/retained-lookup while narrow profiles deny them.
 * - Cold restart verifies all committed and rejected requisition history via RuntimeHistoryBusinessProducer.
 */
class PurchaseRequisitionLifecycleNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(minor: Long) = Money(Currency.EGP, minor)

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private suspend fun publish(
        f: FinancialResolverNativeFixture,
        proposal: CompanyBusinessPublicationProposal,
    ): CompanyBusinessPublicationOutput {
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(prepared.originalActionId)).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            f.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value
    }

    @Test
    fun requisitionAndReorderProposalLifecycleEnforcesAuthorityZeroSideEffectsLanRpcAndColdReopen() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
            extraSupervisorActions = setOf(SecurityAction.PURCHASING_READ, SecurityAction.CATALOG_READ),
            extraSupervisorGrants = { scope, actor ->
                listOf(
                    PermissionGrant(
                        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.REQUEST),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        actor,
                    ),
                )
            },
        )
        try {
            f.install()
            f.enrollSupervisor()

            // Set up synthetic SKU, warehouse, and supplier (zero stock, zero POs, zero invoices).
            val each = id()
            val skuId = id()
            val productId = id()
            val warehouseId = id()
            val supplierId = id()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.req21")))

            val pub = LocalPublishedSkuV1(
                company, id(), skuId, productId, Revision(1), Revision(1),
                LocalNamesV1("Synthetic flour bag", "كيس دقيق اختبار"), "REQ-21-SKU", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signedSku = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    pub.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(pub),
                ),
            ).readNativeCompanySku()

            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            configure(LocalConfigurationRequestV1.InstallCompanySku(signedSku))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("Main store", "المخزن الرئيسي"), true)))
            configure(
                LocalConfigurationRequestV1.ConfigureSupplier(
                    null,
                    LocalSupplierV1(supplierId, LocalNamesV1("Synthetic Mills", "مطاحن اختبار"), true),
                ),
            )

            val reqQuery = LocalWorkflowQuery(
                LocalWorkflow.PURCHASING,
                purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.REQUISITIONS),
            )

            // 1. Requester (supervisor.two: PURCHASING_APPROVE/REQUEST, NO PERFORM) sees SUBMIT form and submits both
            //    a PURCHASE_REQUISITION and a REORDER_PROPOSAL through the real gateway.
            val reqId1 = id()
            val reqId2 = id()
            val lineId1 = id()
            val lineId2 = id()
            val submitOp1 = op()
            val submitOp2 = op()
            val skuRef = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1))
            val whRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, warehouseId, Revision(0))
            val supRef = LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId, Revision(0))

            var requesterSession: BranchUiSession? = f.uiSupervisor()
            try {
                val requester = checkNotNull(requesterSession)
                val listPage = assertIs<LocalReadResult.Available>(requester.workflows.read(reqQuery)).page
                assertTrue(listPage.records.isEmpty())
                assertEquals(listOf(LocalAction.PURCHASE_REQUISITION_SUBMIT), listPage.forms.map { it.action })

                // Submit PURCHASE_REQUISITION
                val submitIntent1 = LocalCommandIntent(
                    operationId = submitOp1,
                    action = LocalAction.PURCHASE_REQUISITION_SUBMIT,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.REQUISITION_ID, LocalScalarValue.Identifier(reqId1)),
                        LocalScalarInput(LocalField.REQUISITION_KIND, LocalScalarValue.Choice(LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION.name)),
                        LocalScalarInput(LocalField.NEED_SUMMARY, LocalScalarValue.Text("Weekly kitchen replenishment")),
                        LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date("2026-10-23")),
                        LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Reference(supRef)),
                    ),
                    lineField = LocalField.LINES,
                    lines = listOf(
                        LocalInputLine(
                            lineId1,
                            listOf(
                                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(whRef)),
                                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("25")),
                                LocalScalarInput(LocalField.REQUESTED_DELIVERY, LocalScalarValue.Date("2026-10-25")),
                                LocalScalarInput(LocalField.NOTES, LocalScalarValue.Text("Low safety stock")),
                            ),
                        ),
                    ),
                )
                val staged1 = requester.workflows.stage(submitIntent1)
                assertIs<LocalStageResult.Staged>(staged1, "$staged1")
                val rec1 = assertIs<LocalOperationResult.Recorded>(requester.workflows.submit(submitOp1))
                assertEquals(LocalRecordedDecision.APPLIED, rec1.decision, rec1.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(requester.workflows.acknowledgeRecorded(submitOp1))

                // Submit REORDER_PROPOSAL
                val submitIntent2 = LocalCommandIntent(
                    operationId = submitOp2,
                    action = LocalAction.PURCHASE_REQUISITION_SUBMIT,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.REQUISITION_ID, LocalScalarValue.Identifier(reqId2)),
                        LocalScalarInput(LocalField.REQUISITION_KIND, LocalScalarValue.Choice(LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL.name)),
                        LocalScalarInput(LocalField.NEED_SUMMARY, LocalScalarValue.Text("Min-stock reorder proposal")),
                        LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date("2026-10-23")),
                    ),
                    lineField = LocalField.LINES,
                    lines = listOf(
                        LocalInputLine(
                            lineId2,
                            listOf(
                                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(whRef)),
                                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("10")),
                            ),
                        ),
                    ),
                )
                assertIs<LocalStageResult.Staged>(requester.workflows.stage(submitIntent2))
                val rec2 = assertIs<LocalOperationResult.Recorded>(requester.workflows.submit(submitOp2))
                assertEquals(LocalRecordedDecision.APPLIED, rec2.decision, rec2.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(requester.workflows.acknowledgeRecorded(submitOp2))

                // Requester sees detail with authoritative requesterActorId, but NO review form (lacks PERFORM)
                val detail1 = assertIs<LocalReadResult.Available>(
                    requester.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.PURCHASING,
                            reference = LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION, reqId1),
                            purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.REQUISITIONS),
                        ),
                    ),
                ).page
                assertTrue(detail1.forms.isEmpty(), "Requester without PURCHASING_APPROVE/PERFORM must not get review form")
                val header1 = detail1.records.single { it.reference.kind == LocalRecordKind.PURCHASE_REQUISITION }
                assertEquals(
                    f.supervisorActor.value,
                    header1.values.first { it.label.english == "Requester employee" }.value.english,
                )
                assertEquals(
                    LocalPurchaseRequisitionStatusV1.PENDING_REVIEW.name,
                    header1.values.first { it.label.english == "Status" }.value.english,
                )
                assertEquals(1, detail1.records.count { it.reference.kind == LocalRecordKind.PURCHASE_REQUISITION_LINE })
            } finally {
                requesterSession?.close()
                requesterSession = null
            }

            // 2. Direct Master enforcement: requester (lacks PERFORM) is DENIED Review;
            //    approver (lacks REQUEST) is DENIED Submit!
            val requesterCreds = f.supervisorCredentials()
            val deniedSelfReview = f.executeAs(
                requesterCreds,
                LocalPurchaseRequisitionCodec.command(
                    op(),
                    LocalPurchaseRequisitionRequestV1.Review(
                        reqId1,
                        Revision(1),
                        LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO,
                        "Unauthorized self-approval attempt",
                    ),
                ),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(deniedSelfReview).reason)

            val deniedOwnerSubmit = f.execute(
                LocalPurchaseRequisitionCodec.command(
                    op(),
                    LocalPurchaseRequisitionRequestV1.Submit(
                        id(),
                        LocalPurchaseRequisitionKindV1.PURCHASE_REQUISITION,
                        "Submit without REQUEST grant",
                        BusinessDate(LocalDate(2026, 10, 23)),
                        null,
                        listOf(LocalPurchaseRequisitionLineV1(id(), skuId, warehouseId, Quantity(each, 5, 0))),
                    ),
                ),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(deniedOwnerSubmit).reason)

            // Requester without INVENTORY_QUANTITY_READ is DENIED planning suggestions on Master
            val deniedPlanningRead = f.readAs(
                requesterCreds,
                LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(includePlanningSuggestions = true)),
            )
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(deniedPlanningRead).reason)

            // 3. Approver (owner.one: PURCHASING_APPROVE/PERFORM) reviews req1 -> APPROVED_FOR_PO and req2 -> REJECTED via gateway!
            val reviewOp1 = op()
            val reviewOp2 = op()
            var ownerSession: BranchUiSession? = f.uiOwner()
            try {
                val owner = checkNotNull(ownerSession)
                val ownerList = assertIs<LocalReadResult.Available>(owner.workflows.read(reqQuery)).page
                assertEquals(2, ownerList.records.size)
                assertEquals(
                    listOf(LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE),
                    ownerList.forms.map { it.action },
                    "Approver without REQUEST grant sees only planning rule config, never submit/generate",
                )

                val detailForReview = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.PURCHASING,
                            reference = LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION, reqId1),
                            purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.REQUISITIONS),
                        ),
                    ),
                ).page
                assertEquals(listOf(LocalAction.PURCHASE_REQUISITION_REVIEW), detailForReview.forms.map { it.action })

                // Approve req1 for PO planning
                val reviewIntent1 = LocalCommandIntent(
                    operationId = reviewOp1,
                    action = LocalAction.PURCHASE_REQUISITION_REVIEW,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION, reqId1),
                    values = listOf(
                        LocalScalarInput(LocalField.REQUISITION_ID, LocalScalarValue.Identifier(reqId1)),
                        LocalScalarInput(LocalField.EXPECTED_STORAGE_REVISION, LocalScalarValue.Integer(1L)),
                        LocalScalarInput(LocalField.REVIEW_DECISION, LocalScalarValue.Choice(LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO.name)),
                        LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Approved for upcoming PO cycle")),
                    ),
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(reviewIntent1))
                val revRec1 = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(reviewOp1))
                assertEquals(LocalRecordedDecision.APPLIED, revRec1.decision, revRec1.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(reviewOp1))

                // Reject req2
                val reviewIntent2 = LocalCommandIntent(
                    operationId = reviewOp2,
                    action = LocalAction.PURCHASE_REQUISITION_REVIEW,
                    formVersion = 1,
                    reference = LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION, reqId2),
                    values = listOf(
                        LocalScalarInput(LocalField.REQUISITION_ID, LocalScalarValue.Identifier(reqId2)),
                        LocalScalarInput(LocalField.EXPECTED_STORAGE_REVISION, LocalScalarValue.Integer(1L)),
                        LocalScalarInput(LocalField.REVIEW_DECISION, LocalScalarValue.Choice(LocalPurchaseRequisitionReviewDecisionV1.REJECT.name)),
                        LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Deferred until next week")),
                    ),
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(reviewIntent2))
                val revRec2 = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(reviewOp2))
                assertEquals(LocalRecordedDecision.APPLIED, revRec2.decision, revRec2.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(reviewOp2))

                // After review, detail shows reviewer + outcome and NO further review form
                val approvedDetail = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.PURCHASING,
                            reference = LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION, reqId1),
                            purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.REQUISITIONS),
                        ),
                    ),
                ).page
                assertTrue(approvedDetail.forms.isEmpty())
                val approvedHeader = approvedDetail.records.single { it.reference.kind == LocalRecordKind.PURCHASE_REQUISITION }
                assertEquals(
                    LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO.name,
                    approvedHeader.values.first { it.label.english == "Status" }.value.english,
                )
                assertEquals(
                    f.actor.value,
                    approvedHeader.values.first { it.label.english == "Reviewed by employee" }.value.english,
                )
                assertEquals(
                    "Approved for upcoming PO cycle",
                    approvedHeader.values.first { it.label.english == "Review outcome note" }.value.english,
                )

                // 4. Verify ZERO side effects: zero Purchase Orders, zero Invoices, zero Payables, zero Stock!
                val ordersPage = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(LocalWorkflow.PURCHASING, purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.ORDERS)),
                    ),
                ).page
                assertTrue(ordersPage.records.isEmpty(), "Requisition approval must NEVER auto-create a PO")

                val payablesPage = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.PURCHASING,
                            purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.PAYABLES, includeCosts = true),
                        ),
                    ),
                ).page
                assertTrue(payablesPage.records.isEmpty(), "Requisition lifecycle must NEVER create supplier debt")
            } finally {
                ownerSession?.close()
                ownerSession = null
            }

            // 5. Durable refusals: re-reviewing already-reviewed req1 -> ALREADY_REVIEWED; stale rev -> STALE_REVISION
            val alreadyReviewed = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Review(
                            reqId1,
                            Revision(2),
                            LocalPurchaseRequisitionReviewDecisionV1.REJECT,
                            "Second review attempt",
                        ),
                    ),
                ),
            )
            assertFalse(alreadyReviewed.committed)
            assertEquals(
                LocalPurchaseRequisitionResultV1.Refused(reqId1, LocalPurchaseRequisitionRefusalV1.ALREADY_REVIEWED),
                LocalPurchaseRequisitionCodec.decodeResult(alreadyReviewed.result),
            )

            val staleReview = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Review(
                            reqId2,
                            Revision(1),
                            LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO,
                            "Stale revision review",
                        ),
                    ),
                ),
            )
            assertFalse(staleReview.committed)
            assertEquals(
                LocalPurchaseRequisitionResultV1.Refused(reqId2, LocalPurchaseRequisitionRefusalV1.STALE_REVISION),
                LocalPurchaseRequisitionCodec.decodeResult(staleReview.result),
            )

            // Verify zero stock posted on Master
            val stockRead = assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuId)))
            val quantities = LocalStockQueries.decodeQuantities(stockRead.payload)
            assertTrue(quantities.rows.isEmpty(), "Requisition lifecycle must NEVER post stock")

            // 6. Verify LAN_BUSINESS RPC gating vs narrow profile (WAREHOUSES)
            val rpcRead = LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(requisitionId = reqId1))
            assertEquals(
                LocalMasterRpcAccessResult.ALLOWED,
                f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(rpcRead, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)),
            )
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(rpcRead, LocalMasterRpcWorkflowProfile.WAREHOUSES)),
            )
            val reviewCmd = LocalPurchaseRequisitionCodec.command(
                op(),
                LocalPurchaseRequisitionRequestV1.Review(
                    reqId1, Revision(2), LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO, "LAN RPC probe",
                ),
            )
            val canonicalReview1 = LocalPurchaseRequisitionCodec.normalize(
                LocalPurchaseRequisitionCodec.command(
                    reviewOp1,
                    LocalPurchaseRequisitionRequestV1.Review(
                        reqId1, Revision(1), LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO, "Approved for upcoming PO cycle",
                    ),
                ).payload,
            )
            val review1Identity = OperationIdentity(
                f.scope.branchId,
                reviewOp1,
                f.actor,
                1,
                semanticDigest(f.scope, f.actor, LocalPurchaseRequisitionCodec.COMMAND, canonicalReview1).value,
            )
            assertEquals(
                LocalMasterRpcAccessResult.ALLOWED,
                f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Execute(reviewCmd, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)),
            )
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Execute(reviewCmd, LocalMasterRpcWorkflowProfile.WAREHOUSES)),
            )
            assertEquals(
                LocalMasterRpcAccessResult.ALLOWED,
                f.authorizeRpcBusinessAs(
                    f.credentials,
                    LocalMasterRpcBusinessAccess.Lookup(
                        review1Identity,
                        LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                    ),
                ),
            )
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeRpcBusinessAs(
                    f.credentials,
                    LocalMasterRpcBusinessAccess.Lookup(
                        review1Identity,
                        LocalMasterRpcWorkflowProfile.WAREHOUSES,
                    ),
                ),
            )

            // 7. Cold restart: verify ALL committed & rejected requisition history qualifies operational startup
            f.reopen()
            val afterReopenRead = assertIs<ReadReply.Data>(f.read(LocalPurchaseRequisitionCodec.read()))
            val afterPage = LocalPurchaseRequisitionCodec.decodePage(afterReopenRead.payload)
            assertEquals(2, afterPage.items.size)
            val persisted1 = afterPage.items.single { it.requisitionId == reqId1 }
            assertEquals(LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO, persisted1.status)
            assertEquals(f.supervisorActor, persisted1.requesterActorId)
            assertEquals(f.actor, persisted1.reviewedByActorId)
            assertEquals("Approved for upcoming PO cycle", persisted1.reviewNote)
            val persisted2 = afterPage.items.single { it.requisitionId == reqId2 }
            assertEquals(LocalPurchaseRequisitionStatusV1.REJECTED, persisted2.status)
            assertEquals(LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL, persisted2.kind)
            assertEquals(f.supervisorActor, persisted2.requesterActorId)
            assertEquals(f.actor, persisted2.reviewedByActorId)
        } finally {
            f.close()
        }
    }

    @Test
    fun reorderPlanningGeneratesMasterProposalFromMinMaxLeadTimeAndSeparateStockAndExpectedReceiptsBasis() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
            extraSupervisorActions = setOf(
                SecurityAction.PURCHASING_READ,
                SecurityAction.CATALOG_READ,
                SecurityAction.INVENTORY_QUANTITY_READ,
            ),
            extraSupervisorGrants = { scope, actor ->
                listOf(
                    PermissionGrant(
                        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.REQUEST),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        actor,
                    ),
                )
            },
        )
        try {
            f.install()
            f.enrollSupervisor()

            val each = id()
            val skuId = id()
            val productId = id()
            val warehouseId = id()
            val supplierId = id()
            val taxSourceId = id()
            val drawerId = id()
            val cashSessionId = id()
            val at = UtcInstant.parseCanonical("2026-10-23T08:00:00Z")
            val businessDate = BusinessDate(LocalDate(2026, 10, 23))
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.req21.planning")))

            val pub = LocalPublishedSkuV1(
                company, id(), skuId, productId, Revision(1), Revision(1),
                LocalNamesV1("Synthetic olive oil", "زيت زيتون اختبار"), "REQ-21-PLAN-SKU", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(taxSourceId, Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signedSku = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    pub.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(pub),
                ),
            ).readNativeCompanySku()

            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            configure(LocalConfigurationRequestV1.InstallCompanySku(signedSku))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("Main store", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Synthetic Groves", "مزارع اختبار"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouseId, true)))

            // 1. Opening stock: 12 RELEASED units.
            val openingBasisId = id()
            val openingAllocId = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        openingBasisId, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(openingAllocId, skuId, warehouseId, Quantity(each, 12, 0), money(60_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), openingBasisId, Revision(0),
                            listOf(LocalStockItemVersion(skuId, null)),
                            listOf(
                                LocalGoodsReceiptLine(
                                    id(), openingAllocId, id(), skuId, warehouseId,
                                    Quantity(each, 12, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(60_000),
                                ),
                            ),
                            "synthetic.req21.opening",
                        ),
                    ),
                ),
            )

            // 2. Active reservation of 5 units via Retail order + Begin -> sellable = 7, reserved = 5.
            suspend fun cashCmd(request: LocalCashRequestV1) = applied(f.execute(LocalSalesCommands.cash(op(), request)))
            cashCmd(LocalCashRequestV1.ConfigureDrawer(drawerId, "Planning drawer", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
            cashCmd(
                LocalCashRequestV1.Open(
                    cashSessionId, drawerId, Revision(0), Revision(0), businessDate, id(),
                    money(10_000), LocalCashEvidenceV1(id(), at),
                ),
            )
            val cashRev = assertIs<LocalCashReadResultV1.Session>(
                LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cashSessionId)))).payload),
            ).session.revision
            val orderId = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.CreateOrder(
                            orderId,
                            LocalOrderSelectionV1(
                                LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                listOf(LocalOrderLineV1(id(), id(), skuId, Quantity(each, 5, 0))),
                            ),
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cashSessionId, cashRev, id(), id()),
                    ),
                ),
            )

            // 3. Confirmed PO for 10 units, with 6 partially received into QUARANTINE -> quarantined = 6, expectedReceipts = 4.
            val poId = id()
            val poAllocId = id()
            val poGoods = PurchaseGoodsV1(
                skuId = skuId,
                supplierItemReference = "SUP-PO-PLAN",
                units = PurchaseUnitsV1(productId, each, each, 0, null, null, UnitConversionRate.ratio(1, 1)),
                quantity = Quantity(each, 10, 0),
                unitPrice = UnitPrice.parse(Currency.EGP, "50.00"),
                discount = PercentageRate.parse("0"),
                tax = PurchaseTaxV1(taxSourceId, Revision(1), "EXEMPT", PercentageRate.parse("0")),
                net = money(50_000),
                taxAmount = money(0),
            )
            applied(
                f.execute(
                    LocalPurchasingCommands.approve(
                        op(),
                        LocalApprovePurchaseOrderV1(
                            order = PurchaseOrderV1(
                                id = poId,
                                supplierId = supplierId,
                                reference = "PO-PLAN-001",
                                orderDate = businessDate,
                                expectedDelivery = businessDate,
                                paymentTerms = "NET_30",
                                validFrom = at,
                                validUntil = null,
                                lines = listOf(PurchaseOrderLineV1(poAllocId, warehouseId, PurchaseReceiptCostBasisV1.NET_GOODS_ONLY, false, businessDate, poGoods)),
                                charges = emptyList(),
                            ),
                            expectedSupplierRevision = Revision(1),
                            reasonCode = "synthetic.req21.po.approve",
                        ),
                    ),
                ),
            )
            val stockBeforePoReceive = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuId))).payload,
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.receivePo(
                        op(),
                        LocalPoReceiptRequestV1(
                            receiptId = id(),
                            orderId = poId,
                            expectedOrderRevision = Revision(1),
                            expectedBasisRevision = Revision(0),
                            items = listOf(LocalStockItemVersion(skuId, stockBeforePoReceive.itemStorageRevision)),
                            allowances = listOf(LocalPoAllowanceVersionV1(poAllocId, null)),
                            lines = listOf(
                                LocalPoReceiptLineV1(
                                    lineId = id(),
                                    allocationId = poAllocId,
                                    sourceId = id(),
                                    skuId = skuId,
                                    warehouseId = warehouseId,
                                    quantity = Quantity(each, 6, 0),
                                    lotId = id(),
                                    expiresAt = null,
                                    disposition = LocalReceiptDisposition.QUARANTINE,
                                ),
                            ),
                            reasonCode = "synthetic.req21.po.quarantine",
                        ),
                    ),
                ),
            )

            // Confirm actual sellable stock is 7 (quarantined 6 and outstanding PO 4 NEVER inflate sellable stock).
            val stockAfterSetup = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuId))).payload,
            )
            val releasedRow = stockAfterSetup.rows.single { it.position.custody == StockCustody.RELEASED }
            val quarantineRow = stockAfterSetup.rows.single { it.position.custody == StockCustody.QUARANTINE }
            assertEquals(Quantity(each, 7, 0), releasedRow.available)
            assertEquals(Quantity(each, 5, 0), releasedRow.reserved)
            assertEquals(Quantity(each, 6, 0), quarantineRow.onHand)

            val ruleId = id()
            val skuRef = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(1))
            val whRef = LocalRecordReference(LocalRecordKind.WAREHOUSE, warehouseId, Revision(0))
            val supRef = LocalRecordReference(LocalRecordKind.SUPPLIER, supplierId, Revision(0))
            val reqQuery = LocalWorkflowQuery(
                LocalWorkflow.PURCHASING,
                purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.REQUISITIONS),
            )

            // 4. Requester (lacks PERFORM) is DENIED configuring planning rules on Master.
            val requesterCreds = f.supervisorCredentials()
            val deniedRuleConfig = f.executeAs(
                requesterCreds,
                LocalPurchaseRequisitionCodec.command(
                    op(),
                    LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
                        requisitionId = ruleId,
                        expectedRevision = null,
                        skuId = skuId,
                        warehouseId = warehouseId,
                        minQuantity = Quantity(each, 10, 0),
                        maxQuantity = Quantity(each, 25, 0),
                        leadTimeDays = 3,
                        dailyProjectedDemand = Quantity(each, 2, 0),
                        active = true,
                    ),
                ),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(deniedRuleConfig).reason)

            // 5. Approver configures optional min/max & lead-time rule through gateway:
            //    min=10, max=25, leadTimeDays=3, dailyProjectedDemand=2 -> projectedDemand=6.
            //    position = sellable(7) + expectedReceipts(4) - projectedDemand(6) = 5 < min(10) -> suggested = 25 - 5 = 20.
            var ownerSession: BranchUiSession? = f.uiOwner()
            try {
                val owner = checkNotNull(ownerSession)
                val ruleOp = op()
                val ruleIntent = LocalCommandIntent(
                    operationId = ruleOp,
                    action = LocalAction.PURCHASE_REQUISITION_PLANNING_RULE_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.PLANNING_RULE_ID, LocalScalarValue.Identifier(ruleId)),
                        LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                        LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Reference(whRef)),
                        LocalScalarInput(LocalField.MIN_QUANTITY, LocalScalarValue.Decimal("10")),
                        LocalScalarInput(LocalField.MAX_QUANTITY, LocalScalarValue.Decimal("25")),
                        LocalScalarInput(LocalField.LEAD_TIME_DAYS, LocalScalarValue.Integer(3L)),
                        LocalScalarInput(LocalField.DAILY_PROJECTED_DEMAND, LocalScalarValue.Decimal("2")),
                        LocalScalarInput(LocalField.ACTIVE, LocalScalarValue.Flag(true)),
                    ),
                )
                val stagedRule = owner.workflows.stage(ruleIntent)
                assertIs<LocalStageResult.Staged>(stagedRule, "$stagedRule")
                val ruleRec = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(ruleOp))
                assertEquals(LocalRecordedDecision.APPLIED, ruleRec.decision, ruleRec.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(ruleOp))
            } finally {
                ownerSession?.close()
                ownerSession = null
            }

            // Duplicate (sku, warehouse) rule with a new ruleId is durably refused.
            val duplicateRuleId = id()
            val duplicateRule = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
                            requisitionId = duplicateRuleId,
                            expectedRevision = null,
                            skuId = skuId,
                            warehouseId = warehouseId,
                            minQuantity = Quantity(each, 5, 0),
                            maxQuantity = Quantity(each, 15, 0),
                            leadTimeDays = 1,
                            dailyProjectedDemand = Quantity(each, 1, 0),
                            active = true,
                        ),
                    ),
                ),
            )
            assertFalse(duplicateRule.committed)
            assertEquals(
                LocalPurchaseRequisitionResultV1.Refused(duplicateRuleId, LocalPurchaseRequisitionRefusalV1.PLANNING_RULE_TARGET_CONFLICT),
                LocalPurchaseRequisitionCodec.decodeResult(duplicateRule.result),
            )

            // 6. Requester (with INVENTORY_QUANTITY_READ) reads suggestions showing all 5 basis values separately,
            //    and generates a REORDER_PROPOSAL without entering a manual quantity!
            val generatedReqId = id()
            val generateOp = op()
            var requesterSession: BranchUiSession? = f.uiSupervisor()
            try {
                val requester = checkNotNull(requesterSession)
                val page = assertIs<LocalReadResult.Available>(requester.workflows.read(reqQuery)).page
                assertTrue(
                    LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER in page.forms.map { it.action },
                    "Actionable suggestion must expose PURCHASE_REQUISITION_GENERATE_REORDER form",
                )
                val suggestionRec = page.records.single { it.reference.kind == LocalRecordKind.REORDER_SUGGESTION }
                assertEquals("7 · ${each.value}", suggestionRec.values.first { it.label.english == "Sellable stock" }.value.english)
                assertEquals("5 · ${each.value}", suggestionRec.values.first { it.label.english == "Active reservations" }.value.english)
                assertEquals("6 · ${each.value}", suggestionRec.values.first { it.label.english == "Quarantined units" }.value.english)
                assertEquals("4 · ${each.value}", suggestionRec.values.first { it.label.english == "Confirmed outstanding receipts" }.value.english)
                assertEquals("6 · ${each.value}", suggestionRec.values.first { it.label.english == "Projected lead-time demand" }.value.english)
                assertEquals("20 · ${each.value}", suggestionRec.values.first { it.label.english == "Suggested order quantity" }.value.english)

                // Generate proposal directly from the rule suggestion — NO manual quantity input!
                val genIntent = LocalCommandIntent(
                    operationId = generateOp,
                    action = LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.REQUISITION_ID, LocalScalarValue.Identifier(generatedReqId)),
                        LocalScalarInput(LocalField.PLANNING_RULE_ID, LocalScalarValue.Choice(ruleId.value)),
                        LocalScalarInput(LocalField.NEED_SUMMARY, LocalScalarValue.Text("Auto-generated reorder from min/max & lead-time rule")),
                        LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date("2026-10-23")),
                        LocalScalarInput(LocalField.SUPPLIER_ID, LocalScalarValue.Reference(supRef)),
                    ),
                )
                val stagedGen = requester.workflows.stage(genIntent)
                assertIs<LocalStageResult.Staged>(stagedGen, "$stagedGen")
                val genRec = assertIs<LocalOperationResult.Recorded>(requester.workflows.submit(generateOp))
                assertEquals(LocalRecordedDecision.APPLIED, genRec.decision, genRec.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(requester.workflows.acknowledgeRecorded(generateOp))

                // Detail page shows persisted line quantity = 20 and all 5 planning basis figures separately.
                val detail = assertIs<LocalReadResult.Available>(
                    requester.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.PURCHASING,
                            reference = LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION, generatedReqId),
                            purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.REQUISITIONS),
                        ),
                    ),
                ).page
                val lineRec = detail.records.single { it.reference.kind == LocalRecordKind.PURCHASE_REQUISITION_LINE }
                assertEquals("20 · ${each.value}", lineRec.values.first { it.label.english == "Exact quantity" }.value.english)
                assertEquals("7 · ${each.value}", lineRec.values.first { it.label.english == "Sellable stock" }.value.english)
                assertEquals("5 · ${each.value}", lineRec.values.first { it.label.english == "Active reservations" }.value.english)
                assertEquals("6 · ${each.value}", lineRec.values.first { it.label.english == "Quarantined units" }.value.english)
                assertEquals("4 · ${each.value}", lineRec.values.first { it.label.english == "Confirmed outstanding receipts" }.value.english)
                assertEquals("6 · ${each.value}", lineRec.values.first { it.label.english == "Projected lead-time demand" }.value.english)
                assertEquals("20 · ${each.value}", lineRec.values.first { it.label.english == "Suggested order quantity" }.value.english)
            } finally {
                requesterSession?.close()
                requesterSession = null
            }

            // 7. Direct Master authority: forged planning basis (claiming sellable = 0 instead of 7) is durably refused!
            val forgedReqId = id()
            val forgedBasis = LocalReorderBasisSnapshotV1(
                ruleId = ruleId,
                minQuantity = Quantity(each, 10, 0),
                maxQuantity = Quantity(each, 25, 0),
                leadTimeDays = 3,
                sellableQuantity = Quantity(each, 0, 0),
                reservedQuantity = Quantity(each, 5, 0),
                quarantinedQuantity = Quantity(each, 6, 0),
                expectedReceiptsQuantity = Quantity(each, 4, 0),
                projectedDemandQuantity = Quantity(each, 6, 0),
                suggestedQuantity = Quantity(each, 27, 0),
            )
            val forgedReply = assertIs<MutationReply.Recorded>(
                f.executeAs(
                    f.supervisorCredentials(),
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = forgedReqId,
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Forged basis probe",
                            requestedDate = businessDate,
                            preferredSupplierId = supplierId,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(
                                    lineId = id(),
                                    skuId = skuId,
                                    warehouseId = warehouseId,
                                    quantity = Quantity(each, 27, 0),
                                    planningBasis = forgedBasis,
                                ),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(forgedReply.committed)
            assertEquals(
                LocalPurchaseRequisitionResultV1.Refused(forgedReqId, LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH),
                LocalPurchaseRequisitionCodec.decodeResult(forgedReply.result),
            )

            // 8. Approver approves generated proposal -> APPROVED_FOR_PO.
            //    Verify ZERO new POs (still only the 1 pre-existing PO), ZERO payables, and sellable stock is STILL 7!
            val approveReply = applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Review(
                            generatedReqId,
                            Revision(1),
                            LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO,
                            "Approved generated reorder proposal for separate PO",
                        ),
                    ),
                ),
            )
            val approvedRec = assertIs<LocalPurchaseRequisitionResultV1.Recorded>(
                LocalPurchaseRequisitionCodec.decodeResult(approveReply.result),
            ).requisition
            assertEquals(LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO, approvedRec.status)
            assertEquals(Quantity(each, 20, 0), approvedRec.lines.single().quantity)
            assertNull(approvedRec.lines.single().planningBasis, "Review reply must redact protected stock-quantity basis")
            val storedApproved = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(requisitionId = generatedReqId, includePlanningSuggestions = true, includePlanningRules = false))),
                ).payload,
            ).items.single()
            assertEquals(Quantity(each, 7, 0), storedApproved.lines.single().planningBasis?.sellableQuantity)

            val poPage = LocalPurchasingCodec.page(
                assertIs<ReadReply.Data>(
                    f.read(ReadRequest(LocalPurchasingProfile.READ, LocalPurchasingCodec.query(LocalPurchasingQueryV1(LocalPurchasingSectionV1.ORDER)))),
                ).payload,
            )
            assertEquals(listOf(poId), poPage.documents!!.map { it.id }, "Generating & approving reorder proposal must NEVER create a PO")

            val payablesPage = LocalPurchasingCodec.page(
                assertIs<ReadReply.Data>(
                    f.read(ReadRequest(LocalPurchasingProfile.READ, LocalPurchasingCodec.query(LocalPurchasingQueryV1(LocalPurchasingSectionV1.PAYABLE, includeCosts = true)))),
                ).payload,
            )
            assertTrue(payablesPage.documents!!.isEmpty(), "Reorder planning must NEVER create supplier debt")

            val stockAfterPlanning = LocalStockQueries.decodeQuantities(
                assertIs<ReadReply.Data>(f.read(LocalStockCommands.quantities(skuId))).payload,
            )
            assertEquals(
                Quantity(each, 7, 0),
                stockAfterPlanning.rows.single { it.position.custody == StockCustody.RELEASED }.available,
                "Expected receipts & reorder proposals must NEVER increase today's sellable stock",
            )

            // 9. Cold reopen: replays all committed + rejected planning rules, proposals, and reviews cleanly!
            f.reopen()
            val afterReopen = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(includePlanningSuggestions = true))),
                ).payload,
            )
            assertEquals(1, afterReopen.planningRules.size)
            assertEquals(ruleId, afterReopen.planningRules.single().ruleId)
            val persistedSuggestion = afterReopen.reorderSuggestions.single()
            assertEquals(Quantity(each, 7, 0), persistedSuggestion.sellableQuantity)
            assertEquals(Quantity(each, 5, 0), persistedSuggestion.reservedQuantity)
            assertEquals(Quantity(each, 6, 0), persistedSuggestion.quarantinedQuantity)
            assertEquals(Quantity(each, 4, 0), persistedSuggestion.expectedReceiptsQuantity)
            assertEquals(Quantity(each, 6, 0), persistedSuggestion.projectedDemandQuantity)
            assertEquals(Quantity(each, 20, 0), persistedSuggestion.suggestedQuantity)
            val persistedProposal = afterReopen.items.single { it.requisitionId == generatedReqId }
            assertEquals(LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO, persistedProposal.status)
            assertEquals(LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL, persistedProposal.kind)
            assertEquals(Quantity(each, 20, 0), persistedProposal.lines.single().quantity)
            assertEquals(Quantity(each, 4, 0), persistedProposal.lines.single().planningBasis?.expectedReceiptsQuantity)
        } finally {
            f.close()
        }
    }

    @Test
    fun reorderPlanningEnforcesDisclosureRedactionPaginatesBeyond100RulesAndRefusesDuplicateShortfallAcrossReopen() = runBlocking {
        // Supervisor has PURCHASING_READ + PURCHASING_APPROVE (PERFORM + REQUEST), but NO INVENTORY_QUANTITY_READ!
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
            extraOwnerGrants = { scope, actor ->
                listOf(
                    PermissionGrant(
                        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.REQUEST),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        actor,
                    ),
                )
            },
            extraSupervisorActions = setOf(
                SecurityAction.PURCHASING_READ,
                SecurityAction.PURCHASING_APPROVE,
                SecurityAction.CATALOG_READ,
            ),
            extraSupervisorGrants = { scope, actor ->
                listOf(
                    PermissionGrant(
                        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.REQUEST),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        actor,
                    ),
                )
            },
        )
        try {
            f.install()
            f.enrollSupervisor()

            val each = id()
            val skuId = id()
            val productId = id()
            val supplierId = id()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val businessDate = BusinessDate(LocalDate(2026, 10, 23))
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur21.v3")))

            val publishedSku = LocalPublishedSkuV1(
                company, id(), skuId, productId, Revision(1), Revision(1),
                LocalNamesV1("Bulk Rule SKU", "صنف قواعد التخطيط"), "PUR21-V3-SKU", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signedSku = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publishedSku.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(publishedSku),
                ),
            ).readNativeCompanySku()
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku)),
                    ),
                ),
            )
            applied(
                f.execute(
                    MutationRequest(
                        op(),
                        LocalConfigurationProfile.COMMAND,
                        LocalConfigurationCodec.encode(
                            LocalConfigurationRequestV1.ConfigureSupplier(
                                null,
                                LocalSupplierV1(supplierId, LocalNamesV1("V3 Supplier", "مورد 3"), true),
                            ),
                        ),
                    ),
                ),
            )

            // === Case 2: Seed 105 active planning rules (>51 gateway 100-record cap AND >100 Master rule scan!) ===
            val ruleIds = mutableListOf<DomainId>()
            val warehouseByRuleId = LinkedHashMap<DomainId, DomainId>()
            for (i in 1..105) {
                val whId = id()
                val ruleId = id()
                applied(
                    f.execute(
                        MutationRequest(
                            op(),
                            LocalConfigurationProfile.COMMAND,
                            LocalConfigurationCodec.encode(
                                LocalConfigurationRequestV1.ConfigureWarehouse(
                                    null,
                                    LocalWarehouseV1(whId, LocalNamesV1("WH $i", "مخزن $i"), true),
                                ),
                            ),
                        ),
                    ),
                )
                applied(
                    f.execute(
                        LocalPurchaseRequisitionCodec.command(
                            op(),
                            LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
                                requisitionId = ruleId,
                                expectedRevision = null,
                                skuId = skuId,
                                warehouseId = whId,
                                minQuantity = Quantity(each, 10, 0),
                                maxQuantity = Quantity(each, 20, 0),
                                leadTimeDays = 2,
                                dailyProjectedDemand = Quantity(each, 1, 0),
                                active = true,
                            ),
                        ),
                    ),
                )
                ruleIds += ruleId
                warehouseByRuleId[ruleId] = whId
            }

            // Walk EVERY page through the real production gateway:
            // - Every page stays strictly <= 100 records (max 48)
            // - All 105 rules and 105 suggestions are reached across pages with zero duplicates
            // - Generate a REORDER_PROPOSAL from a rule on the FINAL page (beyond rule #100)!
            val generatedReqId = id()
            val generatedOp = op()
            val lastPageRuleId: DomainId
            var ownerSession: BranchUiSession? = f.uiOwner()
            try {
                val owner = checkNotNull(ownerSession)
                val seenRuleIds = linkedSetOf<DomainId>()
                val seenSuggestionIds = linkedSetOf<DomainId>()
                var cursor: String? = null
                var pageCount = 0
                var lastPageRules = emptyList<DomainId>()
                do {
                    val page = assertIs<LocalReadResult.Available>(
                        owner.workflows.read(
                            LocalWorkflowQuery(
                                LocalWorkflow.PURCHASING,
                                cursor = cursor,
                                purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.REQUISITIONS),
                            ),
                        ),
                    ).page
                    pageCount++
                    assertTrue(page.records.size <= 100, "Page $pageCount exceeded 100-record cap: ${page.records.size}")
                    val pageRuleIds = page.records.filter { it.reference.kind == LocalRecordKind.REORDER_PLANNING_RULE }.map { it.reference.id }
                    val pageSugIds = page.records.filter { it.reference.kind == LocalRecordKind.REORDER_SUGGESTION }.map { it.reference.id }
                    for (rId in pageRuleIds) assertTrue(seenRuleIds.add(rId), "Duplicate rule $rId across pages")
                    for (sId in pageSugIds) assertTrue(seenSuggestionIds.add(sId), "Duplicate suggestion $sId across pages")
                    if (pageRuleIds.isNotEmpty()) lastPageRules = pageRuleIds
                    cursor = page.nextCursor
                } while (cursor != null && pageCount < 20)
                assertNull(cursor, "Cursor should terminate after exhausting all 105 rules")
                assertTrue(pageCount >= 7, "Expected >=7 pages for 105 rules at 16/page, got $pageCount")
                assertEquals(ruleIds.toSet(), seenRuleIds, "All 105 planning rules must be reachable")
                assertEquals(ruleIds.toSet(), seenSuggestionIds, "All 105 active reorder suggestions must be reachable")

                lastPageRuleId = lastPageRules.last()
                val genIntent = LocalCommandIntent(
                    operationId = generatedOp,
                    action = LocalAction.PURCHASE_REQUISITION_GENERATE_REORDER,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.REQUISITION_ID, LocalScalarValue.Identifier(generatedReqId)),
                        LocalScalarInput(LocalField.PLANNING_RULE_ID, LocalScalarValue.Choice(lastPageRuleId.value)),
                        LocalScalarInput(LocalField.NEED_SUMMARY, LocalScalarValue.Text("Generated from rule beyond #100")),
                        LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date("2026-10-23")),
                    ),
                )
                assertIs<LocalStageResult.Staged>(owner.workflows.stage(genIntent))
                assertEquals(LocalRecordedDecision.APPLIED, assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(generatedOp)).decision)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(generatedOp))
            } finally {
                ownerSession?.close()
                ownerSession = null
            }

            // === Case 3: Duplicate shortfall — two lines claiming the SAME rule/shortfall MUST BE REFUSED ===
            val exactSuggestion = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(
                        LocalPurchaseRequisitionCodec.read(
                            LocalPurchaseRequisitionQueryV1(
                                includePlanningSuggestions = true,
                                includeRequisitions = false,
                                includePlanningRules = true,
                                planningRuleId = lastPageRuleId,
                            ),
                        ),
                    ),
                ).payload,
            ).reorderSuggestions.single()
            assertEquals(Quantity(each, 22, 0), exactSuggestion.suggestedQuantity)
            val basisSnapshot = exactSuggestion.toBasisSnapshot()
            val targetWh = checkNotNull(warehouseByRuleId[lastPageRuleId])

            val dupShortfallReqId = id()
            val dupShortfallReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = dupShortfallReqId,
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Attempt to multiply one 22-unit shortfall into 44 units",
                            requestedDate = businessDate,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(id(), skuId, targetWh, Quantity(each, 22, 0), planningBasis = basisSnapshot),
                                LocalPurchaseRequisitionLineV1(id(), skuId, targetWh, Quantity(each, 22, 0), planningBasis = basisSnapshot),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(dupShortfallReply.committed)
            assertEquals(
                LocalPurchaseRequisitionResultV1.Refused(dupShortfallReqId, LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH),
                LocalPurchaseRequisitionCodec.decodeResult(dupShortfallReply.result),
            )

            // Mixed line (one with planningBasis + one manual line for the SAME (sku, wh)) also refused!
            val mixedDupReqId = id()
            val mixedDupReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = mixedDupReqId,
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Attempt to pad verified shortfall with duplicate target line",
                            requestedDate = businessDate,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(id(), skuId, targetWh, Quantity(each, 22, 0), planningBasis = basisSnapshot),
                                LocalPurchaseRequisitionLineV1(id(), skuId, targetWh, Quantity(each, 5, 0), planningBasis = null),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(mixedDupReply.committed)
            assertEquals(
                LocalPurchaseRequisitionResultV1.Refused(mixedDupReqId, LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH),
                LocalPurchaseRequisitionCodec.decodeResult(mixedDupReply.result),
            )

            // === Case 1: Purchasing-only employee (NO INVENTORY_QUANTITY_READ) cannot see protected stock quantities ===
            // List read, detail read, gateway detail screen, AND Review reply must ALL redact planningBasis;
            // explicit includePlanningSuggestions=true detail read must be DENIED!
            val noInvCreds = f.supervisorCredentials()
            val noInvList = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.readAs(noInvCreds, LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(includePlanningSuggestions = false))),
                ).payload,
            )
            assertNull(noInvList.items.single { it.requisitionId == generatedReqId }.lines.single().planningBasis)

            val noInvDetail = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.readAs(noInvCreds, LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(requisitionId = generatedReqId, includePlanningSuggestions = false))),
                ).payload,
            )
            assertNull(noInvDetail.items.single().lines.single().planningBasis)

            val deniedInvDetail = assertIs<ReadReply.Unavailable>(
                f.readAs(
                    noInvCreds,
                    LocalPurchaseRequisitionCodec.read(
                        LocalPurchaseRequisitionQueryV1(
                            requisitionId = generatedReqId,
                            includePlanningSuggestions = true,
                            includePlanningRules = false,
                        ),
                    ),
                ),
            )
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, deniedInvDetail.reason)

            // Gateway detail screen for purchasing-only employee omits Sellable/Reserved/Quarantined labels!
            var noInvSession: BranchUiSession? = f.uiSupervisor()
            try {
                val noInvUi = checkNotNull(noInvSession)
                val detailPage = assertIs<LocalReadResult.Available>(
                    noInvUi.workflows.read(
                        LocalWorkflowQuery(
                            LocalWorkflow.PURCHASING,
                            reference = LocalRecordReference(LocalRecordKind.PURCHASE_REQUISITION, generatedReqId),
                            purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.REQUISITIONS),
                        ),
                    ),
                ).page
                val lineRec = detailPage.records.single { it.reference.kind == LocalRecordKind.PURCHASE_REQUISITION_LINE }
                val labels = lineRec.values.map { it.label.english }.toSet()
                assertTrue("Exact quantity" in labels)
                assertFalse("Sellable stock" in labels, "Sellable stock must not be disclosed without INVENTORY_QUANTITY_READ")
                assertFalse("Active reservations" in labels, "Active reservations must not be disclosed without INVENTORY_QUANTITY_READ")
                assertFalse("Quarantined units" in labels, "Quarantined units must not be disclosed without INVENTORY_QUANTITY_READ")
            } finally {
                noInvSession?.close()
                noInvSession = null
            }

            // Purchasing-only employee reviews the proposal: Review succeeds AND redacts planningBasis from reply!
            val noInvReviewCreds = f.supervisorCredentials()
            val reviewByNoInv = applied(
                f.executeAs(
                    noInvReviewCreds,
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Review(
                            generatedReqId,
                            Revision(1),
                            LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO,
                            "Approved by purchasing-only reviewer",
                        ),
                    ),
                ),
            )
            val reviewedNoInv = assertIs<LocalPurchaseRequisitionResultV1.Recorded>(
                LocalPurchaseRequisitionCodec.decodeResult(reviewByNoInv.result),
            ).requisition
            assertEquals(LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO, reviewedNoInv.status)
            assertNull(reviewedNoInv.lines.single().planningBasis, "Review reply must not disclose stock quantities")

            // Direct Submit carrying planningBasis is also denied for employee lacking INVENTORY_QUANTITY_READ!
            val deniedSubmit = assertIs<MutationReply.Deferred>(
                f.executeAs(
                    noInvReviewCreds,
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = id(),
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Direct submit with planningBasis without inventory read",
                            requestedDate = businessDate,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(id(), skuId, targetWh, Quantity(each, 22, 0), planningBasis = basisSnapshot),
                            ),
                        ),
                    ),
                ),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, deniedSubmit.reason)

            // === Cold reopen: replays all 105 rules, page-last proposal, redacted review, and duplicate-shortfall refusals! ===
            f.reopen()
            val ownerAfterReopen = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(
                        LocalPurchaseRequisitionCodec.read(
                            LocalPurchaseRequisitionQueryV1(
                                requisitionId = generatedReqId,
                                includePlanningSuggestions = true,
                                includePlanningRules = false,
                            ),
                        ),
                    ),
                ).payload,
            ).items.single()
            assertEquals(LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO, ownerAfterReopen.status)
            assertEquals(Quantity(each, 22, 0), ownerAfterReopen.lines.single().quantity)
            assertEquals(lastPageRuleId, ownerAfterReopen.lines.single().planningBasis?.ruleId)
        } finally {
            f.close()
        }
    }

    /**
     * Upgrade & retained-disclosure regression for #21 (PR #540 follow-up):
     * 1. Seeds an actual pre-#540 SQLite database containing:
     *    - A pre-#540 committed duplicate-target Submit (two lines sharing the same planning rule/shortfall)
     *    - A pre-#540 committed Review executed by a purchasing-only supervisor (no INVENTORY_QUANTITY_READ)
     *      whose stored retained reply contains the unredacted planningBasis
     * 2. Reopens on unmodified production handlers (`f.reopen()`), proving cold history verification
     *    accepts both pre-#540 commits cleanly.
     * 3. Proves the purchasing-only supervisor (even as the original actor with OPERATION_RESULT_RECOVERY)
     *    is DENIED co-hosted lookup, co-hosted duplicate execute, and LAN RPC lookup of the pre-#540
     *    unredacted Review reply because it discloses protected stock quantities without INVENTORY_QUANTITY_READ.
     * 4. Proves an inventory-authorized actor can recover their own pre-#540 unredacted Review reply,
     *    the purchasing-only supervisor CAN recover their own new post-#540 redacted Review reply,
     *    and new live duplicate-target submissions remain durably refused across a final cold reopen.
     */
    @Test
    fun pre540UpgradedStoreVerifiesUnredactedReviewAndDuplicateTargetSubmitWhileEnforcingDisclosureOnRecovery() = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.CATALOG_READ),
            extraOwnerGrants = { scope, actor ->
                listOf(
                    PermissionGrant(
                        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.REQUEST),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        actor,
                    ),
                )
            },
            extraSupervisorActions = setOf(
                SecurityAction.PURCHASING_READ,
                SecurityAction.PURCHASING_APPROVE,
                SecurityAction.CATALOG_READ,
            ),
            extraSupervisorGrants = { scope, actor ->
                listOf(
                    PermissionGrant(
                        Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.REQUEST),
                        scope,
                        GrantEffect.ALLOW,
                        PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        OwnerAccess.OWN_ONLY,
                        actor,
                    ),
                )
            },
        )
        try {
            // Seed database with exact pre-#540 writer (unredacted Review reply + duplicate planning targets allowed).
            var legacyWriteMode = PurchaseRequisitionLegacyWriteMode(
                pre540UnredactedReviewReply = true,
                pre540AllowDuplicatePlanningTargets = true,
            )
            f.install(
                overrideCommands = { registry ->
                    registry.commands.map { handler ->
                        if (handler.key == LocalPurchaseRequisitionCodec.COMMAND) {
                            LocalPurchaseRequisitionCommandHandler(
                                registry.configuration,
                                registry.stock,
                            ) { legacyWriteMode }
                        } else handler
                    }
                },
            )
            f.enrollSupervisor()

            val each = id()
            val skuId = id()
            val productId = id()
            val whId = id()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val businessDate = BusinessDate(LocalDate(2026, 10, 23))
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.pur21.v4")))

            val pubId = id()
            val pub = LocalPublishedSkuV1(
                company, pubId, skuId, productId, Revision(1), Revision(1),
                LocalNamesV1("Upgrade Reorder SKU", "صنف ترقية"), "PUR21-V4-SKU", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "EXEMPT", PercentageRate.parse("0")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14d", "وعد", changeOfMindReceiptWindowDays = 14,
                ),
                productDefinition = LocalPublishedProductV1(
                    productId, Revision(0), LocalNamesV1("Upgrade Product", "منتج ترقية"),
                    emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
                ),
                variantValues = emptyList(),
            )
            val signedSku = publish(
                f, CompanyBusinessPublicationProposal(company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, pubId, skuId, LocalConfigurationCodec.canonicalPublication(pub)),
            ).readNativeCompanySku()
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku)))))
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(whId, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))

            val ruleId = id()
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
                            requisitionId = ruleId,
                            expectedRevision = null,
                            skuId = skuId,
                            warehouseId = whId,
                            minQuantity = Quantity(each, 10, 0),
                            maxQuantity = Quantity(each, 20, 0),
                            leadTimeDays = 2,
                            dailyProjectedDemand = Quantity(each, 1, 0),
                            active = true,
                        ),
                    ),
                ),
            )
            val suggestion = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(includePlanningSuggestions = true, planningRuleId = ruleId))),
                ).payload,
            ).reorderSuggestions.single()
            val basisSnapshot = suggestion.toBasisSnapshot()

            // 1) Pre-#540 committed duplicate-target Submit (two lines referencing the same rule/shortfall).
            val pre540DupReqId = id()
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = pre540DupReqId,
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Pre-#540 duplicate-target reorder proposal",
                            requestedDate = businessDate,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot),
                                LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot),
                            ),
                        ),
                    ),
                ),
            )

            // 2) Pre-#540 unredacted Review by purchasing-only supervisor (who lacks INVENTORY_QUANTITY_READ)
            //    AND a second pre-#540 unredacted Review by owner (who has INVENTORY_QUANTITY_READ).
            val supPre540ReviewOp = op()
            val supPre540ReviewReq = LocalPurchaseRequisitionRequestV1.Review(
                pre540DupReqId, Revision(1), LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO, "Pre-#540 supervisor review",
            )
            val supPre540ReviewCmd = LocalPurchaseRequisitionCodec.command(supPre540ReviewOp, supPre540ReviewReq)
            val supPre540Reply = applied(f.executeAs(f.supervisorCredentials(), supPre540ReviewCmd))
            val supPre540Decoded = assertIs<LocalPurchaseRequisitionResultV1.Recorded>(LocalPurchaseRequisitionCodec.decodeResult(supPre540Reply.result)).requisition
            assertNotNull(supPre540Decoded.lines.first().planningBasis, "Seeded pre-#540 Review reply must carry unredacted planningBasis")

            val pre540OwnerReqId = id()
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = pre540OwnerReqId,
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Pre-#540 owner-reviewed proposal",
                            requestedDate = businessDate,
                            lines = listOf(LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot)),
                        ),
                    ),
                ),
            )
            val ownerPre540ReviewOp = op()
            val ownerPre540ReviewCmd = LocalPurchaseRequisitionCodec.command(
                ownerPre540ReviewOp,
                LocalPurchaseRequisitionRequestV1.Review(
                    pre540OwnerReqId, Revision(1), LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO, "Pre-#540 owner review",
                ),
            )
            val ownerPre540Reply = applied(f.execute(ownerPre540ReviewCmd))
            assertNotNull(
                assertIs<LocalPurchaseRequisitionResultV1.Recorded>(LocalPurchaseRequisitionCodec.decodeResult(ownerPre540Reply.result))
                    .requisition.lines.single().planningBasis,
            )

            // 2b) Pre-#540 rejected duplicate-target Submit referencing an inactive planning rule MUST record
            //     PLANNING_RULE_REQUIRED and replay cleanly after upgrade!
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
                            requisitionId = ruleId,
                            expectedRevision = Revision(1),
                            skuId = skuId,
                            warehouseId = whId,
                            minQuantity = Quantity(each, 10, 0),
                            maxQuantity = Quantity(each, 20, 0),
                            leadTimeDays = 2,
                            dailyProjectedDemand = Quantity(each, 1, 0),
                            active = false,
                        ),
                    ),
                ),
            )
            val pre540InactiveDupReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = id(),
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Pre-#540 duplicate-target proposal on inactive rule",
                            requestedDate = businessDate,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot),
                                LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(pre540InactiveDupReply.committed)
            assertEquals(
                LocalPurchaseRequisitionRefusalV1.PLANNING_RULE_REQUIRED,
                assertIs<LocalPurchaseRequisitionResultV1.Refused>(LocalPurchaseRequisitionCodec.decodeResult(pre540InactiveDupReply.result)).reason,
            )
            // 2c) PR #540-#543 rejected duplicate-target Submit referencing the SAME inactive rule recorded
            //     PLANNING_BASIS_MISMATCH (early duplicate-target check) and MUST also replay cleanly after upgrade!
            legacyWriteMode = PurchaseRequisitionLegacyWriteMode(v540EarlyDuplicatePlanningTargetCheck = true)
            val v540InactiveDupReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = id(),
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "#540-#543 duplicate-target proposal on inactive rule",
                            requestedDate = businessDate,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot),
                                LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(v540InactiveDupReply.committed)
            assertEquals(
                LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH,
                assertIs<LocalPurchaseRequisitionResultV1.Refused>(LocalPurchaseRequisitionCodec.decodeResult(v540InactiveDupReply.result)).reason,
            )
            // Reactivate the rule so post-#540 Submit steps below run against the active rule.
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.ConfigurePlanningRule(
                            requisitionId = ruleId,
                            expectedRevision = Revision(2),
                            skuId = skuId,
                            warehouseId = whId,
                            minQuantity = Quantity(each, 10, 0),
                            maxQuantity = Quantity(each, 20, 0),
                            leadTimeDays = 2,
                            dailyProjectedDemand = Quantity(each, 1, 0),
                            active = true,
                        ),
                    ),
                ),
            )

            // === UPGRADE: cold reopen with 100% unmodified production handlers & history producer ===
            f.reopen()

            // Verify both pre-#540 requisitions survived upgrade cleanly.
            val upgradedDup = LocalPurchaseRequisitionCodec.decodePage(
                assertIs<ReadReply.Data>(
                    f.read(LocalPurchaseRequisitionCodec.read(LocalPurchaseRequisitionQueryV1(requisitionId = pre540DupReqId, includePlanningSuggestions = true))),
                ).payload,
            ).items.single()
            assertEquals(LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO, upgradedDup.status)
            assertEquals(2, upgradedDup.lines.size)

            // 3) Purchasing-only supervisor (NO INVENTORY_QUANTITY_READ) MUST BE DENIED recovery of their OWN
            //    pre-#540 unredacted Review reply across co-hosted lookup, co-hosted duplicate execute, AND LAN RPC!
            val supCreds = f.supervisorCredentials()
            val canonicalSupReview = LocalPurchaseRequisitionCodec.normalize(supPre540ReviewCmd.payload)
            val supPre540Identity = OperationIdentity(
                f.scope.branchId,
                supPre540ReviewOp,
                f.supervisorActor,
                1,
                semanticDigest(f.scope, f.supervisorActor, LocalPurchaseRequisitionCodec.COMMAND, canonicalSupReview).value,
            )
            val lookupDenied = assertIs<LookupReply.Deferred>(f.lookupAs(supCreds, supPre540Identity))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, lookupDenied.reason)

            val dupExecDenied = assertIs<MutationReply.Deferred>(f.executeAs(supCreds, supPre540ReviewCmd))
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, dupExecDenied.reason)

            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeRpcBusinessAs(
                    supCreds,
                    LocalMasterRpcBusinessAccess.Lookup(supPre540Identity, LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                ),
            )

            // 4) Owner WITH INVENTORY_QUANTITY_READ CAN recover their own pre-#540 unredacted Review reply!
            val canonicalOwnerReview = LocalPurchaseRequisitionCodec.normalize(ownerPre540ReviewCmd.payload)
            val ownerPre540Identity = OperationIdentity(
                f.scope.branchId,
                ownerPre540ReviewOp,
                f.actor,
                1,
                semanticDigest(f.scope, f.actor, LocalPurchaseRequisitionCodec.COMMAND, canonicalOwnerReview).value,
            )
            val ownerFound = assertIs<LookupReply.Found>(f.lookupAs(f.credentials, ownerPre540Identity))
            assertTrue(ownerFound.result.committed)
            assertEquals(
                LocalMasterRpcAccessResult.ALLOWED,
                f.authorizeRpcBusinessAs(
                    f.credentials,
                    LocalMasterRpcBusinessAccess.Lookup(ownerPre540Identity, LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                ),
            )

            // 5) New post-#540 Review by purchasing-only supervisor produces a redacted reply, AND the supervisor
            //    CAN recover/retry their own redacted Review reply (both co-hosted lookup, duplicate execute, & LAN RPC)!
            val post540ReqId = id()
            applied(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = post540ReqId,
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Post-#540 single-line proposal",
                            requestedDate = businessDate,
                            lines = listOf(LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot)),
                        ),
                    ),
                ),
            )
            val supPost540ReviewOp = op()
            val supPost540ReviewCmd = LocalPurchaseRequisitionCodec.command(
                supPost540ReviewOp,
                LocalPurchaseRequisitionRequestV1.Review(
                    post540ReqId, Revision(1), LocalPurchaseRequisitionReviewDecisionV1.APPROVE_FOR_PO, "Post-#540 redacted review",
                ),
            )
            val supPost540Reply = applied(f.executeAs(supCreds, supPost540ReviewCmd))
            assertNull(
                assertIs<LocalPurchaseRequisitionResultV1.Recorded>(LocalPurchaseRequisitionCodec.decodeResult(supPost540Reply.result))
                    .requisition.lines.single().planningBasis,
            )
            val canonicalPostReview = LocalPurchaseRequisitionCodec.normalize(supPost540ReviewCmd.payload)
            val supPost540Identity = OperationIdentity(
                f.scope.branchId,
                supPost540ReviewOp,
                f.supervisorActor,
                1,
                semanticDigest(f.scope, f.supervisorActor, LocalPurchaseRequisitionCodec.COMMAND, canonicalPostReview).value,
            )
            val supPostLookup = assertIs<LookupReply.Found>(f.lookupAs(supCreds, supPost540Identity))
            assertTrue(supPostLookup.result.committed)
            assertNull(
                assertIs<LocalPurchaseRequisitionResultV1.Recorded>(LocalPurchaseRequisitionCodec.decodeResult(supPostLookup.result.result))
                    .requisition.lines.single().planningBasis,
            )
            val supPostDup = applied(f.executeAs(supCreds, supPost540ReviewCmd))
            assertTrue(supPostDup.replayed)
            assertEquals(
                LocalMasterRpcAccessResult.ALLOWED,
                f.authorizeRpcBusinessAs(
                    supCreds,
                    LocalMasterRpcBusinessAccess.Lookup(supPost540Identity, LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                ),
            )

            // 6) New live duplicate-target Submit remains durably refused on the upgraded store!
            val liveDupId = id()
            val liveDupReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalPurchaseRequisitionCodec.command(
                        op(),
                        LocalPurchaseRequisitionRequestV1.Submit(
                            requisitionId = liveDupId,
                            kind = LocalPurchaseRequisitionKindV1.REORDER_PROPOSAL,
                            needSummary = "Post-#540 duplicate shortfall must be refused",
                            requestedDate = businessDate,
                            lines = listOf(
                                LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot),
                                LocalPurchaseRequisitionLineV1(id(), skuId, whId, suggestion.suggestedQuantity, planningBasis = basisSnapshot),
                            ),
                        ),
                    ),
                ),
            )
            assertFalse(liveDupReply.committed)
            assertEquals(
                LocalPurchaseRequisitionResultV1.Refused(liveDupId, LocalPurchaseRequisitionRefusalV1.PLANNING_BASIS_MISMATCH),
                LocalPurchaseRequisitionCodec.decodeResult(liveDupReply.result),
            )

            // Final cold reopen verifies mixed pre-#540 + post-#540 history & refusal replay cleanly!
            f.reopen()
        } finally {
            f.close()
        }
    }
}

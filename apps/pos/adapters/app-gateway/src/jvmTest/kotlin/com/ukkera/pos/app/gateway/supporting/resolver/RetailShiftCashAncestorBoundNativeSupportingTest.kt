package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock

/**
 * Self-authored native supporting test for #668:
 * Verifies that LAN retained financial-original authorization (`authorizeLanOriginalAs`) for
 * `Start` and `ApplyObservation` across a multi-sale cash shift on a rooted native Master stays
 * O(1)-bounded without transitively walking unrelated earlier sales via `SESSION_KIND` or
 * `WORK_KIND`, while preserving wrong-digest / foreign-actor refusal and cold reopen continuity.
 */
class RetailShiftCashAncestorBoundNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private val each = id()
    private val sku = id()
    private val warehouse = id()
    private val drawer = id()
    private val cash = id()
    private val time = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun applied(reply: MutationReply): MutationReply.Recorded = assertIs<MutationReply.Recorded>(reply).also {
        assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
    }

    private suspend fun prepare(f: FinancialResolverNativeFixture) {
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.shift668.opening")))
        val publication = LocalPublishedSkuV1(
            CompanyScope(f.scope.organizationId, f.scope.companyId),
            id(),
            sku,
            id(),
            Revision(1),
            Revision(1),
            LocalNamesV1("Synthetic shift668 SKU", "صنف وردية اختبار"),
            "SHIFT-668",
            emptyList(),
            each,
            0,
            LocalTrackingV1.QUANTITY,
            LocalFulfillmentV1.RETAIL,
            false,
            true,
            true,
            true,
            emptyList(),
            listOf(
                LocalPriceV1(
                    id(),
                    Revision(1),
                    null,
                    0,
                    Quantity(each, 1, 0),
                    effectiveFrom = time,
                    unitPrice = UnitPrice.parse(Currency.EGP, "100"),
                    inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
        )
        val proposed = CompanyBusinessPublicationProposal(
            publication.company,
            CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            publication.publicationId,
            sku,
            LocalConfigurationCodec.canonicalPublication(publication),
        )
        val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposed)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
        val signed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            f.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value.readNativeCompanySku()
        suspend fun configure(value: LocalConfigurationRequestV1) = applied(
            f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(value))),
        )
        configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Synthetic warehouse", "مخزن اختبار"), true)))
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))
        val basis = id()
        val allocation = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis,
                    LocalBasisKindV1.OPENING,
                    null,
                    time,
                    null,
                    listOf(LocalApprovedStockLineV1(allocation, sku, warehouse, Quantity(each, 20, 0), money(80_000), false)),
                ),
            ),
        )
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(),
                        basis,
                        Revision(0),
                        listOf(LocalStockItemVersion(sku, null)),
                        listOf(
                            LocalGoodsReceiptLine(
                                id(),
                                allocation,
                                id(),
                                sku,
                                warehouse,
                                Quantity(each, 20, 0),
                                null,
                                null,
                                null,
                                LocalReceiptDisposition.RELEASED,
                                money(80_000),
                            ),
                        ),
                        "synthetic.shift668.opening",
                    ),
                ),
            ),
        )
        suspend fun cash(value: LocalCashRequestV1) = applied(
            f.execute(MutationRequest(op(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(value))),
        )
        cash(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic shift668 drawer", Currency.EGP))
        cash(LocalCashRequestV1.ConfigureCustodian(f.actor))
        cash(
            LocalCashRequestV1.Open(
                this.cash,
                drawer,
                Revision(0),
                Revision(0),
                BusinessDate(LocalDate(2026, 10, 23)),
                id(),
                money(100_000),
                LocalCashEvidenceV1(id(), time),
            ),
        )
    }

    @Test
    fun multiSaleShiftLanAuthorizationStaysBoundedAndPreservesRefusalsAcrossReopen(): Unit = runBlocking {
        val checkpointFlagKey = ReadKey("test.shift668.checkpoint.flag", 1)
        val checkpointFlagRead = object : MasterReadHandler {
            override val key: ReadKey = checkpointFlagKey
            override fun normalize(input: StoredBytes): StoredBytes = input
            override suspend fun prepare(
                normalized: StoredBytes,
                view: CommandReadView,
                context: ReadContext,
            ): PreparedRead {
                val targetOp = OperationId(normalized.copyBytes().decodeToString())
                val sources = view.financialOriginalSources(targetOp)
                val flag = sources?.checkpointAuthenticated?.toString() ?: "null"
                val sessionWriter = sources?.beforeAggregateSources
                    ?.singleOrNull { it.row.key.kind == CashNonSaleStoreProfile.SESSION_KIND }
                    ?.original
                    ?.let {
                        when (it) {
                            is RetainedOriginalV2.Legacy -> it.evidence.command.name
                            is RetainedOriginalV2.Streamed -> it.evidence.identity.producer.command.name
                        }
                    } ?: "none"
                val payload = StoredBytes("checkpointAuthenticated=$flag;sessionWriter=$sessionWriter".encodeToByteArray())
                return object : PreparedRead() {
                    override val requirements: List<AuthorizationRequirement> = listOf(
                        AuthorizationRequirement(
                            permission = Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM),
                            scope = context.scope,
                            binding = ActionBinding(context.actorId, Revision(0), context.semanticDigest, null, "test.shift668.checkpoint.flag"),
                            owner = OwnerConstraint.OwnerPrivate(context.actorId),
                        ),
                    )
                    override fun project(authorizations: List<AuthorizedAction>, observedAt: UtcInstant): StoredBytes = payload
                }
            }
        }
        val f = FinancialResolverNativeFixture(supportingReads = listOf(checkpointFlagRead))
        var owner: BranchUiSession? = null
        try {
            f.install()
            prepare(f)
            f.enrollSupervisor()
            owner = f.uiOwner()

            suspend fun readCheckpointFlag(opId: OperationId): String {
                val reply = assertIs<ReadReply.Data>(
                    f.read(ReadRequest(checkpointFlagKey, StoredBytes(opId.value.encodeToByteArray()))),
                )
                return reply.payload.copyBytes().decodeToString()
            }

            suspend fun stage(session: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
                val prepared = session.retailPhysical.prepare(request)
                val handle = assertIs<LocalRetailPhysicalReply.Prepared>(prepared, "$request: $prepared").value
                return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(handle)).value.operationId
            }

            val salesCount = 12
            var firstStart: OperationId? = null
            var firstApply: OperationId? = null
            var lastStart: OperationId? = null
            var lastApply: OperationId? = null

            repeat(salesCount) { idx ->
                val order = id()
                applied(
                    f.execute(
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.CreateOrder(
                                order,
                                LocalOrderSelectionV1(
                                    LocalSalesActivity.CLOTHING,
                                    LocalSalesChannel.COUNTER,
                                    Currency.EGP,
                                    Revision(0),
                                    listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 1, 0))),
                                ),
                            ),
                        ),
                    ),
                )
                val begin = stage(owner, LocalRetailPhysicalRequest.BeginCollection(order))
                val begun = assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(begin))
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(begin))
                val collection = checkNotNull(begun.value.collectionId)

                val start = stage(owner, LocalRetailPhysicalRequest.Payment(collection))
                val lifetime = LocalRetailPhysicalLifetime()
                val apply: OperationId
                try {
                    val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(start, lifetime)).value
                    assertEquals(money(11_400), instruction.display.amount)
                    val recording = instruction.display.recordingOperationId
                    assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                        instruction.capture(
                            LocalRetailObservation.CashReceived(
                                LocalRetailEvidence(id(), UtcInstant(Clock.System.now())),
                                money(11_400),
                                money(0),
                            ),
                        ),
                    )
                    withTimeout(90_000L) {
                        while (true) {
                            val read = owner.retailPhysical.recover(recording)
                            if (read is LocalRetailPhysicalReply.Progress && read.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                            delay(50)
                        }
                    }
                    apply = stage(owner, LocalRetailPhysicalRequest.Apply(recording, LocalRetailObservationPhase.ORIGINAL))
                    val appliedProg = assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(apply))
                    assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, appliedProg.value.state)
                    assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(start))
                    assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(apply))
                } finally {
                    lifetime.deny()
                }

                val colPage = assertIs<LocalReadResult.Available>(
                    owner.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collection))),
                ).page
                val finalizeForm = colPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
                fun scalar(field: LocalField): LocalScalarValue =
                    checkNotNull(finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
                val finOp = op()
                assertIs<LocalStageResult.Staged>(
                    owner.workflows.stage(
                        LocalCommandIntent(
                            finOp,
                            LocalAction.SALE_FINALIZE,
                            finalizeForm.version,
                            null,
                            listOf(
                                LocalScalarInput(LocalField.ORDER_ID, scalar(LocalField.ORDER_ID)),
                                LocalScalarInput(LocalField.COLLECTION_ID, scalar(LocalField.COLLECTION_ID)),
                                LocalScalarInput(LocalField.EXPECTED_COLLECTION_REVISION, scalar(LocalField.EXPECTED_COLLECTION_REVISION)),
                                LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, scalar(LocalField.EXPECTED_ORDER_REVISION)),
                                LocalScalarInput(LocalField.EXPECTED_RESERVATION_REVISION, scalar(LocalField.EXPECTED_RESERVATION_REVISION)),
                                LocalScalarInput(LocalField.AMOUNT, scalar(LocalField.AMOUNT)),
                                LocalScalarInput(LocalField.SALE_ID, scalar(LocalField.SALE_ID)),
                                LocalScalarInput(LocalField.STOCK_ISSUE_ID, scalar(LocalField.STOCK_ISSUE_ID)),
                            ),
                        ),
                    ),
                )
                val finRec = assertIs<LocalOperationResult.Recorded>(owner.workflows.submit(finOp))
                assertEquals(LocalRecordedDecision.APPLIED, finRec.decision, "Sale #$idx finalize: ${finRec.message.english}")
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(finOp))

                if (idx == 0) {
                    firstStart = start
                    firstApply = apply
                }
                if (idx == salesCount - 1) {
                    lastStart = start
                    lastApply = apply
                }
            }

            val expectedTotalCash = money(100_000L + salesCount * 11_400L)
            assertEquals(expectedTotalCash, f.expectedCash(cash))

            val firstStartId = f.originalIdentity(checkNotNull(firstStart), LocalFinancialJournalProfileV3.COLLECTION_COMMAND)
            val firstApplyId = f.originalIdentity(checkNotNull(firstApply), LocalFinancialJournalProfileV3.COLLECTION_COMMAND)
            val lastStartId = f.originalIdentity(checkNotNull(lastStart), LocalFinancialJournalProfileV3.COLLECTION_COMMAND)
            val lastApplyId = f.originalIdentity(checkNotNull(lastApply), LocalFinancialJournalProfileV3.COLLECTION_COMMAND)

            // Explicitly verify checkpointAuthenticated=true on the real operational Master (#668).
            assertEquals(
                "checkpointAuthenticated=true;sessionWriter=${LocalSalesStoreProfile.CASH_COMMAND.name}",
                readCheckpointFlag(checkNotNull(firstStart)),
            )
            assertEquals(
                "checkpointAuthenticated=true;sessionWriter=${LocalFinancialJournalProfileV3.COLLECTION_COMMAND.name}",
                readCheckpointFlag(checkNotNull(firstApply)),
            )
            assertEquals(
                "checkpointAuthenticated=true;sessionWriter=${LocalFinancialJournalProfileV3.COLLECTION_COMMAND.name}",
                readCheckpointFlag(checkNotNull(lastStart)),
            )
            assertEquals(
                "checkpointAuthenticated=true;sessionWriter=${LocalFinancialJournalProfileV3.COLLECTION_COMMAND.name}",
                readCheckpointFlag(checkNotNull(lastApply)),
            )

            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeLanOriginalAs(f.credentials, firstStartId))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeLanOriginalAs(f.credentials, firstApplyId))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeLanOriginalAs(f.credentials, lastStartId))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeLanOriginalAs(f.credentials, lastApplyId))

            // Negative controls: wrong digest and foreign actor remain strictly DENIED.
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeLanOriginalAs(
                    f.credentials,
                    lastApplyId.copy(semanticSha256 = sha256("wrong.shift668.apply".encodeToByteArray()).value),
                ),
            )
            val foreignCreds = f.supervisorCredentials()
            assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeLanOriginalAs(foreignCreds, lastStartId))
            assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeLanOriginalAs(foreignCreds, lastApplyId))

            owner.close()
            owner = null
            f.reopen()
            assertEquals(expectedTotalCash, f.expectedCash(cash))
            assertEquals(
                "checkpointAuthenticated=true;sessionWriter=${LocalFinancialJournalProfileV3.COLLECTION_COMMAND.name}",
                readCheckpointFlag(checkNotNull(lastStart)),
            )
            assertEquals(
                "checkpointAuthenticated=true;sessionWriter=${LocalFinancialJournalProfileV3.COLLECTION_COMMAND.name}",
                readCheckpointFlag(checkNotNull(lastApply)),
            )
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeLanOriginalAs(f.credentials, lastStartId))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeLanOriginalAs(f.credentials, lastApplyId))
            assertEquals(
                LocalMasterRpcAccessResult.DENIED,
                f.authorizeLanOriginalAs(
                    f.credentials,
                    lastStartId.copy(semanticSha256 = sha256("wrong.shift668.start".encodeToByteArray()).value),
                ),
            )
        } finally {
            owner?.close()
            f.close()
        }
    }
}

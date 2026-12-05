package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.FoodCollectionStatus
import com.ukkera.pos.sales.FoodStationDeliveryMode
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Native Room/SQLite integration verification for #32 (#178, #179, #180, #181):
 * - #178: Immutable-source report totals & drilldown across paid sales, returns, cash sessions,
 *         safe transfers, and branch summary on a single consistent Master read cut.
 * - #179: Scoped full-report export (Begin -> EXPORT reads -> LocalBranchReportSectionCsvV2 ->
 *         Finish -> owner-private audit metadata lookup).
 * - #180: Offline operational alerts with deduplication, quiet hours, sensitive-preview-off-by-default,
 *         honest acknowledgement/resolution (zero mutation to money/stock/obligations), and truthful
 *         local/standby/central/report freshness cursors (no misleading green cloud icon).
 * - #181: Current-authority enforcement & revocation boundaries (VIEW-only denied EXPORT,
 *         non-owner denied export metadata, unauthorized/revoked session denied reads & exports),
 *         plus full cold-restart native history qualification (`f.reopen()`).
 */
class BranchReportAlertsExportAuthorityNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun now() = UtcInstant(Clock.System.now())
    private fun money(value: Long) = Money(Currency.EGP, value)

    private val each = id()
    private val sku = id()
    private val warehouse = id()
    private val drawer = id()
    private val cash = id()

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

    private suspend fun setupBranch(f: FinancialResolverNativeFixture) {
        applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.rep32")))
        val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
        val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
        val publication = LocalPublishedSkuV1(
            company, id(), sku, id(), Revision(1), Revision(1),
            LocalNamesV1("Synthetic report item", "صنف تقرير اختبار"), "REP-32-ITEM", emptyList(), each, 0,
            LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                    unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            returnPromise = LocalRetailReturnPromiseV1(
                id(), Revision(1), "SYNTHETIC", "Synthetic 14 day promise",
                "وعد إرجاع اختبار", changeOfMindReceiptWindowDays = 14,
            ),
        )
        val signed = publish(
            f,
            CompanyBusinessPublicationProposal(
                company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                publication.publicationId, sku, LocalConfigurationCodec.canonicalPublication(publication),
            ),
        ).readNativeCompanySku()

        suspend fun configure(request: LocalConfigurationRequestV1) =
            applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

        configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
        configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main warehouse", "المخزن الرئيسي"), true)))
        configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))
        val basis = id()
        val alloc = id()
        configure(
            LocalConfigurationRequestV1.ApproveReceiving(
                LocalReceivingApprovalV1(
                    basis, LocalBasisKindV1.OPENING, null, at, null,
                    listOf(LocalApprovedStockLineV1(alloc, sku, warehouse, Quantity(each, 10, 0), money(40_000), false)),
                ),
            ),
        )
        applied(
            f.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
                        listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, warehouse, Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000))),
                        "synthetic.rep32.opening",
                    ),
                ),
            ),
        )
        val rights = LocalPublishedReturnRightsPolicy(
            company, id(), id(), Revision(1), "EG",
            "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-11-14",
            listOf(LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14)),
            "Synthetic continuing rights", "حقوق مستمرة اختبار",
        )
        val signedRights = publish(f, rights.toNativeCompanyReturnRightsProposal()).readNativeCompanyReturnRightsPolicy()
        applied(
            f.execute(
                LocalReturnRightsActivationCodecV1.activate(
                    op(),
                    LocalActivateReturnRightsV1(Revision(0), LocalReturnRightsPublicationCodec.signedPublication(signedRights)),
                ),
            ),
        )
        suspend fun cashCmd(request: LocalCashRequestV1) = applied(f.execute(LocalSalesCommands.cash(op(), request)))
        cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic report drawer", Currency.EGP))
        cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
        cashCmd(
            LocalCashRequestV1.Open(
                cash, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(),
                money(100_000), LocalCashEvidenceV1(id(), at),
            ),
        )
    }

    private suspend fun currentCash(f: FinancialResolverNativeFixture): LocalCashSessionViewV1 =
        assertIs<LocalCashReadResultV1.Session>(
            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload),
        ).session

    private suspend fun collection(f: FinancialResolverNativeFixture, id: DomainId): LocalCollectionViewV1 =
        assertIs<LocalCollectionReadResultV1.Collection>(
            LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.Collection(id)))).payload),
        ).value

    private suspend fun completePaidSale(f: FinancialResolverNativeFixture, owner: BranchUiSession, qty: Long): Pair<DomainId, DomainId> {
        val orderId = id()
        val portionId = id()
        applied(
            f.execute(
                LocalCollectionStockCodecV2.command(
                    op(),
                    LocalCollectionStockRequestV2.CreateOrder(
                        orderId,
                        LocalOrderSelectionV1(
                            LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                            listOf(LocalOrderLineV1(id(), portionId, sku, Quantity(each, qty, 0))),
                        ),
                    ),
                ),
            ),
        )
        val colId = id()
        applied(
            f.execute(
                LocalCollectionStockCodecV2.command(
                    op(),
                    LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, currentCash(f).revision, colId, id()),
                ),
            ),
        )
        val payable = collection(f, colId).payable
        val prep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(colId, amount = payable))).value
        val payOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(prep)).value.operationId
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payOp, lifetime)).value
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                instruction.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), payable, money(0))),
            )
            withTimeout(90_000L) {
                while (true) {
                    val reply = owner.retailPhysical.recover(recOp)
                    if (reply is LocalRetailPhysicalReply.Progress && reply.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) return@withTimeout
                    delay(100)
                }
            }
            val appPrep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))).value
            val appOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(appPrep)).value.operationId
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(appOp)).value.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(payOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(appOp))
        } finally {
            lifetime.deny()
        }
        val cur = collection(f, colId)
        val reservation = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(
            LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(colId)))).payload),
        )
        val saleId = id()
        applied(
            f.execute(
                LocalCollectionStockCodecV2.command(
                    op(),
                    LocalCollectionStockRequestV2.Finalize(cur.orderId, cur.orderRevision, colId, cur.collectionRevision, reservation.revision, saleId, id()),
                ),
            ),
        )
        return saleId to portionId
    }

    @Test
    fun reportsSummaryScopedExportAlertsFreshnessAndAuthorityBoundariesSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.BRANCH_REPORT),
            extraSupervisorActions = setOf(SecurityAction.BRANCH_REPORT), // VIEW/PERFORM ONLY — NO EXPORT!
            ownerReportExport = true,
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            setupBranch(f)
            f.enrollSupervisor()
            owner = f.uiOwner()

            // Create two paid sales: 2 x 114.00 = 228.00 and 1 x 114.00 = 114.00 -> total 342.00 (34_200 minor)
            val (sale1, _) = completePaidSale(f, owner, qty = 2)
            val (sale2, _) = completePaidSale(f, owner, qty = 1)
            val cashBeforeAlerts = currentCash(f)
            assertEquals(money(134_200), cashBeforeAlerts.expectedCash)

            // 1. #178: Immutable-source branch summary + drilldown on one consistent cut.
            val summaryReply = assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read()))
            val summary = LocalBranchSummaryCodec.decode(summaryReply.payload)
            assertFalse(summary.truncated)
            assertTrue(summary.costAndMarginRedacted, "Cost/margin must be redacted by default (LF-REPORT-03)")
            assertEquals(2, summary.paidSaleCount)
            assertEquals(money(34_200), summary.paidSalesTotal)
            assertEquals(money(30_000), summary.paidSalesItemNet)
            assertEquals(money(4_200), summary.paidSalesItemTax)
            assertEquals(1, summary.cashSessionCount)
            assertEquals(1, summary.openCashSessionCount)
            assertEquals(money(134_200), summary.totalExpectedCash)
            assertEquals(0, summary.acceptedReturnCount)
            assertEquals(0, summary.containerDepositCount)
            assertEquals(money(0), summary.containerDepositCollected)

            // Narrow drilldown: PAID_SALES and CASH_SESSIONS sections agree with summary on the same cut.
            val paidDrilldownReply = assertIs<ReadReply.Data>(
                f.read(
                    LocalBranchReportReadCodec.request(
                        LocalBranchReportQueryV1(
                            section = LocalBranchReportSectionV1.PAID_SALES,
                            limit = 5,
                            delivery = LocalBranchReportDeliveryV1.VIEW,
                        ),
                    ),
                ),
            )
            val paidDrilldownPage = assertIs<LocalBranchReportResultV1.Page>(LocalBranchReportReadCodec.decode(paidDrilldownReply.payload))
            assertEquals(setOf(sale1, sale2), paidDrilldownPage.rows.map { it.id }.toSet())
            val cashDrilldownReply = assertIs<ReadReply.Data>(
                f.read(LocalBranchReportReadCodec.request(LocalBranchReportQueryV1(LocalBranchReportSectionV1.CASH_SESSIONS))),
            )
            val cashDrilldownPage = assertIs<LocalBranchReportResultV1.Page>(LocalBranchReportReadCodec.decode(cashDrilldownReply.payload))
            assertEquals(cash, cashDrilldownPage.rows.single().id)

            // 2. #179: Scoped complete-section report export with durable audit trail (Begin -> EXPORT -> CSV -> Finish).
            val exportId = id()
            val nativeReceiptId = id()
            val exportQuery = LocalBranchReportQueryV1(LocalBranchReportSectionV1.PAID_SALES, delivery = LocalBranchReportDeliveryV1.EXPORT)
            val beginExport = assertIs<LocalBranchReportExportResultV1.Recorded>(
                LocalBranchReportExportCodecV1.decodeResult(
                    applied(
                        f.execute(
                            LocalBranchReportExportCodecV1.command(
                                op(),
                                LocalBranchReportExportRequestV1.Begin(
                                    exportId, exportQuery, nativeReceiptId,
                                    LocalBranchReportExportDestinationV1.DESKTOP_LOCAL_FILE,
                                    LocalBranchReportExportCoverageV1.COMPLETE_CURRENT_SECTION_V2,
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalBranchReportExportStageV1.REQUESTED, beginExport.view.stage)

            val csvBuilder = LocalBranchReportSectionCsvV2(exportQuery)
            val exportRead = assertIs<ReadReply.Data>(f.read(LocalBranchReportReadCodec.request(exportQuery)))
            val exportPage = assertIs<LocalBranchReportResultV1.Page>(LocalBranchReportReadCodec.decode(exportRead.payload))
            assertEquals(setOf(sale1, sale2), exportPage.rows.map { it.id }.toSet())
            csvBuilder.append(exportPage, exportRead.branchRevision, exportRead.observedAt)
            val csvBytes = csvBuilder.finish(exportRead.branchRevision, exportRead.observedAt)
            val csvText = csvBytes.decodeToString()
            assertTrue(csvText.contains("complete-current-section/v2"))
            assertTrue(csvText.contains(sale1.value) && csvText.contains(sale2.value))

            val finishExport = assertIs<LocalBranchReportExportResultV1.Recorded>(
                LocalBranchReportExportCodecV1.decodeResult(
                    applied(
                        f.execute(
                            LocalBranchReportExportCodecV1.command(
                                op(),
                                LocalBranchReportExportRequestV1.Finish(
                                    exportId, Revision(0), nativeReceiptId,
                                    LocalBranchReportExportOutcomeV1.CLIENT_ATTESTED_PUBLISHED,
                                    LocalBranchReportExportFileV1(exportRead.branchRevision, exportRead.observedAt, sha256(csvBytes), csvBytes.size),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalBranchReportExportStageV1.CLIENT_ATTESTED_PUBLISHED, finishExport.view.stage)

            // 3. #180: Operational alerts (dedup, quiet hours, sensitive-preview-off, honest ack/resolve with zero financial mutation).
            val alert1 = id()
            val alert1Raised = assertIs<LocalOperationalAlertResultV1.Recorded>(
                LocalOperationalAlertCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalOperationalAlertCodec.command(
                                op(),
                                LocalOperationalAlertRequestV1.Raise(
                                    alertId = alert1,
                                    category = LocalOperationalAlertCategoryV1.CASH_VARIANCE,
                                    severity = LocalOperationalAlertSeverityV1.WARNING,
                                    dedupKey = "cash_variance/${cash.value}",
                                    summaryCode = "cash.variance.threshold",
                                    relatedDocumentId = cash,
                                    recipientActorId = f.actor,
                                    thresholdValue = 500,
                                    observedValue = 800,
                                    quietHours = LocalAlertQuietHoursV1(startMinuteUtc = 1320, endMinuteUtc = 420, bypassForCritical = true),
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertFalse(alert1Raised.alert.sensitivePreviewEnabled, "Sensitive previews must remain off by default (LF-REPORT-04)")
            assertEquals(LocalOperationalAlertStatusV1.OPEN, alert1Raised.alert.status)

            // Duplicate active alert on same dedupKey is REFUSED!
            val dupAlertReply = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalOperationalAlertCodec.command(
                        op(),
                        LocalOperationalAlertRequestV1.Raise(
                            alertId = id(),
                            category = LocalOperationalAlertCategoryV1.CASH_VARIANCE,
                            severity = LocalOperationalAlertSeverityV1.CRITICAL,
                            dedupKey = "cash_variance/${cash.value}",
                            summaryCode = "cash.variance.duplicate",
                        ),
                    ),
                ),
            )
            assertFalse(dupAlertReply.committed)
            assertEquals(
                LocalOperationalAlertResultV1.Refused(LocalOperationalAlertRefusalV1.DUPLICATE_ACTIVE_ALERT),
                LocalOperationalAlertCodec.decodeResult(dupAlertReply.result),
            )

            // Raise a second CRITICAL alert so freshness reflects both acknowledged + unacknowledged counts.
            val alert2 = id()
            applied(
                f.execute(
                    LocalOperationalAlertCodec.command(
                        op(),
                        LocalOperationalAlertRequestV1.Raise(
                            alertId = alert2,
                            category = LocalOperationalAlertCategoryV1.STORAGE_CAPACITY,
                            severity = LocalOperationalAlertSeverityV1.CRITICAL,
                            dedupKey = "storage_capacity/branch",
                            summaryCode = "storage.capacity.low",
                        ),
                    ),
                ),
            )

            // Honest acknowledgement of alert1 records operator/time/reason and changes ZERO money/stock/obligations!
            val alert1Acked = assertIs<LocalOperationalAlertResultV1.Recorded>(
                LocalOperationalAlertCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalOperationalAlertCodec.command(
                                op(),
                                LocalOperationalAlertRequestV1.Acknowledge(alert1, Revision(0), "Manager reviewed cash drawer variance"),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalOperationalAlertStatusV1.ACKNOWLEDGED, alert1Acked.alert.status)
            assertEquals(f.actor, alert1Acked.alert.acknowledgedByActorId)
            assertEquals("Manager reviewed cash drawer variance", alert1Acked.alert.acknowledgementReason)
            assertEquals(cashBeforeAlerts.expectedCash, currentCash(f).expectedCash, "Alert ack must NEVER mutate money")
            assertEquals(money(34_200), LocalBranchSummaryCodec.decode(assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read())).payload).paidSalesTotal)

            // Duplicate acknowledgement of already-acknowledged alert1 is REFUSED.
            val dupAck = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalOperationalAlertCodec.command(
                        op(),
                        LocalOperationalAlertRequestV1.Acknowledge(alert1, Revision(1), "Second ack attempt"),
                    ),
                ),
            )
            assertFalse(dupAck.committed)
            assertEquals(
                LocalOperationalAlertResultV1.Refused(LocalOperationalAlertRefusalV1.ALREADY_ACKNOWLEDGED),
                LocalOperationalAlertCodec.decodeResult(dupAck.result),
            )

            // Truthful freshness cursors (LF-REPORT-05): distinct local/standby/central/report status, never fake green cloud.
            val freshness = LocalBranchFreshnessCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalBranchFreshnessCodec.read())).payload,
            )
            assertEquals(LocalStandbyFreshnessStateV1.NOT_CONFIGURED, freshness.standbyCopyState)
            assertNull(freshness.standbyCopiedRevision)
            assertEquals(LocalCentralFreshnessStateV1.HELD_UNTIL_OWNER_APPROVAL, freshness.centralStorageState)
            assertTrue(freshness.reportProjectionUsesImmutableLocalSources)
            assertEquals(1, freshness.openCashSessionCount)
            assertEquals(0, freshness.unknownPhysicalOperationCount)
            assertEquals(2, freshness.openAlertCount)
            assertEquals(1, freshness.unacknowledgedAlertCount)
            assertEquals(1, freshness.criticalAlertCount)

            // Resolve alert1 -> releases dedupKey, openAlertCount drops to 1, money still untouched.
            val alert1Resolved = assertIs<LocalOperationalAlertResultV1.Recorded>(
                LocalOperationalAlertCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalOperationalAlertCodec.command(
                                op(),
                                LocalOperationalAlertRequestV1.Resolve(alert1, Revision(1), "Variance explained after count check"),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals(LocalOperationalAlertStatusV1.RESOLVED, alert1Resolved.alert.status)
            assertEquals(1, LocalBranchFreshnessCodec.decode(assertIs<ReadReply.Data>(f.read(LocalBranchFreshnessCodec.read())).payload).openAlertCount)

            // 1b. Whole-period summary via production employee gateway workflow (LocalBranchReportSection.WHOLE_PERIOD_SUMMARY)
            //     verifies complete untruncated totals AND exact UTC [from, through) boundary inclusion/exclusion + RPC profile gating.
            val wholePage = assertIs<LocalReadResult.Available>(
                owner.workflows.read(
                    LocalWorkflowQuery(
                        LocalWorkflow.REPORTS,
                        branchReport = LocalBranchReportQuery(LocalBranchReportSection.WHOLE_PERIOD_SUMMARY),
                    ),
                ),
            ).page.branchReport!!
            val whole = assertNotNull(wholePage.wholePeriodSummary)
            assertTrue(whole.wholePeriod)
            assertFalse(whole.truncated)
            assertTrue(whole.costAndMarginRedacted)
            assertEquals(2, whole.paidSaleCount)
            assertEquals(money(34_200), whole.paidSalesTotal)
            assertEquals(money(30_000), whole.paidSalesItemNet)
            assertEquals(money(4_200), whole.paidSalesItemTax)
            assertEquals(0, whole.acceptedReturnCount)
            assertEquals(money(0), whole.acceptedReturnAmount)
            assertEquals(1, whole.cashSessionCount)
            assertEquals(1, whole.openCashSessionCount)
            assertEquals(money(134_200), whole.totalExpectedCash)
            assertEquals(0, whole.safeTransferCount)
            assertEquals(money(0), whole.totalSafeTransferAmount)

            // Narrow UTC window strictly before all activity excludes all documents; window covering current activity includes them.
            val farPastFrom = UtcInstant.parseCanonical("2020-01-01T00:00:00Z")
            val farPastThrough = UtcInstant.parseCanonical("2020-01-02T00:00:00Z")
            val emptyWindow = assertIs<LocalReadResult.Available>(
                owner.workflows.read(
                    LocalWorkflowQuery(
                        LocalWorkflow.REPORTS,
                        branchReport = LocalBranchReportQuery(
                            LocalBranchReportSection.WHOLE_PERIOD_SUMMARY,
                            periodFromInclusive = farPastFrom,
                            periodThroughExclusive = farPastThrough,
                        ),
                    ),
                ),
            ).page.branchReport!!.wholePeriodSummary!!
            assertTrue(emptyWindow.wholePeriod && !emptyWindow.truncated)
            assertEquals(farPastFrom, emptyWindow.periodFromInclusive)
            assertEquals(farPastThrough, emptyWindow.periodThroughExclusive)
            assertEquals(0, emptyWindow.paidSaleCount)
            assertEquals(0, emptyWindow.acceptedReturnCount)
            assertEquals(0, emptyWindow.cashSessionCount)
            assertEquals(0, emptyWindow.safeTransferCount)

            val activeWindowFrom = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")
            val activeWindowThrough = UtcInstant.parseCanonical("2028-01-01T00:00:00Z")
            val activeWindow = assertIs<LocalReadResult.Available>(
                owner.workflows.read(
                    LocalWorkflowQuery(
                        LocalWorkflow.REPORTS,
                        branchReport = LocalBranchReportQuery(
                            LocalBranchReportSection.WHOLE_PERIOD_SUMMARY,
                            periodFromInclusive = activeWindowFrom,
                            periodThroughExclusive = activeWindowThrough,
                        ),
                    ),
                ),
            ).page.branchReport!!.wholePeriodSummary!!
            assertTrue(activeWindow.wholePeriod && !activeWindow.truncated)
            assertEquals(activeWindowFrom, activeWindow.periodFromInclusive)
            assertEquals(activeWindowThrough, activeWindow.periodThroughExclusive)
            assertEquals(2, activeWindow.paidSaleCount)
            assertEquals(money(34_200), activeWindow.paidSalesTotal)
            assertEquals(1, activeWindow.cashSessionCount)

            val wholeSummaryReq = LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(wholeSummaryReq, LocalMasterRpcWorkflowProfile.REPORTS)))
            assertEquals(LocalMasterRpcAccessResult.ALLOWED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(wholeSummaryReq, LocalMasterRpcWorkflowProfile.LAN_BUSINESS)))
            for (narrow in listOf(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS, LocalMasterRpcWorkflowProfile.WAREHOUSES, LocalMasterRpcWorkflowProfile.KITCHEN)) {
                assertEquals(LocalMasterRpcAccessResult.DENIED, f.authorizeRpcBusinessAs(f.credentials, LocalMasterRpcBusinessAccess.Read(wholeSummaryReq, narrow)))
            }

            // 4. #181: Current-authority boundaries at the Master!
            val supCreds = f.supervisorCredentials()
            // Supervisor has BRANCH_REPORT/PERFORM -> CAN view summary, freshness, alerts, and VIEW report pages.
            assertEquals(2, LocalBranchSummaryCodec.decode(assertIs<ReadReply.Data>(f.readAs(supCreds, LocalBranchSummaryCodec.read())).payload).paidSaleCount)
            assertEquals(1, LocalBranchFreshnessCodec.decode(assertIs<ReadReply.Data>(f.readAs(supCreds, LocalBranchFreshnessCodec.read())).payload).openAlertCount)
            assertEquals(1, LocalOperationalAlertCodec.decodePage(assertIs<ReadReply.Data>(f.readAs(supCreds, LocalOperationalAlertCodec.read(LocalOperationalAlertQueryV1(openOnly = true)))).payload).alerts.size)

            // Supervisor does NOT have BRANCH_REPORT/EXPORT -> DENIED on EXPORT report read, EXPORT audit Begin, and EXPORT metadata read!
            val supDeniedExportRead = assertIs<ReadReply.Unavailable>(f.readAs(supCreds, LocalBranchReportReadCodec.request(exportQuery)))
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, supDeniedExportRead.reason)
            val supDeniedExportCmd = assertIs<MutationReply.Deferred>(
                f.executeAs(
                    supCreds,
                    LocalBranchReportExportCodecV1.command(
                        op(),
                        LocalBranchReportExportRequestV1.Begin(
                            id(), exportQuery, id(), LocalBranchReportExportDestinationV1.DESKTOP_LOCAL_FILE,
                        ),
                    ),
                ),
            )
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, supDeniedExportCmd.reason)
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(f.readAs(supCreds, LocalBranchReportExportCodecV1.read(exportId))).reason)

            // Revoke supervisor's session (logout) -> previously authorized VIEW reads are IMMEDIATELY DENIED at the Master!
            f.logoutAs(supCreds)
            assertIs<ReadReply.Unavailable>(f.readAs(supCreds, LocalBranchSummaryCodec.read()))
            assertIs<ReadReply.Unavailable>(f.readAs(supCreds, LocalBranchFreshnessCodec.read()))
            assertIs<ReadReply.Unavailable>(f.readAs(supCreds, LocalOperationalAlertCodec.read()))

            // 5. Cold restart verifies entire committed + rejected report/export/alert history qualifies OPERATIONAL!
            owner.close(); owner = null
            f.reopen()
            val coldSummary = LocalBranchSummaryCodec.decode(assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read())).payload)
            assertEquals(2, coldSummary.paidSaleCount)
            assertEquals(money(34_200), coldSummary.paidSalesTotal)
            val coldExport = assertIs<LocalBranchReportExportResultV1.Recorded>(
                LocalBranchReportExportCodecV1.decodeResult(assertIs<ReadReply.Data>(f.read(LocalBranchReportExportCodecV1.read(exportId))).payload),
            )
            assertEquals(LocalBranchReportExportStageV1.CLIENT_ATTESTED_PUBLISHED, coldExport.view.stage)
            val coldAlerts = LocalOperationalAlertCodec.decodePage(assertIs<ReadReply.Data>(f.read(LocalOperationalAlertCodec.read())).payload)
            assertEquals(1, coldAlerts.openCount)
            assertEquals(1, coldAlerts.unacknowledgedCount)
            assertEquals(LocalOperationalAlertStatusV1.RESOLVED, coldAlerts.alerts.single { it.alertId == alert1 }.status)
            assertEquals(LocalOperationalAlertStatusV1.OPEN, coldAlerts.alerts.single { it.alertId == alert2 }.status)
            val coldFreshness = LocalBranchFreshnessCodec.decode(assertIs<ReadReply.Data>(f.read(LocalBranchFreshnessCodec.read())).payload)
            assertEquals(LocalCentralFreshnessStateV1.HELD_UNTIL_OWNER_APPROVAL, coldFreshness.centralStorageState)
            assertEquals(LocalStandbyFreshnessStateV1.NOT_CONFIGURED, coldFreshness.standbyCopyState)
        } finally {
            owner?.close()
            f.close()
        }
    }

    @Test
    fun foodOnlyBranchWholePeriodSummaryIncludesFoodPaidSalesCollectionsAndPeriodBoundaries(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(
            stationId = station,
            extraOwnerActions = setOf(SecurityAction.BRANCH_REPORT),
        )
        var owner: BranchUiSession? = null
        try {
            f.install()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val fEach = id(); val ingredient = id(); val output = id()
            val fWarehouse = id(); val recipeId = id(); val choice = id()
            val fDrawer = id(); val fCash = id()

            suspend fun publishFood(p: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
                val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(p)).value
                val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
                return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    f.publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
            }
            suspend fun config(body: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(body))))

            for (s in listOf(ingredient, output)) {
                val isFood = s == output
                val def = LocalPublishedSkuV1(
                    company, id(), s, id(), Revision(1), Revision(1),
                    LocalNamesV1(if (isFood) "Synthetic restaurant plate" else "Synthetic kitchen ingredient", "طبق مطعم اختبار"),
                    if (isFood) "FOOD-REP-PLATE" else "FOOD-REP-ING", emptyList(), fEach, 0, LocalTrackingV1.QUANTITY,
                    if (isFood) LocalFulfillmentV1.MADE_TO_ORDER else LocalFulfillmentV1.RETAIL,
                    false, !isFood, isFood, true, emptyList(),
                    if (isFood) listOf(
                        LocalPriceV1(
                            id(), Revision(1), "DINE_IN", 0,
                            Quantity(fEach, 1, 0), effectiveFrom = at, unitPrice = UnitPrice.parse(Currency.EGP, "100"),
                            inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ) else emptyList(),
                    unitDefinitions = listOf(CatalogUnit(fEach, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
                val signed = publishFood(
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        def.publicationId, s, LocalConfigurationCodec.canonicalPublication(def),
                    ),
                ).readNativeCompanySku()
                config(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            val activity = LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.RESTAURANT))
            val signedActivity = publishFood(activity.toNativeCompanyActivityProposal()).readNativeCompanyActivityProfile()
            applied(
                f.execute(
                    LocalBranchActivityCodecV1.activateInitial(
                        op(),
                        LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                    ),
                ),
            )
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(fWarehouse, LocalNamesV1("Kitchen warehouse", "مخزن المطبخ"), true)))
            val basis = id(); val alloc = id()
            config(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, at, null,
                        listOf(LocalApprovedStockLineV1(alloc, ingredient, fWarehouse, Quantity(fEach, 10, 0), money(40_000), false)),
                    ),
                ),
            )
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.rep32.food")))
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0),
                            listOf(LocalStockItemVersion(ingredient, null)),
                            listOf(LocalGoodsReceiptLine(id(), alloc, id(), ingredient, fWarehouse, Quantity(fEach, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000))),
                            "synthetic.rep32.food",
                        ),
                    ),
                ),
            )
            val routeKey = id()
            val recipe = LocalPublishedFoodRecipeV1(
                company, id(), recipeId, Revision(1), output, Revision(1), Quantity(fEach, 1, 0), Quantity(fEach, 1, 0),
                listOf(
                    LocalFoodRecipeChoiceV1(
                        choice, LocalNamesV1("Regular plate", "طبق عادي"), emptyList(),
                        listOf(LocalFoodIngredientDefinitionV1(id(), ingredient, Revision(1), Quantity(fEach, 1, 0))),
                        listOf(routeKey), output,
                    ),
                ),
                true,
            )
            val signedRecipe = publishFood(
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.FOOD_RECIPE_V1,
                    recipe.publicationId, recipeId, LocalFoodConfigurationCodecV1.canonicalPublication(recipe),
                ),
            ).readNativeCompanyFoodRecipe()
            for (body in listOf(
                LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(station, LocalNamesV1("Grill", "الشواء"), FoodStationDeliveryMode.DISPLAY, true)),
                LocalFoodConfigurationRequestV1.InstallRecipe(signedRecipe),
                LocalFoodConfigurationRequestV1.Route(
                    null,
                    LocalFoodRecipeRouteV1(id(), recipeId, Revision(1), LocalSalesActivity.RESTAURANT, LocalSalesChannel.DINE_IN, fWarehouse, listOf(LocalFoodRouteTargetV1(routeKey, station)), true),
                ),
            )) {
                applied(f.execute(LocalFoodConfigurationCodecV1.command(op(), body)))
            }
            for (body in listOf(
                LocalCashRequestV1.ConfigureDrawer(fDrawer, "Restaurant drawer", Currency.EGP),
                LocalCashRequestV1.ConfigureCustodian(f.actor),
                LocalCashRequestV1.Open(fCash, fDrawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 23)), id(), money(50_000), LocalCashEvidenceV1(id(), at)),
            )) {
                applied(f.execute(MutationRequest(op(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(body))))
            }
            val menu = LocalFoodMenuCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload)
            val catalogRevision = checkNotNull(menu.catalogRevision)

            // Create and finalize ONE restaurant Food paid sale (ZERO retail sales in this branch!).
            val orderId = id(); val portionId = id(); val colId = id(); val saleId = id()
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtected(
                            LocalFoodDraftCreateV1(orderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, "T-1")),
                        ),
                    ),
                ),
            )
            val draftRev = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail!!.summary.revision
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                            LocalFoodRequestV1.Add(
                                orderId, draftRev, catalogRevision,
                                listOf(LocalFoodPortionSelectionV1(portionId, output, recipeId, Revision(1), choice, emptyList(), Quantity(fEach, 1, 0))),
                            ),
                        ),
                    ),
                ),
            )
            val afterAddRev = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail!!.summary.revision
            val ownCash = assertIs<LocalCashReadResultV1.OwnCash>(
                LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
            ).session!!
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Financial(
                            LocalFoodFinancialRequestV1.BeginCollection(orderId, afterAddRev, colId, fCash, ownCash.revision),
                        ),
                    ),
                ),
            )
            owner = f.uiOwner()
            val prep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(colId, subject = LocalPaymentSubject.FOOD))).value
            val payOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(prep)).value.operationId
            val lifetime = LocalRetailPhysicalLifetime()
            try {
                val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payOp, lifetime)).value
                val recOp = instruction.display.recordingOperationId
                assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                    instruction.capture(LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), now()), money(11_400), money(0))),
                )
                withTimeout(90_000L) {
                    while (true) {
                        val reply = owner.retailPhysical.recoverFood(recOp)
                        if (reply is LocalRetailPhysicalReply.Progress && reply.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) return@withTimeout
                        delay(100)
                    }
                }
                val appPrep = assertIs<LocalRetailPhysicalReply.Prepared>(owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL, LocalPaymentSubject.FOOD))).value
                val appOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(appPrep)).value.operationId
                assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(appOp)).value.state)
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(payOp))
                assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(appOp))
            } finally {
                lifetime.deny()
            }
            val covered = assertIs<LocalFoodFinancialReadResultV1.Collection>(
                LocalFoodFinancialReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodFinancialReadCodecV1.read(LocalFoodFinancialQueryV1.Collection(colId)))).payload),
            ).value
            applied(
                f.execute(
                    LocalFoodStockCodecV2.command(
                        op(),
                        LocalFoodStockRequestV2.Financial(
                            LocalFoodFinancialRequestV1.FinalizePaid(colId, covered.collectionDomainRevision, saleId),
                        ),
                    ),
                ),
            )
            val finalizedCol = assertIs<LocalFoodFinancialReadResultV1.Collection>(
                LocalFoodFinancialReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodFinancialReadCodecV1.read(LocalFoodFinancialQueryV1.Collection(colId)))).payload),
            ).value
            assertEquals(FoodCollectionStatus.FINALIZED_PAID.name, finalizedCol.status)

            // 1. Whole-period summary via production gateway MUST count the Food paid sale & collection (never 0!).
            val whole = assertIs<LocalReadResult.Available>(
                owner.workflows.read(
                    LocalWorkflowQuery(
                        LocalWorkflow.REPORTS,
                        branchReport = LocalBranchReportQuery(LocalBranchReportSection.WHOLE_PERIOD_SUMMARY),
                    ),
                ),
            ).page.branchReport!!.wholePeriodSummary!!
            assertTrue(whole.wholePeriod && !whole.truncated && whole.costAndMarginRedacted)
            assertEquals(1, whole.paidSaleCount)
            assertEquals(money(11_400), whole.paidSalesTotal)
            assertEquals(money(10_000), whole.paidSalesItemNet)
            assertEquals(money(1_400), whole.paidSalesItemTax)
            assertEquals(1, whole.collectionCount)
            assertEquals(money(11_400), whole.collectionsLockedPayable)
            assertEquals(money(11_400), whole.collectionsActualCollected)
            assertEquals(money(0), whole.collectionsRemainingPayable)

            // 2. Exact half-open UTC [from, through) boundary check against authoritative Food finalizedAt timestamp.
            val foodReportPage = assertIs<LocalBranchReportResultV1.Page>(
                LocalBranchReportReadCodec.decode(
                    assertIs<ReadReply.Data>(
                        f.read(LocalBranchReportReadCodec.request(LocalBranchReportQueryV1(LocalBranchReportSectionV1.FOOD_PAID_SALES))),
                    ).payload,
                ),
            )
            val finalizedAt = checkNotNull(foodReportPage.rows.single().finalizedAt)
            val beforeSale = UtcInstant(finalizedAt.value - 1_000.milliseconds)
            val afterSale = UtcInstant(finalizedAt.value + 1_000.milliseconds)
            val farAfter = UtcInstant(finalizedAt.value + 10_000.milliseconds)

            val excludedBefore = assertIs<LocalReadResult.Available>(
                owner.workflows.read(
                    LocalWorkflowQuery(
                        LocalWorkflow.REPORTS,
                        branchReport = LocalBranchReportQuery(LocalBranchReportSection.WHOLE_PERIOD_SUMMARY, periodFromInclusive = beforeSale, periodThroughExclusive = finalizedAt),
                    ),
                ),
            ).page.branchReport!!.wholePeriodSummary!!
            assertEquals(0, excludedBefore.paidSaleCount)
            assertEquals(money(0), excludedBefore.paidSalesTotal)

            val includedExact = assertIs<LocalReadResult.Available>(
                owner.workflows.read(
                    LocalWorkflowQuery(
                        LocalWorkflow.REPORTS,
                        branchReport = LocalBranchReportQuery(LocalBranchReportSection.WHOLE_PERIOD_SUMMARY, periodFromInclusive = finalizedAt, periodThroughExclusive = afterSale),
                    ),
                ),
            ).page.branchReport!!.wholePeriodSummary!!
            assertEquals(1, includedExact.paidSaleCount)
            assertEquals(money(11_400), includedExact.paidSalesTotal)

            val excludedAfter = assertIs<LocalReadResult.Available>(
                owner.workflows.read(
                    LocalWorkflowQuery(
                        LocalWorkflow.REPORTS,
                        branchReport = LocalBranchReportQuery(LocalBranchReportSection.WHOLE_PERIOD_SUMMARY, periodFromInclusive = afterSale, periodThroughExclusive = farAfter),
                    ),
                ),
            ).page.branchReport!!.wholePeriodSummary!!
            assertEquals(0, excludedAfter.paidSaleCount)
            assertEquals(money(0), excludedAfter.paidSalesTotal)

            // 3. Cold reopen preserves the Food whole-period summary identically.
            owner.close(); owner = null
            f.reopen()
            val coldFoodSummary = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true)))).payload,
            )
            assertEquals(1, coldFoodSummary.paidSaleCount)
            assertEquals(money(11_400), coldFoodSummary.paidSalesTotal)
            assertEquals(1, coldFoodSummary.collectionCount)
        } finally {
            owner?.close()
            f.close()
        }
    }

    private class StartedPaymentAttempt(
        val payOp: OperationId,
        val instruction: LocalRetailPhysicalInstruction,
        val lifetime: LocalRetailPhysicalLifetime,
        val subject: LocalPaymentSubject,
    )

    private suspend fun startPaymentAttempt(
        owner: BranchUiSession,
        collectionId: DomainId,
        amount: Money,
        subject: LocalPaymentSubject = LocalPaymentSubject.RETAIL,
    ): StartedPaymentAttempt {
        val prep = assertIs<LocalRetailPhysicalReply.Prepared>(
            owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(collectionId, amount = amount, subject = subject)),
        ).value
        val payOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(prep)).value.operationId
        val lifetime = LocalRetailPhysicalLifetime()
        return try {
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(owner.retailPhysical.start(payOp, lifetime)).value
            StartedPaymentAttempt(payOp, instruction, lifetime, subject)
        } catch (t: Throwable) {
            lifetime.deny()
            throw t
        }
    }

    private suspend fun completePaymentAttempt(
        owner: BranchUiSession,
        started: StartedPaymentAttempt,
        observation: LocalRetailObservation,
        expectedState: LocalRetailDurableState,
    ) {
        try {
            val recOp = started.instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(started.instruction.capture(observation))
            withTimeout(90_000L) {
                while (true) {
                    val reply = if (started.subject == LocalPaymentSubject.FOOD) owner.retailPhysical.recoverFood(recOp)
                    else owner.retailPhysical.recover(recOp)
                    if (reply is LocalRetailPhysicalReply.Progress && reply.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) return@withTimeout
                    delay(100)
                }
            }
            val appPrep = assertIs<LocalRetailPhysicalReply.Prepared>(
                owner.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL, started.subject)),
            ).value
            val appOp = assertIs<LocalRetailPhysicalReply.Staged>(owner.retailPhysical.stage(appPrep)).value.operationId
            assertEquals(expectedState, assertIs<LocalRetailPhysicalReply.Progress>(owner.retailPhysical.continueSql(appOp)).value.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(started.payOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(owner.workflows.acknowledgeRecorded(appOp))
        } finally {
            started.lifetime.deny()
        }
    }

    private suspend fun recordPaymentAttempt(
        owner: BranchUiSession,
        collectionId: DomainId,
        amount: Money,
        observation: LocalRetailObservation,
        expectedState: LocalRetailDurableState,
        subject: LocalPaymentSubject = LocalPaymentSubject.RETAIL,
    ) {
        val started = startPaymentAttempt(owner, collectionId, amount, subject)
        completePaymentAttempt(owner, started, observation, expectedState)
    }

    private suspend fun readPeriodSummary(
        owner: BranchUiSession,
        from: UtcInstant? = null,
        through: UtcInstant? = null,
    ): LocalBranchWholePeriodSummary =
        assertIs<LocalReadResult.Available>(
            owner.workflows.read(
                LocalWorkflowQuery(
                    LocalWorkflow.REPORTS,
                    branchReport = LocalBranchReportQuery(
                        LocalBranchReportSection.WHOLE_PERIOD_SUMMARY,
                        periodFromInclusive = from,
                        periodThroughExclusive = through,
                    ),
                ),
            ),
        ).page.branchReport!!.wholePeriodSummary!!

    @Test
    fun retailSplitDayCollectionNotPaidAndOvernightSafeDropAttributeToExactPeriods(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.BRANCH_REPORT, SecurityAction.CASH_TRANSFER),
        )
        var owner: BranchUiSession? = null
        var pendingPaidAttempt: StartedPaymentAttempt? = null
        var pendingNotPaidAttempt: StartedPaymentAttempt? = null
        try {
            f.install()
            val baseNow = now()
            val monStart = UtcInstant(baseNow.value - 4.hours)
            val monOpenAt = UtcInstant(baseNow.value - 2.hours)
            val monPay1At = UtcInstant(baseNow.value - 20.seconds)
            val monPay2At = UtcInstant(baseNow.value - 10.seconds)

            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.rep32.split")))
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val publication = LocalPublishedSkuV1(
                company, id(), sku, id(), Revision(1), Revision(1),
                LocalNamesV1("Synthetic split item", "صنف تقسيم اختبار"), "REP-SPLIT-ITEM", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = monOpenAt,
                        unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            )
            val signed = publish(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publication.publicationId, sku, LocalConfigurationCodec.canonicalPublication(publication),
                ),
            ).readNativeCompanySku()
            suspend fun configure(request: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))
            configure(LocalConfigurationRequestV1.InstallCompanySku(signed))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouse, LocalNamesV1("Main warehouse", "المخزن الرئيسي"), true)))
            configure(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouse, true)))
            val basis = id(); val alloc = id()
            configure(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, monOpenAt, null,
                        listOf(LocalApprovedStockLineV1(alloc, sku, warehouse, Quantity(each, 10, 0), money(40_000), false)),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0), listOf(LocalStockItemVersion(sku, null)),
                            listOf(LocalGoodsReceiptLine(id(), alloc, id(), sku, warehouse, Quantity(each, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000))),
                            "synthetic.rep32.split.opening",
                        ),
                    ),
                ),
            )
            suspend fun cashCmd(request: LocalCashRequestV1) = applied(f.execute(LocalSalesCommands.cash(op(), request)))
            val safeCustodian = id()
            val safeId = id()
            cashCmd(LocalCashRequestV1.ConfigureDrawer(drawer, "Overnight drawer", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(safeCustodian))
            cashCmd(LocalCashRequestV1.ConfigureSafe(safeId, safeCustodian, "Branch safe", Currency.EGP))
            cashCmd(
                LocalCashRequestV1.Open(
                    cash, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 19)), id(),
                    money(100_000), LocalCashEvidenceV1(id(), monOpenAt),
                ),
            )
            owner = f.uiOwner()

            suspend fun beginRetailCollection(): DomainId {
                val orderId = id(); val colId = id()
                applied(
                    f.execute(
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.CreateOrder(
                                orderId,
                                LocalOrderSelectionV1(
                                    LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, Currency.EGP, Revision(0),
                                    listOf(LocalOrderLineV1(id(), id(), sku, Quantity(each, 1, 0))),
                                ),
                            ),
                        ),
                    ),
                )
                applied(
                    f.execute(
                        LocalCollectionStockCodecV2.command(
                            op(),
                            LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, currentCash(f).revision, colId, id()),
                        ),
                    ),
                )
                return colId
            }

            // Period 1:
            // - Check 1 (11_400): paid 4_000 in Period 1.
            val col1 = beginRetailCollection()
            recordPaymentAttempt(
                owner, col1, money(4_000),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), monPay1At), money(4_000), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
            )

            // - Check 2 (11_400): paid 3_000 in Period 1.
            val col2 = beginRetailCollection()
            recordPaymentAttempt(
                owner, col2, money(3_000),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), monPay2At), money(3_000), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
            )

            // - Check 3 (11_400): begun in Period 1 with ZERO attempts in Period 1 (first paid in Period 2 — must stay in Period 1!).
            val col3 = beginRetailCollection()

            // - Check 4 (11_400): begun AND fully paid in Period 1, but finalized in Period 2!
            //   Collection & payment belong to Period 1; finalized sale count/payable/net/tax belong to Period 2.
            val col4 = beginRetailCollection()
            recordPaymentAttempt(
                owner, col4, money(11_400),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), UtcInstant(monPay2At.value + 1.seconds)), money(11_400), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
            )

            // - Start Check 1's second attempt (7_400) in Period 1 (stays unresolved across Period 1 cut, settled PAID in Period 2!).
            pendingPaidAttempt = startPaymentAttempt(owner, col1, money(7_400))

            // Close Period 1 boundary strictly after all Period 1 commits, snapshot Period 1 BEFORE Period 2 transactions.
            val tueStart = UtcInstant(now().value + 500.milliseconds)

            val monBeforePeriod2 = readPeriodSummary(owner, monStart, tueStart)
            assertTrue(monBeforePeriod2.wholePeriod && !monBeforePeriod2.truncated)
            assertEquals(0, monBeforePeriod2.paidSaleCount)
            assertEquals(money(0), monBeforePeriod2.paidSalesTotal)
            assertEquals(4, monBeforePeriod2.collectionCount)
            assertEquals(money(45_600), monBeforePeriod2.collectionsLockedPayable)
            assertEquals(money(18_400), monBeforePeriod2.collectionsActualCollected)
            assertEquals(money(27_200), monBeforePeriod2.collectionsRemainingPayable)
            assertEquals(1, monBeforePeriod2.unresolvedCollectionAttempts)
            assertEquals(1, monBeforePeriod2.cashSessionCount)
            assertEquals(1, monBeforePeriod2.openCashSessionCount)
            assertEquals(money(118_400), monBeforePeriod2.totalExpectedCash)
            assertEquals(money(0), monBeforePeriod2.totalSafeDrops)

            // Wait past Period 1 boundary so Period 2 commands commit strictly in Period 2.
            delay(700L)

            // Period 2 settlements, cross-midnight Finalize of Check 4, safe drop, and a new unresolved attempt (settled NOT_PAID in Period 3):
            val tuePay1At = now()
            completePaymentAttempt(
                owner, pendingPaidAttempt,
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), tuePay1At), money(7_400), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
            )
            pendingPaidAttempt = null
            val col4Cur = collection(f, col4)
            val col4Res = assertIs<LocalCollectionReadResultV1.NormalizedReservation>(
                LocalCollectionReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCollectionReadCodec.request(LocalCollectionQueryV1.StockCut(col4)))).payload),
            )
            val sale4Id = id()
            applied(
                f.execute(
                    LocalCollectionStockCodecV2.command(
                        op(),
                        LocalCollectionStockRequestV2.Finalize(
                            col4Cur.orderId, col4Cur.orderRevision, col4, col4Cur.collectionRevision, col4Res.revision, sale4Id, id(),
                        ),
                    ),
                ),
            )
            delay(50L)
            val tuePay3At = now()
            recordPaymentAttempt(
                owner, col3, money(11_400),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), tuePay3At), money(11_400), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
            )
            delay(50L)
            val tueDropAt = now()
            val transferId = id()
            cashCmd(
                LocalCashRequestV1.DropToSafe(
                    cash, currentCash(f).revision, transferId, safeId, Revision(0),
                    money(20_000), LocalCashEvidenceV1(id(), tueDropAt),
                ),
            )
            pendingNotPaidAttempt = startPaymentAttempt(owner, col2, money(8_400))

            // Close Period 2 boundary strictly after all Period 2 commits, snapshot Period 2 BEFORE Period 3 NotPaid settlement.
            val wedStart = UtcInstant(now().value + 500.milliseconds)
            val tueBeforePeriod3 = readPeriodSummary(owner, tueStart, wedStart)
            assertTrue(tueBeforePeriod3.wholePeriod && !tueBeforePeriod3.truncated)
            assertEquals(1, tueBeforePeriod3.paidSaleCount)
            assertEquals(money(11_400), tueBeforePeriod3.paidSalesTotal)
            assertEquals(money(10_000), tueBeforePeriod3.paidSalesItemNet)
            assertEquals(money(1_400), tueBeforePeriod3.paidSalesItemTax)
            assertEquals(0, tueBeforePeriod3.collectionCount)
            assertEquals(money(0), tueBeforePeriod3.collectionsLockedPayable)
            assertEquals(money(18_800), tueBeforePeriod3.collectionsActualCollected)
            assertEquals(money(8_400), tueBeforePeriod3.collectionsRemainingPayable)
            assertEquals(1, tueBeforePeriod3.unresolvedCollectionAttempts)
            assertEquals(money(117_200), tueBeforePeriod3.totalExpectedCash)
            assertEquals(money(20_000), tueBeforePeriod3.totalSafeDrops)

            // Wait past Period 2 boundary and settle Check 2's attempt as NOT_PAID in Period 3.
            delay(700L)
            val wedNotPaidAt = now()
            completePaymentAttempt(
                owner, pendingNotPaidAttempt,
                LocalRetailObservation.NotPaid(LocalRetailEvidence(id(), wedNotPaidAt), "customer declined second tender"),
                LocalRetailDurableState.OBSERVATION_APPLIED_NO_MONEY,
            )
            pendingNotPaidAttempt = null
            val thuStart = UtcInstant(now().value + 500.milliseconds)

            // Period 1 AFTER Period 2 Finalize, settlements & safe drop MUST remain 100% invariant!
            val mon = readPeriodSummary(owner, monStart, tueStart)
            assertTrue(mon.wholePeriod && !mon.truncated)
            assertEquals(0, mon.paidSaleCount)
            assertEquals(money(0), mon.paidSalesTotal)
            assertEquals(money(0), mon.paidSalesItemNet)
            assertEquals(money(0), mon.paidSalesItemTax)
            assertEquals(4, mon.collectionCount)
            assertEquals(money(45_600), mon.collectionsLockedPayable)
            assertEquals(money(18_400), mon.collectionsActualCollected)
            assertEquals(money(27_200), mon.collectionsRemainingPayable)
            assertEquals(1, mon.unresolvedCollectionAttempts)
            assertEquals(1, mon.cashSessionCount)
            assertEquals(1, mon.openCashSessionCount)
            assertEquals(money(118_400), mon.totalExpectedCash)
            assertEquals(money(0), mon.totalSafeDrops)
            assertEquals(0, mon.safeTransferCount)
            assertEquals(0, mon.pendingSafeTransferCount)
            assertEquals(money(0), mon.totalSafeTransferAmount)

            // Period 2 [Tue, Wed) AFTER Period 3 NotPaid settlement MUST remain 100% invariant and include Check 4's finalized sale!
            val tue = readPeriodSummary(owner, tueStart, wedStart)
            assertTrue(tue.wholePeriod && !tue.truncated)
            assertEquals(1, tue.paidSaleCount)
            assertEquals(money(11_400), tue.paidSalesTotal)
            assertEquals(money(10_000), tue.paidSalesItemNet)
            assertEquals(money(1_400), tue.paidSalesItemTax)
            assertEquals(0, tue.collectionCount)
            assertEquals(money(0), tue.collectionsLockedPayable)
            assertEquals(money(18_800), tue.collectionsActualCollected)
            assertEquals(money(8_400), tue.collectionsRemainingPayable)
            assertEquals(1, tue.unresolvedCollectionAttempts)
            assertEquals(0, tue.cashSessionCount)
            assertEquals(1, tue.openCashSessionCount)
            assertEquals(money(117_200), tue.totalExpectedCash)
            assertEquals(money(20_000), tue.totalSafeDrops)
            assertEquals(1, tue.safeTransferCount)
            assertEquals(1, tue.pendingSafeTransferCount)
            assertEquals(money(20_000), tue.totalSafeTransferAmount)

            // Period 3 [Wed, Thu): Check 2's attempt resolved as NotPaid -> unresolved = 0, cash stays 117_200.
            val wed = readPeriodSummary(owner, wedStart, thuStart)
            assertTrue(wed.wholePeriod && !wed.truncated)
            assertEquals(0, wed.paidSaleCount)
            assertEquals(0, wed.collectionCount)
            assertEquals(money(0), wed.collectionsActualCollected)
            assertEquals(money(8_400), wed.collectionsRemainingPayable)
            assertEquals(0, wed.unresolvedCollectionAttempts)
            assertEquals(money(117_200), wed.totalExpectedCash)
            assertEquals(money(0), wed.totalSafeDrops)

            // Exact sub-day boundaries around Tuesday's payment and safe drop.
            val beforeDrop = readPeriodSummary(owner, tuePay1At, tueDropAt)
            assertEquals(money(18_800), beforeDrop.collectionsActualCollected)
            assertEquals(money(137_200), beforeDrop.totalExpectedCash)
            assertEquals(money(0), beforeDrop.totalSafeDrops)
            assertEquals(0, beforeDrop.safeTransferCount)
            val fromDrop = readPeriodSummary(owner, tueDropAt, wedStart)
            assertEquals(money(0), fromDrop.collectionsActualCollected)
            assertEquals(money(117_200), fromDrop.totalExpectedCash)
            assertEquals(money(20_000), fromDrop.totalSafeDrops)
            assertEquals(1, fromDrop.safeTransferCount)

            // Full period reconciles to exact sum across periods.
            val full = readPeriodSummary(owner)
            assertEquals(1, full.paidSaleCount)
            assertEquals(money(11_400), full.paidSalesTotal)
            assertEquals(4, full.collectionCount)
            assertEquals(money(45_600), full.collectionsLockedPayable)
            assertEquals(money(37_200), full.collectionsActualCollected)
            assertEquals(money(8_400), full.collectionsRemainingPayable)
            assertEquals(0, full.unresolvedCollectionAttempts)
            assertEquals(money(117_200), full.totalExpectedCash)
            assertEquals(money(20_000), full.totalSafeDrops)
            assertEquals(1, full.safeTransferCount)

            // Cold reopen preserves Period 1, Period 2, Period 3, and point-in-time figures identically.
            owner.close(); owner = null
            f.reopen()
            val coldMon = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = monStart, periodThroughExclusive = tueStart)))).payload,
            )
            val coldTue = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = tueStart, periodThroughExclusive = wedStart)))).payload,
            )
            val coldWed = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = wedStart, periodThroughExclusive = thuStart)))).payload,
            )
            assertEquals(0, coldMon.paidSaleCount)
            assertEquals(money(0), coldMon.paidSalesTotal)
            assertEquals(4, coldMon.collectionCount)
            assertEquals(money(45_600), coldMon.collectionsLockedPayable)
            assertEquals(money(18_400), coldMon.collectionsActualCollected)
            assertEquals(money(27_200), coldMon.collectionsRemainingPayable)
            assertEquals(1, coldMon.unresolvedCollectionAttempts)
            assertEquals(money(118_400), coldMon.totalExpectedCash)
            assertEquals(money(0), coldMon.totalSafeDrops)
            assertEquals(1, coldTue.paidSaleCount)
            assertEquals(money(11_400), coldTue.paidSalesTotal)
            assertEquals(money(10_000), coldTue.paidSalesItemNet)
            assertEquals(money(1_400), coldTue.paidSalesItemTax)
            assertEquals(0, coldTue.collectionCount)
            assertEquals(money(18_800), coldTue.collectionsActualCollected)
            assertEquals(money(8_400), coldTue.collectionsRemainingPayable)
            assertEquals(1, coldTue.unresolvedCollectionAttempts)
            assertEquals(money(117_200), coldTue.totalExpectedCash)
            assertEquals(money(20_000), coldTue.totalSafeDrops)
            assertEquals(0, coldWed.paidSaleCount)
            assertEquals(0, coldWed.unresolvedCollectionAttempts)
            assertEquals(money(117_200), coldWed.totalExpectedCash)
        } finally {
            pendingPaidAttempt?.lifetime?.deny()
            pendingNotPaidAttempt?.lifetime?.deny()
            owner?.close()
            f.close()
        }
    }

    @Test
    fun foodSplitDayCollectionNotPaidAndOvernightSafeDropAttributeToExactPeriods(): Unit = runBlocking {
        val station = id()
        val f = FoodRefundResolverNativeFixture(
            stationId = station,
            extraOwnerActions = setOf(SecurityAction.BRANCH_REPORT, SecurityAction.CASH_TRANSFER),
        )
        var owner: BranchUiSession? = null
        var pendingPaidAttempt: StartedPaymentAttempt? = null
        var pendingNotPaidAttempt: StartedPaymentAttempt? = null
        try {
            f.install()
            val baseNow = now()
            val monStart = UtcInstant(baseNow.value - 4.hours)
            val monOpenAt = UtcInstant(baseNow.value - 2.hours)
            val monPay1At = UtcInstant(baseNow.value - 20.seconds)
            val monPay2At = UtcInstant(baseNow.value - 10.seconds)

            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)
            val fEach = id(); val ingredient = id(); val output = id()
            val fWarehouse = id(); val recipeId = id(); val choice = id()
            val fDrawer = id(); val fCash = id(); val safeCustodian = id(); val safeId = id()

            suspend fun publishFood(p: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
                val action = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(p)).value
                val review = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(action.originalActionId)).value
                return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    f.publications.approve(review, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
            }
            suspend fun config(body: LocalConfigurationRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(body))))

            for (s in listOf(ingredient, output)) {
                val isFood = s == output
                val def = LocalPublishedSkuV1(
                    company, id(), s, id(), Revision(1), Revision(1),
                    LocalNamesV1(if (isFood) "Synthetic split plate" else "Synthetic split ingredient", "طبق تقسيم اختبار"),
                    if (isFood) "FOOD-SPLIT-PLATE" else "FOOD-SPLIT-ING", emptyList(), fEach, 0, LocalTrackingV1.QUANTITY,
                    if (isFood) LocalFulfillmentV1.MADE_TO_ORDER else LocalFulfillmentV1.RETAIL,
                    false, !isFood, isFood, true, emptyList(),
                    if (isFood) listOf(
                        LocalPriceV1(
                            id(), Revision(1), "DINE_IN", 0,
                            Quantity(fEach, 1, 0), effectiveFrom = monOpenAt, unitPrice = UnitPrice.parse(Currency.EGP, "100"),
                            inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                        ),
                    ) else emptyList(),
                    unitDefinitions = listOf(CatalogUnit(fEach, Code.exact("EA"), UnitDimension.COUNT, 0)),
                )
                val signed = publishFood(
                    CompanyBusinessPublicationProposal(
                        company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        def.publicationId, s, LocalConfigurationCodec.canonicalPublication(def),
                    ),
                ).readNativeCompanySku()
                config(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            val activity = LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), setOf(LocalSalesActivity.RESTAURANT))
            val signedActivity = publishFood(activity.toNativeCompanyActivityProposal()).readNativeCompanyActivityProfile()
            applied(
                f.execute(
                    LocalBranchActivityCodecV1.activateInitial(
                        op(),
                        LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)),
                    ),
                ),
            )
            config(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(fWarehouse, LocalNamesV1("Kitchen warehouse", "مخزن المطبخ"), true)))
            val basis = id(); val alloc = id()
            config(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, monOpenAt, null,
                        listOf(LocalApprovedStockLineV1(alloc, ingredient, fWarehouse, Quantity(fEach, 10, 0), money(40_000), false)),
                    ),
                ),
            )
            applied(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.rep32.food.split")))
            applied(
                f.execute(
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0),
                            listOf(LocalStockItemVersion(ingredient, null)),
                            listOf(LocalGoodsReceiptLine(id(), alloc, id(), ingredient, fWarehouse, Quantity(fEach, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, money(40_000))),
                            "synthetic.rep32.food.split",
                        ),
                    ),
                ),
            )
            val routeKey = id()
            val recipe = LocalPublishedFoodRecipeV1(
                company, id(), recipeId, Revision(1), output, Revision(1), Quantity(fEach, 1, 0), Quantity(fEach, 1, 0),
                listOf(
                    LocalFoodRecipeChoiceV1(
                        choice, LocalNamesV1("Regular plate", "طبق عادي"), emptyList(),
                        listOf(LocalFoodIngredientDefinitionV1(id(), ingredient, Revision(1), Quantity(fEach, 1, 0))),
                        listOf(routeKey), output,
                    ),
                ),
                true,
            )
            val signedRecipe = publishFood(
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.FOOD_RECIPE_V1,
                    recipe.publicationId, recipeId, LocalFoodConfigurationCodecV1.canonicalPublication(recipe),
                ),
            ).readNativeCompanyFoodRecipe()
            for (body in listOf(
                LocalFoodConfigurationRequestV1.Station(null, LocalFoodStationDefinitionV1(station, LocalNamesV1("Grill", "الشواء"), FoodStationDeliveryMode.DISPLAY, true)),
                LocalFoodConfigurationRequestV1.InstallRecipe(signedRecipe),
                LocalFoodConfigurationRequestV1.Route(
                    null,
                    LocalFoodRecipeRouteV1(id(), recipeId, Revision(1), LocalSalesActivity.RESTAURANT, LocalSalesChannel.DINE_IN, fWarehouse, listOf(LocalFoodRouteTargetV1(routeKey, station)), true),
                ),
            )) {
                applied(f.execute(LocalFoodConfigurationCodecV1.command(op(), body)))
            }
            suspend fun cashCmd(body: LocalCashRequestV1) =
                applied(f.execute(MutationRequest(op(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(body))))
            cashCmd(LocalCashRequestV1.ConfigureDrawer(fDrawer, "Overnight food drawer", Currency.EGP))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(f.actor))
            cashCmd(LocalCashRequestV1.ConfigureCustodian(safeCustodian))
            cashCmd(LocalCashRequestV1.ConfigureSafe(safeId, safeCustodian, "Food branch safe", Currency.EGP))
            cashCmd(LocalCashRequestV1.Open(fCash, fDrawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 10, 19)), id(), money(50_000), LocalCashEvidenceV1(id(), monOpenAt)))

            val menu = LocalFoodMenuCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodMenuCodecV1.read(LocalFoodMenuQueryV1(recipeId)))).payload)
            val catalogRevision = checkNotNull(menu.catalogRevision)

            suspend fun ownCashSession(): LocalCashSessionViewV1 =
                assertIs<LocalCashReadResultV1.OwnCash>(
                    LocalCashReadCodec.decode(assertIs<ReadReply.Data>(f.read(LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload),
                ).session!!

            suspend fun beginFoodCollection(tableLabel: String): DomainId {
                val orderId = id(); val portionId = id(); val colId = id()
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtected(
                                LocalFoodDraftCreateV1(orderId, LocalSalesActivity.RESTAURANT, LocalFoodServiceV1(LocalSalesChannel.DINE_IN, tableLabel)),
                            ),
                        ),
                    ),
                )
                val draftRev = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail!!.summary.revision
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.ActivityProtectedQuotedAdd(
                                LocalFoodRequestV1.Add(
                                    orderId, draftRev, catalogRevision,
                                    listOf(LocalFoodPortionSelectionV1(portionId, output, recipeId, Revision(1), choice, emptyList(), Quantity(fEach, 1, 0))),
                                ),
                            ),
                        ),
                    ),
                )
                val afterAddRev = LocalFoodReadCodecV1.result(assertIs<ReadReply.Data>(f.read(LocalFoodReadCodecV1.read(LocalFoodQueryV1.Order(orderId)))).payload).detail!!.summary.revision
                applied(
                    f.execute(
                        LocalFoodStockCodecV2.command(
                            op(),
                            LocalFoodStockRequestV2.Financial(
                                LocalFoodFinancialRequestV1.BeginCollection(orderId, afterAddRev, colId, fCash, ownCashSession().revision),
                            ),
                        ),
                    ),
                )
                return colId
            }

            owner = f.uiOwner()

            // Period 1:
            // - Food check 1 (11_400): paid 4_000 in Period 1.
            val col1 = beginFoodCollection("T-1")
            recordPaymentAttempt(
                owner, col1, money(4_000),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), monPay1At), money(4_000), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
                subject = LocalPaymentSubject.FOOD,
            )

            // - Food check 2 (11_400): paid 3_000 in Period 1.
            val col2 = beginFoodCollection("T-2")
            recordPaymentAttempt(
                owner, col2, money(3_000),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), monPay2At), money(3_000), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
                subject = LocalPaymentSubject.FOOD,
            )

            // - Food check 3 (11_400): begun in Period 1 with ZERO attempts in Period 1 -> first paid in Period 2 (must stay in Period 1!).
            val col3 = beginFoodCollection("T-3")

            // - Start Food check 1's second attempt (7_400) in Period 1 -> stays unresolved across Period 1 cut, settled PAID in Period 2.
            pendingPaidAttempt = startPaymentAttempt(owner, col1, money(7_400), subject = LocalPaymentSubject.FOOD)

            val tueStart = UtcInstant(now().value + 500.milliseconds)

            // Snapshot Period 1 BEFORE Period 2 settlements & safe drop.
            val monBeforePeriod2 = readPeriodSummary(owner, monStart, tueStart)
            assertTrue(monBeforePeriod2.wholePeriod && !monBeforePeriod2.truncated)
            assertEquals(3, monBeforePeriod2.collectionCount)
            assertEquals(money(34_200), monBeforePeriod2.collectionsLockedPayable)
            assertEquals(money(7_000), monBeforePeriod2.collectionsActualCollected)
            assertEquals(money(27_200), monBeforePeriod2.collectionsRemainingPayable)
            assertEquals(1, monBeforePeriod2.unresolvedCollectionAttempts)
            assertEquals(money(57_000), monBeforePeriod2.totalExpectedCash)
            assertEquals(money(0), monBeforePeriod2.totalSafeDrops)

            delay(700L)

            // Period 2 settlements, safe drop, and a new unresolved attempt (settled NOT_PAID in Period 3):
            val tuePay1At = now()
            completePaymentAttempt(
                owner, pendingPaidAttempt,
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), tuePay1At), money(7_400), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
            )
            pendingPaidAttempt = null
            delay(50L)
            val tuePay3At = now()
            recordPaymentAttempt(
                owner, col3, money(11_400),
                LocalRetailObservation.CashReceived(LocalRetailEvidence(id(), tuePay3At), money(11_400), money(0)),
                LocalRetailDurableState.FINANCIALLY_APPLIED,
                subject = LocalPaymentSubject.FOOD,
            )
            delay(50L)
            val tueDropAt = now()
            cashCmd(
                LocalCashRequestV1.DropToSafe(
                    fCash, ownCashSession().revision, id(), safeId, Revision(0),
                    money(15_000), LocalCashEvidenceV1(id(), tueDropAt),
                ),
            )
            pendingNotPaidAttempt = startPaymentAttempt(owner, col2, money(8_400), subject = LocalPaymentSubject.FOOD)

            // Close Period 2 boundary strictly after Period 2 commits, snapshot Period 2 BEFORE Period 3 NotPaid settlement.
            val wedStart = UtcInstant(now().value + 500.milliseconds)
            val tueBeforePeriod3 = readPeriodSummary(owner, tueStart, wedStart)
            assertTrue(tueBeforePeriod3.wholePeriod && !tueBeforePeriod3.truncated)
            assertEquals(0, tueBeforePeriod3.collectionCount)
            assertEquals(money(0), tueBeforePeriod3.collectionsLockedPayable)
            assertEquals(money(18_800), tueBeforePeriod3.collectionsActualCollected)
            assertEquals(money(8_400), tueBeforePeriod3.collectionsRemainingPayable)
            assertEquals(1, tueBeforePeriod3.unresolvedCollectionAttempts)
            assertEquals(money(60_800), tueBeforePeriod3.totalExpectedCash)
            assertEquals(money(15_000), tueBeforePeriod3.totalSafeDrops)

            // Wait past Period 2 boundary and settle Food check 2's attempt as NOT_PAID in Period 3.
            delay(700L)
            val wedNotPaidAt = now()
            completePaymentAttempt(
                owner, pendingNotPaidAttempt,
                LocalRetailObservation.NotPaid(LocalRetailEvidence(id(), wedNotPaidAt), "guest cancelled second tender"),
                LocalRetailDurableState.OBSERVATION_APPLIED_NO_MONEY,
            )
            pendingNotPaidAttempt = null
            val thuStart = UtcInstant(now().value + 500.milliseconds)

            // Period 1 AFTER Period 2 & Period 3 settlements & safe drop MUST remain 100% invariant!
            val mon = readPeriodSummary(owner, monStart, tueStart)
            assertTrue(mon.wholePeriod && !mon.truncated)
            assertEquals(3, mon.collectionCount)
            assertEquals(money(34_200), mon.collectionsLockedPayable)
            assertEquals(money(7_000), mon.collectionsActualCollected)
            assertEquals(money(27_200), mon.collectionsRemainingPayable)
            assertEquals(1, mon.unresolvedCollectionAttempts)
            assertEquals(1, mon.cashSessionCount)
            assertEquals(1, mon.openCashSessionCount)
            assertEquals(money(57_000), mon.totalExpectedCash)
            assertEquals(money(0), mon.totalSafeDrops)
            assertEquals(0, mon.safeTransferCount)
            assertEquals(money(0), mon.totalSafeTransferAmount)

            // Period 2 [Tue, Wed) AFTER Period 3 NotPaid settlement MUST remain 100% invariant!
            val tue = readPeriodSummary(owner, tueStart, wedStart)
            assertTrue(tue.wholePeriod && !tue.truncated)
            assertEquals(0, tue.collectionCount)
            assertEquals(money(0), tue.collectionsLockedPayable)
            assertEquals(money(18_800), tue.collectionsActualCollected)
            assertEquals(money(8_400), tue.collectionsRemainingPayable)
            assertEquals(1, tue.unresolvedCollectionAttempts)
            assertEquals(0, tue.cashSessionCount)
            assertEquals(1, tue.openCashSessionCount)
            assertEquals(money(60_800), tue.totalExpectedCash)
            assertEquals(money(15_000), tue.totalSafeDrops)
            assertEquals(1, tue.safeTransferCount)
            assertEquals(1, tue.pendingSafeTransferCount)
            assertEquals(money(15_000), tue.totalSafeTransferAmount)

            // Period 3 [Wed, Thu): Food check 2's attempt resolved as NotPaid -> unresolved = 0, cash stays 60_800.
            val wed = readPeriodSummary(owner, wedStart, thuStart)
            assertTrue(wed.wholePeriod && !wed.truncated)
            assertEquals(0, wed.collectionCount)
            assertEquals(money(0), wed.collectionsActualCollected)
            assertEquals(money(8_400), wed.collectionsRemainingPayable)
            assertEquals(0, wed.unresolvedCollectionAttempts)
            assertEquals(money(60_800), wed.totalExpectedCash)
            assertEquals(money(0), wed.totalSafeDrops)

            // Full period reconciles + survives cold reopen.
            val full = readPeriodSummary(owner)
            assertEquals(3, full.collectionCount)
            assertEquals(money(34_200), full.collectionsLockedPayable)
            assertEquals(money(25_800), full.collectionsActualCollected)
            assertEquals(money(8_400), full.collectionsRemainingPayable)
            assertEquals(0, full.unresolvedCollectionAttempts)
            assertEquals(money(60_800), full.totalExpectedCash)
            assertEquals(money(15_000), full.totalSafeDrops)
            assertEquals(1, full.safeTransferCount)

            owner.close(); owner = null
            f.reopen()
            val coldMon = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = monStart, periodThroughExclusive = tueStart)))).payload,
            )
            val coldTue = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = tueStart, periodThroughExclusive = wedStart)))).payload,
            )
            val coldWed = LocalBranchSummaryCodec.decode(
                assertIs<ReadReply.Data>(f.read(LocalBranchSummaryCodec.read(LocalBranchSummaryQueryV1(Currency.EGP, 500, wholePeriod = true, periodFromInclusive = wedStart, periodThroughExclusive = thuStart)))).payload,
            )
            assertEquals(3, coldMon.collectionCount)
            assertEquals(money(34_200), coldMon.collectionsLockedPayable)
            assertEquals(money(7_000), coldMon.collectionsActualCollected)
            assertEquals(money(27_200), coldMon.collectionsRemainingPayable)
            assertEquals(1, coldMon.unresolvedCollectionAttempts)
            assertEquals(money(57_000), coldMon.totalExpectedCash)
            assertEquals(money(0), coldMon.totalSafeDrops)
            assertEquals(0, coldTue.collectionCount)
            assertEquals(money(18_800), coldTue.collectionsActualCollected)
            assertEquals(money(8_400), coldTue.collectionsRemainingPayable)
            assertEquals(1, coldTue.unresolvedCollectionAttempts)
            assertEquals(money(60_800), coldTue.totalExpectedCash)
            assertEquals(money(15_000), coldTue.totalSafeDrops)
            assertEquals(0, coldWed.unresolvedCollectionAttempts)
            assertEquals(money(60_800), coldWed.totalExpectedCash)
        } finally {
            pendingPaidAttempt?.lifetime?.deny()
            pendingNotPaidAttempt?.lifetime?.deny()
            owner?.close()
            f.close()
        }
    }
}

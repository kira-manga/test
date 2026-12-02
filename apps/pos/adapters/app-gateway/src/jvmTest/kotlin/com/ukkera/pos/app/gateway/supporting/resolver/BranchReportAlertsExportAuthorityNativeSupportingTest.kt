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
import kotlinx.coroutines.*
import kotlinx.datetime.LocalDate
import kotlin.test.*
import kotlin.time.Clock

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
}

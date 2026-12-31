package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.database.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Native Room/SQLite integration verification for #41 (#202 / #204):
 * - LF-PER-01: Explicit LAN/USB/Bluetooth printer & KDS capability routing, durable output jobs
 *   bound to committed source operation IDs, duplicate-original refusal, pre-dispatch safe retry,
 *   uncertain output handling (PAPER_OUT / LOST_RESPONSE) refusing blind re-dispatch and never
 *   undoing committed sources, explicit ConfirmDelivered (no duplicate kitchen send), and visibly
 *   marked audited reprints (MARKED_REPRINT #N) preserving original uncertain job immutably.
 * - LF-PER-03: Assigned cash drawer hardware open/repeat/jam audit strictly separate from cash
 *   custody balances (`cashCustodyBalanceDeltaMinor == 0L`), custodian/route enforcement, and
 *   cold-restart native history admission.
 */
class PeripheralOutputJobsAndUncertainHandlingNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun refused(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected refusal, got committed: ${it.code}")
        }

    @Test
    fun durableOutputJobsUncertainHandlingMarkedReprintsAndDrawerAuditSurviveColdRestart() = runBlocking {
        val f = FinancialResolverNativeFixture()
        try {
            f.install()
            val ownerDevice = id()
            val receiptRouteId = id()
            val kdsRouteId = id()
            val drawerRouteId = id()

            // 1. Configure explicit LAN receipt printer, Bluetooth KDS, and USB cash drawer bridge routes.
            val receiptRoute = assertIs<LocalPeripheralOutputResultV1.RouteRecorded>(
                LocalPeripheralOutputCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.ConfigureRoute(
                                    routeId = receiptRouteId,
                                    expectedRevision = null,
                                    role = LocalPeripheralRoleV1.RECEIPT_PRINTER,
                                    transport = LocalPeripheralTransportV1.LAN,
                                    osCapabilityProfile = "desktop-jvm-escpos-lan-80mm",
                                    stationCode = "FRONT-COUNTER-1",
                                    ownerDeviceId = ownerDevice,
                                    active = true,
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).route
            assertEquals(LocalPeripheralTransportV1.LAN, receiptRoute.transport)
            assertTrue(receiptRoute.active)

            applied(
                f.execute(
                    LocalPeripheralOutputCodec.command(
                        op(),
                        LocalPeripheralOutputRequestV1.ConfigureRoute(
                            routeId = kdsRouteId,
                            expectedRevision = null,
                            role = LocalPeripheralRoleV1.KDS_STATION,
                            transport = LocalPeripheralTransportV1.BLUETOOTH,
                            osCapabilityProfile = "android-bt-kds-v1",
                            stationCode = "HOT-GRILL-KDS",
                            ownerDeviceId = ownerDevice,
                            active = true,
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalPeripheralOutputCodec.command(
                        op(),
                        LocalPeripheralOutputRequestV1.ConfigureRoute(
                            routeId = drawerRouteId,
                            expectedRevision = null,
                            role = LocalPeripheralRoleV1.CASH_DRAWER_BRIDGE,
                            transport = LocalPeripheralTransportV1.USB,
                            osCapabilityProfile = "desktop-usb-rj11-kick-v1",
                            stationCode = "COUNTER-DRAWER-1",
                            ownerDeviceId = ownerDevice,
                            active = true,
                        ),
                    ),
                ),
            )

            // 2. Enqueue original PAID_SALE_RECEIPT job bound to committed source operation ID.
            val saleId = id()
            val saleCommitOp = op()
            val receiptDigest: PayloadDigest = sha256("receipt:sale:${saleId.value}:total=114.00EGP".encodeToByteArray())
            val origReceiptJobId = id()

            // Incompatible route role refused (receipt cannot route to KDS)
            val wrongRole = assertIs<LocalPeripheralOutputResultV1.Refused>(
                LocalPeripheralOutputCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.EnqueueOriginalJob(
                                    jobId = id(),
                                    routeId = kdsRouteId,
                                    sourceKind = LocalOutputSourceKindV1.PAID_SALE_RECEIPT,
                                    sourceDocumentId = saleId,
                                    sourceCommitOperationId = saleCommitOp,
                                    payloadDigest = receiptDigest,
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals("route_role_incompatible", wrongRole.reason)

            val origReceipt = assertIs<LocalPeripheralOutputResultV1.JobRecorded>(
                LocalPeripheralOutputCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.EnqueueOriginalJob(
                                    jobId = origReceiptJobId,
                                    routeId = receiptRouteId,
                                    sourceKind = LocalOutputSourceKindV1.PAID_SALE_RECEIPT,
                                    sourceDocumentId = saleId,
                                    sourceCommitOperationId = saleCommitOp,
                                    payloadDigest = receiptDigest,
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).job
            assertEquals(LocalOutputCopyKindV1.ORIGINAL, origReceipt.copyKind)
            assertEquals(0, origReceipt.reprintSequence)
            assertEquals("ORIGINAL", origReceipt.copyBannerLabel)
            assertEquals(LocalOutputJobStatusV1.QUEUED, origReceipt.status)

            // Duplicate original job for same (sourceKind, sourceDocumentId, routeId) MUST be refused.
            val dupOriginal = assertIs<LocalPeripheralOutputResultV1.Refused>(
                LocalPeripheralOutputCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.EnqueueOriginalJob(
                                    jobId = id(),
                                    routeId = receiptRouteId,
                                    sourceKind = LocalOutputSourceKindV1.PAID_SALE_RECEIPT,
                                    sourceDocumentId = saleId,
                                    sourceCommitOperationId = saleCommitOp,
                                    payloadDigest = receiptDigest,
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals("duplicate_original_job_refused", dupOriginal.reason)

            // 3. Dispatch receipt -> UNCERTAIN (PAPER_OUT) -> blind re-dispatch REFUSED -> explicit MARKED_REPRINT #1.
            applied(
                f.execute(
                    LocalPeripheralOutputCodec.command(
                        op(),
                        LocalPeripheralOutputRequestV1.MarkDispatching(origReceiptJobId, Revision(0)),
                    ),
                ),
            )
            val paperOut = assertIs<LocalPeripheralOutputResultV1.JobRecorded>(
                LocalPeripheralOutputCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.RecordUncertainOutcome(
                                    jobId = origReceiptJobId,
                                    expectedRevision = Revision(1),
                                    cause = LocalUncertainOutputCauseV1.PAPER_OUT,
                                    diagnosticDetail = "Thermal printer reported paper-out mid-cut",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).job
            assertEquals(LocalOutputJobStatusV1.UNCERTAIN, paperOut.status)
            assertEquals(LocalUncertainOutputCauseV1.PAPER_OUT, paperOut.uncertainCause)
            assertTrue(paperOut.committedSourcePreserved)

            // Blind re-dispatch on UNCERTAIN job MUST be refused!
            val blindRetry = assertIs<LocalPeripheralOutputResultV1.Refused>(
                LocalPeripheralOutputCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.MarkDispatching(origReceiptJobId, Revision(2)),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals("uncertain_output_requires_explicit_resolution", blindRetry.reason)

            // Issue visibly marked audited reprint #1 preserving original uncertain job immutably.
            val reprintJobId = id()
            val reprint = assertIs<LocalPeripheralOutputResultV1.JobRecorded>(
                LocalPeripheralOutputCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.IssueMarkedReprint(
                                    reprintJobId = reprintJobId,
                                    parentJobId = origReceiptJobId,
                                    routeId = receiptRouteId,
                                    reprintSequence = 1,
                                    reason = "Paper roll replaced after mid-cut paper-out",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).job
            assertEquals(LocalOutputCopyKindV1.MARKED_REPRINT, reprint.copyKind)
            assertEquals(1, reprint.reprintSequence)
            assertEquals(origReceiptJobId, reprint.parentJobId)
            assertTrue(reprint.copyBannerLabel.contains("MARKED REPRINT #1"))
            assertEquals(saleCommitOp, reprint.sourceCommitOperationId)

            // Duplicate reprint sequence #1 refused
            val dupReprint = assertIs<LocalPeripheralOutputResultV1.Refused>(
                LocalPeripheralOutputCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.IssueMarkedReprint(
                                    reprintJobId = id(),
                                    parentJobId = origReceiptJobId,
                                    routeId = receiptRouteId,
                                    reprintSequence = 1,
                                    reason = "Duplicate sequence",
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals("duplicate_reprint_sequence", dupReprint.reason)

            applied(f.execute(LocalPeripheralOutputCodec.command(op(), LocalPeripheralOutputRequestV1.MarkDispatching(reprintJobId, Revision(0)))))
            val ackedReprint = assertIs<LocalPeripheralOutputResultV1.JobRecorded>(
                LocalPeripheralOutputCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.AcknowledgeJob(reprintJobId, Revision(1), "EPSON-LAN-ACK-991"),
                            ),
                        ),
                    ).result,
                ),
            ).job
            assertEquals(LocalOutputJobStatusV1.ACKNOWLEDGED, ackedReprint.status)
            assertEquals("EPSON-LAN-ACK-991", ackedReprint.adapterAckReference)

            // 4. Kitchen KDS ticket: pre-dispatch failure allows safe retry -> LOST_RESPONSE -> ConfirmDelivered (no duplicate kitchen send!).
            val kdsTicketId = id()
            val kdsJobId = id()
            val kdsCommitOp = op()
            applied(
                f.execute(
                    LocalPeripheralOutputCodec.command(
                        op(),
                        LocalPeripheralOutputRequestV1.EnqueueOriginalJob(
                            jobId = kdsJobId,
                            routeId = kdsRouteId,
                            sourceKind = LocalOutputSourceKindV1.KITCHEN_STATION_TICKET,
                            sourceDocumentId = kdsTicketId,
                            sourceCommitOperationId = kdsCommitOp,
                            payloadDigest = sha256("kds:ticket:${kdsTicketId.value}:course1".encodeToByteArray()),
                        ),
                    ),
                ),
            )
            applied(f.execute(LocalPeripheralOutputCodec.command(op(), LocalPeripheralOutputRequestV1.MarkDispatching(kdsJobId, Revision(0)))))
            applied(
                f.execute(
                    LocalPeripheralOutputCodec.command(
                        op(),
                        LocalPeripheralOutputRequestV1.RecordPreDispatchFailure(kdsJobId, Revision(1), "Bluetooth socket busy before transmit"),
                    ),
                ),
            )
            // Safe retry after pre-dispatch failure -> dispatchAttemptCount == 2
            val retryDispatch = assertIs<LocalPeripheralOutputResultV1.JobRecorded>(
                LocalPeripheralOutputCodec.decodeResult(
                    applied(f.execute(LocalPeripheralOutputCodec.command(op(), LocalPeripheralOutputRequestV1.MarkDispatching(kdsJobId, Revision(2))))).result,
                ),
            ).job
            assertEquals(2, retryDispatch.dispatchAttemptCount)
            applied(
                f.execute(
                    LocalPeripheralOutputCodec.command(
                        op(),
                        LocalPeripheralOutputRequestV1.RecordUncertainOutcome(
                            jobId = kdsJobId,
                            expectedRevision = Revision(3),
                            cause = LocalUncertainOutputCauseV1.LOST_RESPONSE,
                            diagnosticDetail = "KDS response timed out after payload write",
                        ),
                    ),
                ),
            )
            // Confirm manually delivered -> ACKNOWLEDGED_MANUALLY (zero duplicate kitchen ticket created!)
            val confirmedKds = assertIs<LocalPeripheralOutputResultV1.JobRecorded>(
                LocalPeripheralOutputCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.ConfirmDelivered(kdsJobId, Revision(4), "Chef confirmed ticket visible on HOT-GRILL-KDS"),
                            ),
                        ),
                    ).result,
                ),
            ).job
            assertEquals(LocalOutputJobStatusV1.ACKNOWLEDGED_MANUALLY, confirmedKds.status)

            // 5. Cash drawer hardware audit strictly separate from cash custody (open, repeat open, jam, wrong custodian).
            val drawerId = id()
            val custodianId = f.actor
            applied(
                f.execute(
                    LocalPeripheralOutputCodec.command(
                        op(),
                        LocalPeripheralOutputRequestV1.TriggerDrawerKick(
                            drawerId = drawerId,
                            expectedRevision = null,
                            routeId = drawerRouteId,
                            assignedCustodianId = custodianId,
                            eventId = id(),
                            purpose = LocalDrawerKickPurposeV1.CASH_SALE_CHANGE,
                            outcome = LocalDrawerHardwareOutcomeV1.OPENED,
                            reason = "Cash sale change dispense",
                        ),
                    ),
                ),
            )
            applied(
                f.execute(
                    LocalPeripheralOutputCodec.command(
                        op(),
                        LocalPeripheralOutputRequestV1.TriggerDrawerKick(
                            drawerId = drawerId,
                            expectedRevision = Revision(0),
                            routeId = drawerRouteId,
                            assignedCustodianId = custodianId,
                            eventId = id(),
                            purpose = LocalDrawerKickPurposeV1.NO_SALE_OPEN,
                            outcome = LocalDrawerHardwareOutcomeV1.REPEAT_OPEN_DETECTED,
                            reason = "Supervisor verified repeat no-sale check",
                        ),
                    ),
                ),
            )
            val drawerAfterJam = assertIs<LocalPeripheralOutputResultV1.DrawerRecorded>(
                LocalPeripheralOutputCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.TriggerDrawerKick(
                                    drawerId = drawerId,
                                    expectedRevision = Revision(1),
                                    routeId = drawerRouteId,
                                    assignedCustodianId = custodianId,
                                    eventId = id(),
                                    purpose = LocalDrawerKickPurposeV1.CLOSE_COUNT,
                                    outcome = LocalDrawerHardwareOutcomeV1.DRAWER_JAMMED,
                                    reason = "Latch stuck during closing count",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).drawer
            assertEquals(1, drawerAfterJam.openCount)
            assertEquals(1, drawerAfterJam.repeatOpenCount)
            assertEquals(1, drawerAfterJam.jamCount)
            assertEquals(0L, drawerAfterJam.cashCustodyBalanceDeltaMinor, "Hardware drawer events must NEVER alter cash custody balance")

            // Unassigned custodian refused
            val wrongCustodian = assertIs<LocalPeripheralOutputResultV1.Refused>(
                LocalPeripheralOutputCodec.decodeResult(
                    refused(
                        f.execute(
                            LocalPeripheralOutputCodec.command(
                                op(),
                                LocalPeripheralOutputRequestV1.TriggerDrawerKick(
                                    drawerId = drawerId,
                                    expectedRevision = Revision(2),
                                    routeId = drawerRouteId,
                                    assignedCustodianId = id(),
                                    eventId = id(),
                                    purpose = LocalDrawerKickPurposeV1.NO_SALE_OPEN,
                                    outcome = LocalDrawerHardwareOutcomeV1.OPENED,
                                    reason = "Unauthorized drawer kick",
                                ),
                            ),
                        ),
                    ).result,
                ),
            )
            assertEquals("drawer_custodian_mismatch", wrongCustodian.reason)

            // 6. Cold restart: ALL routes, original/uncertain/reprint/confirmed jobs, and drawer audit survive native history admission!
            f.reopen()

            val coldOrig = assertIs<LocalPeripheralOutputReadResultV1.Job>(
                LocalPeripheralOutputCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalPeripheralOutputCodec.read(origReceiptJobId))).payload),
            ).job
            assertEquals(LocalOutputJobStatusV1.UNCERTAIN, coldOrig.status)
            assertEquals(LocalUncertainOutputCauseV1.PAPER_OUT, coldOrig.uncertainCause)

            val coldReprint = assertIs<LocalPeripheralOutputReadResultV1.Job>(
                LocalPeripheralOutputCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalPeripheralOutputCodec.read(reprintJobId))).payload),
            ).job
            assertEquals(LocalOutputCopyKindV1.MARKED_REPRINT, coldReprint.copyKind)
            assertEquals(LocalOutputJobStatusV1.ACKNOWLEDGED, coldReprint.status)
            assertEquals("EPSON-LAN-ACK-991", coldReprint.adapterAckReference)

            val coldKds = assertIs<LocalPeripheralOutputReadResultV1.Job>(
                LocalPeripheralOutputCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalPeripheralOutputCodec.read(kdsJobId))).payload),
            ).job
            assertEquals(LocalOutputJobStatusV1.ACKNOWLEDGED_MANUALLY, coldKds.status)
            assertEquals(2, coldKds.dispatchAttemptCount)

            val coldDrawer = assertIs<LocalPeripheralOutputReadResultV1.Drawer>(
                LocalPeripheralOutputCodec.decodeRead(assertIs<ReadReply.Data>(f.read(LocalPeripheralOutputCodec.read(drawerId))).payload),
            ).drawer
            assertEquals(1, coldDrawer.openCount)
            assertEquals(1, coldDrawer.repeatOpenCount)
            assertEquals(1, coldDrawer.jamCount)
            assertEquals(0L, coldDrawer.cashCustodyBalanceDeltaMinor)
        } finally {
            f.close()
        }
    }
}

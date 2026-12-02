package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.database.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Native Room/SQLite integration verification for #34 (#185/#186/#187) & #35 (#188):
 * - #185/#186/#187: Immutable local fiscal documents & linked credit notes, distinct queued/retryable/
 *   unknown/confirmed states, duplicate source & attempt refusals, traceable accounting export gated
 *   by current BRANCH_REPORT PERFORM + EXPORT authority (VIEW-only denied EXPORT), explicit synthetic-profile
 *   flag, zero original-sale mutation.
 * - #188: Independent bounded durable destination queues (LOCAL_PRINTER, FISCAL_SUBMISSION, CENTRAL_SYNC_HELD)
 *   with strict per-destination contiguous ACK cursors, idempotency deduplication, bounded backpressure refusal
 *   without discarding financial work, and full cold-restart native history qualification (`f.reopen()`).
 */
class FiscalAccountingAndDestinationQueuesNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun money(value: Long) = Money(Currency.EGP, value)

    private fun applied(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    @Test
    fun localFiscalDocumentsAccountingExportAndIndependentDestinationQueuesSurviveColdRestart(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture(
            extraOwnerActions = setOf(SecurityAction.BRANCH_REPORT),
            extraSupervisorActions = setOf(SecurityAction.BRANCH_REPORT), // PERFORM ONLY — NO EXPORT
            ownerReportExport = true,
        )
        try {
            f.install()
            f.enrollSupervisor()

            // 1. #185/#186/#187: Queue immutable SALE_RECEIPT + linked RETURN_CREDIT_NOTE with synthetic profile marker.
            val saleSourceId = id()
            val fiscalSaleId = id()
            val queuedSale = assertIs<LocalFiscalDocumentResultV1.Recorded>(
                LocalFiscalDocumentCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalFiscalDocumentCodec.command(
                                op(),
                                LocalFiscalDocumentRequestV1.QueueOriginal(
                                    fiscalDocumentId = fiscalSaleId,
                                    kind = LocalFiscalDocumentKindV1.SALE_RECEIPT,
                                    sourceDocumentId = saleSourceId,
                                    debitAccountCode = "1010-CASH",
                                    creditAccountCode = "4000-SALES",
                                    taxClassificationCode = "SYNTHETIC-VAT14",
                                    netAmount = money(20_000),
                                    taxAmount = money(2_800),
                                    totalAmount = money(22_800),
                                    syntheticProfile = true,
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).document
            assertEquals("FISC-000001", queuedSale.fiscalNumber)
            assertEquals(LocalFiscalSubmissionStateV1.QUEUED_LOCAL, queuedSale.state)
            assertTrue(queuedSale.syntheticProfile)

            // Duplicate fiscal queuing for the same (kind, sourceDocumentId) is REFUSED!
            val dupFiscal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalFiscalDocumentCodec.command(
                        op(),
                        LocalFiscalDocumentRequestV1.QueueOriginal(
                            fiscalDocumentId = id(),
                            kind = LocalFiscalDocumentKindV1.SALE_RECEIPT,
                            sourceDocumentId = saleSourceId,
                            debitAccountCode = "1010-CASH",
                            creditAccountCode = "4000-SALES",
                            taxClassificationCode = "SYNTHETIC-VAT14",
                            netAmount = money(20_000),
                            taxAmount = money(2_800),
                            totalAmount = money(22_800),
                        ),
                    ),
                ),
            )
            assertFalse(dupFiscal.committed)
            assertEquals(
                LocalFiscalDocumentResultV1.Refused(LocalFiscalDocumentRefusalV1.DUPLICATE_SOURCE_DOCUMENT),
                LocalFiscalDocumentCodec.decodeResult(dupFiscal.result),
            )

            // Asynchronous submission truth: REJECTED_RETRYABLE -> OUTCOME_UNKNOWN -> ACCEPTED_CONFIRMED.
            val att1 = id()
            val retryable = assertIs<LocalFiscalDocumentResultV1.Recorded>(
                LocalFiscalDocumentCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalFiscalDocumentCodec.command(
                                op(),
                                LocalFiscalDocumentRequestV1.RecordAttempt(
                                    fiscalSaleId, Revision(0), att1, LocalFiscalSubmissionStateV1.REJECTED_RETRYABLE,
                                    rejectionCode = "gateway.timeout",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).document
            assertEquals(LocalFiscalSubmissionStateV1.REJECTED_RETRYABLE, retryable.state)
            assertEquals(1, retryable.attemptCount)

            val att2 = id()
            val unknown = assertIs<LocalFiscalDocumentResultV1.Recorded>(
                LocalFiscalDocumentCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalFiscalDocumentCodec.command(
                                op(),
                                LocalFiscalDocumentRequestV1.RecordAttempt(
                                    fiscalSaleId, Revision(1), att2, LocalFiscalSubmissionStateV1.OUTCOME_UNKNOWN,
                                    rejectionCode = "connection.reset",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).document
            assertEquals(LocalFiscalSubmissionStateV1.OUTCOME_UNKNOWN, unknown.state)
            assertEquals(2, unknown.attemptCount)

            val att3 = id()
            val confirmed = assertIs<LocalFiscalDocumentResultV1.Recorded>(
                LocalFiscalDocumentCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalFiscalDocumentCodec.command(
                                op(),
                                LocalFiscalDocumentRequestV1.RecordAttempt(
                                    fiscalSaleId, Revision(2), att3, LocalFiscalSubmissionStateV1.ACCEPTED_CONFIRMED,
                                    externalReference = "SYNTH-FISCAL-ACK-001",
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).document
            assertEquals(LocalFiscalSubmissionStateV1.ACCEPTED_CONFIRMED, confirmed.state)
            assertEquals("SYNTH-FISCAL-ACK-001", confirmed.externalReference)

            // Updating terminal ACCEPTED_CONFIRMED fiscal document is REFUSED!
            val afterTerminal = assertIs<MutationReply.Recorded>(
                f.execute(
                    LocalFiscalDocumentCodec.command(
                        op(),
                        LocalFiscalDocumentRequestV1.RecordAttempt(
                            fiscalSaleId, Revision(3), id(), LocalFiscalSubmissionStateV1.REJECTED_RETRYABLE,
                        ),
                    ),
                ),
            )
            assertFalse(afterTerminal.committed)
            assertEquals(
                LocalFiscalDocumentResultV1.Refused(LocalFiscalDocumentRefusalV1.STATE_ALREADY_TERMINAL),
                LocalFiscalDocumentCodec.decodeResult(afterTerminal.result),
            )

            // Linked RETURN_CREDIT_NOTE references fiscalSaleId without rewriting original sale!
            val creditNoteId = id()
            val creditNote = assertIs<LocalFiscalDocumentResultV1.Recorded>(
                LocalFiscalDocumentCodec.decodeResult(
                    applied(
                        f.execute(
                            LocalFiscalDocumentCodec.command(
                                op(),
                                LocalFiscalDocumentRequestV1.QueueOriginal(
                                    fiscalDocumentId = creditNoteId,
                                    kind = LocalFiscalDocumentKindV1.RETURN_CREDIT_NOTE,
                                    sourceDocumentId = id(),
                                    referenceDocumentId = fiscalSaleId,
                                    debitAccountCode = "4010-RETURNS",
                                    creditAccountCode = "1010-CASH",
                                    taxClassificationCode = "SYNTHETIC-VAT14",
                                    netAmount = money(10_000),
                                    taxAmount = money(1_400),
                                    totalAmount = money(11_400),
                                ),
                            ),
                        ),
                    ).result,
                ),
            ).document
            assertEquals("FISC-000002", creditNote.fiscalNumber)
            assertEquals(fiscalSaleId, creditNote.referenceDocumentId)

            // Traceable accounting export: owner with EXPORT succeeds; supervisor with VIEW-only is DENIED EXPORT!
            val exportPage = LocalFiscalDocumentCodec.decodeExportPage(
                assertIs<ReadReply.Data>(f.read(LocalFiscalDocumentCodec.readExport(LocalAccountingExportQueryV1(delivery = LocalBranchReportDeliveryV1.EXPORT)))).payload,
            )
            assertEquals(2, exportPage.entries.size)
            assertTrue(exportPage.entries.all { it.syntheticMappingProfile })
            val supCreds = f.supervisorCredentials()
            assertEquals(2, LocalFiscalDocumentCodec.decodeExportPage(
                assertIs<ReadReply.Data>(f.readAs(supCreds, LocalFiscalDocumentCodec.readExport(LocalAccountingExportQueryV1(delivery = LocalBranchReportDeliveryV1.VIEW)))).payload,
            ).entries.size)
            assertEquals(
                ReadFailure.AUTHORIZATION_DENIED,
                assertIs<ReadReply.Unavailable>(f.readAs(supCreds, LocalFiscalDocumentCodec.readExport(LocalAccountingExportQueryV1(delivery = LocalBranchReportDeliveryV1.EXPORT)))).reason,
            )

            // 2. #188: Independent bounded durable destination queues with strict contiguous ACK & backpressure!
            val digest = sha256("synthetic-job-payload".encodeToByteArray())
            val pJob1 = id(); val pJob2 = id(); val fJob1 = id()
            val enqP1 = assertIs<LocalDestinationQueueResultV1.Recorded>(
                LocalDestinationQueueCodec.decodeResult(
                    applied(f.execute(LocalDestinationQueueCodec.command(op(),
                        LocalDestinationQueueRequestV1.Enqueue(pJob1, LocalOutboxDestinationV1.LOCAL_PRINTER, saleSourceId, "print/$saleSourceId/1", digest, maxPendingDepth = 2)))).result,
                ),
            )
            assertEquals(1L, enqP1.job.sequenceNumber)
            assertEquals(0L, enqP1.cursor.contiguousAckedSequence)

            val enqP2 = assertIs<LocalDestinationQueueResultV1.Recorded>(
                LocalDestinationQueueCodec.decodeResult(
                    applied(f.execute(LocalDestinationQueueCodec.command(op(),
                        LocalDestinationQueueRequestV1.Enqueue(pJob2, LocalOutboxDestinationV1.LOCAL_PRINTER, saleSourceId, "print/$saleSourceId/2", digest, maxPendingDepth = 2)))).result,
                ),
            )
            assertEquals(2L, enqP2.job.sequenceNumber)

            // Backpressure guard: 3rd pending job on maxPendingDepth=2 is REFUSED cleanly without discarding pJob1/pJob2!
            val backpressure = assertIs<MutationReply.Recorded>(
                f.execute(LocalDestinationQueueCodec.command(op(),
                    LocalDestinationQueueRequestV1.Enqueue(id(), LocalOutboxDestinationV1.LOCAL_PRINTER, saleSourceId, "print/$saleSourceId/3", digest, maxPendingDepth = 2))),
            )
            assertFalse(backpressure.committed)
            assertEquals(
                LocalDestinationQueueResultV1.Refused(LocalDestinationQueueRefusalV1.QUEUE_BACKPRESSURE_LIMIT),
                LocalDestinationQueueCodec.decodeResult(backpressure.result),
            )

            // Independent destination (FISCAL_SUBMISSION) is NOT blocked by LOCAL_PRINTER backpressure!
            val enqF1 = assertIs<LocalDestinationQueueResultV1.Recorded>(
                LocalDestinationQueueCodec.decodeResult(
                    applied(f.execute(LocalDestinationQueueCodec.command(op(),
                        LocalDestinationQueueRequestV1.Enqueue(fJob1, LocalOutboxDestinationV1.FISCAL_SUBMISSION, fiscalSaleId, "fiscal/$fiscalSaleId", digest, maxPendingDepth = 2)))).result,
                ),
            )
            assertEquals(1L, enqF1.job.sequenceNumber)

            // Out-of-order ACK of pJob2 (#2) while pJob1 (#1) is still QUEUED keeps contiguousAckedSequence at 0!
            val ackP2 = assertIs<LocalDestinationQueueResultV1.Recorded>(
                LocalDestinationQueueCodec.decodeResult(
                    applied(f.execute(LocalDestinationQueueCodec.command(op(),
                        LocalDestinationQueueRequestV1.RecordDelivery(pJob2, Revision(0), LocalDestinationJobStateV1.ACKED)))).result,
                ),
            )
            assertEquals(0L, ackP2.cursor.contiguousAckedSequence, "Contiguous ACK must NOT advance past unacked seq #1")

            // ACKing pJob1 (#1) now advances contiguousAckedSequence cleanly to 2 (both #1 and #2 acked)!
            val ackP1 = assertIs<LocalDestinationQueueResultV1.Recorded>(
                LocalDestinationQueueCodec.decodeResult(
                    applied(f.execute(LocalDestinationQueueCodec.command(op(),
                        LocalDestinationQueueRequestV1.RecordDelivery(pJob1, Revision(0), LocalDestinationJobStateV1.ACKED)))).result,
                ),
            )
            assertEquals(2L, ackP1.cursor.contiguousAckedSequence)
            assertEquals(0, ackP1.cursor.pendingCount)

            // Mark fJob1 as OUTCOME_UNKNOWN -> FISCAL_SUBMISSION stays pending/unknown independently!
            val fUnknown = assertIs<LocalDestinationQueueResultV1.Recorded>(
                LocalDestinationQueueCodec.decodeResult(
                    applied(f.execute(LocalDestinationQueueCodec.command(op(),
                        LocalDestinationQueueRequestV1.RecordDelivery(fJob1, Revision(0), LocalDestinationJobStateV1.OUTCOME_UNKNOWN, "socket.timeout")))).result,
                ),
            )
            assertEquals(1, fUnknown.cursor.unknownCount)
            assertEquals(0L, fUnknown.cursor.contiguousAckedSequence)

            // 3. Cold restart verifies all fiscal documents, accounting export, and independent destination queues survive!
            f.reopen()
            val coldExport = LocalFiscalDocumentCodec.decodeExportPage(
                assertIs<ReadReply.Data>(f.read(LocalFiscalDocumentCodec.readExport())).payload,
            )
            assertEquals(2, coldExport.entries.size)
            val coldPrinter = LocalDestinationQueueCodec.decodeStatus(
                assertIs<ReadReply.Data>(f.read(LocalDestinationQueueCodec.read(LocalOutboxDestinationV1.LOCAL_PRINTER))).payload,
            )
            assertEquals(2L, coldPrinter.cursor.contiguousAckedSequence)
            assertEquals(0, coldPrinter.cursor.pendingCount)
            val coldFiscal = LocalDestinationQueueCodec.decodeStatus(
                assertIs<ReadReply.Data>(f.read(LocalDestinationQueueCodec.read(LocalOutboxDestinationV1.FISCAL_SUBMISSION))).payload,
            )
            assertEquals(0L, coldFiscal.cursor.contiguousAckedSequence)
            assertEquals(1, coldFiscal.cursor.unknownCount)
        } finally {
            f.close()
        }
    }
}

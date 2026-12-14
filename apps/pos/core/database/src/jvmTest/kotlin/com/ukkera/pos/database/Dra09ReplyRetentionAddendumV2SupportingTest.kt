package com.ukkera.pos.database

import com.ukkera.pos.database.independent.dra09officialrpc.Dra09OfficialRpcFixture
import com.ukkera.pos.database.independent.dra09officialrpc.withDra09Fixture
import com.ukkera.pos.database.independent.dra09officialrpc.writeDurableMarker
import com.ukkera.pos.types.OperationId
import dev.p2pkit.rpc.RpcHostCallState
import java.nio.file.Files
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Separately versioned reply-retention addendum test authorized by
 * `qa/pos/requirements/OWNER-RPC-RETENTION-ADDENDUM.md` (#88).
 *
 * Preserves the original frozen `Dra09OfficialRpcBridgeSupportingTest` unmodified and directly
 * verifies real P2pKit Host/Client reply retention, withholding without Receipt, acceptance-failure
 * recovery, acknowledgment-triggered release, concurrency isolation, and quiescence of temporary
 * send-allowance counters (`1,024 B` / `109,550 B` shared budget).
 */
class Dra09ReplyRetentionAddendumV2SupportingTest {
    private class ControlledAcceptanceFailure : Exception("DR-A09-V2 controlled acceptance failure")

    private suspend fun awaitQuiescentRetainedPayloadBytes(
        fixture: Dra09OfficialRpcFixture,
        stableMillis: Long = 250L,
        timeoutMillis: Long = 5_000L,
    ): Long = withTimeout(timeoutMillis) {
        var last = fixture.host.diagnostics.value.retainedPayloadBytes
        var stableFor = 0L
        val step = 50L
        while (stableFor < stableMillis) {
            delay(step)
            val now = fixture.host.diagnostics.value.retainedPayloadBytes
            if (now == last) {
                stableFor += step
            } else {
                last = now
                stableFor = 0L
            }
        }
        last
    }

    @Test
    fun withheldReceiptRetainsTerminalReplyPastSendAllowanceReleaseAndNeverReexecutes() = runBlocking {
        withDra09Fixture { fixture ->
            val opId = OperationId.random()
            val result = fixture.bridge.execute(fixture.credentials, fixture.request(opId), fixture.actor)
            val recorded = assertIs<MutationReply.Recorded>(result)
            assertEquals(opId, recorded.operationId)
            assertTrue(recorded.committed)
            assertFalse(recorded.replayed)
            assertContentEquals(ByteArray(4096) { (it % 251).toByte() }, recorded.result.copyBytes())
            assertEquals(1, fixture.executeCount.get())
            fixture.awaitCompleted(1)

            // Wait for asynchronous temporary writer/protocol send allowances to quiesce.
            // The cached terminal reply MUST remain retained on Host (retainedRecords >= 1 and
            // retainedPayloadBytes > 0) because no durable consumer acknowledged Receipt.
            val quiescentRetained = awaitQuiescentRetainedPayloadBytes(fixture)
            assertTrue(quiescentRetained > 0L, "Cached terminal reply must remain retained while Receipt is withheld")
            assertTrue(fixture.host.diagnostics.value.retainedRecords >= 1L)
            assertEquals(RpcHostCallState.Succeeded, fixture.host.requests.value.entries.single().state)
            assertFalse(Files.exists(fixture.marker))

            // Hold well past send-allowance release window: quiescent retained bytes stay strictly equal
            // and Host continues retaining the unacknowledged record without releasing it.
            delay(1_500L)
            assertEquals(
                quiescentRetained,
                fixture.host.diagnostics.value.retainedPayloadBytes,
                "Quiescent retained terminal reply bytes must remain constant while Receipt is withheld",
            )
            assertTrue(fixture.host.diagnostics.value.retainedRecords >= 1L)
            assertEquals(1, fixture.executeCount.get())

            // Recovery via lookup with durable acceptance succeeds without re-executing the original handler.
            var recovered: MutationReply.Recorded? = null
            val lookup = fixture.bridge.lookup(fixture.credentials, fixture.identity(opId), fixture.actor) { rec ->
                recovered = rec
                writeDurableMarker(fixture.marker, rec.operationId.value)
            }
            val found = assertIs<LookupReply.Found>(lookup)
            assertEquals(opId, found.result.operationId)
            assertTrue(found.result.replayed)
            assertEquals(opId, assertNotNull(recovered).operationId)
            assertEquals(opId.value, Files.readString(fixture.marker))
            assertEquals(1, fixture.executeCount.get(), "Lookup recovery must never re-execute the original mutation")
        }
    }

    @Test
    fun durableAcceptanceAcknowledgmentReleasesRetainedReplyDeterministically() = runBlocking {
        withDra09Fixture { fixture ->
            val opId = OperationId.random()
            var retainedBeforeReceipt = 0L
            val result = fixture.bridge.execute(fixture.credentials, fixture.request(opId), fixture.actor) { rec ->
                retainedBeforeReceipt = fixture.awaitRetainedPayload()
                assertTrue(retainedBeforeReceipt > 0L)
                assertFalse(Files.exists(fixture.marker))
                writeDurableMarker(fixture.marker, rec.operationId.value)
            }
            val recorded = assertIs<MutationReply.Recorded>(result)
            assertEquals(opId, recorded.operationId)
            assertEquals(opId.value, Files.readString(fixture.marker))

            // After durable acceptance completes, official P2pKit Receipt releases the retained payload body.
            withTimeout(5_000L) {
                fixture.host.diagnostics.first { it.retainedPayloadBytes < retainedBeforeReceipt }
            }
            val afterAck = awaitQuiescentRetainedPayloadBytes(fixture)
            assertTrue(
                afterAck < retainedBeforeReceipt,
                "Expected retainedPayloadBytes to drop after durable acceptance Receipt (before=$retainedBeforeReceipt, after=$afterAck)",
            )
            assertEquals(1L, fixture.host.diagnostics.value.completedCalls)
            assertEquals(1L, fixture.host.requests.value.totals.succeeded)
            assertEquals(1, fixture.executeCount.get())
        }
    }

    @Test
    fun concurrentAcknowledgedWithheldAndFailedAcceptanceStayIsolatedAndRecoverable() = runBlocking {
        withDra09Fixture { fixture ->
            val ackedOp = OperationId.random()
            val withheldOp = OperationId.random()
            val failedOp = OperationId.random()
            val controlledFailure = ControlledAcceptanceFailure()

            val ackJob = async {
                fixture.bridge.execute(fixture.credentials, fixture.request(ackedOp), fixture.actor) { rec ->
                    writeDurableMarker(fixture.marker, rec.operationId.value)
                }
            }
            val withheldJob = async {
                fixture.bridge.execute(fixture.credentials, fixture.request(withheldOp), fixture.actor)
            }
            val failedJob = async {
                runCatching {
                    fixture.bridge.execute(fixture.credentials, fixture.request(failedOp), fixture.actor) {
                        throw controlledFailure
                    }
                }
            }

            val ackRes = assertIs<MutationReply.Recorded>(ackJob.await())
            val withheldRes = assertIs<MutationReply.Recorded>(withheldJob.await())
            val failedRes = failedJob.await()

            assertEquals(ackedOp, ackRes.operationId)
            assertEquals(withheldOp, withheldRes.operationId)
            assertSame(controlledFailure, failedRes.exceptionOrNull())
            assertEquals(3, fixture.executeCount.get())
            fixture.awaitCompleted(3)

            // Wait for temporary send allowances to quiesce; the two unacknowledged replies
            // (withheld + failed acceptance) must remain retained on Host while the acked reply released.
            val quiescent = awaitQuiescentRetainedPayloadBytes(fixture)
            assertTrue(quiescent > 0L, "Unacknowledged concurrent replies must stay retained after quiescence")
            assertTrue(fixture.host.diagnostics.value.retainedRecords >= 2L)

            delay(1_000L)
            assertEquals(
                quiescent,
                fixture.host.diagnostics.value.retainedPayloadBytes,
                "Quiescent retained bytes for unacknowledged concurrent replies must not drop prematurely",
            )

            // Both withheld and failed-acceptance operations remain recoverable via lookup with zero re-execution.
            val lookups = listOf(withheldOp, failedOp).map { id ->
                async {
                    fixture.bridge.lookup(fixture.credentials, fixture.identity(id), fixture.actor) { rec ->
                        assertEquals(id, rec.operationId)
                    }
                }
            }.awaitAll()
            lookups.forEachIndexed { idx, reply ->
                val expectedId = if (idx == 0) withheldOp else failedOp
                val found = assertIs<LookupReply.Found>(reply)
                assertEquals(expectedId, found.result.operationId)
                assertTrue(found.result.replayed)
            }
            assertEquals(3, fixture.executeCount.get(), "Lookup recovery must never re-execute any concurrent original")
        }
    }
}

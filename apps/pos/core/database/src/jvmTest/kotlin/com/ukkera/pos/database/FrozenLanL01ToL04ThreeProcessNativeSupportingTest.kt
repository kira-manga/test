package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.P2pKit
import dev.p2pkit.core.TransportKind
import dev.p2pkit.core.dsl.P2pKitBuilder
import dev.p2pkit.core.dsl.TransportsBuilder
import dev.p2pkit.core.dsl.jvmSecureIdentityStore
import dev.p2pkit.core.security.JvmSecureIdentityStore
import dev.p2pkit.core.transport.DataTransport
import dev.p2pkit.core.transport.HasLocalTcpEndpoint
import dev.p2pkit.core.transport.InternalPeer
import dev.p2pkit.core.transport.RawConnection
import dev.p2pkit.core.transport.TransportCapability
import dev.p2pkit.core.transport.TransportContext
import dev.p2pkit.core.transport.TransportDescriptor
import dev.p2pkit.core.transport.TransportFactory
import dev.p2pkit.core.transport.TransportPair
import dev.p2pkit.provisioning.desktop.jvm
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import dev.p2pkit.rpc.RpcPlatform
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*
import kotlin.time.Clock

@Serializable
internal data class B14FixturePayload(
    val skuA: String,
    val skuB: String,
    val eachUnit: String,
    val warehouseId: String,
    val actorA: String,
    val actorB: String,
    val catalogRevision: Long,
)

/**
 * Frozen LAN Master-Client acceptance suite (Batch 14, Issue #223 / Sub-Issue #613):
 * - `LAN-L01`: Malformed, oversized and unsupported protocol fails closed (exact pairing document
 *   maxima `I=16384`, `C=2113536`, `P=2048` + `max+1`/truncated/trailing/UTF-8 refusal; global
 *   query/projection `65536` and RPC wire `524288` bounds + `snapshotBatch` `>32`/`>65536` bounds;
 *   malformed JSON/UTF-8/trailing bytes/unknown query/command/version refusals with error length
 *   `<= 64` bytes and zero disruption to `C2`).
 * - `LAN-L02`: Bounded reconnect ownership under concurrent load (`C1` runs 10 concurrent snapshot
 *   burst + reconnect cycles while `C2` simultaneously issues 100 genuine 1-unit `SKU-A` cash sales
 *   from seeded `100` units / `400,000` carrying value -> exact gross `1,140,000`, remaining
 *   `SKU-A=0 / value=0`, `D-B=1,240,000`, `D-M=D-A=100,000`, preserved across cold Master reopen).
 * - `LAN-L03`: `CURRENT` v2 renewal without v1 auth reissuance (`140 > 128` successive live
 *   `current()` reads across the 10 s reclamation window without quota saturation; revoked
 *   credentials immediately `Denied`; retired v1 `refresh` token remains permanently `Denied` past
 *   the 10 s v2 window).
 * - `LAN-L04`: Compatible rolling Client restart preserves old originals (`C1` commits `op1` and
 *   durably stages pending `op2` in its encrypted actor-intent journal, restarts as candidate
 *   process with distinct OS PID while `C2` stays connected, recovers exact `op1` via `lookup` with
 *   zero duplicate, observes retained pending `op2` in `pending()`, and submits + acknowledges `op2`;
 *   incompatible command version refuses with zero mutation; current admission/auth/permission rules
 *   remain strict across cold Master reopen).
 *
 * Three genuine OS JVM processes (`Master`, `Client 1`, `Client 2`) over real P2pKit loopback TCP RPC.
 */
class FrozenLanL01ToL04ThreeProcessNativeSupportingTest {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanL01ToL04ClientProcessMain"

    @Test
    fun frozenLanL01MalformedOversizedAndUnsupportedProtocolFailsClosed() = runBlocking {
        // 1. Verify exact published pairing document maxima (I=16384, C=2113536, P=2048) & RPC bounds (65536 / 524288).
        assertEquals(16_384, LocalMasterSdkProfileV1.MAXIMUM_ORIGINAL_BYTES)
        assertEquals(2_113_536, LocalDevicePairingProfileV1.MAXIMUM_CHALLENGE_BYTES)
        assertEquals(2_048, LocalDevicePairingProfileV1.MAXIMUM_POSSESSION_BYTES)
        assertEquals(524_288, LocalMasterClientRpcProtocolV1.MAXIMUM_WIRE_BYTES)
        assertEquals(65_536, MAX_STORED_BYTES)

        // Exact max+1, truncated, and invalid UTF-8 inputs on I / C / P decoders fail closed!
        assertFailsWith<IllegalArgumentException> { LocalMasterSdkOriginal.decode(ByteArray(16_385) { 0x41 }) }
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingChallenge.decode(ByteArray(2_113_537) { 0x41 }) }
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingPossession.decode(ByteArray(2_049) { 0x41 }) }
        assertFailsWith<IllegalArgumentException> { LocalMasterSdkOriginal.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00)) }
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingChallenge.decode(byteArrayOf(0x00, 0x00, 0x00, 0x10)) }
        assertFailsWith<IllegalArgumentException> { LocalDevicePairingPossession.decode(byteArrayOf(0x00, 0x00, 0x00, 0x10)) }

        // Global StoredBytes / ReadRequest / MutationRequest boundary checks (65535, 65536 accepted by StoredBytes;
        // 65537 rejected by protocol boundary; error enum strings <= 64 bytes).
        assertEquals(65_535, StoredBytes(ByteArray(65_535) { 0x20 }).size)
        assertEquals(65_536, StoredBytes(ByteArray(65_536) { 0x20 }).size)
        for (reason in LocalMasterChangesFailureV1.entries) {
            assertTrue(reason.name.encodeToByteArray().size <= 64, "Error token ${reason.name} exceeds 64 bytes")
        }
        for (reason in ReadFailure.entries) {
            assertTrue(reason.name.encodeToByteArray().size <= 64, "ReadFailure ${reason.name} exceeds 64 bytes")
        }
        for (reason in DeferredReason.entries) {
            assertTrue(reason.name.encodeToByteArray().size <= 64, "DeferredReason ${reason.name} exceeds 64 bytes")
        }

        // 2. Live 3-process real-TCP malformed / oversized / unsupported protocol tests on C1 while C2 remains healthy.
        val root = Batch14Support.createPrivateTestRoot("ukkera-lan-l01-")
        var keepLogs = false
        val cluster = Batch14Support.startThreeProcessCluster(root, mainClass, "LAN-L01", "L01")
        try {
            val fx = Batch14Support.setupRetailFixture(cluster.master, cluster.actorA, cluster.actorB, skuAQty = 12L, skuACostMinor = 48_000L, label = "l01")
            cluster.exchange.putText("fixture.b14", Json.encodeToString(B14FixturePayload.serializer(), fx))
            cluster.startHost()

            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.l01.done", cluster.procC1, cluster.procC2)
            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.l01.done", cluster.procC1, cluster.procC2)

            // Confirm zero unauthorized mutations occurred on Master.
            cluster.master.withOwnerClient { ep, creds ->
                val qtyA = LocalStockQueries.decodeQuantities(
                    assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(DomainId(fx.skuA)))).payload,
                ).rows.sumOf { it.onHand.scaled }
                assertEquals(12L, qtyA)
            }
            Batch14Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.closeAll(root, keepLogs)
        }
    }

    @Test
    fun frozenLanL03CurrentV2RenewalWithoutV1AuthReissuance() = runBlocking {
        // Behavioral verification of v2 CURRENT quota (Q=128) & 10s renewable TTL vs 120s v1 non-renewable tombstone TTL.
        val root = Batch14Support.createPrivateTestRoot("ukkera-lan-l03-")
        var keepLogs = false
        val cluster = Batch14Support.startThreeProcessCluster(root, mainClass, "LAN-L03", "L03")
        try {
            val fx = Batch14Support.setupRetailFixture(cluster.master, cluster.actorA, cluster.actorB, skuAQty = 12L, skuACostMinor = 48_000L, label = "l03")
            cluster.exchange.putText("fixture.b14", Json.encodeToString(B14FixturePayload.serializer(), fx))
            cluster.startHost()

            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.l03.done", cluster.procC1, cluster.procC2)
            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.l03.done", cluster.procC1, cluster.procC2)
            Batch14Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.closeAll(root, keepLogs)
        }
    }

    @Test
    fun frozenLanL04CompatibleRollingClientUpdatesPreserveOldOriginals() = runBlocking {
        val root = Batch14Support.createPrivateTestRoot("ukkera-lan-l04-")
        var keepLogs = false
        val cluster = Batch14Support.startThreeProcessCluster(root, mainClass, "LAN-L04", "L04")
        var procC1Candidate: Process? = null
        try {
            val fx = Batch14Support.setupRetailFixture(cluster.master, cluster.actorA, cluster.actorB, skuAQty = 12L, skuACostMinor = 48_000L, label = "l04")
            cluster.exchange.putText("fixture.b14", Json.encodeToString(B14FixturePayload.serializer(), fx))
            cluster.startHost()

            val c1Pid1 = Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "client1.pid.initial", cluster.procC1, cluster.procC2).decodeToString().toLong()
            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.l04.pre-update-done", cluster.procC1, cluster.procC2)
            assertTrue(cluster.procC1.waitFor(60, TimeUnit.SECONDS) && cluster.procC1.exitValue() == 0)

            // Launch restarted C1 candidate process (distinct OS PID) while C2 stays continuously connected!
            val p1Cand = Batch14Support.launchClientProcess(mainClass, "LAN-L04", "client1", "candidate", root, "client1-candidate.log").also { procC1Candidate = it }
            val c1Pid2 = Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "client1.pid.candidate", p1Cand, cluster.procC2).decodeToString().toLong()
            assertNotEquals(c1Pid1, c1Pid2, "Candidate C1 must run in a distinct OS PID")

            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.l04.done", p1Cand, cluster.procC2)
            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.l04.done", p1Cand, cluster.procC2)

            // Cold reopen preserves both committed orders and leaves incompatible writes with zero mutations.
            cluster.host?.close()
            cluster.master.reopenCold()
            val order1 = DomainId(cluster.exchange.awaitText("c1.l04.order1"))
            val order2 = DomainId(cluster.exchange.awaitText("c1.l04.order2"))
            cluster.master.withActorClient("cashier.a", Batch14Support.CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(order1))))
                assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(order2))))
            }

            Batch14Support.finishClusterProcesses(root, p1Cand, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            procC1Candidate?.let { Batch14Support.destroyIfAlive(it) }
            cluster.closeAll(root, keepLogs)
        }
    }
}

/**
 * Isolated JUnit class for `LAN-L02` (Batch 14, Issue #223 / Sub-Issue #613) so its 100-sale
 * concurrent three-process load run shards independently from `LAN-L01`/`L03`/`L04`.
 */
class FrozenLanL02ThreeProcessNativeSupportingTest {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanL01ToL04ClientProcessMain"

    @Test
    fun frozenLanL02SlowConsumerLoadAndBoundedReconnectOwnership() = runBlocking {
        val root = Batch14Support.createPrivateTestRoot("ukkera-lan-l02-")
        var keepLogs = false
        val cluster = Batch14Support.startThreeProcessCluster(root, mainClass, "LAN-L02", "L02")
        try {
            // Exact frozen LAN-L02 seed: 100 units of SKU-A / carrying value 400,000 minor @ 10,000 + 1,400 VAT = 11,400 gross.
            val fx = Batch14Support.setupRetailFixture(cluster.master, cluster.actorA, cluster.actorB, skuAQty = 100L, skuACostMinor = 400_000L, label = "l02")
            cluster.exchange.putText("fixture.b14", Json.encodeToString(B14FixturePayload.serializer(), fx))
            cluster.startHost()

            // Wait for both C1 (10 fill/drain/reconnect cycles + slow consumer) and C2 (100 1-unit SKU-A sales) to finish!
            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.l02.done", cluster.procC1, cluster.procC2, master = cluster.master)
            Batch14Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.l02.done", cluster.procC1, cluster.procC2, master = cluster.master, timeoutMillis = 3_120_000L)

            suspend fun assertExactEndState(stage: String) {
                cluster.master.withOwnerClient { ep, creds ->
                    val qtyA = LocalStockQueries.decodeQuantities(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(DomainId(fx.skuA)))).payload,
                    ).rows.sumOf { it.onHand.scaled }
                    assertEquals(0L, qtyA, "[$stage] SKU-A remaining quantity must be exact 0")
                    val costA = LocalStockQueries.decodeCosts(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.costs(DomainId(fx.skuA)))).payload,
                    ).rows.sumOf { it.carryingValue.minor }
                    assertEquals(0L, costA, "[$stage] SKU-A remaining carrying value must be exact 0 (issued cost 400,000)")
                    val cashM = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload,
                        ),
                    )
                    assertEquals(Batch14Support.money(100_000), checkNotNull(cashM.session).expectedCash, "[$stage] D-M must stay 100,000")
                }
                cluster.master.withActorClient("cashier.a", Batch14Support.CASHIER_A_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val cashA = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload,
                        ),
                    )
                    assertEquals(Batch14Support.money(100_000), checkNotNull(cashA.session).expectedCash, "[$stage] D-A must stay 100,000")
                }
                cluster.master.withActorClient("cashier.b", Batch14Support.CASHIER_B_PASSWORD, explicitDeviceMove = true) { ep, creds ->
                    val cashB = assertIs<LocalCashReadResultV1.OwnCash>(
                        LocalCashReadCodec.decode(
                            assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))).payload,
                        ),
                    )
                    assertEquals(
                        Batch14Support.money(1_240_000),
                        checkNotNull(cashB.session).expectedCash,
                        "[$stage] D-B must equal exact 1,240,000 (100,000 float + 100 x 11,400 gross cash)",
                    )
                }
            }

            assertExactEndState("before-reopen")
            cluster.host?.close()
            cluster.master.reopenCold()
            assertExactEndState("after-cold-reopen")

            Batch14Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.closeAll(root, keepLogs)
        }
    }
}

object FrozenLanL01ToL04ClientProcessMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 5) { "Expected 5 args, got ${args.toList()}" }
        val caseId = args[0]
        val role = args[1]
        val phase = args[2]
        val root = Path.of(args[3])
        val exchange = LanFixtureExchange(Path.of(args[4]), 600_000L)
        runBlocking {
            val bundle = Batch14Support.openClientBundle(caseId, role, phase, root, exchange)
            try {
                when (caseId) {
                    "LAN-L01" -> runL01(role, bundle, exchange)
                    "LAN-L02" -> runL02(role, bundle, exchange)
                    "LAN-L03" -> runL03(role, bundle, exchange)
                    "LAN-L04" -> runL04(role, phase, bundle, exchange)
                    else -> error("Unknown caseId=$caseId")
                }
            } finally {
                bundle.close()
            }
        }
    }

    private suspend fun awaitFx(exchange: LanFixtureExchange): B14FixturePayload =
        Json.decodeFromString(B14FixturePayload.serializer(), exchange.awaitText("fixture.b14"))

    private suspend fun runL01(role: String, bundle: Batch14Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitFx(exchange)
        val stockReq = LocalStockCommands.quantities(DomainId(fx.skuA))
        if (role == "client1") {
            val (credsA, tokensA) = Batch14Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch14Support.CASHIER_A_PASSWORD)
            try {
                // 1. Unknown query key & unknown query version -> UNKNOWN_QUERY or RpcFailure(Unauthorized)
                for (badRead in listOf(
                    ReadRequest(ReadKey("unknown.query.v99", 1), StoredBytes("{}".encodeToByteArray())),
                    ReadRequest(ReadKey("stock.quantities", 99), stockReq.payload),
                )) {
                    val res = runCatching { bundle.lanBusiness.read(credsA, badRead) }
                    if (res.isSuccess) {
                        val reason = assertIs<ReadReply.Unavailable>(res.getOrThrow()).reason
                        assertTrue(reason == ReadFailure.UNKNOWN_QUERY || reason == ReadFailure.AUTHORIZATION_DENIED, "Unexpected reason: $reason")
                    } else {
                        assertEquals(RpcFailureKind.Unauthorized, assertIs<RpcFailure>(res.exceptionOrNull()).kind)
                    }
                }
                // 2. Malformed JSON / invalid UTF-8 / trailing bytes on valid query key:
                //    - snapshot() uses LocalMasterChangesFailureV1 on the wire and MUST report exact MALFORMED_REQUEST (never STORAGE_UNCERTAIN).
                //    - read() uses the frozen single-value no-data ApplicationError enum LocalMasterClientRpcErrorV1.UNAVAILABLE (mapped by the bridge
                //      to ReadFailure.STORAGE_UNCERTAIN so no-data scopes never authorize RpcAuthorizationOperation.Success); verify it fails closed.
                for ((label, badBytes) in listOf(
                    "truncated-json" to "{truncated".encodeToByteArray(),
                    "invalid-utf8" to byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x7B),
                    "trailing-bytes" to "{\"kind\":\"SKU\"}trailing".encodeToByteArray(),
                )) {
                    val badReq = ReadRequest(LocalConfigurationProfile.QUERY, StoredBytes(badBytes))
                    val snapReply = bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, badReq, expectedCut = null)
                    val snapUnavail = assertIs<LocalMasterChangesReplyV1.Unavailable>(snapReply, "Malformed snapshot $label must fail closed")
                    assertEquals(LocalMasterChangesFailureV1.MALFORMED_REQUEST, snapUnavail.reason, "Malformed snapshot $label must report exact MALFORMED_REQUEST")

                    val readReply = bundle.lanBusiness.read(credsA, badReq)
                    val readUnavail = assertIs<ReadReply.Unavailable>(readReply, "Malformed read $label must fail closed")
                    assertEquals(ReadFailure.STORAGE_UNCERTAIN, readUnavail.reason, "Malformed read $label unexpected no-data ApplicationError mapping: ${readUnavail.reason}")
                }
                // 3. Unknown command key & unknown version -> UNKNOWN_COMMAND or RpcFailure(Unauthorized)
                for (badCmd in listOf(
                    MutationRequest(Batch14Support.op(), CommandKey("unknown.cmd", 1), StoredBytes("{}".encodeToByteArray())),
                    MutationRequest(Batch14Support.op(), CommandKey("sales.collection.stock", 99), StoredBytes("{}".encodeToByteArray())),
                )) {
                    val res = runCatching { bundle.lanBusiness.execute(credsA, badCmd) }
                    if (res.isSuccess) {
                        val reason = assertIs<MutationReply.Deferred>(res.getOrThrow()).reason
                        assertTrue(reason == DeferredReason.UNKNOWN_COMMAND || reason == DeferredReason.AUTHORIZATION_DENIED, "Unexpected reason: $reason")
                    } else {
                        assertEquals(RpcFailureKind.Unauthorized, assertIs<RpcFailure>(res.exceptionOrNull()).kind)
                    }
                }
                // 4. Malformed command payload (truncated JSON) -> fail closed via no-data ApplicationError (never Recorded) and absent on lookup
                val badCmdOpId = Batch14Support.op()
                val badCmdReply = bundle.lanBusiness.execute(
                    credsA,
                    MutationRequest(badCmdOpId, StockStreamingCommandsV2.COLLECTION, StoredBytes("{bad".encodeToByteArray())),
                )
                val badCmdDef = assertIs<MutationReply.Deferred>(badCmdReply, "Malformed command must fail closed")
                assertEquals(DeferredReason.STORAGE_UNCERTAIN, badCmdDef.reason, "Malformed command unexpected no-data ApplicationError mapping: ${badCmdDef.reason}")
                val badCmdLookup = bundle.lanBusiness.lookup(
                    credsA,
                    OperationIdentity(bundle.scope.branchId, badCmdOpId, DomainId(fx.actorA), 1, sha256("{bad".encodeToByteArray()).value),
                )
                assertIs<LookupReply.AbsentAtCurrentWriter>(badCmdLookup, "Malformed command must not be persisted on Master")
                // 5. snapshotBatch exact count & total payload bounds (0 items, 33 items > 32, > 65536 total bytes -> MALFORMED_REQUEST or RpcFailure)
                val skuReq = ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, after = null, limit = 5)))
                val bigPayloadReq = ReadRequest(LocalConfigurationProfile.QUERY, StoredBytes(ByteArray(32_769) { 0x20 }))
                for (badBatch in listOf(emptyList(), List(33) { skuReq }, listOf(bigPayloadReq, bigPayloadReq))) {
                    val res = runCatching { bundle.lanBusiness.snapshotBatch(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, badBatch) }
                    if (res.isSuccess) {
                        val reason = assertIs<LocalMasterChangesBatchReplyV1.Unavailable>(res.getOrThrow()).reason
                        assertTrue(reason == LocalMasterChangesFailureV1.MALFORMED_REQUEST || reason == LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, "Unexpected reason: $reason")
                    } else {
                        val ex = res.exceptionOrNull()
                        assertTrue(ex is RpcFailure || ex is IllegalArgumentException, "Expected RpcFailure or IllegalArgumentException, got $ex")
                    }
                }
                // 6. Oversized single query payload (65,537 > MAX_STORED_BYTES 65,536) -> refused cleanly at bounded StoredBytes profile!
                assertFailsWith<IllegalArgumentException> { StoredBytes(ByteArray(65_537) { 0x20 }) }

                // Master & C1 connection remain healthy after all malformed/oversized probes!
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsA, stockReq))
                exchange.putText("c1.l01.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
        } else {
            exchange.awaitText("c1.l01.done")
            val (credsB, tokensB) = Batch14Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch14Support.CASHIER_B_PASSWORD)
            try {
                assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(credsB))
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsB, stockReq))
                exchange.putText("c2.l01.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runL02(role: String, bundle: Batch14Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitFx(exchange)
        val skuReq = ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, after = null, limit = 5)))
        val stockReq = LocalStockCommands.quantities(DomainId(fx.skuA))
        if (role == "client1") {
            // 10 fill/drain/reconnect cycles while C2 concurrently runs 100 cash sales!
            val startMs = System.currentTimeMillis()
            exchange.awaitText("c2.l02.started")
            val lan = frozenActivePrivateLan()
            var completedCycles = 0
            while (completedCycles < 10) {
                var dir = bundle.rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                val (credsA, tokensA) = withTimeout(90_000L) {
                    while (true) {
                        if (!dir.isCurrent()) {
                            runCatching { bundle.rpc.recoverTransport() }
                            Batch14Support.connectWithRetry(bundle.rpc, RpcEndpoint(lan.localAddress, bundle.tcpPort))
                            dir = bundle.rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                        }
                        val signInAttempt = runCatching {
                            Batch14Support.signInDirect(dir, "cashier.a", Batch14Support.CASHIER_A_PASSWORD, explicitDeviceMove = true)
                        }
                        if (signInAttempt.isSuccess) return@withTimeout signInAttempt.getOrThrow()
                        val ex = signInAttempt.exceptionOrNull()
                        if (ex is IllegalStateException || ex is RpcFailure) {
                            runCatching { bundle.rpc.recoverTransport() }
                            Batch14Support.connectWithRetry(bundle.rpc, RpcEndpoint(lan.localAddress, bundle.tcpPort))
                            dir = bundle.rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                            delay(100)
                            continue
                        }
                        throw checkNotNull(ex)
                    }
                    @Suppress("UNREACHABLE_CODE")
                    error("unreachable")
                }
                var observedSnapshot = false
                try {
                    // Burst concurrent reads + snapshot/pull cycle on C1
                    var lastSnapDiag = "none"
                    try {
                        withTimeout(60_000L) {
                            while (true) {
                                val results = coroutineScope {
                                    List(6) {
                                        async {
                                            runCatching {
                                                dir.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null)
                                            }
                                        }
                                    }.awaitAll()
                                }
                                if (results.any { it.getOrNull() is LocalMasterChangesReplyV1.Snapshot }) {
                                    observedSnapshot = true
                                    break
                                }
                                lastSnapDiag = results.joinToString(",") { r ->
                                    r.fold(
                                        onSuccess = { it.toString() },
                                        onFailure = { "${it::class.simpleName}:${it.message}" },
                                    )
                                }
                                if (!dir.isCurrent() || results.all { it.exceptionOrNull() is RpcFailure || it.exceptionOrNull() is IllegalStateException }) {
                                    break
                                }
                                delay(200)
                            }
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        System.err.println("C1 L02 snapshot burst timed out after 60s on cycle ${completedCycles + 1}/10 (dirCurrent=${dir.isCurrent()}, last=$lastSnapDiag)")
                        throw t
                    }
                } finally {
                    runCatching { dir.logout(credsA) }
                    tokensA.destroy()
                }
                // Confirmed transport close & bounded reconnect ownership!
                bundle.rpc.recoverTransport()
                Batch14Support.connectWithRetry(bundle.rpc, RpcEndpoint(lan.localAddress, bundle.tcpPort))
                if (observedSnapshot) {
                    completedCycles++
                    System.err.println("C1 L02 completed cycle $completedCycles/10 at ${System.currentTimeMillis() - startMs}ms")
                }
            }
            System.err.println("C1 L02 done at ${System.currentTimeMillis() - startMs}ms")
            exchange.putText("c1.l02.done", "ok")
        } else {
            // C2 runs 100 genuine 1-unit SKU-A cash sales via LocalEndpointBranchGateway + retailPhysical!
            val startMs = System.currentTimeMillis()
            val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                bundle.gateway.signIn("cashier.b", Batch14Support.CASHIER_B_PASSWORD.toCharArray(), false),
            )
            var session: BranchUiSession = signedIn.session
            try {
                suspend fun ensureActiveSession(forceRefresh: Boolean = false) {
                    if (!forceRefresh && session.lifecycle?.value == LocalSessionLifecycle.ACTIVE && bundle.lanBusiness.isCurrent()) return
                    runCatching { session.logout() }
                    runCatching { session.close() }
                    if (!bundle.lanBusiness.isCurrent()) {
                        runCatching { bundle.reconnect() }
                    }
                    var lastReject: SignInFailure? = null
                    try {
                        withTimeout(90_000L) {
                            while (true) {
                                if (!bundle.lanBusiness.isCurrent()) {
                                    runCatching { bundle.reconnect() }
                                }
                                runCatching { bundle.gateway.retryCleanup() }
                                when (val reauthed = bundle.gateway.signIn("cashier.b", Batch14Support.CASHIER_B_PASSWORD.toCharArray(), true)) {
                                    is SignInResult.Authenticated -> {
                                        session = reauthed.session
                                        return@withTimeout
                                    }
                                    is SignInResult.Rejected -> {
                                        lastReject = reauthed.reason
                                        if (reauthed.reason == SignInFailure.UNAVAILABLE) {
                                            runCatching { bundle.reconnect() }
                                        }
                                        if (reauthed.reason !in setOf(
                                                SignInFailure.UNAVAILABLE,
                                                SignInFailure.RETRY_LATER,
                                                SignInFailure.SESSION_LIMIT,
                                                SignInFailure.AUTHENTICATION_UNRESOLVED,
                                            )
                                        ) {
                                            fail("C2 re-sign-in rejected: ${reauthed.reason}")
                                        }
                                        delay(500)
                                    }
                                }
                            }
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        fail("C2 ensureActiveSession timed out after 90s (lastReject=$lastReject, lifecycle=${session.lifecycle?.value}, dirCurrent=${bundle.lanBusiness.isCurrent()}): ${t.message}")
                    }
                }

                exchange.putText("c2.l02.started", "ok")
                val skuA = DomainId(fx.skuA)
                val ordersPage = assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT))).page
                val createForm = ordersPage.forms.single { it.action == LocalAction.ORDER_CREATE }
                val catalogRevision = (createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                    .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer).value
                val skuARef = ordersPage.records.single { it.reference.kind == LocalRecordKind.SKU && it.reference.id == skuA }.reference

                suspend fun readPageRetrying(query: LocalWorkflowQuery): LocalWorkflowPage {
                    var last: LocalReadResult? = null
                    var backoffMs = 250L
                    return try {
                        withTimeout(180_000L) {
                            while (true) {
                                ensureActiveSession()
                                when (val r = session.workflows.read(query)) {
                                    is LocalReadResult.Available -> return@withTimeout r.page
                                    is LocalReadResult.Unavailable -> {
                                        last = r
                                        System.err.println("C2 L02 readPage($query) retry: $r at ${System.currentTimeMillis() - startMs}ms")
                                        ensureActiveSession()
                                        delay(backoffMs)
                                        backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                    }
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            error("unreachable")
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        fail("readPageRetrying($query) timed out after 180s (last=$last): ${t.message}")
                    }
                }

                suspend fun stageWorkflowRetrying(intent: LocalCommandIntent, label: String) {
                    var last: LocalStageResult? = null
                    var backoffMs = 250L
                    try {
                        withTimeout(180_000L) {
                            while (true) {
                                ensureActiveSession()
                                when (val r = session.workflows.stage(intent)) {
                                    is LocalStageResult.Staged -> return@withTimeout
                                    is LocalStageResult.Uncertain -> {
                                        last = r
                                        ensureActiveSession()
                                        delay(backoffMs)
                                        backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                    }
                                    is LocalStageResult.NotStaged -> {
                                        if (r.problem in setOf(
                                                LocalServiceProblem.SESSION_ENDED,
                                                LocalServiceProblem.UNAVAILABLE,
                                                LocalServiceProblem.RETRY_LATER,
                                            )
                                        ) {
                                            last = r
                                            ensureActiveSession()
                                            delay(backoffMs)
                                            backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                        } else {
                                            fail("$label stage failed: $r")
                                        }
                                    }
                                }
                            }
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        fail("$label stageWorkflowRetrying timed out after 180s (last=$last): ${t.message}")
                    }
                }

                suspend fun ackRetrying(opId: OperationId, label: String) {
                    var last: LocalAcknowledgementResult? = null
                    var backoffMs = 250L
                    try {
                        withTimeout(180_000L) {
                            while (true) {
                                ensureActiveSession()
                                when (val r = session.workflows.acknowledgeRecorded(opId)) {
                                    is LocalAcknowledgementResult.Acknowledged -> return@withTimeout
                                    is LocalAcknowledgementResult.Unresolved -> {
                                        last = r
                                        ensureActiveSession()
                                        delay(backoffMs)
                                        backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                    }
                                }
                            }
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        fail("$label ackRetrying timed out after 180s (last=$last): ${t.message}")
                    }
                }

                suspend fun submitRetrying(opId: OperationId, label: String): LocalOperationResult.Recorded {
                    var last: LocalOperationResult? = null
                    var backoffMs = 250L
                    return try {
                        withTimeout(180_000L) {
                            while (true) {
                                ensureActiveSession()
                                when (val r = session.workflows.submit(opId)) {
                                    is LocalOperationResult.Recorded -> return@withTimeout r
                                    is LocalOperationResult.Unresolved -> {
                                        last = r
                                        System.err.println("C2 L02 $label submit retry: $r at ${System.currentTimeMillis() - startMs}ms")
                                        ensureActiveSession()
                                        delay(backoffMs)
                                        backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                        val looked = session.workflows.lookup(opId)
                                        if (looked is LocalOperationResult.Recorded) return@withTimeout looked
                                        last = looked
                                    }
                                    is LocalOperationResult.Pending -> {
                                        last = r
                                        ensureActiveSession()
                                        delay(backoffMs)
                                        backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                    }
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            error("unreachable")
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        fail("$label submitRetrying timed out after 180s (last=$last): ${t.message}")
                    }
                }

                suspend fun stagePhysical(request: LocalRetailPhysicalRequest): OperationId {
                    var last: LocalRetailPhysicalReply? = null
                    var backoffMs = 250L
                    return try {
                        withTimeout(180_000L) {
                            while (true) {
                                ensureActiveSession()
                                when (val r = session.retailPhysical.prepare(request)) {
                                    is LocalRetailPhysicalReply.Staged -> return@withTimeout r.value.operationId
                                    is LocalRetailPhysicalReply.Prepared -> {
                                        when (val staged = session.retailPhysical.stage(r.value)) {
                                            is LocalRetailPhysicalReply.Staged -> return@withTimeout staged.value.operationId
                                            is LocalRetailPhysicalReply.Unavailable -> {
                                                last = staged
                                                ensureActiveSession()
                                                delay(backoffMs)
                                                backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                            }
                                            else -> fail("stage($request) failed: $staged")
                                        }
                                    }
                                    is LocalRetailPhysicalReply.Unavailable -> {
                                        last = r
                                        ensureActiveSession()
                                        delay(backoffMs)
                                        backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                    }
                                    else -> fail("prepare($request) failed: $r")
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            error("unreachable")
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        fail("stagePhysical($request) timed out after 180s (last=$last): ${t.message}")
                    }
                }

                suspend fun continueSqlRetrying(opId: OperationId, label: String): LocalRetailPhysicalProgress {
                    var last: LocalRetailPhysicalReply? = null
                    var backoffMs = 250L
                    return try {
                        withTimeout(180_000L) {
                            while (true) {
                                ensureActiveSession()
                                when (val r = session.retailPhysical.continueSql(opId)) {
                                    is LocalRetailPhysicalReply.Progress -> return@withTimeout r.value
                                    is LocalRetailPhysicalReply.Unavailable -> {
                                        last = r
                                        System.err.println("C2 L02 $label continueSql retry: $r at ${System.currentTimeMillis() - startMs}ms")
                                        ensureActiveSession()
                                        delay(backoffMs)
                                        backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                    }
                                    else -> fail("$label continueSql failed: $r")
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            error("unreachable")
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        fail("$label continueSqlRetrying timed out after 180s (last=$last): ${t.message}")
                    }
                }

                suspend fun startPhysicalRetrying(opId: OperationId, lifetime: LocalRetailPhysicalLifetime, label: String): LocalRetailPhysicalInstruction {
                    var last: LocalRetailPhysicalReply? = null
                    var backoffMs = 250L
                    return try {
                        withTimeout(180_000L) {
                            while (true) {
                                ensureActiveSession()
                                when (val r = session.retailPhysical.start(opId, lifetime)) {
                                    is LocalRetailPhysicalReply.Instruction -> return@withTimeout r.value
                                    is LocalRetailPhysicalReply.Unavailable -> {
                                        last = r
                                        System.err.println("C2 L02 $label start retry: $r at ${System.currentTimeMillis() - startMs}ms")
                                        ensureActiveSession()
                                        delay(backoffMs)
                                        backoffMs = (backoffMs * 2L).coerceAtMost(2_000L)
                                    }
                                    else -> fail("$label start failed: $r")
                                }
                            }
                            @Suppress("UNREACHABLE_CODE")
                            error("unreachable")
                        }
                    } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
                        fail("$label startPhysicalRetrying timed out after 180s (last=$last): ${t.message}")
                    }
                }

                repeat(100) { idx ->
                    // Refresh RPC application session halfway through 100 physical sales so
                    // per-session LocalRpcPhysicalReplyRetention (1,024 slots) stays cleanly bounded.
                    if (idx == 50) {
                        System.err.println("C2 L02 forcing mid-run session refresh at idx=$idx (${System.currentTimeMillis() - startMs}ms)")
                        ensureActiveSession(forceRefresh = true)
                    }
                    val saleStartMs = System.currentTimeMillis()
                    val orderId = DomainId.random()
                    val createOp = OperationId.random()
                    stageWorkflowRetrying(
                        LocalCommandIntent(
                            createOp,
                            LocalAction.ORDER_CREATE,
                            createForm.version,
                            null,
                            listOf(
                                LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(orderId)),
                                LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catalogRevision)),
                                LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                                LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                            ),
                            LocalField.LINES,
                            listOf(
                                LocalInputLine(
                                    DomainId.random(),
                                    listOf(
                                        LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuARef)),
                                        LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                    ),
                                ),
                            ),
                        ),
                        "Sale #$idx ORDER_CREATE",
                    )
                    val created = submitRetrying(createOp, "Sale #$idx create")
                    assertEquals(LocalRecordedDecision.APPLIED, created.decision, "Sale #$idx create: ${created.message.english}")
                    ackRetrying(createOp, "Sale #$idx create")
                    val tCreate = System.currentTimeMillis() - saleStartMs

                    val beginOp = stagePhysical(LocalRetailPhysicalRequest.BeginCollection(orderId))
                    continueSqlRetrying(beginOp, "Sale #$idx begin")
                    ackRetrying(beginOp, "Sale #$idx begin")
                    val tBegin = System.currentTimeMillis() - saleStartMs

                    val orderDetail = readPageRetrying(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.ORDER, orderId)))
                    val collectionId = DomainId(
                        orderDetail.records.single { it.reference.kind == LocalRecordKind.ORDER && it.reference.id == orderId }
                            .values.single { it.label.english == "Collection ID" }.value.english,
                    )
                    val tReadOrd = System.currentTimeMillis() - saleStartMs

                    val lifetime = LocalRetailPhysicalLifetime()
                    val tStart: Long
                    val tRec: Long
                    val tApply: Long
                    try {
                        val startOp = stagePhysical(LocalRetailPhysicalRequest.Payment(collectionId))
                        val instruction = startPhysicalRetrying(startOp, lifetime, "Sale #$idx payment")
                        tStart = System.currentTimeMillis() - saleStartMs
                        assertEquals(Money(Currency.EGP, 11_400L), instruction.display.amount)
                        val recOp = instruction.display.recordingOperationId
                        assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                            instruction.capture(
                                LocalRetailObservation.CashReceived(
                                    LocalRetailEvidence(DomainId.random(), UtcInstant(Clock.System.now())),
                                    Money(Currency.EGP, 11_400L),
                                    Money(Currency.EGP, 0),
                                ),
                            ),
                        )
                        withTimeout(90_000L) {
                            delay(500)
                            var recoverBackoffMs = 300L
                            while (true) {
                                ensureActiveSession()
                                val prog = session.retailPhysical.recover(recOp)
                                if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                                if (prog is LocalRetailPhysicalReply.Unavailable) {
                                    System.err.println("C2 L02 sale #$idx recover retry: $prog at ${System.currentTimeMillis() - startMs}ms")
                                    ensureActiveSession()
                                    delay(recoverBackoffMs)
                                    recoverBackoffMs = (recoverBackoffMs * 2L).coerceAtMost(2_000L)
                                } else {
                                    delay(100)
                                }
                            }
                        }
                        tRec = System.currentTimeMillis() - saleStartMs
                        val applyOp = stagePhysical(LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
                        val applyProg = continueSqlRetrying(applyOp, "Sale #$idx apply")
                        assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applyProg.state)
                        ackRetrying(startOp, "Sale #$idx start")
                        ackRetrying(applyOp, "Sale #$idx apply")
                        tApply = System.currentTimeMillis() - saleStartMs
                    } finally {
                        lifetime.deny()
                    }

                    val colPage = readPageRetrying(LocalWorkflowQuery(LocalWorkflow.ORDERS, reference = LocalRecordReference(LocalRecordKind.COLLECTION, collectionId)))
                    val tReadCol = System.currentTimeMillis() - saleStartMs
                    val finalizeForm = colPage.forms.single { it.action == LocalAction.SALE_FINALIZE }
                    fun initialScalar(field: LocalField): LocalScalarValue =
                        checkNotNull(finalizeForm.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == field }.initialValue)
                    val finOp = OperationId.random()
                    stageWorkflowRetrying(
                        LocalCommandIntent(
                            finOp,
                            LocalAction.SALE_FINALIZE,
                            finalizeForm.version,
                            null,
                            listOf(
                                LocalScalarInput(LocalField.ORDER_ID, initialScalar(LocalField.ORDER_ID)),
                                LocalScalarInput(LocalField.COLLECTION_ID, initialScalar(LocalField.COLLECTION_ID)),
                                LocalScalarInput(LocalField.EXPECTED_COLLECTION_REVISION, initialScalar(LocalField.EXPECTED_COLLECTION_REVISION)),
                                LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, initialScalar(LocalField.EXPECTED_ORDER_REVISION)),
                                LocalScalarInput(LocalField.EXPECTED_RESERVATION_REVISION, initialScalar(LocalField.EXPECTED_RESERVATION_REVISION)),
                                LocalScalarInput(LocalField.AMOUNT, initialScalar(LocalField.AMOUNT)),
                                LocalScalarInput(LocalField.SALE_ID, initialScalar(LocalField.SALE_ID)),
                                LocalScalarInput(LocalField.STOCK_ISSUE_ID, initialScalar(LocalField.STOCK_ISSUE_ID)),
                            ),
                        ),
                        "Sale #$idx SALE_FINALIZE",
                    )
                    val finRec = submitRetrying(finOp, "Sale #$idx finalize")
                    assertEquals(LocalRecordedDecision.APPLIED, finRec.decision, "Sale #$idx finalize: ${finRec.message.english}")
                    ackRetrying(finOp, "Sale #$idx finalize")
                    val tFin = System.currentTimeMillis() - saleStartMs
                    System.err.println(
                        "C2 L02 sale #$idx (${idx + 1}/100) total=${tFin}ms " +
                            "(create=$tCreate begin=$tBegin readOrd=$tReadOrd start=$tStart rec=$tRec apply=$tApply readCol=$tReadCol) at ${System.currentTimeMillis() - startMs}ms",
                    )
                }
                System.err.println("C2 L02 done at ${System.currentTimeMillis() - startMs}ms")
                exchange.putText("c2.l02.done", "ok")
            } finally {
                runCatching { session.logout() }
                session.close()
            }
        }
    }

    private suspend fun runL03(role: String, bundle: Batch14Support.ClientBundle, exchange: LanFixtureExchange) {
        if (role == "client1") {
            val (creds1, tokens1) = Batch14Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch14Support.CASHIER_A_PASSWORD)
            val staleRefresh = tokens1.refresh.useBytes { OpaqueCredential(it) }
            // Refresh once so staleRefresh is a retired v1 refresh token.
            val refreshed = assertIs<LocalAuthenticationResult.Authenticated>(
                bundle.lanBusiness.refresh(LocalGatewayCredentials(bundle.lanBusiness.connectionId, tokens1.refresh)),
            )
            tokens1.destroy()
            val creds2 = LocalGatewayCredentials(bundle.lanBusiness.connectionId, refreshed.tokens.access)
            try {
                // Batch 1: 70 v2 CURRENT calls (within 128 quota) -> all succeed!
                repeat(70) { idx ->
                    val res = bundle.lanBusiness.current(creds2)
                    assertIs<LocalSessionViewResult.Current>(res, "Batch 1 CURRENT #$idx failed: $res")
                }
                // Wait past 10-second CURRENT_EXCHANGE_LIFETIME_SECONDS so renewable v2 CURRENT entries reclaim cleanly!
                delay(11_000L)
                // Batch 2: 70 MORE v2 CURRENT calls -> total 140 > 128 quota! Clean reclamation permits progress!
                repeat(70) { idx ->
                    val res = bundle.lanBusiness.current(creds2)
                    assertIs<LocalSessionViewResult.Current>(res, "Batch 2 CURRENT #$idx (>128 total after reclaim) failed: $res")
                }
                // Stale v1 REFRESH token MUST NOT gain time-based reissuance after the 10s v2 window!
                assertEquals(
                    LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED),
                    bundle.lanBusiness.refresh(LocalGatewayCredentials(bundle.lanBusiness.connectionId, staleRefresh)),
                )
                staleRefresh.destroy()
                // After logout, CURRENT immediately denies (never recovers an expired response!).
                assertEquals(LocalSignOutResult.Revoked, bundle.lanBusiness.logout(creds2))
                assertEquals(LocalSessionViewResult.Denied, bundle.lanBusiness.current(creds2))
                exchange.putText("c1.l03.done", "ok")
            } finally {
                refreshed.tokens.destroy()
            }
        } else {
            val (credsB, tokensB) = Batch14Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch14Support.CASHIER_B_PASSWORD)
            try {
                exchange.awaitText("c1.l03.done")
                assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(credsB))
                exchange.putText("c2.l03.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runL04(role: String, phase: String, bundle: Batch14Support.ClientBundle, exchange: LanFixtureExchange) {
        val fx = awaitFx(exchange)
        fun orderCmd(opId: OperationId, orderId: DomainId): MutationRequest =
            LocalCollectionStockCodecV2.command(
                opId,
                LocalCollectionStockRequestV2.CreateOrder(
                    orderId,
                    LocalOrderSelectionV1(
                        LocalSalesActivity.CLOTHING,
                        LocalSalesChannel.COUNTER,
                        Currency.EGP,
                        Revision(fx.catalogRevision),
                        listOf(LocalOrderLineV1(Batch14Support.id(), Batch14Support.id(), DomainId(fx.skuA), Batch14Support.qty(DomainId(fx.eachUnit), 1))),
                    ),
                ),
            )
        if (role == "client1" && phase == "initial") {
            val order1 = Batch14Support.id()
            val op1 = Batch14Support.op()
            val req1 = orderCmd(op1, order1)
            val (credsA, tokensA) = Batch14Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch14Support.CASHIER_A_PASSWORD)
            val rec1 = try {
                Batch14Support.committed(bundle.lanBusiness.execute(credsA, req1))
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
            val digest1 = semanticDigest(bundle.scope, DomainId(fx.actorA), req1.command, req1.payload)

            // Genuinely stage pending op2 in C1's durable encrypted actor-intent journal (without submitting)
            // so the candidate restart process recovers op2 directly from durable local storage.
            val order2 = Batch14Support.id()
            val op2 = Batch14Support.op()
            val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                bundle.gateway.signIn("cashier.a", Batch14Support.CASHIER_A_PASSWORD.toCharArray(), false),
            )
            val session = signedIn.session
            try {
                val checkoutPage = assertIs<LocalReadResult.Available>(
                    session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
                ).page
                val createForm = checkoutPage.forms.single { it.action == LocalAction.ORDER_CREATE }
                val catalogRev = (
                    createForm.fields.filterIsInstance<LocalFormField.Scalar>()
                        .single { it.field == LocalField.EXPECTED_CATALOG_REVISION }.initialValue as LocalScalarValue.Integer
                    ).value
                val skuRef = checkoutPage.records.single {
                    it.reference.kind == LocalRecordKind.SKU && it.reference.id == DomainId(fx.skuA)
                }.reference
                val staged = session.workflows.stage(
                    LocalCommandIntent(
                        op2,
                        LocalAction.ORDER_CREATE,
                        createForm.version,
                        null,
                        listOf(
                            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(order2)),
                            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(catalogRev)),
                            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.CLOTHING.name)),
                            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
                        ),
                        LocalField.LINES,
                        listOf(
                            LocalInputLine(
                                DomainId.random(),
                                listOf(
                                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(skuRef)),
                                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                                ),
                            ),
                        ),
                    ),
                )
                assertIs<LocalStageResult.Staged>(staged, "LAN-L04 durable stage(op2) failed: $staged")
                val pendingBeforeRestart = assertIs<LocalPendingResult.Available>(session.workflows.pending()).operations
                assertTrue(pendingBeforeRestart.any { it.operationId == op2 }, "Expected staged op2 in pending() before restart")
            } finally {
                runCatching { session.logout() }
                runCatching { session.close() }
            }
            exchange.putText("c1.l04.order1", order1.value)
            exchange.putText("c1.l04.order2", order2.value)
            exchange.putText("c1.l04.retained", "${op1.value}:${digest1.value}:${rec1.sequence.value}:${op2.value}")
            exchange.putText("c1.l04.pre-update-done", "ok")
        } else if (role == "client1" && phase == "candidate") {
            val order1 = DomainId(exchange.awaitText("c1.l04.order1"))
            val order2 = DomainId(exchange.awaitText("c1.l04.order2"))
            val parts = exchange.awaitText("c1.l04.retained").split(":")
            val op1 = OperationId(parts[0])
            val digest1 = parts[1]
            val seq1 = parts[2].toLong()
            val op2 = OperationId(parts[3])

            // 1. Candidate Client signs in via gateway, confirms op2 survived in durable pending(),
            // and submits + acknowledges the retained pending op2 cleanly!
            val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                bundle.gateway.signIn("cashier.a", Batch14Support.CASHIER_A_PASSWORD.toCharArray(), false),
            )
            val session = signedIn.session
            try {
                val pendingAfterRestart = assertIs<LocalPendingResult.Available>(session.workflows.pending()).operations
                assertTrue(pendingAfterRestart.any { it.operationId == op2 }, "Staged op2 must survive C1 restart in durable pending() journal")
                assertFalse(session.workflows.lookup(op2) is LocalOperationResult.Recorded, "Staged op2 must NOT auto-submit on restart")
                val submitted = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(op2))
                assertEquals(LocalRecordedDecision.APPLIED, submitted.decision, submitted.message.english)
                assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(op2))
                val pendingAfterAck = assertIs<LocalPendingResult.Available>(session.workflows.pending()).operations
                assertTrue(pendingAfterAck.none { it.operationId == op2 }, "Acknowledged op2 must leave pending()")
            } finally {
                runCatching { session.logout() }
                runCatching { session.close() }
            }

            val (credsA, tokensA) = Batch14Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch14Support.CASHIER_A_PASSWORD)
            try {
                // 2. Candidate Client recovers exact original op1 via lookup with identical sequence & zero duplicate!
                val found = assertIs<LookupReply.Found>(
                    bundle.lanBusiness.lookup(credsA, OperationIdentity(bundle.scope.branchId, op1, DomainId(fx.actorA), 1, digest1)),
                )
                assertTrue(found.result.committed)
                assertEquals(seq1, found.result.sequence.value)

                // Both op1's order and the durably recovered + submitted op2's order are readable!
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsA, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(order1))))
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsA, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(order2))))

                // 3. Incompatible schema/command version refuses cleanly with zero mutation!
                val badVersionOutcome = runCatching {
                    bundle.lanBusiness.execute(credsA, MutationRequest(Batch14Support.op(), CommandKey("sales.collection.stock", 99), StoredBytes("{}".encodeToByteArray())))
                }
                if (badVersionOutcome.isSuccess) {
                    val reason = assertIs<MutationReply.Deferred>(badVersionOutcome.getOrThrow()).reason
                    assertTrue(reason == DeferredReason.UNKNOWN_COMMAND || reason == DeferredReason.AUTHORIZATION_DENIED, "Unexpected reason: $reason")
                } else {
                    assertEquals(RpcFailureKind.Unauthorized, assertIs<RpcFailure>(badVersionOutcome.exceptionOrNull()).kind)
                }
                // 4. Rolling Client compatibility never relaxes current permissions (cost read remains denied!).
                val costReadOutcome = runCatching { bundle.lanBusiness.read(credsA, LocalStockCommands.costs(DomainId(fx.skuA))) }
                if (costReadOutcome.isFailure) {
                    assertEquals(RpcFailureKind.Unauthorized, assertIs<RpcFailure>(costReadOutcome.exceptionOrNull()).kind)
                } else {
                    assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(costReadOutcome.getOrThrow()).reason)
                }
                exchange.putText("c1.l04.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
        } else {
            val (credsB, tokensB) = Batch14Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch14Support.CASHIER_B_PASSWORD)
            try {
                exchange.awaitText("c1.l04.done")
                val order1 = DomainId(exchange.awaitText("c1.l04.order1"))
                // C2 remained continuously connected throughout C1 rolling update; OWN_ONLY still enforced!
                assertIs<LocalSessionViewResult.Current>(bundle.lanBusiness.current(credsB))
                val crossActorOrder = runCatching { bundle.lanBusiness.read(credsB, LocalOrderReadCodecV2.request(LocalOrderQueryV1.Order(order1))) }
                if (crossActorOrder.isFailure) {
                    assertEquals(RpcFailureKind.Unauthorized, assertIs<RpcFailure>(crossActorOrder.exceptionOrNull()).kind)
                } else {
                    when (val reply = crossActorOrder.getOrThrow()) {
                        is ReadReply.Unavailable -> Unit
                        is ReadReply.Data -> assertTrue(
                            LocalOrderReadCodecV2.decode(reply.payload).orders.isEmpty(),
                            "cashier.b must not read cashier.a's order",
                        )
                    }
                }
                assertIs<ReadReply.Data>(bundle.lanBusiness.read(credsB, LocalStockCommands.quantities(DomainId(fx.skuA))))
                exchange.putText("c2.l04.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }
}

private object Batch14Support {
    const val HEAD_LOGIN = "head.admin"
    const val HEAD_PASSWORD = "Head#Password2026"
    const val INSTALLER_PASSWORD = "Installer#Password2026"
    const val MASTER_LOGIN = "master.owner"
    const val MASTER_PASSWORD = "Master#Password2026"
    const val CASHIER_A_PASSWORD = "CashierA#Password2026"
    const val CASHIER_B_PASSWORD = "CashierB#Password2026"
    val effectiveFrom: UtcInstant = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")

    private val MASTER_ADMIN_ACTIONS = setOf(
        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
        SecurityAction.DEVICE_ADMINISTRATION,
        SecurityAction.INVENTORY_ADJUST,
        SecurityAction.CATALOG_ACTIVATE,
        SecurityAction.WAREHOUSE_CONFIGURE,
        SecurityAction.SUPPLIER_ADMINISTRATION,
        SecurityAction.PURCHASING_APPROVE,
        SecurityAction.OPENING_INVENTORY_APPROVE,
        SecurityAction.TENDER_CONFIGURE,
        SecurityAction.CASH_CONFIGURE,
        SecurityAction.CASH_OPEN,
        SecurityAction.CASH_MOVE,
        SecurityAction.CASH_READ,
        SecurityAction.CASH_CLOSE,
        SecurityAction.ORDER_CREATE,
        SecurityAction.ORDER_EDIT,
        SecurityAction.ORDER_READ,
        SecurityAction.COLLECTION_BEGIN,
        SecurityAction.COLLECTION_FINALIZE,
        SecurityAction.COLLECTION_FINALIZE_ZERO,
        SecurityAction.COLLECTION_ATTEST,
        SecurityAction.COLLECTION_RESOLVE,
        SecurityAction.INVENTORY_QUANTITY_READ,
        SecurityAction.INVENTORY_COST_READ,
        SecurityAction.CATALOG_READ,
    )

    private val MASTER_ACTIONS = MASTER_ADMIN_ACTIONS + setOf(
        SecurityAction.OPERATION_RESULT_RECOVERY,
        SecurityAction.PURCHASING_READ,
        SecurityAction.RETURN_RECEIPT_LOOKUP,
    )

    val CASHIER_ACTIONS: Set<SecurityAction> = setOf(
        SecurityAction.ORDER_CREATE,
        SecurityAction.ORDER_EDIT,
        SecurityAction.ORDER_READ,
        SecurityAction.COLLECTION_BEGIN,
        SecurityAction.COLLECTION_FINALIZE,
        SecurityAction.COLLECTION_FINALIZE_ZERO,
        SecurityAction.COLLECTION_ATTEST,
        SecurityAction.COLLECTION_RESOLVE,
        SecurityAction.CASH_OPEN,
        SecurityAction.CASH_MOVE,
        SecurityAction.CASH_READ,
        SecurityAction.CASH_CLOSE,
        SecurityAction.INVENTORY_QUANTITY_READ,
        SecurityAction.CATALOG_READ,
        SecurityAction.OPERATION_RESULT_RECOVERY,
    )

    fun id(): DomainId = DomainId.random()
    fun op(): OperationId = OperationId.random()
    fun money(minor: Long): Money = Money(Currency.EGP, minor)
    fun qty(unit: DomainId, value: Long): Quantity = Quantity(unit, value, 0)

    fun committed(reply: MutationReply): MutationReply.Recorded {
        val rec = assertIs<MutationReply.Recorded>(reply, "Expected Recorded(committed=true), got $reply")
        assertTrue(rec.committed, "Expected committed=true, got code=${rec.code}")
        return rec
    }

    suspend fun <T> retryOnBusyAuthority(label: String, block: suspend () -> LocalCompanyAuthorityResult<T>): T =
        withTimeout(15_000L) {
            while (true) {
                when (val r = block()) {
                    is LocalCompanyAuthorityResult.Value -> return@withTimeout r.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (r.nativeReason?.name == "BUSY") { delay(25); continue }
                        fail("$label failed: $r")
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }

    suspend fun retryOnBusyAdmin(label: String, block: suspend () -> LocalCredentialAdministrationResult) {
        withTimeout(15_000L) {
            while (true) {
                when (val r = block()) {
                    is LocalCredentialAdministrationResult.Applied -> return@withTimeout
                    LocalCredentialAdministrationResult.Busy -> { delay(25); continue }
                    else -> fail("$label failed: $r")
                }
            }
        }
    }

    fun createPrivateTestRoot(prefix: String): Path {
        val home = Path.of(System.getProperty("user.home"))
        return Files.createTempDirectory(home, prefix, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))).toRealPath()
    }

    fun deleteTree(path: Path) {
        if (!Files.exists(path)) return
        Files.walk(path).sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
    }

    fun destroyIfAlive(proc: Process) {
        if (proc.isAlive) { proc.destroyForcibly(); proc.waitFor(5, TimeUnit.SECONDS) }
    }

    class MasterNode(val root: Path) {
        val os = LanLinuxOriginalOs(root)
        val profile = SelfOwnedNativeProfileV1.LIVE
        val warnings = java.util.concurrent.CopyOnWriteArrayList<String>()
        val recentInfos = java.util.concurrent.ConcurrentLinkedDeque<String>()
        private val diagnostics = object : SelfOwnedMasterDiagnostics {
            override fun elapsedRealtimeMillis(): Long = DesktopSelfOwnedMasterDiagnostics.elapsedRealtimeMillis()
            override fun info(message: String) {
                if (!message.startsWith("LAN RPC authentication: stage=")) {
                    recentInfos.addLast(message)
                    while (recentInfos.size > 30) recentInfos.pollFirst()
                }
                DesktopSelfOwnedMasterDiagnostics.info(message)
            }
            override fun warn(message: String) {
                warnings.add(message)
                DesktopSelfOwnedMasterDiagnostics.warn(message)
            }
        }
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, diagnostics)
        lateinit var coordinates: SelfOwnedAllocationCoordinatesV1 private set
        lateinit var service: AndroidSelfOwnedMasterService private set
        lateinit var publications: LocalCompanyBusinessPublications private set
        var runtime: DesktopLocalBranchRuntime? = null
            private set
        private var opened: AndroidSelfOwnedMasterService? = null
        private var enrolled = false

        private fun <T> provisioner(block: (SelfOwnedDesktopProvisionerV2) -> T): T {
            val platform = DesktopSelfOwnedOriginalPlatform(os)
            val work = AndroidOwnedInstallationWork(checkNotNull(AndroidProvisionerProcessLease.acquire(profile)), platform.process)
            try {
                val environment = platform.captureEnvironment(work, profile, preparation = true)
                val registry = platform.provisionerRegistry(environment, work)
                registry.openNative()
                try {
                    return block(SelfOwnedDesktopProvisionerV2(environment, registry as SelfOwnedProvisionerRegistryStoreV2, platform.provisionerKeys(environment, registry, work), work))
                } finally { registry.closeNative() }
            } finally { runBlocking { withTimeout(30_000L) { work.requestClose { }.await() } } }
        }

        fun ownerAccount(actor: DomainId, devices: Set<DomainId>): LocalAccountProvisioning {
            val grants = MASTER_ACTIONS.flatMap { action ->
                val verbs = if (action in MASTER_ADMIN_ACTIONS) listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER) else listOf(PermissionVerb.PERFORM)
                verbs.map { verb -> PermissionGrant(Permission(action, verb), coordinates.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000), OwnerAccess.OWN_ONLY, actor) }
            }
            return LocalAccountProvisioning(actor, LocalLoginIdentifier(MASTER_LOGIN), ActivatedLocalPolicy(coordinates.scope, actor, Revision(0), grants, LocalSessionPolicy(4), ThrottlePolicy(), approvalPolicy = null), LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), devices)
        }

        fun employeeAccount(actor: DomainId, login: String, devices: Set<DomainId>, actions: Set<SecurityAction>): LocalAccountProvisioning {
            val grants = actions.map { action -> PermissionGrant(Permission(action, PermissionVerb.PERFORM), coordinates.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000), OwnerAccess.OWN_ONLY, actor) }
            return LocalAccountProvisioning(actor, LocalLoginIdentifier(login), ActivatedLocalPolicy(coordinates.scope, actor, Revision(0), grants, LocalSessionPolicy(3), ThrottlePolicy(), approvalPolicy = null), LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L), devices)
        }

        suspend fun installAndOpen(label: String) {
            val founding = LocalCompanyFoundingFactsV1(SelfOwnedCompanyFactsV1("Synthetic $label Company", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED), "Synthetic Head", HEAD_LOGIN, LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE, LocalCompanyHeadPurposeV1.entries.toSet())
            val company = provisioner { p -> p.completeNewCompanyAndHead(p.prepareNewCompanyAndHead(founding), INSTALLER_PASSWORD.toCharArray(), HEAD_PASSWORD.toCharArray()) }
            provisioner { p -> p.issueOriginalPreparation(p.prepareOriginalBranch("Synthetic $label Branch", company.rootFingerprint), "installer.one", INSTALLER_PASSWORD.toCharArray()) }
            val prepared = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(os, profile))
            coordinates = prepared.context.materialAtOpen.coordinates; prepared.context.close()
            val original = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val installing = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(original.context)).service
            opened = installing; service = installing
            val owner = ownerAccount(coordinates.firstActorId, setOf(coordinates.deviceId))
            val definition = installing.prepareOriginalDefinition(owner, Revision(1)).definition
            var outcome = installing.installOriginal(definition, HEAD_LOGIN, HEAD_PASSWORD.toCharArray(), MASTER_PASSWORD.toCharArray())
            if (outcome == LocalMasterInstallationOutcome.AcknowledgementPending) outcome = installing.resumeOriginalAcknowledgement()
            assertIs<LocalMasterInstallationOutcome.Installed>(outcome)
            assertTrue(installing.quiesceAndClose()); opened = null
            openOperational()
            val nextPolicy = ActivatedLocalPolicy(
                coordinates.scope, coordinates.firstActorId, Revision(1),
                owner.policy.grants + PermissionGrant(Permission(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, PermissionVerb.ADMINISTER), coordinates.scope, GrantEffect.ALLOW, PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000), OwnerAccess.OWN_ONLY, coordinates.firstActorId),
                owner.policy.sessionPolicy, owner.policy.throttlePolicy, owner.policy.approvalPolicy,
            )
            val oc = service.originalLocalClient()
            val pa = retryOnBusyAuthority("prep owner policy") { oc.prepareEmployeePolicy(id(), nextPolicy) }
            val ap = retryOnBusyAuthority("appr owner policy") { oc.approveEmployeePolicy(pa, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()) }
            retryOnBusyAdmin("act owner policy") { oc.activateEmployeePolicy(ap, nextPolicy) }
        }

        suspend fun openOperational() {
            check(opened == null)
            val operational = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(operational.context.readOriginalBusinessPublications()).value
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
            val signatureVerifier = NativeCompanyPublicationSignatureVerifier(publications.trust)
            val registry = LocalBranchCommerceRegistry(signatureVerifier, LocalCatalogReturnPolicySource(signatureVerifier), UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2, retailParticipants = physical, nativePublications = publications)
            val composed = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.fromOriginalContext(operational.context, registry.commands, registry.reads, physical, registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer))
            service = composed.service; opened = service
            assertTrue(physical.acquireRemoteOriginalOwner(service.originalLocalClient(), if (enrolled) DistributedPhysicalNativeAction.REOPEN_EXISTING else DistributedPhysicalNativeAction.ENROLL_ORIGINAL))
            runtime = checkNotNull(DesktopLocalBranchRuntime.connectOriginal(factory.owner, service, if (enrolled) LocalOriginalClientJournalAction.REOPEN_EXISTING else LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT, storage))
            enrolled = true
        }

        suspend fun reopenCold() {
            runtime?.close(); runtime = null
            assertTrue(checkNotNull(opened).quiesceAndClose()); opened = null
            openOperational()
        }

        suspend fun publishSignedSku(sku: LocalPublishedSkuV1): LocalSignedSkuV1 {
            val proposal = CompanyBusinessPublicationProposal(sku.company, CompanyBusinessPublicationKind.CATALOG_SKU_V1, sku.publicationId, sku.skuId, LocalConfigurationCodec.canonicalPublication(sku))
            val prep = retryOnBusyAuthority("prep sku") { publications.prepare(proposal) }
            val rev = retryOnBusyAuthority("rev sku") { publications.review(prep.originalActionId) }
            return retryOnBusyAuthority("appr sku") { publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()) }.readNativeCompanySku()
        }

        suspend fun publishSignedActivity(activities: Set<LocalSalesActivity>): LocalSignedCompanyActivityProfileV1 {
            val company = CompanyScope(coordinates.scope.organizationId, coordinates.scope.companyId)
            val proposal = LocalPublishedCompanyActivityProfileV1(company, id(), id(), Revision(1), activities).toNativeCompanyActivityProposal()
            val prep = retryOnBusyAuthority("prep act") { publications.prepare(proposal) }
            val rev = retryOnBusyAuthority("rev act") { publications.review(prep.originalActionId) }
            return retryOnBusyAuthority("appr act") { publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()) }.readNativeCompanyActivityProfile()
        }

        suspend fun <T> withActorClient(login: String, password: String, explicitDeviceMove: Boolean = false, block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T): T {
            val ep = checkNotNull(service.client); val conn = checkNotNull(service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(ep.signIn(conn, LocalLoginIdentifier(login), password.toCharArray(), explicitDeviceMove))
            val creds = LocalGatewayCredentials(conn, auth.tokens.access)
            return try { block(ep, creds) } finally { try { assertEquals(LocalSignOutResult.Revoked, ep.logout(creds)) } finally { auth.tokens.destroy() } }
        }

        suspend fun <T> withOwnerClient(block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T): T = withActorClient(MASTER_LOGIN, MASTER_PASSWORD, false, block)

        suspend fun close() {
            runCatching { runtime?.close() }; runtime = null
            opened?.let { svc ->
                for (attempt in 0 until 10) {
                    val closed = runCatching { svc.quiesceAndClose() }.getOrDefault(false)
                    if (closed) break
                    delay(100)
                }
            }
            opened = null
        }
    }

    class ThreeProcessCluster(
        val master: MasterNode,
        val exchange: LanFixtureExchange,
        val appScope: CoroutineScope,
        val actorA: DomainId,
        val actorB: DomainId,
        val procC1: Process,
        val procC2: Process,
        private val startHostAction: suspend () -> DesktopOriginalRpcHostOwner,
    ) {
        var host: DesktopOriginalRpcHostOwner? = null
            private set
        suspend fun startHost(): DesktopOriginalRpcHostOwner = startHostAction().also { host = it }
        suspend fun closeAll(root: Path, keepLogs: Boolean) = withContext(NonCancellable) {
            destroyIfAlive(procC1); destroyIfAlive(procC2)
            runCatching { host?.close() }
            runCatching { master.close() }
            appScope.cancel()
            if (!keepLogs) deleteTree(root)
        }
    }

    suspend fun startThreeProcessCluster(root: Path, mainClass: String, caseId: String, label: String): ThreeProcessCluster {
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
        val exchange = LanFixtureExchange(exchangeDir, 600_000L)
        exchangeRoots[exchange] = root
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(masterRoot)
        var procC1: Process? = null; var procC2: Process? = null
        try {
            master.installAndOpen(label)
            val mc = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(mc.recoverRpcMasterOriginal()).value
            exchange.put("master.sdk", masterSdk.copyWireBytes())
            exchange.putText("master.scope", master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" })

            val p1 = launchClientProcess(mainClass, caseId, "client1", "initial", root, "client1.log").also { procC1 = it }
            val p2 = launchClientProcess(mainClass, caseId, "client2", "initial", root, "client2.log").also { procC2 = it }
            val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid.initial", p1, p2).decodeToString().toLong()
            val c2Pid = awaitKeyCheckingProcesses(exchange, "client2.pid.initial", p1, p2).decodeToString().toLong()
            assertEquals(3, setOf(ProcessHandle.current().pid(), c1Pid, c2Pid).size)

            val deviceIds = mutableMapOf<String, DomainId>()
            for (role in listOf("client1", "client2")) {
                val sdk = LocalDevicePairingSdkIdentityV2.decode(awaitKeyCheckingProcesses(exchange, "$role.sdk", p1, p2))
                val action = retryOnBusyAuthority("$role prep") { mc.prepareSdkBoundDevicePairing(id(), sdk) }
                exchange.put("$role.challenge", action.challenge.copyWireBytes())
                val poss = LocalDevicePairingPossession.decode(awaitKeyCheckingProcesses(exchange, "$role.possession", p1, p2))
                val proved = retryOnBusyAuthority("$role prove") { mc.proveDevicePairingTarget(action, poss) }
                val approval = retryOnBusyAuthority("$role appr") { mc.approveDevicePairing(proved, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()) }
                retryOnBusyAdmin("$role admit") { mc.admitOriginalDevice(approval) }
                exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
                assertEquals(sdk.target.admission.deviceId, DomainId(awaitKeyCheckingProcesses(exchange, "$role.imported", p1, p2).decodeToString()))
                deviceIds[role] = sdk.target.admission.deviceId
            }
            val allDevices = setOf(master.coordinates.deviceId, checkNotNull(deviceIds["client1"]), checkNotNull(deviceIds["client2"]))
            val actorA = id(); val actorB = id()
            for ((actor, login, pw) in listOf(Triple(actorA, "cashier.a", CASHIER_A_PASSWORD), Triple(actorB, "cashier.b", CASHIER_B_PASSWORD))) {
                val acct = master.employeeAccount(actor, login, allDevices, CASHIER_ACTIONS)
                val reqId = id()
                val prep = retryOnBusyAuthority("prep $login") { mc.prepareEmployeeEnrollment(reqId, acct, true) }
                val conn = retryOnBusyAuthority("appr $login") { mc.approveEmployeeEnrollment(prep, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()) }
                retryOnBusyAdmin("prov $login") { conn.provisionAccount(reqId, acct, pw.toCharArray()) }
            }
            val startHostAction: suspend () -> DesktopOriginalRpcHostOwner = {
                val lan = frozenActivePrivateLan()
                val host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(master.factory.owner, appScope, master.service.originalLocalClient(), lan, false) {
                    Batch14LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
                }
                host.acquire(); host.start()
                exchange.putText("master.port", host.endpoint().port.toString())
                host
            }
            return ThreeProcessCluster(master, exchange, appScope, actorA, actorB, p1, p2, startHostAction)
        } catch (t: Throwable) {
            procC1?.let { destroyIfAlive(it) }; procC2?.let { destroyIfAlive(it) }
            runCatching { master.close() }; appScope.cancel(); throw t
        }
    }

    fun launchClientProcess(mainClass: String, caseId: String, role: String, phase: String, root: Path, logName: String): Process {
        val pb = ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-Xmx512m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            System.getProperty("java.class.path"),
            mainClass, caseId, role, phase, LanProcessNativeSupport.privateDirectory(root.resolve(role)).toString(), root.resolve("exchange").toString(),
        )
        pb.redirectErrorStream(true); pb.redirectOutput(root.resolve(logName).toFile())
        return pb.start()
    }

    private val exchangeRoots = java.util.concurrent.ConcurrentHashMap<LanFixtureExchange, Path>()

    suspend fun awaitKeyCheckingProcesses(
        exchange: LanFixtureExchange,
        key: String,
        vararg procs: Process,
        master: MasterNode? = null,
        timeoutMillis: Long = 900_000L,
    ): ByteArray {
        val logRoot = exchangeRoots[exchange]
        return try {
            withTimeout(timeoutMillis) {
                while (true) {
                    exchange.read(key)?.let { return@withTimeout it }
                    if (master != null && master.service.mode.value != LocalMasterLifecycleMode.OPERATIONAL) {
                        val rt = Runtime.getRuntime()
                        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L)
                        val maxMb = rt.maxMemory() / (1024L * 1024L)
                        val c1Log = runCatching { logRoot?.let { Files.readString(it.resolve("client1.log")).takeLast(2000) } }.getOrNull() ?: "(none)"
                        val c2Log = runCatching { logRoot?.let { Files.readString(it.resolve("client2.log")).takeLast(2000) } }.getOrNull() ?: "(none)"
                        val warns = master.warnings.takeLast(30).joinToString("\n")
                        val infos = master.recentInfos.joinToString("\n")
                        fail("Master left OPERATIONAL (mode=${master.service.mode.value}, heap=${usedMb}MB/${maxMb}MB) while awaiting '$key'\n--- MASTER WARN ---\n$warns\n--- MASTER INFO ---\n$infos\n--- C1 ---\n$c1Log\n--- C2 ---\n$c2Log")
                    }
                    for ((idx, p) in procs.withIndex()) {
                        if (!p.isAlive) {
                            val code = p.exitValue()
                            if (code != 0) {
                                val c1Log = runCatching { logRoot?.let { Files.readString(it.resolve("client1.log")).takeLast(4000) } }.getOrNull() ?: "(none)"
                                val c1CandLog = runCatching { logRoot?.let { Files.readString(it.resolve("client1-candidate.log")).takeLast(4000) } }.getOrNull() ?: "(none)"
                                val c2Log = runCatching { logRoot?.let { Files.readString(it.resolve("client2.log")).takeLast(4000) } }.getOrNull() ?: "(none)"
                                val warns = master?.warnings?.takeLast(20)?.joinToString("\n") ?: "(none)"
                                fail("Child client${idx + 1} exited (code=$code) while Master awaited '$key'\n--- MASTER WARN ---\n$warns\n--- C1 ---\n$c1Log\n--- C1-CAND ---\n$c1CandLog\n--- C2 ---\n$c2Log")
                            }
                        }
                    }
                    delay(50)
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }
        } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
            val c1Log = runCatching { logRoot?.let { Files.readString(it.resolve("client1.log")).takeLast(3000) } }.getOrNull() ?: "(none)"
            val c2Log = runCatching { logRoot?.let { Files.readString(it.resolve("client2.log")).takeLast(3000) } }.getOrNull() ?: "(none)"
            val warns = master?.warnings?.takeLast(20)?.joinToString("\n") ?: "(none)"
            val msg = "Timed out after ${timeoutMillis / 1000}s awaiting '$key' (mode=${master?.service?.mode?.value})\n--- MASTER WARN ---\n$warns\n--- C1 ---\n$c1Log\n--- C2 ---\n$c2Log"
            System.err.println(msg)
            fail(msg)
        }
    }

    fun finishClusterProcesses(root: Path, procC1: Process, procC2: Process, onKeepLogs: () -> Unit) {
        val ok1 = procC1.waitFor(180, TimeUnit.SECONDS)
        val ok2 = procC2.waitFor(180, TimeUnit.SECONDS)
        if (!ok1 || !ok2 || procC1.exitValue() != 0 || procC2.exitValue() != 0) {
            onKeepLogs()
            val c1Log = runCatching { Files.readString(root.resolve("client1.log")).takeLast(4000) }.getOrDefault("(none)")
            val c2Log = runCatching { Files.readString(root.resolve("client2.log")).takeLast(4000) }.getOrDefault("(none)")
            fail("Client failed (ok1=$ok1 e1=${if (ok1) procC1.exitValue() else -1}, ok2=$ok2 e2=${if (ok2) procC2.exitValue() else -1})\n--- C1 ---\n$c1Log\n--- C2 ---\n$c2Log")
        }
    }

    suspend fun setupRetailFixture(master: MasterNode, actorA: DomainId, actorB: DomainId, skuAQty: Long, skuACostMinor: Long, label: String): B14FixturePayload {
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val eachUnit = id(); val warehouseId = id(); val skuA = id(); val skuB = id(); val tenderCash = id()
        val drawerM = id(); val drawerA = id(); val drawerB = id()
        val cashM = id(); val cashA = id(); val cashB = id()
        val signedA = master.publishSignedSku(LocalPublishedSkuV1(company, id(), skuA, id(), Revision(1), Revision(0), LocalNamesV1("SKU-A", "أ"), "SKU-A", listOf("622900000001"), eachUnit, 0, LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(), listOf(LocalPriceV1(id(), Revision(1), "COUNTER", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")))), unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0))))
        val signedB = master.publishSignedSku(LocalPublishedSkuV1(company, id(), skuB, id(), Revision(1), Revision(0), LocalNamesV1("SKU-B", "ب"), "SKU-B", listOf("622900000002"), eachUnit, 0, LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(), listOf(LocalPriceV1(id(), Revision(1), "COUNTER", 0, qty(eachUnit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "100"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(id(), Revision(1), "VAT14", PercentageRate.parse("14")))), unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0))))
        val signedActivity = master.publishSignedActivity(setOf(LocalSalesActivity.CLOTHING))
        master.withOwnerClient { ep, creds ->
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "$label.init")))
            committed(ep.execute(creds, LocalBranchActivityCodecV1.activateInitial(op(), LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("WH", "مخزن"), true))))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouseId, true))))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedA)))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedB)))))
            val basisA = id(); val allocA = id()
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basisA, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(allocA, skuA, warehouseId, qty(eachUnit, skuAQty), money(skuACostMinor), false))))))))
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basisA, Revision(0), listOf(LocalStockItemVersion(skuA, null)), listOf(LocalGoodsReceiptLine(id(), allocA, id(), skuA, warehouseId, qty(eachUnit, skuAQty), null, null, null, LocalReceiptDisposition.RELEASED, money(skuACostMinor))), "$label.open.a"))))
            val basisB = id(); val allocB = id()
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basisB, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(allocB, skuB, warehouseId, qty(eachUnit, 10), money(60_000), false))))))))
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basisB, Revision(0), listOf(LocalStockItemVersion(skuB, null)), listOf(LocalGoodsReceiptLine(id(), allocB, id(), skuB, warehouseId, qty(eachUnit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(60_000))), "$label.open.b"))))
            for ((dId, dName, cust) in listOf(Triple(drawerM, "D-M", master.coordinates.firstActorId), Triple(drawerA, "D-A", actorA), Triple(drawerB, "D-B", actorB))) {
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureDrawer(dId, dName, Currency.EGP))))
                committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.ConfigureCustodian(cust))))
            }
            committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashM, drawerM, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 8, 1)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))
        }
        master.withActorClient("cashier.a", CASHIER_A_PASSWORD) { ep, creds ->
            committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashA, drawerA, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 8, 1)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))
        }
        val catalogRev = master.withOwnerClient { ep, creds ->
            checkNotNull(
                LocalConfigurationCodec.decodePage(
                    assertIs<ReadReply.Data>(
                        ep.read(creds, ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, limit = 5)))),
                    ).payload,
                ).catalogRevision,
            ).value
        }
        master.withActorClient("cashier.b", CASHIER_B_PASSWORD) { ep, creds ->
            committed(ep.execute(creds, LocalSalesCommands.cash(op(), LocalCashRequestV1.Open(cashB, drawerB, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 8, 1)), id(), money(100_000), LocalCashEvidenceV1(id(), effectiveFrom)))))
        }
        return B14FixturePayload(skuA.value, skuB.value, eachUnit.value, warehouseId.value, actorA.value, actorB.value, catalogRev)
    }

    class ClientBundle(
        val appScope: CoroutineScope,
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        var lanBusiness: LocalRpcRemoteDirectoryClient,
        val gateway: LocalEndpointBranchGateway,
        val scope: BranchScope,
        val tcpPort: Int,
        private val connectionFlow: MutableStateFlow<LocalRemoteBusinessClientConnection?>,
        private val deviceId: DomainId,
        private val caseId: String,
        private val localAddress: String,
    ) {
        suspend fun reconnect() {
            connectionFlow.value = null
            rpc.recoverTransport()
            connectWithRetry(rpc, RpcEndpoint(localAddress, tcpPort))
            val freshDir = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            lanBusiness = freshDir
            connectionFlow.value = localPairedClientConnection(
                freshDir, freshDir.connectionId, LocalClientDeviceIdentity(scope, deviceId),
                LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                acquirePhysicalBinding = { checkNotNull(journals.remotePhysicalBinding(rpc, freshDir)) },
            ) { freshDir.isCurrent() && journals.isCurrent() } as LocalRemoteBusinessClientConnection
        }

        suspend fun close() {
            withContext(NonCancellable) {
                runCatching { gateway.retryCleanup() }; runCatching { rpc.close() }; runCatching { journals.close() }; appScope.cancel()
            }
        }
    }

    suspend fun openClientBundle(caseId: String, role: String, phase: String, root: Path, exchange: LanFixtureExchange): ClientBundle {
        exchange.putText("$role.pid.$phase", ProcessHandle.current().pid().toString())
        val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
        val sp = exchange.awaitText("master.scope").split("/")
        val scope = BranchScope(DomainId(sp[0]), DomainId(sp[1]), DomainId(sp[2]))
        val rawPlatform = LanLinuxClientTargetPlatform(root)
        val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, root)
        val lan = frozenActivePrivateLan()

        val target: DesktopClientTargetHandle; val pairingActionId: DomainId; val deviceId: DomainId; val jAction: LocalPairedDeviceCredentialJournalAction
        if (phase == "initial") {
            target = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")))
            val sdk = target.acquireSdkIdentity(masterSdk.appId, "Frozen $caseId $role")
            exchange.put("$role.sdk", sdk.copyWireBytes())
            val ch = LocalDevicePairingChallenge.decode(exchange.await("$role.challenge"))
            exchange.put("$role.possession", target.respond(ch).copyWireBytes())
            val tr = LocalDevicePairingMasterTransfer.decode(exchange.await("$role.master-transfer"))
            val approved = target.importApprovedMaster(tr)
            pairingActionId = approved.originalPairingActionId; deviceId = approved.targetDeviceId
            exchange.putText("$role.pairing-action-id", pairingActionId.value)
            exchange.putText("$role.device-id", deviceId.value)
            exchange.putText("$role.imported", deviceId.value)
            jAction = LocalPairedDeviceCredentialJournalAction.ENROLL
        } else {
            val raw = DesktopDevicePairingTarget.openExisting(platform)
            pairingActionId = DomainId(exchange.awaitText("$role.pairing-action-id"))
            val expDev = DomainId(exchange.awaitText("$role.device-id"))
            val rec = raw.recoverApprovedMaster(pairingActionId); assertEquals(expDev, rec.targetDeviceId)
            deviceId = rec.targetDeviceId; target = DesktopClientTargetHandle(raw); jAction = LocalPairedDeviceCredentialJournalAction.REOPEN
        }
        val tcpPort = exchange.awaitText("master.port").toInt()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val rootOwner = Any()
        val custody = target.acquireCredentialJournalCustody(rootOwner, pairingActionId, jAction)
        val journals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
            DesktopPairedDeviceClientCredentials.acquireForActorIntents(rootOwner, custody, LanProcessJournalSupport.storage(root), actorIntentAction = jAction),
        ).credentials
        val rpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(appScope, target, pairingActionId, lan, { Batch14LoopbackTcpRpcPlatform.create(rawPlatform.identityStore()) }, {})
        rpc.acquire(); connectWithRetry(rpc, RpcEndpoint(lan.localAddress, tcpPort))
        val directory = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
        val intents = checkNotNull(journals.actorIntentSource(rpc))
        val connection = localPairedClientConnection(
            directory, directory.connectionId, LocalClientDeviceIdentity(scope, deviceId),
            LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
            profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
            acquirePhysicalBinding = { checkNotNull(journals.remotePhysicalBinding(rpc, directory)) },
        ) { directory.isCurrent() && journals.isCurrent() } as LocalRemoteBusinessClientConnection
        val connectionFlow = MutableStateFlow<LocalRemoteBusinessClientConnection?>(connection)
        val gateway = LocalEndpointBranchGateway.remoteBusiness(connectionFlow, journals.credentials, intents, null)
        return ClientBundle(appScope, rpc, journals, directory, gateway, scope, tcpPort, connectionFlow, deviceId, caseId, lan.localAddress)
    }

    suspend fun connectWithRetry(rpc: LocalOriginalRpcClientOwner, endpoint: RpcEndpoint) {
        var attempt = 0; var waitMs = 250L
        while (true) {
            if (attempt > 0) rpc.recoverTransport()
            try { rpc.connect(endpoint); return } catch (f: RpcFailure) {
                if (f.kind != RpcFailureKind.NotConnected || f.phase != RpcFailurePhase.Negotiation || f.executionEvidence != RpcExecutionEvidence.NotSent || ++attempt >= 8) throw f
                delay(waitMs); waitMs = minOf(8_000L, waitMs * 2L)
            }
        }
    }

    suspend fun signInDirect(dir: LocalRpcRemoteDirectoryClient, login: String, password: String, explicitDeviceMove: Boolean = false): Pair<LocalGatewayCredentials, LocalSessionTokens> {
        var last: Any? = null
        return try {
            withTimeout(60_000L) {
                while (true) {
                    if (!dir.isCurrent()) {
                        throw IllegalStateException("Directory client no longer current during signInDirect($login) (last=$last)")
                    }
                    val pw = password.toCharArray()
                    val attempt = try {
                        runCatching { dir.signIn(dir.connectionId, LocalLoginIdentifier(login), pw, explicitDeviceMove) }
                    } finally {
                        pw.fill('\u0000')
                    }
                    val ex = attempt.exceptionOrNull()
                    if (ex is RpcFailure && ex.kind == RpcFailureKind.Overloaded) {
                        last = ex
                        delay(100)
                        continue
                    }
                    if (ex != null) throw ex
                    when (val auth = attempt.getOrThrow()) {
                        is LocalAuthenticationResult.Authenticated ->
                            return@withTimeout LocalGatewayCredentials(dir.connectionId, auth.tokens.access) to auth.tokens
                        LocalAuthenticationResult.Unavailable -> {
                            last = auth
                            if (!dir.isCurrent()) {
                                throw IllegalStateException("Directory client became stale after Unavailable in signInDirect($login)")
                            }
                            delay(100)
                        }
                        is LocalAuthenticationResult.Denied -> {
                            if (auth.reason == LocalAuthenticationDenial.SERVICE_BUSY) {
                                last = auth
                                delay(100)
                            } else {
                                fail("Direct sign-in failed for $login: $auth (last=$last)")
                            }
                        }
                        else -> fail("Direct sign-in failed for $login: $auth (last=$last)")
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                error("unreachable")
            }
        } catch (t: kotlinx.coroutines.TimeoutCancellationException) {
            System.err.println("signInDirect($login) timed out after 60s (dirCurrent=${dir.isCurrent()}, last=$last)")
            throw t
        }
    }
}

private class Batch14LoopbackTcpTransportFactory : TransportFactory {
    override val descriptor: TransportDescriptor = TransportDescriptor(TransportKind.LAN, setOf(TransportCapability.DATA))
    override fun build(context: TransportContext): TransportPair = TransportPair(data = Batch14LoopbackTcpTransport(), discovery = null)
}

private class Batch14LoopbackTcpTransport : DataTransport, HasLocalTcpEndpoint {
    private val _tcpPort = MutableStateFlow<Int?>(null)
    private val incoming = Channel<RawConnection>(Channel.UNLIMITED)
    private val started = AtomicBoolean(false); private val closed = AtomicBoolean(false)
    @Volatile private var server: ServerSocket? = null
    override val type: TransportKind = TransportKind.LAN; override val priority: Int = 100
    override val tcpPort: StateFlow<Int?> = _tcpPort.asStateFlow()

    override suspend fun start(): Result<Unit> = withContext(Dispatchers.IO) {
        if (closed.get()) return@withContext Result.failure(IllegalStateException("Closed"))
        if (!started.compareAndSet(false, true)) return@withContext Result.success(Unit)
        val srv = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        server = srv; _tcpPort.value = srv.localPort
        Thread({
            while (!closed.get() && !srv.isClosed) {
                val sock = try { srv.accept() } catch (_: IOException) { break }
                sock.tcpNoDelay = true
                if (!incoming.trySend(Batch14TcpRawConnection(sock)).isSuccess) runCatching { sock.close() }
            }
        }, "pos-b14-tcp-accept-${srv.localPort}").apply { isDaemon = true; start() }
        Result.success(Unit)
    }

    override suspend fun stop() { started.set(false); runCatching { server?.close() }; server = null; _tcpPort.value = null }
    override fun canConnect(peer: InternalPeer): Boolean = peer.transportHints.any { it.type == TransportKind.LAN && (it.port ?: 0) > 0 }
    override suspend fun connect(peer: InternalPeer): RawConnection = withContext(Dispatchers.IO) {
        val port = peer.transportHints.firstOrNull { it.type == TransportKind.LAN && (it.port ?: 0) > 0 }?.port ?: error("No LAN port")
        val sock = Socket(); sock.tcpNoDelay = true; sock.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 10_000)
        Batch14TcpRawConnection(sock)
    }
    override fun incomingConnections(): Flow<RawConnection> = incoming.receiveAsFlow()
    override suspend fun close() { if (closed.compareAndSet(false, true)) { stop(); incoming.close() } }

    private class Batch14TcpRawConnection(private val socket: Socket) : RawConnection {
        private val _state = MutableStateFlow(ConnectionState.Connected)
        private val writeLock = Any(); private val finished = AtomicBoolean(false)
        override val state: StateFlow<ConnectionState> = _state.asStateFlow()
        override suspend fun write(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
            if (finished.get()) throw IllegalStateException("Closed")
            synchronized(writeLock) { val out = socket.getOutputStream(); out.write(bytes); out.flush() }
        }
        override fun read(): Flow<ByteArray> = flow {
            val input = socket.getInputStream(); val buf = ByteArray(65_536)
            while (true) {
                val n = try { input.read(buf) } catch (_: IOException) { -1 }
                if (n < 0) break; if (n > 0) emit(buf.copyOf(n))
            }
            _state.value = ConnectionState.Closed
        }.flowOn(Dispatchers.IO)
        override suspend fun close() {
            withContext(Dispatchers.IO) {
                if (!finished.compareAndSet(false, true)) return@withContext
                _state.value = ConnectionState.Closed; runCatching { socket.shutdownOutput() }; runCatching { socket.close() }
            }
        }
    }
}

private object Batch14LoopbackTcpRpcPlatform {
    @Suppress("UNCHECKED_CAST")
    fun create(store: JvmSecureIdentityStore): RpcPlatform {
        val constructor = Class.forName("dev.p2pkit.rpc.RpcPlatform").getConstructor(Function1::class.java)
        val factory: (Any) -> P2pKit = { settings ->
            P2pKit.create {
                settings.javaClass.getMethod("configure", P2pKitBuilder::class.java).invoke(settings, this)
                val tb = P2pKitBuilder::class.java.getMethod("getTransportsBuilder\$p2p_core").invoke(this) as TransportsBuilder
                (TransportsBuilder::class.java.getMethod("getRegistrations\$p2p_core").invoke(tb) as MutableList<Any>).clear()
                jvmSecureIdentityStore(store)
                transports { register(Batch14LoopbackTcpTransportFactory()) }
                networkProvisioning { jvm() }
            }
        }
        return constructor.newInstance(factory) as RpcPlatform
    }
}

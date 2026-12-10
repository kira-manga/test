package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.inventory.store.LocalStockCommands
import com.ukkera.pos.inventory.store.LocalStockQueries
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.*

/**
 * Frozen LAN Master-Client acceptance suite (Batch 11A, Issue #223 / Sub-Issue #610):
 * - `LAN-C09`: Private cursor/cache invalidation and scope binding (different actor, different
 *   branch/company/environment, role/session change, changed/truncated cursor, retired-audience callback).
 * - `LAN-C10`: Snapshot/pull cancellation and failed read release no partial data (caller cancellation,
 *   storage failure/corruption + clean recovery, exact-context retirement, authoritative revocation).
 * - `LAN-C13`: Cursor binds complete actual scope and normalized query (all 10 isolated binding changes,
 *   canonical equivalence positive check, future/contradictory/truncated/malformed progress, restricted
 *   `KITCHEN` profile widening refusal).
 * - `LAN-C14`: Expected-cut paging rejects branch advancement (same cut different page selector, cut
 *   advanced between pages with automatic S1 recovery `00,01,02,03,05,06,07` qty sum `34`, current
 *   binding change between pages).
 * - `LAN-C15`: Unchanged projection still needs current protected authority (permitted `Unchanged`,
 *   read grant revoked, session revoked, display audience withdrawn + delayed old `Unchanged` response,
 *   device withdrawn — all at unchanged data with 0 business mutations).
 *
 * Three genuine OS JVM processes (`Master`, `Client 1`, `Client 2`) over real P2pKit loopback TCP RPC.
 */
class FrozenLanC09C10C13C14C15ThreeProcessNativeSupportingTest {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanC09C10C13C14C15ClientProcessMain"

    @Test
    fun frozenLanC09PrivateCursorCacheInvalidationAndScopeBinding() = runBlocking {
        val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c09-")
        var keepLogs = false
        val cluster = Batch11Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-C09",
            label = "C09",
            actionsA = Batch11Support.CASHIER_ACTIONS,
            actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
        )
        try {
            val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c09")
            cluster.exchange.putText(
                "fixture.fpages",
                Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
            )
            cluster.startHost()

            // Wait for C1 to acquire authentic cursorA and share its serialized wire bytes with C2.
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c09.cursor-shared", cluster.procC1, cluster.procC2)

            // Wait for C2 to verify permitted cross-actor CURSOR_EXPIRED before Master narrows B's policy.
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c09.cross-actor-expired", cluster.procC1, cluster.procC2)

            // Narrow cashier.b policy (policyRevision=1): remove INVENTORY_QUANTITY_READ while keeping CATALOG_READ.
            val narrowedB = cluster.master.employeePolicy(
                actor = cluster.actorB,
                actions = setOf(SecurityAction.CATALOG_READ),
                policyRevision = Revision(1),
            )
            cluster.master.activatePolicy(narrowedB)
            cluster.exchange.putText("master.c09.b-narrowed", "ok")

            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c09.b-denied-and-catalog-ok", cluster.procC1, cluster.procC2)

            // Wait for C1 to verify successor session + wrong scope + tampered/malformed cursor.
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c09.ready-for-narrow-a", cluster.procC1, cluster.procC2)

            // Narrow cashier.a policy (policyRevision=1): remove INVENTORY_QUANTITY_READ.
            val narrowedA = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = setOf(SecurityAction.CATALOG_READ),
                policyRevision = Revision(1),
            )
            cluster.master.activatePolicy(narrowedA)
            cluster.exchange.putText("master.c09.a-narrowed", "ok")

            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c09.a-denied-verified", cluster.procC1, cluster.procC2)

            // Hold next outbound response from Master to C1 so C1 can retire its private audience mid-flight.
            val (entered, release) = cluster.serverGate.armHoldNextOutbound()
            cluster.exchange.putText("master.c09.hold-armed", "ok")
            withTimeout(30_000L) { entered.await() }
            cluster.exchange.putText("master.c09.response-held", "ok")
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c09.audience-retired", cluster.procC1, cluster.procC2)
            release.complete(Unit)

            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c09.done", cluster.procC1, cluster.procC2)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c09.done", cluster.procC1, cluster.procC2)

            // Verify zero business mutations occurred on Master (S0 qty sum still 28).
            cluster.master.withOwnerClient { ep, creds ->
                val sum = (1..7).sumOf { idx ->
                    val data = assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuIds[idx])))
                    LocalStockQueries.decodeQuantities(data.payload).rows.sumOf { it.onHand.scaled }
                }
                assertEquals(28L, sum, "LAN-C09 must perform zero business mutations")
            }

            Batch11Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch11Support.destroyIfAlive(cluster.procC1)
            Batch11Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch11Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanC10SnapshotPullCancellationAndFailedReadNoPartialData() = runBlocking {
        val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c10-")
        var keepLogs = false
        val cluster = Batch11Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-C10",
            label = "C10",
            actionsA = Batch11Support.CASHIER_ACTIONS,
            actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
        )
        try {
            val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c10")
            cluster.exchange.putText(
                "fixture.fpages",
                Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
            )
            cluster.startHost()

            // Variant 1: Caller cancellation while response is held on Master after storage read.
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c10.ready-v1", cluster.procC1, cluster.procC2)
            val (v1Entered, v1Release) = cluster.serverGate.armHoldNextOutbound()
            cluster.exchange.putText("master.c10.v1-armed", "ok")
            withTimeout(30_000L) { v1Entered.await() }
            cluster.exchange.putText("master.c10.v1-held", "ok")
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c10.v1-cancelled", cluster.procC1, cluster.procC2)
            v1Release.complete(Unit)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c10.v1-done", cluster.procC1, cluster.procC2)

            // Variant 2: Storage corruption at head journal_envelope -> explicit STORAGE_UNCERTAIN (never empty/Unchanged),
            // run inside an isolated child OS JVM Master process so any native fail-closed halt(70) during
            // tampered-DB close stays isolated from the Gradle test orchestrator JVM, then restore cleanly from snapshot.
            val headSeqBeforeCorrupt = cluster.master.inspectJournalWindow(1L, Long.MAX_VALUE).maxSequence
            assertTrue(headSeqBeforeCorrupt > 0L)
            cluster.host?.close()
            cluster.master.reopenCold()
            cluster.master.close()
            val cleanMasterBackup = root.resolve("master-c10-clean-backup")
            Batch11Support.copyDirectorySnapshot(cluster.master.root, cleanMasterBackup)
            val corruptMasterProc = ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx768m",
                "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
                "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
                "-cp",
                System.getProperty("java.class.path"),
                FrozenLanC10CorruptMasterProcess::class.java.name,
                headSeqBeforeCorrupt.toString(),
                root.toAbsolutePath().toString(),
            ).apply {
                redirectErrorStream(true)
                redirectOutput(root.resolve("master-c10-v2-corrupt.log").toFile())
            }.start()
            try {
                Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c10.v2-storage-uncertain-observed", cluster.procC1, cluster.procC2)
                val exited = corruptMasterProc.waitFor(45, TimeUnit.SECONDS)
                if (!exited) {
                    Batch11Support.destroyIfAlive(corruptMasterProc)
                } else {
                    val code = corruptMasterProc.exitValue()
                    assertTrue(code == 0 || code == 70, "C10 corrupt master child exited unexpectedly with code=$code")
                }
            } finally {
                Batch11Support.destroyIfAlive(corruptMasterProc)
            }

            // Restore the exact clean closed Master directory snapshot before reopening operationally.
            Batch11Support.restoreDirectorySnapshot(cleanMasterBackup, cluster.master.root)
            cluster.master.openOperational()
            cluster.restartHost() // publishes master.port.2
            cluster.exchange.putText("master.c10.v2-restored", "ok")
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c10.v2-recovered", cluster.procC1, cluster.procC2)

            // Variant 3: Exact-context retirement while response is held on Master, followed by fresh replacement context.
            val (v3Entered, v3Release) = cluster.serverGate.armHoldNextOutbound()
            cluster.exchange.putText("master.c10.v3-armed", "ok")
            withTimeout(30_000L) { v3Entered.await() }
            cluster.exchange.putText("master.c10.v3-held", "ok")
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c10.v3-retired", cluster.procC1, cluster.procC2)
            v3Release.complete(Unit)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c10.v3-done", cluster.procC1, cluster.procC2)

            // Variant 4: Authoritative revocation (Master revokes cashier.b read grant while C2 read is suspended/retried).
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c10.v4-ready", cluster.procC1, cluster.procC2)
            val (v4Entered, v4Release) = cluster.serverGate.armHoldNextOutbound()
            cluster.exchange.putText("master.c10.v4-armed", "ok")
            withTimeout(30_000L) { v4Entered.await() }
            val revokedB = cluster.master.employeePolicy(
                actor = cluster.actorB,
                actions = setOf(SecurityAction.CATALOG_READ),
                policyRevision = Revision(1),
            )
            cluster.master.activatePolicy(revokedB)
            cluster.exchange.putText("master.c10.v4-revoked", "ok")
            v4Release.complete(Unit)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c10.v4-done", cluster.procC1, cluster.procC2)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c10.all-done", cluster.procC1, cluster.procC2)

            // Confirm business state remains completely intact (S0 qty sum 28).
            cluster.master.withOwnerClient { ep, creds ->
                val sum = (1..7).sumOf { idx ->
                    val data = assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuIds[idx])))
                    LocalStockQueries.decodeQuantities(data.payload).rows.sumOf { it.onHand.scaled }
                }
                assertEquals(28L, sum, "LAN-C10 must leave M business state intact")
            }

            Batch11Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch11Support.destroyIfAlive(cluster.procC1)
            Batch11Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch11Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanC13CursorBindsCompleteActualScopeAndNormalizedQuery() = runBlocking {
        val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c13-")
        var keepLogs = false
        val cluster = Batch11Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-C13",
            label = "C13",
            actionsA = Batch11Support.CASHIER_ACTIONS,
            actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
        )
        try {
            val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c13")
            cluster.exchange.putText(
                "fixture.fpages",
                Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
            )
            cluster.startHost()

            // Wait for C1 to verify isolated field mutations, canonical equivalence, malformed/future/contradictory
            // progress, and restricted KITCHEN profile widening refusal.
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c13.ready-for-policy-bump", cluster.procC1, cluster.procC2)

            // Real policy revision bump (0 -> 1) keeping CATALOG_READ + INVENTORY_QUANTITY_READ for cashier.a.
            val bumpedA = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = Batch11Support.CASHIER_ACTIONS,
                policyRevision = Revision(1),
            )
            cluster.master.activatePolicy(bumpedA)
            cluster.exchange.putText("master.c13.policy-bumped", "ok")

            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c13.done", cluster.procC1, cluster.procC2)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c13.done", cluster.procC1, cluster.procC2)

            Batch11Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch11Support.destroyIfAlive(cluster.procC1)
            Batch11Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch11Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanC14ExpectedCutPagingRejectsBranchAdvancement() = runBlocking {
        val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c14-")
        var keepLogs = false
        val cluster = Batch11Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-C14",
            label = "C14",
            actionsA = Batch11Support.CASHIER_ACTIONS,
            actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
        )
        try {
            val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c14")
            cluster.exchange.putText(
                "fixture.fpages",
                Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
            )
            cluster.startHost()

            // C1 completes Variant 1 (same-cut multi-page at S0) and opens Page 1 of Variant 2 at S0.
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c14.v2-page1-at-s0", cluster.procC1, cluster.procC2)

            // Master advances branch from S0 -> S1 (insert00 qty 10, deactivate/zero 04 -> qty sum 34).
            Batch11Support.commitFPagesS0ToS1(cluster.master, fx, "c14")
            cluster.exchange.putText("master.c14.s1-committed", "ok")

            // C1 observes CURSOR_EXPIRED for Page 2 with expectedCut=S0, discards stale S0, reacquires S1 (00..07 minus 04, sum=34).
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c14.v3-page1-at-s1", cluster.procC1, cluster.procC2)

            // Variant 3: Change current authorization binding (policyRevision 0 -> 1) between Page 1 and Page 2 at S1.
            val bumpedA = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = Batch11Support.CASHIER_ACTIONS,
                policyRevision = Revision(1),
            )
            cluster.master.activatePolicy(bumpedA)
            cluster.exchange.putText("master.c14.v3-policy-bumped", "ok")

            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c14.done", cluster.procC1, cluster.procC2)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c14.done", cluster.procC1, cluster.procC2)

            Batch11Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch11Support.destroyIfAlive(cluster.procC1)
            Batch11Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch11Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanC15UnchangedProjectionNeedsCurrentAuthority() = runBlocking {
        val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c15-")
        var keepLogs = false
        val cluster = Batch11Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-C15",
            label = "C15",
            actionsA = Batch11Support.CASHIER_ACTIONS,
            actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
        )
        try {
            val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c15")
            cluster.exchange.putText(
                "fixture.fpages",
                Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
            )
            val seqBefore = cluster.master.inspectJournalWindow(1L, Long.MAX_VALUE).maxSequence
            cluster.startHost()

            // Variant 1: C1 repeats permitted Unchanged pulls on unchanged S0.
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c15.v1-unchanged-ok", cluster.procC1, cluster.procC2)

            // Variant 2: Revoke cashier.a INVENTORY_QUANTITY_READ while business data stays unchanged.
            val withoutStockA = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = setOf(SecurityAction.CATALOG_READ),
                policyRevision = Revision(1),
            )
            cluster.master.activatePolicy(withoutStockA)
            cluster.exchange.putText("master.c15.v2-grant-revoked", "ok")
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c15.v2-denied-ok", cluster.procC1, cluster.procC2)

            // Restore cashier.a INVENTORY_QUANTITY_READ (policyRevision=2) for Variants 3 & 4.
            val restoredA = cluster.master.employeePolicy(
                actor = cluster.actorA,
                actions = Batch11Support.CASHIER_ACTIONS,
                policyRevision = Revision(2),
            )
            cluster.master.activatePolicy(restoredA)
            cluster.exchange.putText("master.c15.v2-grant-restored", "ok")

            // Variant 3 (session revoked via logout) + Variant 4 (display audience withdrawn while Unchanged held).
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c15.v4-ready", cluster.procC1, cluster.procC2)
            val (v4Entered, v4Release) = cluster.serverGate.armHoldNextOutbound()
            cluster.exchange.putText("master.c15.v4-armed", "ok")
            withTimeout(30_000L) { v4Entered.await() }
            cluster.exchange.putText("master.c15.v4-held", "ok")
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c15.v4-audience-retired", cluster.procC1, cluster.procC2)
            v4Release.complete(Unit)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c15.done", cluster.procC1, cluster.procC2)

            // Variant 5: Device C2 withdrawn while business data stays unchanged.
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c15.v5-unchanged-ok", cluster.procC1, cluster.procC2)
            cluster.master.withOwnerClient { _, ownerCreds ->
                val admin = cluster.master.service.administration as LocalMasterEndpoint
                Batch11Support.retryOnBusyAdmin("revoke deviceC2") {
                    admin.revokeDevice(ownerCreds, Batch11Support.id(), cluster.deviceC2, Revision(0))
                }
            }
            cluster.exchange.putText("master.c15.v5-device-revoked", "ok")
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c15.done", cluster.procC1, cluster.procC2)

            // Confirm 0 business journal events were added during all repeated observations & revocations.
            val seqAfter = cluster.master.inspectJournalWindow(1L, Long.MAX_VALUE).maxSequence
            assertEquals(seqBefore, seqAfter, "LAN-C15 must produce zero business journal mutations")

            Batch11Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            runCatching { cluster.host?.close() }
            Batch11Support.destroyIfAlive(cluster.procC1)
            Batch11Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch11Support.deleteTree(root)
        }
    }
}

object FrozenLanC09C10C13C14C15ClientProcessMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 5) { "Expected 5 args, got ${args.toList()}" }
        val caseId = args[0]
        val role = args[1]
        val phase = args[2]
        val root = Path.of(args[3])
        val exchange = LanFixtureExchange(Path.of(args[4]), 360_000L)
        runBlocking {
            val bundle = Batch11Support.openClientBundle(caseId, role, phase, root, exchange)
            try {
                when (caseId) {
                    "LAN-C09" -> runC09(role, bundle, exchange)
                    "LAN-C10" -> runC10(role, root, bundle, exchange)
                    "LAN-C13" -> runC13(role, root, bundle, exchange)
                    "LAN-C14" -> runC14(role, bundle, exchange)
                    "LAN-C15" -> runC15(role, bundle, exchange)
                    else -> error("Unknown caseId=$caseId")
                }
            } finally {
                bundle.close()
            }
        }
    }

    private suspend fun awaitSkus(exchange: LanFixtureExchange): List<DomainId> {
        val payload = Json.decodeFromString(B11FPagesFixturePayload.serializer(), exchange.awaitText("fixture.fpages"))
        return payload.skuIds.map { DomainId(it) }
    }

    private suspend fun runC09(role: String, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val skuIds = awaitSkus(exchange)
        val stockReq = LocalStockCommands.quantities(skuIds[1])
        val skuReq = Batch11Support.skuPageRequest(limit = 3)
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            val snapA = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
            )
            val cursorA = snapA.cursor
            assertEquals(1L, LocalStockQueries.decodeQuantities(snapA.data.payload).rows.sumOf { it.onHand.scaled })
            val cursorJson = Json.encodeToString(LocalMasterChangeCursorV1.serializer(), cursorA)
            exchange.putText("c1.c09.cursor-json", cursorJson)
            exchange.putText("c1.c09.cursor-shared", "ok")

            // Variant 2: Different branch/company/environment scope -> CURSOR_EXPIRED for permitted caller.
            val wrongScopeCursor = cursorA.copy(scope = BranchScope(Batch11Support.id(), Batch11Support.id(), Batch11Support.id()))
            val wrongScopeReply = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, wrongScopeCursor),
            )
            assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, wrongScopeReply.reason)

            // Variant 4: Changed/tampered/future/contradictory/truncated cursor -> MALFORMED_REQUEST (never CURSOR_EXPIRED).
            val tamperedDigest = PayloadDigest("f".repeat(64).takeIf { it != cursorA.journalHash.value } ?: "e".repeat(64))
            val tamperedReply = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, cursorA.copy(journalHash = tamperedDigest)),
            )
            assertEquals(LocalMasterChangesFailureV1.MALFORMED_REQUEST, tamperedReply.reason)

            val futureReply = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, cursorA.copy(sequence = JournalSequence(cursorA.sequence.value + 5))),
            )
            assertEquals(LocalMasterChangesFailureV1.MALFORMED_REQUEST, futureReply.reason)

            val truncatedBytes = cursorJson.substring(0, cursorJson.length / 2)
            assertFailsWith<Exception> {
                Json.decodeFromString(LocalMasterChangeCursorV1.serializer(), truncatedBytes)
            }

            // Wait for Master's cashier.b policy narrowing & C2 checks to complete before writing new session events.
            exchange.awaitText("c2.c09.b-denied-and-catalog-ok")

            // Variant 3: Role/session change -> logout + fresh successor session; old cursorA must yield CURSOR_EXPIRED.
            assertEquals(LocalSignOutResult.Revoked, bundle.lanBusiness.logout(credsA))
            tokensA.destroy()

            val (credsA2, tokensA2) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            val oldCursorAfterSessionChange = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                bundle.lanBusiness.pull(credsA2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, cursorA),
            )
            assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, oldCursorAfterSessionChange.reason)

            val freshSnapA2 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
            )
            val cursorA2 = freshSnapA2.cursor
            assertNotEquals(cursorA.sessionId, cursorA2.sessionId)

            exchange.putText("c1.c09.ready-for-narrow-a", "ok")
            exchange.awaitText("master.c09.a-narrowed")

            // After Master drops INVENTORY_QUANTITY_READ from cashier.a, pulling with cursorA2 must DENY (not CURSOR_EXPIRED).
            Batch11Support.assertChangesDeniedByAuthority("LAN-C09 c1 pull after narrowing") {
                bundle.lanBusiness.pull(credsA2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, cursorA2)
            }

            // Shared catalog read still works within separately allowed branch scope.
            val catalogSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
            )
            assertEquals(3, LocalConfigurationCodec.decodePage(catalogSnap.data.payload).items.size)
            exchange.putText("c1.c09.a-denied-verified", "ok")

            // Retire private audience while a catalog pull response is held on Master.
            exchange.awaitText("master.c09.hold-armed")
            val delayedJob = CoroutineScope(Dispatchers.Default).async {
                runCatching {
                    bundle.lanBusiness.pull(credsA2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, catalogSnap.cursor)
                }
            }
            exchange.awaitText("master.c09.response-held")
            tokensA2.destroy()
            bundle.rpc.close()
            assertFalse(bundle.lanBusiness.isCurrent(), "Retired client directory must not remain current")
            exchange.putText("c1.c09.audience-retired", "ok")

            val delayedOutcome = withTimeout(15_000L) { delayedJob.await() }
            if (delayedOutcome.isSuccess) {
                assertIs<LocalMasterChangesReplyV1.Unavailable>(
                    delayedOutcome.getOrNull(),
                    "Retired audience must never deliver Snapshot or Unchanged: ${delayedOutcome.getOrNull()}",
                )
            }
            exchange.putText("c1.c09.done", "ok")
        } else {
            val cursorA = Json.decodeFromString(LocalMasterChangeCursorV1.serializer(), exchange.awaitText("c1.c09.cursor-json"))
            val (credsB, tokensB) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
            try {
                // Variant 1 (permitted different actor): B using A's cursor must yield CURSOR_EXPIRED (zero private leakage).
                val pullAsB = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                    bundle.lanBusiness.pull(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, cursorA),
                )
                assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, pullAsB.reason)
                val expectedCutAsB = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                    bundle.lanBusiness.snapshot(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, cursorA),
                )
                assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, expectedCutAsB.reason)
                exchange.putText("c2.c09.cross-actor-expired", "ok")

                // After Master revokes INVENTORY_QUANTITY_READ from B, using A's cursor must yield AUTHORIZATION_DENIED.
                exchange.awaitText("master.c09.b-narrowed")
                Batch11Support.assertChangesDeniedByAuthority("LAN-C09 c2 pull with A cursor after B narrowing") {
                    bundle.lanBusiness.pull(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, cursorA)
                }

                // Wrong-scope cursor as unauthorized B also denies without existence disclosure.
                Batch11Support.assertChangesDeniedByAuthority("LAN-C09 c2 pull wrong scope after B narrowing") {
                    bundle.lanBusiness.pull(
                        credsB,
                        LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                        stockReq,
                        cursorA.copy(scope = BranchScope(Batch11Support.id(), Batch11Support.id(), Batch11Support.id())),
                    )
                }

                // Shared catalog remains accessible under B's separately allowed CATALOG_READ grant.
                val catSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
                )
                assertEquals(3, LocalConfigurationCodec.decodePage(catSnap.data.payload).items.size)
                exchange.putText("c2.c09.b-denied-and-catalog-ok", "ok")
                exchange.putText("c2.c09.done", "ok")
                exchange.awaitText("c1.c09.done")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runC10(role: String, root: Path, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val skuIds = awaitSkus(exchange)
        val stockReq = LocalStockCommands.quantities(skuIds[1])
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            val baseline = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
            )
            val savedCursor = baseline.cursor

            // Variant 1: Caller cancellation after storage read while response is held on Master.
            exchange.putText("c1.c10.ready-v1", "ok")
            exchange.awaitText("master.c10.v1-armed")
            var provisionalReceived = false
            val cancelledJob = CoroutineScope(Dispatchers.Default).launch {
                val r = bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, savedCursor)
                if (r is LocalMasterChangesReplyV1.Snapshot || r is LocalMasterChangesReplyV1.Unchanged) {
                    provisionalReceived = true
                }
            }
            exchange.awaitText("master.c10.v1-held")
            cancelledJob.cancelAndJoin()
            assertFalse(provisionalReceived, "Cancelled caller must never receive provisional private data")
            exchange.putText("c1.c10.v1-cancelled", "ok")

            // Same-coordinate successor request still works cleanly with intact savedCursor.
            val successorV1 = assertIs<LocalMasterChangesReplyV1.Unchanged>(
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, savedCursor),
            )
            assertEquals(savedCursor, successorV1.cursor)
            // Close initial bundle cleanly before connecting to isolated Variant 2 corrupt-Master child process.
            runCatching { bundle.lanBusiness.logout(credsA) }
            tokensA.destroy()
            bundle.close()
            exchange.putText("c1.c10.v1-done", "ok")

            // Variant 2: Storage corruption -> explicit STORAGE_UNCERTAIN (or retired/RPC uncertainty if native custody halts), never empty/Unchanged/CURSOR_EXPIRED.
            exchange.awaitText("master.c10.v2-port")
            val corruptBundle = Batch11Support.openClientBundle("LAN-C10", role, "corruptv2", root, exchange, portKey = "master.c10.v2-port")
            try {
                val (credsCorrupt, tokensCorrupt) = Batch11Support.signInDirect(
                    corruptBundle.lanBusiness,
                    "cashier.a",
                    Batch11Support.CASHIER_A_PASSWORD,
                    explicitDeviceMove = true,
                )
                try {
                    val cleanSnapV2 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        corruptBundle.lanBusiness.snapshot(credsCorrupt, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                    )
                    exchange.putText("c1.c10.v2-ready", "ok")
                    exchange.awaitText("master.c10.v2-corrupted")
                    val corruptPull = runCatching {
                        corruptBundle.lanBusiness.pull(credsCorrupt, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, cleanSnapV2.cursor)
                    }
                    if (corruptPull.isSuccess) {
                        val unavailable = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                            corruptPull.getOrNull(),
                            "Corrupt storage pull must yield STORAGE_UNCERTAIN, got ${corruptPull.getOrNull()}",
                        )
                        assertEquals(
                            LocalMasterChangesFailureV1.STORAGE_UNCERTAIN,
                            unavailable.reason,
                            "Corrupt storage must yield STORAGE_UNCERTAIN, not ${unavailable.reason}",
                        )
                    } else {
                        Batch11Support.assertFailClosedStorageUncertaintyException(
                            "LAN-C10 v2 corrupt pull",
                            corruptPull.exceptionOrNull(),
                        )
                    }
                    val corruptSnap = runCatching {
                        corruptBundle.lanBusiness.snapshot(credsCorrupt, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null)
                    }
                    if (corruptSnap.isSuccess) {
                        val unavailable = assertIs<LocalMasterChangesReplyV1.Unavailable>(corruptSnap.getOrNull())
                        assertEquals(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN, unavailable.reason)
                    } else {
                        Batch11Support.assertFailClosedStorageUncertaintyException(
                            "LAN-C10 v2 corrupt snap",
                            corruptSnap.exceptionOrNull(),
                        )
                    }
                } finally {
                    tokensCorrupt.destroy()
                }
            } finally {
                corruptBundle.close()
            }
            exchange.putText("c1.c10.v2-storage-uncertain-observed", "ok")

            exchange.awaitText("master.c10.v2-restored")
            val bundle2 = Batch11Support.openClientBundle("LAN-C10", role, "reopen1", root, exchange, portKey = "master.port.2")
            try {
                val (creds2, tokens2) = try {
                    Batch11Support.signInDirect(bundle2.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD, explicitDeviceMove = true)
                } catch (t: Throwable) {
                    throw AssertionError("LAN-C10 c1 v2-recovered signInDirect failed: ${t.message}", t)
                }
                val (qtys, _) = try {
                    Batch11Support.readOnHandQuantitiesPinned(bundle2.lanBusiness, creds2, skuIds.subList(1, 8))
                } catch (t: Throwable) {
                    throw AssertionError("LAN-C10 c1 v2-recovered readOnHandQuantitiesPinned failed: ${t.message}", t)
                }
                assertEquals(28L, qtys.values.sum(), "Clean recovery must yield exact S0 qty sum 28")
                exchange.putText("c1.c10.v2-recovered", "ok")

                // Variant 3: Exact-context retirement while response is held on Master.
                exchange.awaitText("master.c10.v3-armed")
                val heldJob = CoroutineScope(Dispatchers.Default).async {
                    runCatching {
                        bundle2.lanBusiness.snapshot(creds2, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null)
                    }
                }
                exchange.awaitText("master.c10.v3-held")
                bundle2.rpc.close()
                assertFalse(bundle2.lanBusiness.isCurrent())
                exchange.putText("c1.c10.v3-retired", "ok")

                val heldResult = withTimeout(15_000L) { heldJob.await() }
                if (heldResult.isSuccess) {
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        heldResult.getOrNull(),
                        "Retired context must never deliver Snapshot or Unchanged: ${heldResult.getOrNull()}",
                    )
                }
                tokens2.destroy()
            } finally {
                bundle2.close()
            }

            // Reopen fresh replacement context on same port -> clean independent read succeeds.
            val bundle3 = Batch11Support.openClientBundle("LAN-C10", role, "reopen2", root, exchange, portKey = "master.port.2")
            try {
                val (creds3, tokens3) = Batch11Support.signInDirect(bundle3.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
                try {
                    val freshSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        bundle3.lanBusiness.snapshot(creds3, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                    )
                    assertEquals(1L, LocalStockQueries.decodeQuantities(freshSnap.data.payload).rows.sumOf { it.onHand.scaled })
                } finally {
                    runCatching { bundle3.lanBusiness.logout(creds3) }
                    tokens3.destroy()
                }
            } finally {
                bundle3.close()
            }
            exchange.putText("c1.c10.v3-done", "ok")
            exchange.putText("c1.c10.all-done", "ok")
        } else {
            // Variant 4 on C2 after Master restarts on master.port.2 and C1 finishes Variants 2 & 3.
            exchange.awaitText("master.c10.v2-restored")
            exchange.awaitText("c1.c10.v3-done")
            bundle.close()
            val bundle2 = Batch11Support.openClientBundle("LAN-C10", role, "reopen1", root, exchange, portKey = "master.port.2")
            try {
                val (credsB, tokensB) = Batch11Support.signInDirect(bundle2.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
                try {
                    val initialB = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        bundle2.lanBusiness.snapshot(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                    )
                    exchange.putText("c2.c10.v4-ready", "ok")
                    exchange.awaitText("master.c10.v4-armed")

                    val heldPull = CoroutineScope(Dispatchers.Default).async {
                        runCatching {
                            bundle2.lanBusiness.pull(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, initialB.cursor)
                        }
                    }
                    exchange.awaitText("master.c10.v4-revoked")
                    val heldOutcome = withTimeout(15_000L) { heldPull.await() }
                    // Master completed authorization on the pre-revocation pull before the outbound TCP
                    // hold fired, so the held call settles cleanly as Unchanged/Unavailable or transport failure;
                    // every successor call after revocation MUST fail closed with zero private disclosure.
                    if (heldOutcome.isSuccess) {
                        val reply = heldOutcome.getOrNull()
                        assertTrue(
                            reply is LocalMasterChangesReplyV1.Unchanged || reply is LocalMasterChangesReplyV1.Unavailable,
                            "LAN-C10 c2 v4 held pull must not return provisional/corrupt Snapshot: $reply",
                        )
                    } else {
                        Batch11Support.assertFailClosedStorageUncertaintyException(
                            "LAN-C10 c2 v4 held pull",
                            heldOutcome.exceptionOrNull(),
                        )
                    }

                    // Successor request after revocation MUST be denied with zero private disclosure.
                    Batch11Support.assertChangesDeniedByAuthority("LAN-C10 c2 v4 pull after revocation") {
                        bundle2.lanBusiness.pull(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, initialB.cursor)
                    }
                    Batch11Support.assertChangesDeniedByAuthority("LAN-C10 c2 v4 snapshot after revocation") {
                        bundle2.lanBusiness.snapshot(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null)
                    }
                    exchange.putText("c2.c10.v4-done", "ok")
                } finally {
                    runCatching { bundle2.lanBusiness.logout(credsB) }
                    tokensB.destroy()
                }
            } finally {
                bundle2.close()
            }
        }
    }

    private suspend fun runC13(role: String, root: Path, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val skuIds = awaitSkus(exchange)
        val skuReq3 = Batch11Support.skuPageRequest(after = null, limit = 3)
        val skuReq5 = Batch11Support.skuPageRequest(after = null, limit = 5)
        val stockReq = LocalStockCommands.quantities(skuIds[1])
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            try {
                val snap0 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, null),
                )
                val c0 = snap0.cursor
                exchange.putText("c1.c13.c0", Json.encodeToString(LocalMasterChangeCursorV1.serializer(), c0))

                // Canonical equivalence positive variant: identically normalized selection -> Unchanged.
                val eqReq = Batch11Support.skuPageRequest(after = null, limit = 3)
                val unchanged = assertIs<LocalMasterChangesReplyV1.Unchanged>(
                    bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, eqReq, c0),
                )
                assertEquals(c0, unchanged.cursor)

                // All 10 isolated binding changes -> CURSOR_EXPIRED for currently permitted caller:
                // 1. M-assignment
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(authority = c0.authority.copy(assignmentId = Batch11Support.id()))),
                    ).reason,
                )
                // 2. Epoch
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(authority = c0.authority.copy(epoch = Revision(c0.authority.epoch.value + 1)))),
                    ).reason,
                )
                // 3. Actor
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(actorId = Batch11Support.id())),
                    ).reason,
                )
                // 4. Device
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(deviceId = Batch11Support.id())),
                    ).reason,
                )
                // 5. Session (both sessionId and sessionGeneration)
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(sessionId = Batch11Support.id())),
                    ).reason,
                )
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(sessionGeneration = SessionGeneration(c0.sessionGeneration.value + 1))),
                    ).reason,
                )
                // 6. Admission revision
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(admissionRevision = Revision(c0.admissionRevision.value + 1))),
                    ).reason,
                )
                // 7. Policy revision (isolated field + real Master policy bump below)
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(policyRevision = Revision(c0.policyRevision.value + 1))),
                    ).reason,
                )
                // 8. Profile
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(profile = LocalMasterRpcWorkflowProfile.KITCHEN)),
                    ).reason,
                )
                // 9. Query identity/version (different query against c0)
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, c0),
                    ).reason,
                )
                // 10. Normalized selection (limit=5 vs limit=3)
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq5, c0),
                    ).reason,
                )

                // Future / contradictory / truncated / malformed progress -> MALFORMED_REQUEST (never CURSOR_EXPIRED).
                assertEquals(
                    LocalMasterChangesFailureV1.MALFORMED_REQUEST,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(sequence = JournalSequence(c0.sequence.value + 1))),
                    ).reason,
                )
                assertEquals(
                    LocalMasterChangesFailureV1.MALFORMED_REQUEST,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(branchRevision = Revision(c0.branchRevision.value + 1))),
                    ).reason,
                )
                assertEquals(
                    LocalMasterChangesFailureV1.MALFORMED_REQUEST,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(branchRevision = Revision((c0.branchRevision.value - 1).coerceAtLeast(0)))),
                    ).reason,
                )
                val badHash = PayloadDigest("a".repeat(64).takeIf { it != c0.journalHash.value } ?: "b".repeat(64))
                assertEquals(
                    LocalMasterChangesFailureV1.MALFORMED_REQUEST,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(journalHash = badHash)),
                    ).reason,
                )
                if (c0.sequence.value > 1L) {
                    assertEquals(
                        LocalMasterChangesFailureV1.MALFORMED_REQUEST,
                        assertIs<LocalMasterChangesReplyV1.Unavailable>(
                            bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0.copy(sequence = JournalSequence(c0.sequence.value - 1))),
                        ).reason,
                    )
                }

                // Real policy revision bump on Master -> old c0 expires cleanly under new policyRevision=1.
                exchange.putText("c1.c13.ready-for-policy-bump", "ok")
                exchange.awaitText("master.c13.policy-bumped")
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0),
                    ).reason,
                )
                val snapAfterBump = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, null),
                )
                assertEquals(Revision(1), snapAfterBump.cursor.policyRevision)
                val c0Saved = c0
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
                bundle.close()

                // Restricted-profile widening refusal: reopen existing client identity with fixed KITCHEN profile.
                val kitchenBundle = Batch11Support.openClientBundle(
                    caseId = "LAN-C13",
                    role = role,
                    phase = "kitchen",
                    root = root,
                    exchange = exchange,
                    profile = LocalMasterRpcWorkflowProfile.KITCHEN,
                )
                try {
                    val kitchenClient = kitchenBundle.lanBusiness
                    val (kitchenCreds, kitchenTokens) = Batch11Support.signInDirect(kitchenClient, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
                    try {
                        // Attempting LAN_BUSINESS profile on a KITCHEN client -> AUTHORIZATION_DENIED.
                        assertEquals(
                            LocalMasterChangesFailureV1.AUTHORIZATION_DENIED,
                            assertIs<LocalMasterChangesReplyV1.Unavailable>(
                                kitchenClient.snapshot(kitchenCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, null),
                            ).reason,
                        )
                        assertEquals(
                            LocalMasterChangesFailureV1.AUTHORIZATION_DENIED,
                            assertIs<LocalMasterChangesReplyV1.Unavailable>(
                                kitchenClient.pull(kitchenCreds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0Saved),
                            ).reason,
                        )
                        // Attempting LAN_BUSINESS cashier query under KITCHEN profile -> refused (UNKNOWN_QUERY / AUTHORIZATION_DENIED / Unauthorized).
                        val kRead = assertIs<ReadReply.Unavailable>(kitchenClient.read(kitchenCreds, skuReq3))
                        assertEquals(ReadFailure.UNKNOWN_QUERY, kRead.reason)
                        Batch11Support.assertChangesDeniedByAuthority("LAN-C13 kitchen snapshot skuReq3", allowUnknownQuery = true) {
                            kitchenClient.snapshot(kitchenCreds, LocalMasterRpcWorkflowProfile.KITCHEN, skuReq3, null)
                        }
                        val kBatch = assertIs<LocalMasterChangesBatchReplyV1.Unavailable>(
                            kitchenClient.snapshotBatch(kitchenCreds, LocalMasterRpcWorkflowProfile.KITCHEN, listOf(stockReq)),
                        )
                        assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED, kBatch.reason)
                    } finally {
                        runCatching { kitchenClient.logout(kitchenCreds) }
                        kitchenTokens.destroy()
                    }
                } finally {
                    kitchenBundle.close()
                }
                exchange.putText("c1.c13.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
        } else {
            val c0 = Json.decodeFromString(LocalMasterChangeCursorV1.serializer(), exchange.awaitText("c1.c13.c0"))
            val (credsB, tokensB) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
            try {
                // Real cross-actor + cross-device check using C1's authentic cursor c0.
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq3, c0),
                    ).reason,
                )
                exchange.putText("c2.c13.done", "ok")
                exchange.awaitText("c1.c13.done")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runC14(role: String, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val skuIds = awaitSkus(exchange)
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            try {
                // Variant 1: Same cut / different page selector (page 1 -> page 2 -> page 3 all pinned to S0).
                val p1Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, Batch11Support.skuPageRequest(null, 3), null),
                )
                val p1 = LocalConfigurationCodec.decodePage(p1Snap.data.payload)
                assertEquals(3, p1.items.size)
                assertNotNull(p1.nextAfter)
                val cutS0 = p1Snap.cursor

                val p2Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, Batch11Support.skuPageRequest(p1.nextAfter, 3), cutS0),
                )
                assertEquals(cutS0.sequence, p2Snap.cursor.sequence)
                assertEquals(cutS0.branchRevision, p2Snap.cursor.branchRevision)
                assertEquals(cutS0.journalHash, p2Snap.cursor.journalHash)
                val p2 = LocalConfigurationCodec.decodePage(p2Snap.data.payload)
                assertEquals(3, p2.items.size)
                assertNotNull(p2.nextAfter)

                val p3Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, Batch11Support.skuPageRequest(p2.nextAfter, 3), cutS0),
                )
                assertEquals(cutS0.sequence, p3Snap.cursor.sequence)
                val p3 = LocalConfigurationCodec.decodePage(p3Snap.data.payload)
                assertEquals(1, p3.items.size)
                assertNull(p3.nextAfter)
                val s0Codes = (p1.items + p2.items + p3.items).filter { it.active == true }.mapNotNull { it.code }
                assertEquals(listOf("LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-04", "LAN-P-05", "LAN-P-06", "LAN-P-07"), s0Codes)

                // Variant 2: Cut advanced between pages (S0 -> S1 with insert00 + remove04).
                val v2Page1Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, Batch11Support.skuPageRequest(null, 3), null),
                )
                val v2Page1 = LocalConfigurationCodec.decodePage(v2Page1Snap.data.payload)
                exchange.putText("c1.c14.v2-page1-at-s0", "ok")
                exchange.awaitText("master.c14.s1-committed")

                // Page 2 with expectedCut=S0 MUST fail with CURSOR_EXPIRED (no mixed-cut success!).
                val stalePage2 = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, Batch11Support.skuPageRequest(v2Page1.nextAfter, 3), v2Page1Snap.cursor),
                )
                assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, stalePage2.reason)

                // Automatically discard incomplete S0 pages and reacquire coherent complete S1 snapshot!
                val s1Pages = Batch11Support.readAllSkuPagesPinned(bundle.lanBusiness, credsA, limit = 3)
                val s1ActiveCodes = s1Pages.items.filter { it.active == true }.mapNotNull { it.code }
                assertEquals(
                    listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"),
                    s1ActiveCodes,
                    "Final S1 active membership must be exact 00,01,02,03,05,06,07",
                )
                val (s1Qtys, _) = Batch11Support.readOnHandQuantitiesPinned(bundle.lanBusiness, credsA, skuIds)
                assertEquals(34L, s1Qtys.values.sum(), "Final S1 quantity sum must be exact 34")
                assertEquals(10L, s1Qtys[skuIds[0]])
                assertEquals(0L, s1Qtys[skuIds[4]])

                // Variant 3: Current binding changes between pages (policyRevision 0 -> 1, and M identity mismatch).
                val v3Page1Snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, Batch11Support.skuPageRequest(null, 3), null),
                )
                val v3Page1 = LocalConfigurationCodec.decodePage(v3Page1Snap.data.payload)
                // Different M assignment in expectedCut -> CURSOR_EXPIRED.
                val wrongMasterCut = v3Page1Snap.cursor.copy(authority = v3Page1Snap.cursor.authority.copy(assignmentId = Batch11Support.id()))
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, Batch11Support.skuPageRequest(v3Page1.nextAfter, 3), wrongMasterCut),
                    ).reason,
                )

                exchange.putText("c1.c14.v3-page1-at-s1", "ok")
                exchange.awaitText("master.c14.v3-policy-bumped")
                assertEquals(
                    LocalMasterChangesFailureV1.CURSOR_EXPIRED,
                    assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, Batch11Support.skuPageRequest(v3Page1.nextAfter, 3), v3Page1Snap.cursor),
                    ).reason,
                )
                val s1AfterBump = Batch11Support.readAllSkuPagesPinned(bundle.lanBusiness, credsA, limit = 3)
                assertEquals(Revision(1), s1AfterBump.cut.policyRevision)
                assertEquals(
                    listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"),
                    s1AfterBump.items.filter { it.active == true }.mapNotNull { it.code },
                )
                exchange.putText("c1.c14.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
        } else {
            exchange.awaitText("master.c14.s1-committed")
            val (credsB, tokensB) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
            try {
                val s1Pages = Batch11Support.readAllSkuPagesPinned(bundle.lanBusiness, credsB, limit = 3)
                assertEquals(
                    listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07"),
                    s1Pages.items.filter { it.active == true }.mapNotNull { it.code },
                )
                val (s1Qtys, _) = Batch11Support.readOnHandQuantitiesPinned(bundle.lanBusiness, credsB, skuIds)
                assertEquals(34L, s1Qtys.values.sum())
                exchange.putText("c2.c14.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runC15(role: String, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val skuIds = awaitSkus(exchange)
        val stockReq = LocalStockCommands.quantities(skuIds[1])
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            val snap0 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
            )
            var lastObservedAt = snap0.data.observedAt

            // Variant 1: Permitted Unchanged repeated 3 times at unchanged S0.
            repeat(3) {
                val u = assertIs<LocalMasterChangesReplyV1.Unchanged>(
                    bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, snap0.cursor),
                )
                assertEquals(snap0.cursor, u.cursor)
                assertTrue(u.observedAt >= lastObservedAt, "Unchanged observedAt must be non-decreasing")
                lastObservedAt = u.observedAt
            }
            exchange.putText("c1.c15.v1-unchanged-ok", "ok")

            // Variant 2: Read grant revoked at unchanged S0 -> AUTHORIZATION_DENIED / Unauthorized (never Unchanged!).
            exchange.awaitText("master.c15.v2-grant-revoked")
            Batch11Support.assertChangesDeniedByAuthority("LAN-C15 v2 pull after grant revoke") {
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, snap0.cursor)
            }
            exchange.putText("c1.c15.v2-denied-ok", "ok")

            // Wait for grant restore (policyRevision=2), acquire fresh cursor, then test Variant 3 (session revoked).
            exchange.awaitText("master.c15.v2-grant-restored")
            val snap2 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
            )
            assertIs<LocalMasterChangesReplyV1.Unchanged>(
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, snap2.cursor),
            )

            // Variant 3: Session revoked (logout) while retaining already-issued credentials -> AUTHORIZATION_DENIED / Unauthorized.
            assertEquals(LocalSignOutResult.Revoked, bundle.lanBusiness.logout(credsA))
            Batch11Support.assertChangesDeniedByAuthority("LAN-C15 v3 pull after logout") {
                bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, snap2.cursor)
            }
            tokensA.destroy()

            // Variant 4: Display audience withdrawn + delayed old Unchanged response held on Master.
            val (credsA3, tokensA3) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            val snap3 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA3, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
            )
            exchange.putText("c1.c15.v4-ready", "ok")
            exchange.awaitText("master.c15.v4-armed")
            val delayedUnchanged = CoroutineScope(Dispatchers.Default).async {
                runCatching {
                    bundle.lanBusiness.pull(credsA3, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, snap3.cursor)
                }
            }
            exchange.awaitText("master.c15.v4-held")
            bundle.rpc.close()
            assertFalse(bundle.lanBusiness.isCurrent())
            exchange.putText("c1.c15.v4-audience-retired", "ok")

            val outcome = withTimeout(15_000L) { delayedUnchanged.await() }
            if (outcome.isSuccess) {
                assertIs<LocalMasterChangesReplyV1.Unavailable>(
                    outcome.getOrNull(),
                    "Delayed Unchanged must never deliver Snapshot or Unchanged to retired display audience: ${outcome.getOrNull()}",
                )
            }
            tokensA3.destroy()
            exchange.putText("c1.c15.done", "ok")
        } else {
            // Variant 5: C2 confirms Unchanged works while admitted, then Master revokes deviceC2 at unchanged S0.
            exchange.awaitText("c1.c15.done")
            val (credsB, tokensB) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
            try {
                val snapB = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                )
                assertIs<LocalMasterChangesReplyV1.Unchanged>(
                    bundle.lanBusiness.pull(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, snapB.cursor),
                )
                exchange.putText("c2.c15.v5-unchanged-ok", "ok")

                exchange.awaitText("master.c15.v5-device-revoked")
                Batch11Support.assertChangesDeniedByAuthority("LAN-C15 v5 pull after device revoke", allowStorageUncertain = true) {
                    bundle.lanBusiness.pull(credsB, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, snapB.cursor)
                }
                exchange.putText("c2.c15.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }
}

/**
 * Isolated child OS JVM Master process for live journal corruption in frozen `LAN-C10` Variant 2.
 */
object FrozenLanC10CorruptMasterProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 2) { "Expected 2 args, got ${args.toList()}" }
        val headSeqBeforeCorrupt = args[0].toLong()
        val root = Path.of(args[1])
        runBlocking {
            val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            val exchange = LanFixtureExchange(root.resolve("exchange"), 360_000L)
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val master = Batch11Support.MasterNode(masterRoot)
            var host: DesktopOriginalRpcHostOwner? = null
            try {
                master.openExistingOperational()
                val lan = frozenActivePrivateLan()
                val h = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner,
                    appScope,
                    master.service.originalLocalClient(),
                    lan,
                    false,
                ) {
                    Batch11LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
                }
                host = h
                h.acquire()
                h.start()
                exchange.putText("master.c10.v2-port", h.endpoint().port.toString())
                exchange.awaitText("c1.c10.v2-ready")
                master.tamperJournalEnvelope { db, scopeKey ->
                    db.prepare(
                        "UPDATE journal_envelope SET hash = ? WHERE scope = ? AND sequence = ?",
                    ).use { stmt ->
                        stmt.bindText(1, "0".repeat(64))
                        stmt.bindText(2, scopeKey)
                        stmt.bindLong(3, headSeqBeforeCorrupt)
                        stmt.step()
                    }
                }
                exchange.putText("master.c10.v2-corrupted", "ok")
                exchange.awaitText("c1.c10.v2-storage-uncertain-observed")
            } finally {
                withContext(NonCancellable) {
                    runCatching { host?.close() }
                    runCatching { master.close() }
                    appScope.cancel()
                }
            }
        }
    }
}

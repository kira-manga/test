package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.inventory.store.LocalStockCommands
import com.ukkera.pos.inventory.store.LocalStockRelationalCommand
import com.ukkera.pos.inventory.store.LocalStockRelationalCommandsV2
import com.ukkera.pos.inventory.store.LocalStockRelationalProfileV2
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.*

/**
 * Shared helper for Batch 11B (`LAN-C11` and `LAN-C12`) to advance real branch state via genuine
 * committed production `LocalStockRelationalCommand.Expire` operations.
 */
internal suspend fun commitBatch11SmallExpireSweeps(
    master: Batch11Support.MasterNode,
    targetHeadSeq: Long,
    progressExchange: LanFixtureExchange? = null,
    progressPrefix: String? = null,
): Long {
    var head = master.inspectJournalWindow(1L, Long.MAX_VALUE).maxSequence
    val startHead = head
    var committedCount = 0L
    master.withOwnerClient { ep, creds ->
        while (head < targetHeadSeq) {
            val rec = Batch11Support.committed(
                ep.execute(
                    creds,
                    MutationRequest(
                        Batch11Support.op(),
                        LocalStockRelationalProfileV2.COMMAND,
                        LocalStockRelationalCommandsV2.encode(LocalStockRelationalCommand.Expire(Batch11Support.id(), "s")),
                    ),
                ),
            )
            head = rec.sequence.value
            committedCount = head - startHead
            if (progressExchange != null && progressPrefix != null && committedCount > 0L && committedCount % 1_000L == 0L) {
                progressExchange.putText("$progressPrefix.$committedCount", head.toString())
            }
        }
    }
    assertEquals(targetHeadSeq, head, "Exact target sequence mismatch")
    return head
}

internal suspend fun runIndependentLanC11Boundary(targetLag: Long) {
    val mainClass = "com.ukkera.pos.database.FrozenLanC11C12C16ClientProcessMain"
    val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c11-lag$targetLag-")
    var keepLogs = false
    val cluster = Batch11Support.startThreeProcessCluster(
        root = root,
        mainClass = mainClass,
        caseId = "LAN-C11-$targetLag",
        label = "C11-$targetLag",
        actionsA = Batch11Support.CASHIER_ACTIONS,
        actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
    )
    try {
        val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c11-$targetLag")
        cluster.exchange.putText(
            "fixture.fpages",
            Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
        )
        cluster.startHost()

        // C1 captures authentic S0 cursor and reports its exact sequence.
        val savedSeq = Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c11.saved-seq", cluster.procC1, cluster.procC2)
            .decodeToString().toLong()

        // Advance real branch state S0 -> S1 (insert00 + remove04) and then fill to exact targetLag in this clean reset.
        Batch11Support.commitFPagesS0ToS1(cluster.master, fx, "c11-$targetLag")
        val headSeq = commitBatch11SmallExpireSweeps(cluster.master, savedSeq + targetLag, cluster.exchange, "master.c11.progress")

        val stats = cluster.master.inspectJournalWindow(savedSeq, headSeq)
        assertEquals(targetLag, headSeq - savedSeq)
        assertEquals(targetLag + 1L, stats.rowCount)
        assertTrue(stats.payloadBytes <= LOCAL_MASTER_CHANGES_MAX_CATCH_UP_BYTES_V1)
        cluster.exchange.putText("master.c11.ready", "$headSeq:${stats.payloadBytes}")
        Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c11.done", cluster.procC1, cluster.procC2)
        Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c11.done", cluster.procC1, cluster.procC2)

        // Verify zero commands were replayed during catch-up / fresh snapshot recovery.
        assertEquals(headSeq, cluster.master.inspectJournalWindow(1L, Long.MAX_VALUE).maxSequence)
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

/**
 * Frozen LAN Master-Client acceptance suite (Batch 11B-C11 Lag 4095, Issue #223 / Sub-Issue #610 / #660):
 * Independent clean 3-process reset verifying exact `Lag 4095` supported inclusive catch-up
 * with persisted journal-envelope payload bytes `<= 4,194,304`.
 */
class FrozenLanC11Lag4095ThreeProcessNativeSupportingTest {
    @Test
    fun frozenLanC11IndependentResetLag4095SupportedInclusive() = runBlocking {
        runIndependentLanC11Boundary(4_095L)
    }
}

/**
 * Frozen LAN Master-Client acceptance suite (Batch 11B-C11 Lag 4096, Issue #223 / Sub-Issue #610 / #660):
 * Independent clean 3-process reset verifying exact `Lag 4096` inclusive maximum catch-up boundary
 * with persisted journal-envelope payload bytes `<= 4,194,304`.
 */
class FrozenLanC11Lag4096ThreeProcessNativeSupportingTest {
    @Test
    fun frozenLanC11IndependentResetLag4096SupportedInclusiveMax() = runBlocking {
        runIndependentLanC11Boundary(4_096L)
    }
}

/**
 * Frozen LAN Master-Client acceptance suite (Batch 11B-C11 Lag 4097, Issue #223 / Sub-Issue #610 / #660):
 * Independent clean 3-process reset verifying exact `Lag 4097` (1 past inclusive maximum) returns
 * `CURSOR_EXPIRED` despite complete contiguous history `<= 4,194,304` bytes and converges via fresh snapshot.
 */
class FrozenLanC11Lag4097ThreeProcessNativeSupportingTest {
    @Test
    fun frozenLanC11IndependentResetLag4097CursorExpiredAndFreshSnapshot() = runBlocking {
        runIndependentLanC11Boundary(4_097L)
    }
}

/**
 * Frozen LAN Master-Client acceptance suite (Batch 11B-C12, Issue #223 / Sub-Issue #610):
 * - `LAN-C12`: Supported-window journal holes are uncertainty, never expiry (`Lag 1` and `Lag 4096`
 *   × missing row / noncontiguous chain / hash-inconsistent envelope -> `STORAGE_UNCERTAIN`, followed
 *   by clean verified backup restore + existing-only cold reopen recovery without replaying commands).
 *
 * Three genuine OS JVM processes (`Master`, `Client 1`, `Client 2`) over real P2pKit loopback TCP RPC.
 */
class FrozenLanC12ThreeProcessNativeSupportingTest {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanC11C12C16ClientProcessMain"

    private fun launchC12DefectMasterProcess(
        root: Path,
        idx: Int,
        defect: String,
        targetLag: Long,
        savedSeq: Long,
        headSeq: Long,
    ): Process {
        val pb = ProcessBuilder(
            Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-Xmx768m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            System.getProperty("java.class.path"),
            FrozenLanC12DefectMasterProcess::class.java.name,
            idx.toString(),
            defect,
            targetLag.toString(),
            savedSeq.toString(),
            headSeq.toString(),
            root.toAbsolutePath().toString(),
        )
        pb.redirectErrorStream(true)
        pb.redirectOutput(root.resolve("master-defect-$idx-$defect.log").toFile())
        return pb.start()
    }

    private suspend fun runLanC12LagLevel(targetLag: Long) {
        val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c12-$targetLag-")
        var keepLogs = false
        var defectMasterProc: Process? = null
        val cluster = Batch11Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-C12-$targetLag",
            label = "C12-$targetLag",
            actionsA = Batch11Support.CASHIER_ACTIONS,
            actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
        )
        try {
            val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c12-$targetLag")
            cluster.exchange.putText(
                "fixture.fpages",
                Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
            )
            cluster.startHost()

            val savedSeq = Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c12.saved-seq", cluster.procC1, cluster.procC2)
                .decodeToString().toLong()

            // Advance by exact targetLag (1 or 4096) keeping persisted bytes <= 4,194,304.
            val headSeq = commitBatch11SmallExpireSweeps(
                cluster.master,
                savedSeq + targetLag,
                if (targetLag >= 4_000L) cluster.exchange else null,
                if (targetLag >= 4_000L) "master.c12.progress" else null,
            )
            val stats = cluster.master.inspectJournalWindow(savedSeq, headSeq)
            assertEquals(targetLag, headSeq - savedSeq)
            assertEquals(targetLag + 1L, stats.rowCount)
            assertTrue(stats.payloadBytes <= LOCAL_MASTER_CHANGES_MAX_CATCH_UP_BYTES_V1)

            // Cleanly close Master and snapshot the complete verified Master directory (DB + native custody)
            // before handing off to isolated defect child processes so each recovery restores exact clean state.
            cluster.host?.close()
            cluster.master.reopenCold()
            cluster.master.close()
            val cleanMasterBackup = root.resolve("master-c12-clean-backup")
            Batch11Support.copyDirectorySnapshot(cluster.master.root, cleanMasterBackup)

            val defects = listOf("missing", "noncontiguous", "hash-mismatch")
            for ((idx, defect) in defects.withIndex()) {
                // Run the live-tampered Master in an isolated child OS JVM so any native fail-closed halt(70)
                // during tampered-store close stays isolated from the test orchestrator JVM.
                val dp = launchC12DefectMasterProcess(root, idx, defect, targetLag, savedSeq, headSeq).also { defectMasterProc = it }
                Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c12.defect-verified.$idx", cluster.procC1, cluster.procC2)
                val exited = dp.waitFor(45, TimeUnit.SECONDS)
                if (!exited) {
                    Batch11Support.destroyIfAlive(dp)
                } else {
                    val code = dp.exitValue()
                    assertTrue(code == 0 || code == 70, "[$defect] Defect master child exited unexpectedly with code=$code")
                }
                defectMasterProc = null

                // Restore the exact verified clean Master directory snapshot in-place before cold operational reopen.
                Batch11Support.restoreDirectorySnapshot(cleanMasterBackup, cluster.master.root)
                cluster.master.openOperational()
                val restoredHost = cluster.restartHost()
                val recoveredPortKey = "master.c12.clean-port.$idx"
                cluster.exchange.putText(recoveredPortKey, restoredHost.endpoint().port.toString())
                cluster.exchange.putText("master.c12.restored.$idx", recoveredPortKey)
                Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c12.recovered.$idx", cluster.procC1, cluster.procC2)

                if (idx < defects.lastIndex) {
                    cluster.host?.close()
                    cluster.master.close()
                }
            }

            // Confirm zero replayed business mutations across all 3 defects + recoveries.
            assertEquals(headSeq, cluster.master.inspectJournalWindow(1L, Long.MAX_VALUE).maxSequence)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c12.done", cluster.procC1, cluster.procC2)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c12.done", cluster.procC1, cluster.procC2)
            Batch11Support.finishClusterProcesses(root, cluster.procC1, cluster.procC2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            cluster.serverGate.disarm()
            defectMasterProc?.let { Batch11Support.destroyIfAlive(it) }
            runCatching { cluster.host?.close() }
            Batch11Support.destroyIfAlive(cluster.procC1)
            Batch11Support.destroyIfAlive(cluster.procC2)
            runCatching { cluster.master.close() }
            cluster.appScope.cancel()
            if (!keepLogs) Batch11Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanC12SupportedWindowJournalHolesAreUncertaintyNeverExpiry() = runBlocking {
        runLanC12LagLevel(targetLag = 1L)
        runLanC12LagLevel(targetLag = 4_096L)
    }
}

object FrozenLanC11C12C16ClientProcessMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 5) { "Expected 5 args, got ${args.toList()}" }
        val caseId = args[0]
        val role = args[1]
        val phase = args[2]
        val root = Path.of(args[3])
        val exchange = LanFixtureExchange(Path.of(args[4]), 600_000L)
        runBlocking {
            val bundle = Batch11Support.openClientBundle(caseId, role, phase, root, exchange)
            try {
                when {
                    caseId.startsWith("LAN-C11-") -> runC11(caseId, role, bundle, exchange)
                    caseId.startsWith("LAN-C12-") -> runC12(caseId, role, root, bundle, exchange)
                    caseId == "LAN-C16-TRANSPORT" -> runC16Transport(role, bundle, exchange)
                    caseId.startsWith("LAN-C16-") -> runC16Byte(caseId, role, bundle, exchange)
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

    private suspend fun runC11(caseId: String, role: String, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val targetLag = caseId.removePrefix("LAN-C11-").toLong()
        val skuIds = awaitSkus(exchange)
        val skuReq = Batch11Support.skuPageRequest(null, 50)
        val expectedCodes = listOf("LAN-P-00", "LAN-P-01", "LAN-P-02", "LAN-P-03", "LAN-P-05", "LAN-P-06", "LAN-P-07")
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            try {
                val snap0 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
                )
                val savedCursor = snap0.cursor
                exchange.putText("c1.c11.saved-seq", savedCursor.sequence.value.toString())

                for (step in listOf(1_000L, 2_000L, 3_000L, 4_000L)) {
                    exchange.awaitText("master.c11.progress.$step")
                }
                val headSeq = exchange.awaitText("master.c11.ready").split(":")[0].toLong()
                if (targetLag <= 4_096L) {
                    val pull = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, savedCursor),
                        "Lag $targetLag must return supported Snapshot",
                    )
                    assertEquals(headSeq, pull.cursor.sequence.value)
                    assertEquals(expectedCodes, LocalConfigurationCodec.decodePage(pull.data.payload).items.filter { it.active == true }.mapNotNull { it.code })
                } else {
                    val expired = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, savedCursor),
                        "Lag $targetLag must return CURSOR_EXPIRED",
                    )
                    assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, expired.reason)
                    val fresh = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuReq, null),
                    )
                    assertEquals(headSeq, fresh.cursor.sequence.value)
                    assertEquals(expectedCodes, LocalConfigurationCodec.decodePage(fresh.data.payload).items.filter { it.active == true }.mapNotNull { it.code })
                }
                val (qtys, _) = Batch11Support.readOnHandQuantitiesPinned(bundle.lanBusiness, credsA, skuIds)
                assertEquals(34L, qtys.values.sum(), "Lag $targetLag S1 quantity sum must be exact 34")
                exchange.putText("c1.c11.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
        } else {
            for (step in listOf(1_000L, 2_000L, 3_000L, 4_000L)) {
                exchange.awaitText("master.c11.progress.$step")
            }
            exchange.awaitText("master.c11.ready")
            val (credsB, tokensB) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
            try {
                val (qtys, _) = Batch11Support.readOnHandQuantitiesPinned(bundle.lanBusiness, credsB, skuIds)
                assertEquals(34L, qtys.values.sum(), "Lag $targetLag C2 S1 quantity sum must be exact 34")
                exchange.putText("c2.c11.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runC12(caseId: String, role: String, root: Path, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val skuIds = awaitSkus(exchange)
        val stockReq = LocalStockCommands.quantities(skuIds[1])
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            val snap0 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
            )
            val savedCursor = snap0.cursor
            exchange.putText("c1.c12.saved-seq", savedCursor.sequence.value.toString())
            // Keep session alive on Master across reopen (same sessionId & sessionGeneration), close RPC transport.
            tokensA.destroy()
            bundle.close()

            if (caseId.endsWith("-4096")) {
                for (step in listOf(1_000L, 2_000L, 3_000L, 4_000L)) {
                    exchange.awaitText("master.c12.progress.$step")
                }
            }

            for (idx in 0 until 3) {
                val prepInfo = exchange.awaitText("master.c12.prepare-defect.$idx").split(":")
                val defectName = prepInfo[0]
                val defectPortKey = prepInfo[1]

                val defectBundle = Batch11Support.openClientBundle(caseId, role, "defect$idx", root, exchange, portKey = defectPortKey)
                try {
                    val (cDef, tDef) = Batch11Support.signInDirect(defectBundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD, explicitDeviceMove = true)
                    try {
                        // Capture clean current session binding BEFORE Master tampers master.db!
                        val cleanSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                            defectBundle.lanBusiness.snapshot(cDef, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                            "[$defectName] Pre-tamper clean snapshot must succeed",
                        )
                        val pullCursorForThisSession = cleanSnap.cursor.copy(
                            branchRevision = savedCursor.branchRevision,
                            sequence = savedCursor.sequence,
                            journalHash = savedCursor.journalHash,
                        )
                        exchange.putText("c1.c12.ready-for-defect.$idx", "ok")
                        exchange.awaitText("master.c12.defect.$idx")

                        // Read-only pull against tampered journal MUST fail closed with STORAGE_UNCERTAIN (or retired/transport uncertainty if native custody halts), NEVER CURSOR_EXPIRED or Snapshot!
                        val defectPull = runCatching {
                            defectBundle.lanBusiness.pull(cDef, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, pullCursorForThisSession)
                        }
                        if (defectPull.isSuccess) {
                            val unavailable = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                                defectPull.getOrNull(),
                                "[$defectName] Supported-window journal hole MUST fail with STORAGE_UNCERTAIN, got ${defectPull.getOrNull()}",
                            )
                            assertEquals(
                                LocalMasterChangesFailureV1.STORAGE_UNCERTAIN,
                                unavailable.reason,
                                "[$defectName] Journal hole inside supported window must be STORAGE_UNCERTAIN, never ${unavailable.reason}",
                            )
                        } else {
                            Batch11Support.assertFailClosedStorageUncertaintyException(
                                "LAN-C12 [$defectName] pull on tampered journal",
                                defectPull.exceptionOrNull(),
                            )
                        }
                    } finally {
                        // Do NOT send logout writes to the tampered DB; only destroy local tokens and close transport.
                        tDef.destroy()
                    }
                } finally {
                    defectBundle.close()
                }
                exchange.putText("c1.c12.defect-verified.$idx", "ok")

                // Reconnect to restored clean Master and verify exact historical catch-up succeeds without replay!
                val restoredPortKey = exchange.awaitText("master.c12.restored.$idx")
                val cleanBundle = Batch11Support.openClientBundle(caseId, role, "clean$idx", root, exchange, portKey = restoredPortKey)
                try {
                    val (cClean, tClean) = Batch11Support.signInDirect(cleanBundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD, explicitDeviceMove = true)
                    try {
                        val headSnap = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                            cleanBundle.lanBusiness.snapshot(cClean, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                        )
                        val savedAtThisSession = headSnap.cursor.copy(
                            branchRevision = savedCursor.branchRevision,
                            sequence = savedCursor.sequence,
                            journalHash = savedCursor.journalHash,
                        )
                        val recoveredPull = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                            cleanBundle.lanBusiness.pull(cClean, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, savedAtThisSession),
                            "[$defectName] Clean restored history at supported lag must catch up cleanly",
                        )
                        assertEquals(headSnap.cursor.sequence, recoveredPull.cursor.sequence)
                        val (qtys, _) = Batch11Support.readOnHandQuantitiesPinned(cleanBundle.lanBusiness, cClean, skuIds.subList(1, 8))
                        assertEquals(28L, qtys.values.sum())
                    } finally {
                        runCatching { cleanBundle.lanBusiness.logout(cClean) }
                        tClean.destroy()
                    }
                } finally {
                    cleanBundle.close()
                }
                exchange.putText("c1.c12.recovered.$idx", "ok")
            }
            exchange.putText("c1.c12.done", "ok")
        } else {
            if (caseId.endsWith("-4096")) {
                for (step in listOf(1_000L, 2_000L, 3_000L, 4_000L)) {
                    exchange.awaitText("master.c12.progress.$step")
                }
            }
            exchange.awaitText("master.c12.restored.0")
            exchange.awaitText("master.c12.restored.1")
            val lastRestoredPort = exchange.awaitText("master.c12.restored.2")
            exchange.awaitText("c1.c12.recovered.2")
            bundle.close()
            val cleanC2 = Batch11Support.openClientBundle(caseId, role, "clean2", root, exchange, portKey = lastRestoredPort)
            try {
                val (credsB, tokensB) = Batch11Support.signInDirect(cleanC2.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
                try {
                    val (qtys, _) = Batch11Support.readOnHandQuantitiesPinned(cleanC2.lanBusiness, credsB, skuIds.subList(1, 8))
                    assertEquals(28L, qtys.values.sum())
                    exchange.putText("c2.c12.done", "ok")
                } finally {
                    runCatching { cleanC2.lanBusiness.logout(credsB) }
                    tokensB.destroy()
                }
            } finally {
                cleanC2.close()
            }
        }
    }

    private suspend fun runC16Byte(caseId: String, role: String, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val skuIds = awaitSkus(exchange)
        val expectExpired = exchange.awaitText("c16.expect-expired").toBooleanStrict()
        val stockReq = LocalStockCommands.quantities(skuIds[1])
        val hasLagProgress = caseId.endsWith("4096-4194304")
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            try {
                val snap0 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                )
                val savedCursor = snap0.cursor
                exchange.putText("c1.c16.saved-seq", savedCursor.sequence.value.toString())
                if (hasLagProgress) {
                    for (step in listOf(1_000L, 2_000L, 3_000L, 4_000L)) {
                        exchange.awaitText("master.c16.progress.$step")
                    }
                }
                val calParts = exchange.awaitText("master.c16.calibrated").split(":")
                val expectedHeadSeq = calParts[0].toLong()

                val pullReply = bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, savedCursor)
                if (expectExpired) {
                    val unavailable = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                        pullReply,
                        "4,194,305 persisted bytes MUST return CURSOR_EXPIRED, got $pullReply",
                    )
                    assertEquals(LocalMasterChangesFailureV1.CURSOR_EXPIRED, unavailable.reason)
                    val fresh = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                    )
                    assertEquals(expectedHeadSeq, fresh.cursor.sequence.value)
                } else {
                    val caughtUp = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                        pullReply,
                        "Supported persisted byte count (<= 4,194,304) must succeed, got $pullReply",
                    )
                    assertEquals(expectedHeadSeq, caughtUp.cursor.sequence.value)
                }
                val (qtys, _) = Batch11Support.readOnHandQuantitiesPinned(bundle.lanBusiness, credsA, skuIds.subList(1, 8))
                assertEquals(28L, qtys.values.sum())
                exchange.putText("c1.c16.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
        } else {
            if (hasLagProgress) {
                for (step in listOf(1_000L, 2_000L, 3_000L, 4_000L)) {
                    exchange.awaitText("master.c16.progress.$step")
                }
            }
            exchange.awaitText("master.c16.calibrated")
            val (credsB, tokensB) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
            try {
                val (qtys, _) = Batch11Support.readOnHandQuantitiesPinned(bundle.lanBusiness, credsB, skuIds.subList(1, 8))
                assertEquals(28L, qtys.values.sum())
                exchange.putText("c2.c16.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }

    private suspend fun runC16Transport(role: String, bundle: Batch11Support.ClientBundle, exchange: LanFixtureExchange) {
        val skuIds = awaitSkus(exchange)
        val stockReq = LocalStockCommands.quantities(skuIds[1])
        val skuReqAll = Batch11Support.skuPageRequest(null, 50)
        if (role == "client1") {
            val (credsA, tokensA) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.a", Batch11Support.CASHIER_A_PASSWORD)
            try {
                val snap0 = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.snapshot(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, null),
                )
                val savedCursor = snap0.cursor
                exchange.putText("c1.c16tr.saved-seq", savedCursor.sequence.value.toString())
                val parts = exchange.awaitText("master.c16tr.ready").split(":")
                val expectedHeadSeq = parts[0].toLong()

                // Induce > 4,500,000 bytes of unrelated transport RPC payload traffic without changing persisted journal bytes.
                // snapshotBatch requires distinct (query, normalizedPayload) selectors per call (max 32, max 65_536 projection bytes).
                var transportBytesTransferred = 0L
                val batchSelections = listOf(skuReqAll) + skuIds.subList(1, 8).map { LocalStockCommands.quantities(it) }
                while (transportBytesTransferred <= 4_500_000L) {
                    val batch = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(
                        bundle.lanBusiness.snapshotBatch(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, batchSelections),
                    )
                    transportBytesTransferred += batch.snapshots.sumOf { it.data.payload.size.toLong() }
                }
                assertTrue(
                    transportBytesTransferred > LOCAL_MASTER_CHANGES_MAX_CATCH_UP_BYTES_V1,
                    "Expected > 4 MiB unrelated transport payload traffic, got $transportBytesTransferred",
                )

                // Now pull with original savedCursor -> MUST still succeed (NOT CURSOR_EXPIRED!).
                val pullAfterTraffic = assertIs<LocalMasterChangesReplyV1.Snapshot>(
                    bundle.lanBusiness.pull(credsA, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, stockReq, savedCursor),
                    "Unrelated transport allocations (> 4 MiB) must NOT expire supported persisted progress",
                )
                assertEquals(expectedHeadSeq, pullAfterTraffic.cursor.sequence.value)
                exchange.putText("c1.c16tr.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsA) }
                tokensA.destroy()
            }
        } else {
            exchange.awaitText("master.c16tr.ready")
            val (credsB, tokensB) = Batch11Support.signInDirect(bundle.lanBusiness, "cashier.b", Batch11Support.CASHIER_B_PASSWORD)
            try {
                val (qtys, _) = Batch11Support.readOnHandQuantitiesPinned(bundle.lanBusiness, credsB, skuIds.subList(1, 8))
                assertEquals(28L, qtys.values.sum())
                exchange.putText("c2.c16tr.done", "ok")
            } finally {
                runCatching { bundle.lanBusiness.logout(credsB) }
                tokensB.destroy()
            }
        }
    }
}

/**
 * Isolated child OS JVM Master process for live journal tampering in frozen `LAN-C12`.
 * Keeping live tamper + close inside a child JVM guarantees that any genuine native
 * fail-closed process exclusion (`halt(70)`) during tampered-store close stays isolated
 * from the Gradle test orchestrator JVM while preserving 100% real-TCP verification.
 */
object FrozenLanC12DefectMasterProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 6) { "Expected 6 args, got ${args.toList()}" }
        val idx = args[0].toInt()
        val defect = args[1]
        val targetLag = args[2].toLong()
        val savedSeq = args[3].toLong()
        val headSeq = args[4].toLong()
        val root = Path.of(args[5])
        runBlocking {
            val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            val exchange = LanFixtureExchange(root.resolve("exchange"), 600_000L)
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
                val defectPortKey = "master.c12.defect-port.$idx"
                exchange.putText(defectPortKey, h.endpoint().port.toString())
                exchange.putText("master.c12.prepare-defect.$idx", "$defect:$defectPortKey")
                exchange.awaitText("c1.c12.ready-for-defect.$idx")

                val defectTargetSeq = if (targetLag == 1L) savedSeq else savedSeq + 2_000L
                when (defect) {
                    "missing" -> master.tamperJournalEnvelope { db, scopeKey ->
                        db.prepare("DELETE FROM journal_envelope WHERE scope = ? AND sequence = ?").use { stmt ->
                            stmt.bindText(1, scopeKey)
                            stmt.bindLong(2, defectTargetSeq)
                            stmt.step()
                        }
                    }
                    "noncontiguous" -> master.tamperJournalEnvelope { db, scopeKey ->
                        val chainSeq = if (targetLag == 1L) headSeq else defectTargetSeq + 1L
                        db.prepare("UPDATE journal_envelope SET previousHash = ? WHERE scope = ? AND sequence = ?").use { stmt ->
                            stmt.bindText(1, "0".repeat(64))
                            stmt.bindText(2, scopeKey)
                            stmt.bindLong(3, chainSeq)
                            stmt.step()
                        }
                    }
                    "hash-mismatch" -> master.tamperJournalEnvelope { db, scopeKey ->
                        db.prepare("UPDATE journal_envelope SET envelope = zeroblob(LENGTH(envelope)) WHERE scope = ? AND sequence = ?").use { stmt ->
                            stmt.bindText(1, scopeKey)
                            stmt.bindLong(2, defectTargetSeq)
                            stmt.step()
                        }
                    }
                    else -> error("Unknown defect=$defect")
                }
                exchange.putText("master.c12.defect.$idx", "ok")
                exchange.awaitText("c1.c12.defect-verified.$idx")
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

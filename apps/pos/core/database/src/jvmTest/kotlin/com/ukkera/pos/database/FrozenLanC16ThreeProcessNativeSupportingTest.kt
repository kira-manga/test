package com.ukkera.pos.database

import com.ukkera.pos.inventory.store.LocalStockRelationalCommand
import com.ukkera.pos.inventory.store.LocalStockRelationalCommandsV2
import com.ukkera.pos.inventory.store.LocalStockRelationalProfileV2
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.*

/**
 * Frozen LAN Master-Client acceptance suite (Batch 11C, Issue #223 / Sub-Issue #610):
 * - `LAN-C16`: Exact 4 MiB persisted-envelope byte catch-up boundary (`4,194,303`, `4,194,304`,
 *   `4,194,305` persisted bytes at supported lag; combined exact `4096` positions + `4,194,304` bytes;
 *   unrelated transport-only allocation `> 4 MiB` without expiring supported persisted progress).
 *
 * Variants are split across three independent JUnit classes (preserving exact frozen inputs,
 * boundaries, and assertions) so `:core:database` CI shards execute them in parallel well under 10m.
 */
abstract class FrozenLanC16Base {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanC11C12C16ClientProcessMain"

    protected suspend fun commitSmallExpireSweeps(
        master: Batch11Support.MasterNode,
        targetHeadSeq: Long,
    ): Long {
        var current = master.inspectJournalWindow(1L, Long.MAX_VALUE).maxSequence
        require(targetHeadSeq >= current) { "targetHeadSeq=$targetHeadSeq < current=$current" }
        if (targetHeadSeq == current) return current
        master.withOwnerClient { ep, creds ->
            while (current < targetHeadSeq) {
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
                current = rec.sequence.value
            }
        }
        return current
    }

    protected suspend fun runLanC16ByteVariant(
        tag: String,
        targetBytes: Long,
        exactTargetLag: Long?,
        expectExpired: Boolean,
    ) {
        val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c16-$tag-")
        var keepLogs = false
        val cluster = Batch11Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-C16-$tag",
            label = "C16-$tag",
            actionsA = Batch11Support.CASHIER_ACTIONS,
            actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
        )
        try {
            val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c16-$tag")
            cluster.exchange.putText(
                "fixture.fpages",
                Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
            )
            cluster.exchange.putText("c16.expect-expired", expectExpired.toString())
            cluster.startHost()

            val savedSeq = Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c16.saved-seq", cluster.procC1, cluster.procC2)
                .decodeToString().toLong()

            // Calibrate genuine production commands to land on the EXACT single persisted byte target!
            val stats = Batch11Support.calibrateExactPersistedBytes(
                master = cluster.master,
                fx = fx,
                savedSeq = savedSeq,
                targetPersistedBytes = targetBytes,
                exactTargetLag = exactTargetLag,
                progressExchange = if (exactTargetLag != null) cluster.exchange else null,
                progressPrefix = if (exactTargetLag != null) "master.c16.progress" else null,
            )
            val observedLag = stats.maxSequence - savedSeq
            assertEquals(targetBytes, stats.payloadBytes, "[$tag] Observed persisted envelope bytes must equal $targetBytes")
            assertTrue(observedLag in 1L..LOCAL_MASTER_CHANGES_MAX_CURSOR_LAG_V1, "[$tag] Lag=$observedLag must stay <= 4096")
            if (exactTargetLag != null) {
                assertEquals(exactTargetLag, observedLag, "[$tag] Observed lag must equal exact $exactTargetLag")
            }
            assertEquals(observedLag + 1L, stats.rowCount, "[$tag] Complete contiguous history required")
            cluster.exchange.putText("master.c16.calibrated", "${stats.maxSequence}:${stats.payloadBytes}:$observedLag")

            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c16.done", cluster.procC1, cluster.procC2)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c16.done", cluster.procC1, cluster.procC2)

            assertEquals(stats.maxSequence, cluster.master.inspectJournalWindow(1L, Long.MAX_VALUE).maxSequence)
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

    protected suspend fun runLanC16TransportAllocationVariant() {
        val root = Batch11Support.createPrivateTestRoot("ukkera-lan-c16-transport-")
        var keepLogs = false
        val cluster = Batch11Support.startThreeProcessCluster(
            root = root,
            mainClass = mainClass,
            caseId = "LAN-C16-TRANSPORT",
            label = "C16-TR",
            actionsA = Batch11Support.CASHIER_ACTIONS,
            actionsB = Batch11Support.READ_ONLY_CATALOG_STOCK_ACTIONS,
        )
        try {
            val fx = Batch11Support.setupFPagesInitialS0(cluster.master, "c16-tr")
            cluster.exchange.putText(
                "fixture.fpages",
                Json.encodeToString(B11FPagesFixturePayload.serializer(), B11FPagesFixturePayload(fx.skuIds.map { it.value })),
            )
            cluster.startHost()

            val savedSeq = Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c16tr.saved-seq", cluster.procC1, cluster.procC2)
                .decodeToString().toLong()
            // Commit 1 genuine operation so lag=1 and persisted payload is tiny (<< 4 MiB).
            val headSeq = commitSmallExpireSweeps(cluster.master, savedSeq + 1L)
            val statsBefore = cluster.master.inspectJournalWindow(savedSeq, headSeq)
            assertTrue(statsBefore.payloadBytes < 50_000L, "Persisted envelope bytes must remain tiny: ${statsBefore.payloadBytes}")
            cluster.exchange.putText("master.c16tr.ready", "$headSeq:${statsBefore.payloadBytes}")

            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c1.c16tr.done", cluster.procC1, cluster.procC2)
            Batch11Support.awaitKeyCheckingProcesses(cluster.exchange, "c2.c16tr.done", cluster.procC1, cluster.procC2)

            // Persisted envelope byte sum must be strictly unchanged after > 4 MiB of unrelated transport traffic.
            val statsAfter = cluster.master.inspectJournalWindow(savedSeq, headSeq)
            assertEquals(statsBefore.payloadBytes, statsAfter.payloadBytes)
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

class FrozenLanC16ThreeProcessNativeSupportingTest : FrozenLanC16Base() {
    @Test
    fun frozenLanC16Exact4MiBSupportedBoundaries() = runBlocking {
        // Variant 1: 4,194,303 persisted bytes at supported lag -> supported
        runLanC16ByteVariant(tag = "4194303", targetBytes = 4_194_303L, exactTargetLag = null, expectExpired = false)
        // Variant 2: 4,194,304 persisted bytes inclusive boundary -> supported
        runLanC16ByteVariant(tag = "4194304", targetBytes = 4_194_304L, exactTargetLag = null, expectExpired = false)
    }
}

class FrozenLanC16OverflowAndTransportThreeProcessNativeSupportingTest : FrozenLanC16Base() {
    @Test
    fun frozenLanC16OverflowExpiryAndTransportAllocation() = runBlocking {
        // Variant 3: 4,194,305 persisted bytes (1 byte over!) -> CURSOR_EXPIRED + fresh snapshot convergence
        runLanC16ByteVariant(tag = "4194305", targetBytes = 4_194_305L, exactTargetLag = null, expectExpired = true)
        // Variant 5: Unrelated transport allocations > 4 MiB while persisted payload stays small -> supported
        runLanC16TransportAllocationVariant()
    }
}

class FrozenLanC16ExactLag4096ThreeProcessNativeSupportingTest : FrozenLanC16Base() {
    @Test
    fun frozenLanC16CombinedExact4096LagAnd4MiB() = runBlocking {
        // Variant 4: Combined exact 4096 positions AND 4,194,304 persisted bytes -> supported inclusive
        runLanC16ByteVariant(tag = "4096-4194304", targetBytes = 4_194_304L, exactTargetLag = 4_096L, expectExpired = false)
    }
}

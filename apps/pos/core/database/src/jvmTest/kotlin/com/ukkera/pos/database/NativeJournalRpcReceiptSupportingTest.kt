package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.database.independent.dra09officialrpc.Dra09OfficialRpcFixture
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.test.*

/**
 * Self-authored, NOT independent. NJR v1.0.1 joins the official SDK/production bridge to the
 * current Android/Desktop encrypted journal and real desktop force/write-ahead/head engine.
 * Reuses DR-A09 unchanged: its authenticated SDK wire is real, but Master reply, association,
 * trust and journal binding are controlled DATA. Keys are persistent SOFTWARE, not OS-isolated.
 * This is Receipt/native-file integration, not business commit, TCP, admission or device proof.
 */
class NativeJournalRpcReceiptSupportingTest {
    private class ResultStorageUncertain : Exception()

    @Test fun njr01NativeResultIsDurableAndUnacknowledgedBeforeActualReceipt(): Unit = runBlocking {
        withFixture { rpc, native ->
            val original = native.stage()
            val durable = CompletableDeferred<StoredKernelResultV1>()
            val release = CompletableDeferred<Unit>()
            coroutineScope {
                val call = async {
                    rpc.bridge.execute(rpc.credentials, original.request(), rpc.actor) { offered ->
                        val stored = StoredKernelResultV1.from(offered)
                        assertEquals(JournalWrite.DURABLE, native.journal.remember(original.operationId, stored))
                        native.assertRecorded(original, stored)
                        durable.complete(stored)
                        release.await()
                    }
                }
                val stored = withTimeout(10_000) { durable.await() }
                val retained = rpc.awaitRetainedPayload()
                assertTrue(retained > 0)
                delay(250)
                assertFalse(call.isCompleted)
                assertEquals(retained, rpc.host.diagnostics.value.retainedPayloadBytes)
                release.complete(Unit)
                val returned = assertIs<MutationReply.Recorded>(call.await())
                assertEquals(stored, StoredKernelResultV1.from(returned))
                withTimeout(5_000) { rpc.host.diagnostics.first { it.retainedPayloadBytes < retained } }
                native.reopen()
                native.assertRecorded(original, stored)
            }
            assertEquals(1, rpc.executeCount.get())
            assertEquals(0, rpc.lookupCount.get())
        }
    }

    @Test fun njr02PostForceUnknownWriteWithholdsReceiptAndRecoversExactOriginal(): Unit = runBlocking {
        withFixture { rpc, native ->
            val original = native.stage()
            var offered: StoredKernelResultV1? = null
            val failure = runCatching {
                rpc.bridge.execute(rpc.credentials, original.request(), rpc.actor) { result ->
                    offered = StoredKernelResultV1.from(result)
                    native.failAfterNextPublication = true
                    assertEquals(JournalWrite.UNAVAILABLE,
                        native.journal.remember(original.operationId, checkNotNull(offered)))
                    throw ResultStorageUncertain()
                }
            }.exceptionOrNull()
            assertIs<ResultStorageUncertain>(failure)
            assertEquals(1, native.postForceFaults)
            assertTrue(Files.isRegularFile(native.writeAheadPath))
            assertTrue(rpc.awaitRetainedPayload() > 0)
            val retained = rpc.host.diagnostics.value.retainedPayloadBytes
            delay(500)
            assertEquals(retained, rpc.host.diagnostics.value.retainedPayloadBytes,
                "An unknown native result write cannot permit the actual SDK Receipt")
            native.reopen(recoverWrites = true)
            assertFalse(Files.exists(native.writeAheadPath))
            native.assertRecorded(original, checkNotNull(offered))
            recoverSameOriginal(rpc, native, original, checkNotNull(offered))
        }
    }

    @Test fun njr03CancelledReplyAfterNativeRetentionDoesNotSendReceiptOrReexecute(): Unit = runBlocking {
        withFixture { rpc, native ->
            val original = native.stage()
            val durable = CompletableDeferred<StoredKernelResultV1>()
            coroutineScope {
                val call = async {
                    rpc.bridge.execute(rpc.credentials, original.request(), rpc.actor) { offered ->
                        val stored = StoredKernelResultV1.from(offered)
                        assertEquals(JournalWrite.DURABLE, native.journal.remember(original.operationId, stored))
                        durable.complete(stored)
                        awaitCancellation()
                    }
                }
                val stored = withTimeout(10_000) { durable.await() }
                val retained = rpc.awaitRetainedPayload()
                call.cancelAndJoin()
                assertTrue(call.isCancelled)
                delay(500)
                assertEquals(retained, rpc.host.diagnostics.value.retainedPayloadBytes,
                    "Durable local retention cannot acknowledge an abandoned SDK reply waiter")
                native.reopen()
                native.assertRecorded(original, stored)
                recoverSameOriginal(rpc, native, original, stored)
            }
        }
    }

    private suspend fun recoverSameOriginal(rpc: Dra09OfficialRpcFixture, native: NativeJournal,
        original: StoredClientIntentV1, expected: StoredKernelResultV1) {
        var retainedAtLookupAcceptance = 0L
        val recovered = rpc.bridge.lookup(rpc.credentials, original.identity(), rpc.actor) { result ->
            assertEquals(expected, StoredKernelResultV1.from(result))
            assertEquals(JournalWrite.DURABLE, native.journal.remember(original.operationId, expected))
            native.assertRecorded(original, expected)
            retainedAtLookupAcceptance = rpc.awaitRetainedPayload()
        }
        val found = assertIs<LookupReply.Found>(recovered)
        assertTrue(found.result.replayed)
        assertEquals(expected, StoredKernelResultV1.from(found.result))
        withTimeout(5_000) { rpc.host.diagnostics.first { it.retainedPayloadBytes < retainedAtLookupAcceptance } }
        assertEquals(1, rpc.executeCount.get(), "Recovery must never repeat the original Execute")
        assertEquals(1, rpc.lookupCount.get())
        native.reopen()
        native.assertRecorded(original, expected)
    }

    private suspend fun withFixture(block: suspend (Dra09OfficialRpcFixture, NativeJournal) -> Unit) {
        val rpc = Dra09OfficialRpcFixture.start()
        var native: NativeJournal? = null
        try {
            assertEquals(0L, rpc.host.diagnostics.value.completedCalls)
            assertTrue(rpc.host.requests.value.entries.isEmpty())
            native = NativeJournal(LocalClientIdentity(rpc.scope, rpc.actor, DomainId.random()))
            native.open(enroll = true)
            block(rpc, native)
        } finally {
            try { native?.close() } finally { rpc.close() }
        }
    }

    /** Test-only fixed binding DATA; native keys/files/work/exclusion and AEAD are real. */
    private class NativeJournal(val owner: LocalClientIdentity) {
        private val root = Files.createTempDirectory(Path.of("/var/tmp"), "pos-native-receipt-")
        private val storage = LanProcessJournalSupport.storage(root)
        private val journalId = DomainId.random()
        private val keyId = DomainId.random()
        private var active = true
        private var file: IntentFile? = null
        lateinit var journal: LocalClientIntentJournal
            private set
        var failAfterNextPublication = false
        var postForceFaults = 0
            private set
        val writeAheadPath: Path get() = storage.parent.resolve(ROOT).resolve(journalId.value)
            .resolve(ClientJournalWriteCodecV1.FILE_NAME)

        suspend fun open(enroll: Boolean, recoverWrites: Boolean = false) {
            check(file == null && active)
            val work = ClientJournalWork(checkNotNull(ClientJournalProcessLease.acquire(journalId)), JvmClientJournalProcess())
            val binding = object : ClientJournalBindingFacts {
                override fun isCurrent(): Boolean = active.also { if (it) storage.facts.requireCurrent() }
                override fun permitsEnrollment(): Boolean = enroll && isCurrent()
                override fun requireCoordinates(device: LocalClientDeviceIdentity, actor: DomainId?,
                    journal: DomainId, key: DomainId, protection: SelfOwnedKeyProtectionV1) {
                    check(device == LocalClientDeviceIdentity(owner.scope, owner.deviceId) && actor == owner.actorId &&
                        journal == journalId && key == keyId && protection == SelfOwnedKeyProtectionV1.OS_ISOLATED)
                }
                override val rootName = ROOT
                override val keyAliasNamespace = "ukkera.supporting.receipt-key/"
                override val headAliasNamespace = "ukkera.supporting.receipt-head/"
                override val aeadDomain = "ukkera.supporting.native-receipt-aead/v1"
                override val headDigestDomain = "ukkera.supporting.native-receipt-head/v1"
                override val fixedKind = ClientJournalKind.INTENTS
                override val employeeEnrollmentCommitment: String? = null
                override val pairedDeviceEnrollmentCommitment: String? = null
                override val pairedActorEnrollmentCommitment: String? = null
            }
            val actual = DesktopClientJournalNative(storage.parent, work, storage.keys, storage.facts)
            val fault = object : ClientJournalNative by actual {
                override fun publishPrepared(name: String, archive: Boolean, ciphertext: ByteArray,
                    maximum: Int, beforePublish: () -> Unit) {
                    actual.publishPrepared(name, archive, ciphertext, maximum, beforePublish)
                    if (failAfterNextPublication) {
                        failAfterNextPublication = false
                        postForceFaults++
                        throw IOException("Self-authored post-native-force observation failure")
                    }
                }
            }
            val opened = IntentFile(owner, journalId, keyId, work, binding, fault)
            file = opened // Retain even a failed acquisition for certain native close.
            val result = work.run { object : ClientJournalTask<Unit> {
                override fun execute() {
                    opened.openNative(enroll, recoverWrites)
                    AndroidEncryptedClientIntentJournal.validateExisting(opened)
                    opened.admitNativeHead(enroll)
                    opened.assertContinuity()
                    opened.attach()
                }
                override fun discard(value: Unit) { opened.closeNative() }
                override fun clearInputs() = Unit
            } }
            assertIs<ClientJournalOutcome.Value<Unit>>(result)
            journal = AndroidEncryptedClientIntentJournal.fromExisting(opened)
        }

        suspend fun stage(): StoredClientIntentV1 {
            val operation = OperationId.random()
            val request = MutationRequest(operation, LocalSalesStoreProfile.CASH_COMMAND,
                LocalCashCommandCodec.encode(LocalCashRequestV1.NonSale(DomainId.random(), Revision(0),
                    DomainId.random(), NonSaleCashKind.NON_SALE_PAY_IN, Money(Currency.EGP, 11400),
                    LocalCashEvidenceV1(DomainId.random(), UtcInstant.parseCanonical("2026-11-18T00:00:00Z")),
                    "Synthetic Receipt boundary DATA")))
            val original = StoredClientIntentV1.staged(owner,
                LocalCommandIntent(operation, LocalAction.CASH_NON_SALE, 1, null, emptyList()), request,
                LocalText("Receipt supporting original", "Receipt supporting original"),
                listOf(LocalRecordValue(LocalText("Source", "Source"), LocalText("Synthetic", "Synthetic"))))
            assertEquals(JournalWrite.DURABLE, journal.stage(original))
            assertEquals(JournalWrite.DURABLE, journal.markDispatched(operation))
            return original
        }

        suspend fun assertRecorded(original: StoredClientIntentV1, expected: StoredKernelResultV1) {
            val retained = assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal.find(original.operationId)).value)
            assertTrue(original.sameIntent(retained))
            assertEquals(expected, retained.recorded)
            assertEquals(LocalPendingPhase.RECORDED_UNACKNOWLEDGED, retained.localPhase)
            assertFalse(retained.acknowledged, "Application acknowledgement is separate from the SDK Receipt")
        }

        suspend fun reopen(recoverWrites: Boolean = false) {
            checkNotNull(file).closeOwner()
            file = null
            open(enroll = false, recoverWrites = recoverWrites)
        }

        suspend fun close() {
            file?.closeOwner()
            file = null
            active = false
            // Preserve native originals/keys on both success and failure; no recursive deletion.
            println("NJR native SOFTWARE journal retained at $root")
        }

        companion object { const val ROOT = "ukkera-native-receipt-supporting-v1" }
    }

    private class IntentFile(owner: LocalClientIdentity, journal: DomainId, key: DomainId,
        work: ClientJournalWork, binding: ClientJournalBindingFacts, native: ClientJournalNative) :
        ClientJournalFileCore(LocalClientDeviceIdentity(owner.scope, owner.deviceId), owner.actorId, journal,
            key, SelfOwnedKeyProtectionV1.OS_ISOLATED, work, binding, native) {
        override fun initialManifest() = AndroidEncryptedClientIntentJournal.originalEmptyManifest(this)
        private var denied = false
        private val facet = object : ClientJournalPhysicalOwner {
            override fun denyPhysical() { denied = true }
            override val physicalDenied get() = denied
            override val physicalLoansDrained = true
            override suspend fun awaitPhysicalDrain() = Unit
        }
        fun attach() = attachAdmittedOwner(facet)
    }
}

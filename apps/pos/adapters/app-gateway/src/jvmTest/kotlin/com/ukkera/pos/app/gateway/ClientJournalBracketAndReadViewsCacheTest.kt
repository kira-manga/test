package com.ukkera.pos.app.gateway

import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Wave 8 regression tests verifying:
 * 1. [ClientJournalFileCore] brackets `checkedKey()` (data-key witness decrypt) and
 *    [ClientJournalHead.readHeads] per `owned` task — reducing ~18× redundant TEE/DPAPI
 *    witness decryptions per `replaceManifest()` down to <= 3 total decrypts while still
 *    verifying pre- and post-task key custody.
 * 2. [ProtectedClientReadViews] read-through cache serves repeated `load()` calls with 0
 *    additional decrypts when `manifestFastStamp()` is unchanged, never triggers
 *    `work.requireActive()` outside an armed segment, and invalidates immediately when
 *    `manifestFastStamp()` advances.
 */
class ClientJournalBracketAndReadViewsCacheTest {
    private fun <T> task(block: () -> T): ClientJournalTask<T> = object : ClientJournalTask<T> {
        override fun execute(): T = block()
        override fun discard(value: T) = Unit
        override fun clearInputs() = Unit
    }

    @Test
    fun replaceManifestAndReadBracketWitnessDecryptsAndReadHeads(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            val file = fixture.open(enroll = true)
            fixture.keys.resetCounters()

            // A read task should verify the witness ONCE (plus 1 payload decrypt = 2 total decrypts).
            val readOutcome = assertIs<ClientJournalOutcome.Value<ByteArray>>(
                file.owned { task { file.readManifest(MAX_CLIENT_INTENT_MANIFEST_BYTES) } },
            )
            assertContentEquals(byteArrayOf(1), readOutcome.value)
            assertTrue(fixture.keys.decryptCalls.get() <= 2, "Expected <=2 decrypts on read, got ${fixture.keys.decryptCalls.get()}")
            assertTrue(fixture.keys.keyNameCalls.get() <= 3, "Expected <=3 keyNames calls on read, got ${fixture.keys.keyNameCalls.get()}")

            // A write task should verify witness at entry + exit + payload check (<= 4 total decrypts, down from ~18+).
            fixture.keys.resetCounters()
            assertIs<ClientJournalOutcome.Value<Unit>>(
                file.owned { task { file.replaceManifest(byteArrayOf(2, 3, 4), MAX_CLIENT_INTENT_MANIFEST_BYTES) } },
            )
            assertTrue(fixture.keys.decryptCalls.get() <= 4, "Expected <=4 decrypts on write, got ${fixture.keys.decryptCalls.get()}")
            assertTrue(fixture.keys.keyNameCalls.get() <= 8, "Expected <=8 keyNames calls on write, got ${fixture.keys.keyNameCalls.get()}")

            file.closeOwner()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun readViewsFastStampServesCachedLoadsWithoutDecryptAndInvalidatesOnStampChange(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            val file = fixture.open(enroll = true)
            val views = file.readViews()
            val batchA = fixture.batch("A")

            assertEquals(JournalWrite.DURABLE, views.replace(batchA))
            fixture.keys.resetCounters()

            // Repeated load() with unchanged fast stamp must hit RAM cache with 0 decrypts and NOT retire child.
            val hit1 = assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(views.load())
            assertEquals(batchA, hit1.value)
            val hit2 = assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(views.load())
            assertEquals(batchA, hit2.value)
            assertEquals(0, fixture.keys.decryptCalls.get(), "Expected 0 decrypts on fast-stamp cache hit")

            // Advancing the fast stamp (simulating sub-second mtime/ctime change) must bypass cache and re-read from disk.
            fixture.fastStampCounter.incrementAndGet()
            val reloaded = assertIs<JournalRead.Value<StoredClientReadViewBatchV1?>>(views.load())
            assertEquals(batchA, reloaded.value)
            assertTrue(fixture.keys.decryptCalls.get() > 0, "Expected disk decrypt reload after fast-stamp change")

            file.closeOwner()
        } finally {
            fixture.close()
        }
    }

    private class Fixture {
        private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString().padStart(12, '0'))
        val root: Path = Files.createTempDirectory("pos-journal-bracket-")
        val keys = CountingKeys()
        val fastStampCounter = AtomicLong(1L)
        val owner = LocalClientIdentity(BranchScope(id(41), id(42), id(43)), id(44), id(45))
        private val files = mutableListOf<TestFile>()
        private val facts = object : DesktopJournalPlatformFacts {
            override val targetDigest = "b".repeat(64)
            override val volumeId = "0123abcd-0000-4000-8000-00000000bcde"
            override fun requireCurrent() = Unit
        }

        suspend fun open(enroll: Boolean): TestFile {
            val work = ClientJournalWork(checkNotNull(ClientJournalProcessLease.acquire(id(10))), JvmClientJournalProcess())
            val binding = object : ClientJournalBindingFacts {
                override fun isCurrent() = true
                override fun permitsEnrollment() = enroll
                override fun requireCoordinates(
                    owner: LocalClientDeviceIdentity,
                    actor: DomainId?,
                    journalId: DomainId,
                    keyId: DomainId,
                    protection: SelfOwnedKeyProtectionV1,
                ) = Unit
                override val rootName = "bracket-test-parent"
                override val keyAliasNamespace = "bracket.test-key/"
                override val headAliasNamespace = "bracket.test-head/"
                override val aeadDomain = "ukkera.bracket.test-aead/v1"
                override val headDigestDomain = "ukkera.bracket.test-head/v1"
                override val fixedKind: ClientJournalKind? = null
                override val employeeEnrollmentCommitment: String? = null
                override val pairedDeviceEnrollmentCommitment: String? = null
                override val pairedActorEnrollmentCommitment: String? = null
            }
            val actual = DesktopClientJournalNative(root, work, keys, facts)
            val parent = object : ClientJournalNative by actual {
                override fun forkReadViews(work: ClientJournalWork): ClientJournalNative {
                    val child = actual.forkReadViews(work)
                    return object : ClientJournalNative by child {
                        // Must NOT call work.requireActive() (matching fixed Android manifestFastStamp).
                        override fun manifestFastStamp(): Any = fastStampCounter.get()
                    }
                }
            }
            val file = TestFile(owner, id(10), id(11), work, binding, parent).also { files += it }
            assertIs<ClientJournalOutcome.Value<Unit>>(
                work.run {
                    object : ClientJournalTask<Unit> {
                        override fun execute() {
                            file.openNative(enroll, recoverWrites = false)
                            file.visitArchives { _, _ -> }
                            file.admitNativeHead(enroll)
                            file.attach()
                        }
                        override fun discard(value: Unit) = Unit
                        override fun clearInputs() = Unit
                    }
                },
            )
            return file
        }

        fun batch(text: String): StoredClientReadViewBatchV1 {
            val payload = StoredBytes(text.encodeToByteArray())
            val cursor = LocalMasterChangeCursorV1(
                owner.scope,
                AuthorityIdentity(id(51), id(52), Revision(1)),
                Revision(2),
                JournalSequence(2),
                PayloadDigest("a".repeat(64)),
                owner.actorId,
                owner.deviceId,
                id(53),
                SessionGeneration(1),
                Revision(1),
                Revision(1),
                LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                PayloadDigest("b".repeat(64)),
                sha256(payload.copyBytes()),
            )
            val snapshot = LocalMasterChangesReplyV1.Snapshot(
                ReadReply.Data(payload, Revision(2), UtcInstant.parseCanonical("2026-11-15T00:00:00Z")),
                cursor,
            )
            return StoredClientReadViewBatchV1(
                owner,
                id(54),
                id(55),
                listOf(
                    StoredClientReadViewV1.from(
                        ReadRequest(ReadKey("bracket.read-view", 1), StoredBytes(byteArrayOf(1))),
                        snapshot,
                    ),
                ),
            )
        }

        suspend fun close() {
            files.forEach { runCatching { it.closeOwner() } }
            root.toFile().deleteRecursively()
        }
    }

    private class TestFile(
        owner: LocalClientIdentity,
        journal: DomainId,
        key: DomainId,
        work: ClientJournalWork,
        binding: ClientJournalBindingFacts,
        native: ClientJournalNative,
    ) : ClientJournalFileCore(
        LocalClientDeviceIdentity(owner.scope, owner.deviceId),
        owner.actorId,
        journal,
        key,
        SelfOwnedKeyProtectionV1.OS_ISOLATED,
        work,
        binding,
        native,
    ) {
        override fun initialManifest() = byteArrayOf(1)
        private val facet = object : ClientJournalPhysicalOwner {
            override fun denyPhysical() = Unit
            override val physicalDenied = false
            override val physicalLoansDrained = true
            override suspend fun awaitPhysicalDrain() = Unit
        }
        fun attach() = attachAdmittedOwner(facet)
    }

    private class CountingKeys : DesktopJournalKeys {
        private val held = linkedMapOf<String, ByteArray>()
        val decryptCalls = AtomicInteger()
        val keyNameCalls = AtomicInteger()
        fun resetCounters() {
            decryptCalls.set(0)
            keyNameCalls.set(0)
        }
        override fun keyNames(prefix: String): List<String> {
            keyNameCalls.incrementAndGet()
            return held.keys.filter { it.startsWith(prefix) }
        }
        override fun keyExists(name: String) = name in held
        override fun createKey(name: String, protection: SelfOwnedKeyProtectionV1) {
            check(name !in held)
            held[name] = ByteArray(32).also { SecureRandom().nextBytes(it) }
        }
        override fun deleteKey(name: String) { checkNotNull(held.remove(name)).fill(0) }
        override fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any { check(name in held); return "SOFTWARE" }
        override fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
            val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
            return nonce to cipher(Cipher.ENCRYPT_MODE, name, nonce, aad).doFinal(plaintext)
        }
        override fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
            decryptCalls.incrementAndGet()
            return cipher(Cipher.DECRYPT_MODE, name, nonce, aad).doFinal(ciphertext)
        }
        private fun cipher(mode: Int, name: String, nonce: ByteArray, aad: ByteArray) =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(checkNotNull(held[name]), "AES"), GCMParameterSpec(128, nonce))
                updateAAD(aad)
            }
    }
}

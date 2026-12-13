package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.sales.store.LocalCashCommandCodec
import com.ukkera.pos.sales.store.LocalCashEvidenceV1
import com.ukkera.pos.sales.store.LocalCashRequestV1
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.sales.store.NonSaleCashKind
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/**
 * Supporting regression tests for incremental archive census caching in
 * [ClientJournalFileCore]/[AndroidEncryptedClientIntentJournal] and [JvmEncryptedClientIntentJournal].
 *
 * Verifies multi-archive retention across operations and reopen, immediate same-tick
 * mid-session archive deletion and unknown-file addition fail-closed detection, and
 * full cryptographic tamper rejection on reopen.
 */
class ClientIntentJournalArchiveCensusSupportingTest {
    private val roots = mutableListOf<Path>()

    @AfterTest
    fun cleanup() {
        roots.forEach { it.toFile().deleteRecursively() }
        roots.clear()
    }

    private fun tempRoot(prefix: String): Path = Files.createTempDirectory(
        Path.of(System.getProperty("user.home")),
        prefix,
        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
    ).also { roots.add(it) }

    private fun id(n: Int): DomainId = DomainId("00000000-0000-4000-8000-" + n.toString().padStart(12, '0'))

    private val scope = BranchScope(id(101), id(102), id(103))
    private val deviceId = id(104)
    private val actorId = id(105)
    private val owner = LocalClientIdentity(scope, actorId, deviceId)

    private var nextSeq = 1L

    private fun intentAndResult(opId: OperationId): Pair<StoredClientIntentV1, StoredKernelResultV1> {
        val request = MutationRequest(
            opId,
            LocalSalesStoreProfile.CASH_COMMAND,
            LocalCashCommandCodec.encode(
                LocalCashRequestV1.NonSale(
                    DomainId.random(),
                    Revision(0),
                    DomainId.random(),
                    NonSaleCashKind.NON_SALE_PAY_IN,
                    Money(Currency.EGP, 1000),
                    LocalCashEvidenceV1(DomainId.random(), UtcInstant.parseCanonical("2026-11-18T00:00:00Z")),
                    "Synthetic archive census op",
                ),
            ),
        )
        val staged = StoredClientIntentV1.staged(
            owner = owner,
            intent = LocalCommandIntent(opId, LocalAction.CASH_NON_SALE, 1, null, emptyList()),
            request = request,
            label = LocalText("Synthetic archive census op", "Synthetic archive census op"),
            summary = listOf(LocalRecordValue(LocalText("Op", "Op"), LocalText(opId.value, opId.value))),
        )
        val recorded = StoredKernelResultV1(
            operationId = opId,
            originalActorId = actorId,
            committed = true,
            code = "COMMITTED",
            payloadHex = "7b7d",
            authorityEpoch = Revision(1),
            sequence = JournalSequence(nextSeq++),
            recordedAt = UtcInstant.parseCanonical("2026-11-18T00:00:01Z"),
        )
        return staged to recorded
    }

    private suspend fun recordAndAck(journal: LocalClientIntentJournal, opId: OperationId): StoredClientIntentV1 {
        val (staged, result) = intentAndResult(opId)
        assertEquals(JournalWrite.DURABLE, journal.stage(staged))
        assertEquals(JournalWrite.DURABLE, journal.markDispatched(opId))
        assertEquals(JournalWrite.DURABLE, journal.remember(opId, result))
        assertEquals(JournalWrite.DURABLE, journal.acknowledge(opId, result))
        val retained = assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal.find(opId)).value
        assertNotNull(retained)
        assertEquals(true, retained.acknowledged)
        return retained
    }

    @Test
    fun sharedCoreRetainsMultipleArchivesAndFailsClosedOnImmediateDeleteAddAndReopenCorruption(): Unit = runBlocking {
        val root = tempRoot("pos-shared-census-")
        val keys = MemoryDesktopKeys()
        val facts = object : DesktopJournalPlatformFacts {
            override val targetDigest = "b".repeat(64)
            override val volumeId = "0123abcd-0000-4000-8000-00000000abce"
            override fun requireCurrent() = Unit
        }
        val journalId = id(201)
        val keyId = id(202)
        val archiveDir = root.resolve("census-journals").resolve(journalId.value).resolve(ClientJournalFileCore.ARCHIVE)

        fun openShared(enroll: Boolean): Pair<TestIntentFile, AndroidEncryptedClientIntentJournal>? {
            val work = ClientJournalWork(checkNotNull(ClientJournalProcessLease.acquire(journalId)), JvmClientJournalProcess())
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
                override val rootName = "census-journals"
                override val keyAliasNamespace = "census.journal-key/"
                override val headAliasNamespace = "census.journal-head/"
                override val aeadDomain = "ukkera.desktop.census-aead/v1"
                override val headDigestDomain = "ukkera.desktop.census-head/v1"
                override val fixedKind = ClientJournalKind.INTENTS
                override val employeeEnrollmentCommitment: String? = null
                override val pairedDeviceEnrollmentCommitment: String? = null
                override val pairedActorEnrollmentCommitment: String? = null
            }
            val file = TestIntentFile(
                LocalClientDeviceIdentity(scope, deviceId),
                actorId,
                journalId,
                keyId,
                work,
                binding,
                DesktopClientJournalNative(root, work, keys, facts),
            )
            val outcome = runBlocking {
                work.run {
                    object : ClientJournalTask<Unit> {
                        override fun execute() {
                            file.openNative(enroll = enroll, recoverWrites = false)
                            AndroidEncryptedClientIntentJournal.validateExisting(file)
                            file.admitNativeHead(enroll)
                            file.assertContinuity()
                        }
                        override fun discard(value: Unit) { file.closeNative() }
                        override fun clearInputs() = Unit
                    }
                }
            }
            return if (outcome is ClientJournalOutcome.Value) {
                file to AndroidEncryptedClientIntentJournal.fromExisting(file)
            } else {
                runCatching { runBlocking { file.closeOwner() } }
                null
            }
        }

        // 1. Create and archive 12 sequential operations, then close and reopen cleanly.
        val ops = List(12) { OperationId.random() }
        val (file1, journal1) = assertNotNull(openShared(enroll = true))
        try {
            for (op in ops) recordAndAck(journal1, op)
            assertEquals(emptyList(), assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(journal1.pending()).value)
        } finally {
            file1.closeOwner()
        }

        val (file2, journal2) = assertNotNull(openShared(enroll = false))
        try {
            for (op in ops) {
                val found = assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal2.find(op)).value
                assertNotNull(found)
                assertEquals(true, found.acknowledged)
            }
            val opAfterReopen = OperationId.random()
            recordAndAck(journal2, opAfterReopen)

            // 2. Immediate mid-session unknown file addition fails closed on the next operation.
            val rogue = archiveDir.resolve("${OperationId.random().value}.v1.enc")
            Files.write(rogue, byteArrayOf(1, 2, 3))
            try {
                assertEquals(JournalRead.Unavailable, journal2.find(opAfterReopen))
            } finally {
                Files.deleteIfExists(rogue)
            }
        } finally {
            file2.closeOwner()
        }

        // 3. Reopen cleanly, acknowledge a fresh op, then immediately delete an archive file mid-session.
        val (file3, journal3) = assertNotNull(openShared(enroll = false))
        try {
            val op3 = OperationId.random()
            recordAndAck(journal3, op3)
            val victim = archiveDir.resolve("${ops.first().value}.v1.enc")
            val backup = Files.readAllBytes(victim)
            Files.delete(victim)
            try {
                val (nextIntent, _) = intentAndResult(OperationId.random())
                assertEquals(JournalWrite.UNAVAILABLE, journal3.stage(nextIntent))
            } finally {
                Files.write(victim, backup)
                Files.setPosixFilePermissions(victim, PosixFilePermissions.fromString("rw-------"))
            }
        } finally {
            file3.closeOwner()
        }

        // 4. Corrupt a byte in an archived file while closed -> reopen MUST fail closed.
        val target = archiveDir.resolve("${ops.last().value}.v1.enc")
        val corrupted = Files.readAllBytes(target)
        corrupted[corrupted.size - 1] = (corrupted[corrupted.size - 1].toInt() xor 1).toByte()
        Files.write(target, corrupted)
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-------"))
        assertEquals(null, openShared(enroll = false))
    }

    @Test
    fun jvmEncryptedIntentJournalFailsClosedOnImmediateDeleteAndReopenCorruption(): Unit = runBlocking {
        val dir = tempRoot("pos-jvm-census-")
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val journalId = id(301)
        val keyId = id(302)
        val processContext = DomainId.random()
        val custody = JvmClientJournalCustody {
            JvmClientJournalCustodyView(dir, owner, journalId, keyId, processContext, key) { true }
        }
        val ops = List(8) { OperationId.random() }
        val opened1 = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.createNew(custody)).journal
        try {
            for (op in ops) recordAndAck(opened1, op)
            // Immediate mid-session archive deletion fails closed even within the same filesystem mtime tick.
            val victim = dir.resolve("archive").resolve("${ops.first().value}.v1.enc")
            val backup = Files.readAllBytes(victim)
            Files.delete(victim)
            try {
                val (nextIntent, _) = intentAndResult(OperationId.random())
                assertEquals(JournalWrite.UNAVAILABLE, opened1.stage(nextIntent))
            } finally {
                Files.write(victim, backup)
                Files.setPosixFilePermissions(victim, PosixFilePermissions.fromString("rw-------"))
            }
        } finally {
            opened1.close()
        }

        // Reopen cleanly after restoring the deleted archive.
        val opened2 = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.openExisting(custody)).journal
        try {
            for (op in ops) {
                val retained = assertIs<JournalRead.Value<StoredClientIntentV1?>>(opened2.find(op)).value
                assertNotNull(retained)
                assertEquals(true, retained.acknowledged)
            }
        } finally {
            opened2.close()
        }

        // Corrupt a byte in an archived file -> reopen MUST fail closed.
        val target = dir.resolve("archive").resolve("${ops.last().value}.v1.enc")
        val corrupted = Files.readAllBytes(target)
        corrupted[corrupted.size - 1] = (corrupted[corrupted.size - 1].toInt() xor 1).toByte()
        Files.write(target, corrupted)
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-------"))
        assertIs<JvmClientJournalOpenResult.Unavailable>(JvmEncryptedClientIntentJournal.openExisting(custody))
    }

    @Test
    fun sharedCoreCompactsLooseArchivesIntoSealedSegmentsSupportsLookupDuplicateDetectionAndFailsClosedOnSegmentTamper(): Unit = runBlocking {
        val root = tempRoot("pos-shared-compact-")
        val keys = MemoryDesktopKeys()
        val facts = object : DesktopJournalPlatformFacts {
            override val targetDigest = "c".repeat(64)
            override val volumeId = "0123abcd-0000-4000-8000-00000000abcf"
            override fun requireCurrent() = Unit
        }
        val journalId = id(211)
        val keyId = id(212)
        val archiveDir = root.resolve("compact-journals").resolve(journalId.value).resolve(ClientJournalFileCore.ARCHIVE)

        fun openShared(enroll: Boolean): Pair<TestIntentFile, AndroidEncryptedClientIntentJournal>? {
            val work = ClientJournalWork(checkNotNull(ClientJournalProcessLease.acquire(journalId)), JvmClientJournalProcess())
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
                override val rootName = "compact-journals"
                override val keyAliasNamespace = "compact.journal-key/"
                override val headAliasNamespace = "compact.journal-head/"
                override val aeadDomain = "ukkera.desktop.compact-aead/v1"
                override val headDigestDomain = "ukkera.desktop.compact-head/v1"
                override val fixedKind = ClientJournalKind.INTENTS
                override val employeeEnrollmentCommitment: String? = null
                override val pairedDeviceEnrollmentCommitment: String? = null
                override val pairedActorEnrollmentCommitment: String? = null
            }
            val file = TestIntentFile(
                LocalClientDeviceIdentity(scope, deviceId),
                actorId,
                journalId,
                keyId,
                work,
                binding,
                DesktopClientJournalNative(root, work, keys, facts),
            )
            val outcome = runBlocking {
                work.run {
                    object : ClientJournalTask<Unit> {
                        override fun execute() {
                            file.openNative(enroll = enroll, recoverWrites = false)
                            AndroidEncryptedClientIntentJournal.validateExisting(file)
                            file.admitNativeHead(enroll)
                            file.assertContinuity()
                        }
                        override fun discard(value: Unit) { file.closeNative() }
                        override fun clearInputs() = Unit
                    }
                }
            }
            return if (outcome is ClientJournalOutcome.Value) {
                file to AndroidEncryptedClientIntentJournal.fromExisting(file)
            } else {
                runCatching { runBlocking { file.closeOwner() } }
                null
            }
        }

        val totalOps = ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT + 5
        val ops = List(totalOps) { OperationId.random() }
        val (file1, journal1) = assertNotNull(openShared(enroll = true))
        try {
            for (op in ops) recordAndAck(journal1, op)
            val archiveNames = Files.list(archiveDir).use { stream ->
                stream.map { it.fileName.toString() }.toList().sorted()
            }
            val segName = ClientArchiveSegmentCodecV2.segmentName(1L)
            assertEquals(true, segName in archiveNames)
            assertEquals(6, archiveNames.size) // 1 sealed segment (256 entries) + 5 loose archives

            // Lookup across sealed segment and loose archives.
            val firstRetained = assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal1.find(ops.first())).value
            assertNotNull(firstRetained)
            assertEquals(true, firstRetained.acknowledged)
            val lastRetained = assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal1.find(ops.last())).value
            assertNotNull(lastRetained)
            assertEquals(true, lastRetained.acknowledged)

            // Duplicate stage with different payload against a compacted operation MUST fail with IDENTITY_CONFLICT.
            val (conflicting, _) = intentAndResult(ops.first())
            assertEquals(JournalWrite.IDENTITY_CONFLICT, journal1.stage(conflicting))
        } finally {
            file1.closeOwner()
        }

        // Reopen cleanly, verify sealed-segment index lookup + duplicate rejection + fresh write after reopen.
        val (file2, journal2) = assertNotNull(openShared(enroll = false))
        try {
            val midOp = ops[128]
            val foundMid = assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal2.find(midOp)).value
            assertNotNull(foundMid)
            assertEquals(true, foundMid.acknowledged)
            val (conflictingAfterReopen, _) = intentAndResult(midOp)
            assertEquals(JournalWrite.IDENTITY_CONFLICT, journal2.stage(conflictingAfterReopen))
            recordAndAck(journal2, OperationId.random())
        } finally {
            file2.closeOwner()
        }

        // Tampering a byte in the sealed segment while closed MUST fail closed on reopen.
        val segPath = archiveDir.resolve(ClientArchiveSegmentCodecV2.segmentName(1L))
        val backup = Files.readAllBytes(segPath)
        val tampered = backup.copyOf()
        tampered[tampered.size - 1] = (tampered[tampered.size - 1].toInt() xor 1).toByte()
        Files.write(segPath, tampered)
        Files.setPosixFilePermissions(segPath, PosixFilePermissions.fromString("rw-------"))
        assertEquals(null, openShared(enroll = false))

        // Deleting the sealed segment while closed MUST also fail closed on reopen.
        Files.delete(segPath)
        assertEquals(null, openShared(enroll = false))

        // Restoring the exact sealed segment allows clean reopen again.
        Files.write(segPath, backup)
        Files.setPosixFilePermissions(segPath, PosixFilePermissions.fromString("rw-------"))
        val (file3, journal3) = assertNotNull(openShared(enroll = false))
        try {
            val restored = assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal3.find(ops.first())).value
            assertNotNull(restored)
            assertEquals(true, restored.acknowledged)
        } finally {
            file3.closeOwner()
        }
    }

    @Test
    fun jvmEncryptedIntentJournalCompactsLooseArchivesIntoSealedSegmentsAndFailsClosedOnSegmentTamper(): Unit = runBlocking {
        val dir = tempRoot("pos-jvm-compact-")
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val journalId = id(311)
        val keyId = id(312)
        val processContext = DomainId.random()
        val custody = JvmClientJournalCustody {
            JvmClientJournalCustodyView(dir, owner, journalId, keyId, processContext, key) { true }
        }
        val totalOps = ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT + 4
        val ops = List(totalOps) { OperationId.random() }
        val archiveDir = dir.resolve("archive")
        val segName = ClientArchiveSegmentCodecV2.segmentName(1L)

        val opened1 = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.createNew(custody)).journal
        try {
            for (op in ops) recordAndAck(opened1, op)
            val archiveNames = Files.list(archiveDir).use { stream ->
                stream.map { it.fileName.toString() }.toList().sorted()
            }
            assertEquals(true, segName in archiveNames)
            assertEquals(5, archiveNames.size) // 1 sealed segment (256 entries) + 4 loose archives
            val (conflicting, _) = intentAndResult(ops.first())
            assertEquals(JournalWrite.IDENTITY_CONFLICT, opened1.stage(conflicting))
        } finally {
            opened1.close()
        }

        val opened2 = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.openExisting(custody)).journal
        try {
            for (index in listOf(0, 127, 255, totalOps - 1)) {
                val retained = assertIs<JournalRead.Value<StoredClientIntentV1?>>(opened2.find(ops[index])).value
                assertNotNull(retained)
                assertEquals(true, retained.acknowledged)
            }
        } finally {
            opened2.close()
        }

        val segPath = archiveDir.resolve(segName)
        val corrupted = Files.readAllBytes(segPath)
        corrupted[corrupted.size - 1] = (corrupted[corrupted.size - 1].toInt() xor 1).toByte()
        Files.write(segPath, corrupted)
        Files.setPosixFilePermissions(segPath, PosixFilePermissions.fromString("rw-------"))
        assertIs<JvmClientJournalOpenResult.Unavailable>(JvmEncryptedClientIntentJournal.openExisting(custody))
    }

    private class TestIntentFile(
        owner: LocalClientDeviceIdentity,
        actor: DomainId,
        journal: DomainId,
        key: DomainId,
        work: ClientJournalWork,
        binding: ClientJournalBindingFacts,
        native: ClientJournalNative,
    ) : ClientJournalFileCore(owner, actor, journal, key, SelfOwnedKeyProtectionV1.OS_ISOLATED, work, binding, native) {
        override fun initialManifest(): ByteArray = AndroidEncryptedClientIntentJournal.originalEmptyManifest(this)
    }

    private class MemoryDesktopKeys : DesktopJournalKeys {
        private val keys = linkedMapOf<String, ByteArray>()
        override fun keyNames(prefix: String) = keys.keys.filter { it.startsWith(prefix) }
        override fun keyExists(name: String) = name in keys
        override fun createKey(name: String, protection: SelfOwnedKeyProtectionV1) {
            check(name !in keys)
            keys[name] = ByteArray(32).also { SecureRandom().nextBytes(it) }
        }
        override fun deleteKey(name: String) { checkNotNull(keys.remove(name)) }
        override fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any {
            check(name in keys)
            return "SOFTWARE"
        }
        override fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> {
            val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(checkNotNull(keys[name]), "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return nonce to cipher.doFinal(plaintext)
        }
        override fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(checkNotNull(keys[name]), "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(ciphertext)
        }
    }
}

package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalRecordValue
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.catalog.store.LocalBeginPurchasingDocumentV1
import com.ukkera.pos.catalog.store.LocalCompletePurchasingDocumentV1
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.sales.store.LocalCashCommandCodec
import com.ukkera.pos.sales.store.LocalCashEvidenceV1
import com.ukkera.pos.sales.store.LocalCashRequestV1
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.sales.store.NonSaleCashKind
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.PurchasingEvidenceMediaV1
import com.ukkera.pos.security.PurchasingEvidencePurposeV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.nio.ByteBuffer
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

    @Test
    fun sharedCoreCompactionCrashRecoveryMultiSegmentChainingAndDocumentaryPreservation(): Unit = runBlocking {
        val root = tempRoot("pos-shared-compact-recovery-")
        val keys = MemoryDesktopKeys()
        val facts = object : DesktopJournalPlatformFacts {
            override val targetDigest = "d".repeat(64)
            override val volumeId = "0123abcd-0000-4000-8000-00000000abd0"
            override fun requireCurrent() = Unit
        }
        val journalId = id(411)
        val keyId = id(412)
        val journalDir = root.resolve("compact-recovery-journals").resolve(journalId.value)
        val archiveDir = journalDir.resolve(ClientJournalFileCore.ARCHIVE)

        fun openShared(
            enroll: Boolean,
            recoverWrites: Boolean,
            wrapNative: (ClientJournalNative) -> ClientJournalNative = { it },
        ): Pair<TestIntentFile, AndroidEncryptedClientIntentJournal>? {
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
                override val rootName = "compact-recovery-journals"
                override val keyAliasNamespace = "compact.rec-key/"
                override val headAliasNamespace = "compact.rec-head/"
                override val aeadDomain = "ukkera.desktop.compact-rec-aead/v1"
                override val headDigestDomain = "ukkera.desktop.compact-rec-head/v1"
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
                wrapNative(DesktopClientJournalNative(root, work, keys, facts)),
            )
            val outcome = runBlocking {
                work.run {
                    object : ClientJournalTask<Unit> {
                        override fun execute() {
                            file.openNative(enroll = enroll, recoverWrites = recoverWrites)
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

        // 1. Save a genuine documentary source and acknowledge its begin operation, plus 255 ordinary ops.
        //    Then inject a Step B crash leaving a 0-byte write.pending (TEMPORARY) right after segment 1 publishes.
        val docBytes = "synthetic-invoice-pdf-bytes".encodeToByteArray()
        val docId = id(420)
        val beginOp = OperationId.random()
        val chunkOp = OperationId.random()
        val completeOp = OperationId.random()
        val docSource = StoredClientDocumentarySourceV1.prepare(
            owner = owner,
            beginOperationId = beginOp,
            begin = LocalBeginPurchasingDocumentV1(
                documentId = docId,
                supplierId = id(421),
                expectedSupplierRevision = Revision(1),
                supplierReferenceOriginal = "INV-COMPACT-001",
                documentDate = null,
                purpose = PurchasingEvidencePurposeV1.SUPPLIER_INVOICE,
                media = PurchasingEvidenceMediaV1.PDF,
                originalFileName = "inv-compact-001.pdf",
                byteLength = docBytes.size,
                exactBytesDigest = sha256(docBytes),
                chunkDigests = listOf(sha256(docBytes)),
            ),
            chunkOperationIds = listOf(chunkOp),
            completeOperationId = completeOp,
            complete = LocalCompletePurchasingDocumentV1(docId, beginOp),
            originalBytes = docBytes,
        )
        val seg1Ops = List(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) { OperationId.random() }
        var injectedStepBCrash = false
        val (file1, journal1) = assertNotNull(
            openShared(enroll = true, recoverWrites = false) { base ->
                object : ClientJournalNative by base {
                    override fun publishPrepared(
                        name: String,
                        archive: Boolean,
                        ciphertext: ByteArray,
                        maximum: Int,
                        beforePublish: () -> Unit,
                    ) {
                        if (!archive && name == ClientJournalFileCore.MANIFEST &&
                            base.archiveExists(ClientArchiveSegmentCodecV2.segmentName(1L)) &&
                            !injectedStepBCrash
                        ) {
                            injectedStepBCrash = true
                            val tempPath = journalDir.resolve(ClientJournalFileCore.TEMPORARY)
                            Files.createFile(tempPath, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
                            throw IllegalStateException("injected.step_b.zero_byte_temporary")
                        }
                        base.publishPrepared(name, archive, ciphertext, maximum, beforePublish)
                    }
                }
            },
        )
        try {
            assertEquals(JournalWrite.DURABLE, journal1.saveDocumentarySource(docSource))
            val docBeginIntent = StoredClientIntentV1.staged(
                owner = owner,
                intent = LocalCommandIntent(beginOp, LocalAction.PURCHASING_DOCUMENT_CAPTURE, 1, null, emptyList()),
                request = docSource.beginRequest(),
                label = LocalText("Doc begin", "Doc begin"),
                summary = listOf(LocalRecordValue(LocalText("Doc", "Doc"), LocalText(docId.value, docId.value))),
            )
            val docBeginRecorded = StoredKernelResultV1(
                operationId = beginOp,
                originalActorId = actorId,
                committed = true,
                code = "COMMITTED",
                payloadHex = "7b7d",
                authorityEpoch = Revision(1),
                sequence = JournalSequence(nextSeq++),
                recordedAt = UtcInstant.parseCanonical("2026-11-18T00:00:01Z"),
            )
            assertEquals(JournalWrite.DURABLE, journal1.stage(docBeginIntent))
            assertEquals(JournalWrite.DURABLE, journal1.markDispatched(beginOp))
            assertEquals(JournalWrite.DURABLE, journal1.remember(beginOp, docBeginRecorded))
            assertEquals(JournalWrite.DURABLE, journal1.acknowledge(beginOp, docBeginRecorded))

            for (i in 0 until seg1Ops.lastIndex) {
                recordAndAck(journal1, seg1Ops[i])
            }
            // The 256th non-documentary archive triggers compaction; Step B crashes with a 0-byte write.pending.
            val lastSeg1 = seg1Ops.last()
            val (stagedLast, recordedLast) = intentAndResult(lastSeg1)
            assertEquals(JournalWrite.DURABLE, journal1.stage(stagedLast))
            assertEquals(JournalWrite.DURABLE, journal1.markDispatched(lastSeg1))
            assertEquals(JournalWrite.DURABLE, journal1.remember(lastSeg1, recordedLast))
            assertEquals(JournalWrite.UNAVAILABLE, journal1.acknowledge(lastSeg1, recordedLast))
            assertEquals(true, injectedStepBCrash)
            assertEquals(true, Files.exists(journalDir.resolve(ClientJournalWriteCodecV1.FILE_NAME)))
            assertEquals(0L, Files.size(journalDir.resolve(ClientJournalFileCore.TEMPORARY)))
        } finally {
            file1.closeOwner()
        }

        // 2. Recover cleanly with recoverWrites=true; verify seg-1 committed, write.pending/write.ahead removed,
        //    documentary begin archive stayed loose, and then drive seg-2 with a Step C crash mid-deletion.
        val seg2Ops = List(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT + 4) { OperationId.random() }
        var deletedInSeg2 = 0
        var injectedStepCCrash = false
        val (file2, journal2) = assertNotNull(
            openShared(enroll = false, recoverWrites = true) { base ->
                object : ClientJournalNative by base {
                    override fun deleteArchiveIfPresent(name: String) {
                        if (base.archiveExists(ClientArchiveSegmentCodecV2.segmentName(2L)) && !injectedStepCCrash) {
                            if (deletedInSeg2 >= 5) {
                                injectedStepCCrash = true
                                throw IllegalStateException("injected.step_c.partial_loose_delete")
                            }
                            deletedInSeg2++
                        }
                        base.deleteArchiveIfPresent(name)
                    }
                }
            },
        )
        try {
            assertEquals(false, Files.exists(journalDir.resolve(ClientJournalWriteCodecV1.FILE_NAME)))
            assertEquals(false, Files.exists(journalDir.resolve(ClientJournalFileCore.TEMPORARY)))
            val afterSeg1Names = Files.list(archiveDir).use { s -> s.map { it.fileName.toString() }.toList().sorted() }
            // Exactly seg-1 + documentary begin archive (still loose!).
            assertEquals(
                listOf(beginOp.value + ".v1.enc", ClientArchiveSegmentCodecV2.segmentName(1L)).sorted(),
                afterSeg1Names,
            )
            assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal2.find(beginOp)).value)
            assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal2.find(seg1Ops.first())).value)

            // Drive 256 more non-documentary ops -> triggers seg-2 compaction -> Step C crashes after 5 deletions.
            for (i in 0 until ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT - 1) {
                recordAndAck(journal2, seg2Ops[i])
            }
            val triggerOp = seg2Ops[ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT - 1]
            val (stagedTrigger, recordedTrigger) = intentAndResult(triggerOp)
            assertEquals(JournalWrite.DURABLE, journal2.stage(stagedTrigger))
            assertEquals(JournalWrite.DURABLE, journal2.markDispatched(triggerOp))
            assertEquals(JournalWrite.DURABLE, journal2.remember(triggerOp, recordedTrigger))
            assertEquals(JournalWrite.UNAVAILABLE, journal2.acknowledge(triggerOp, recordedTrigger))
            assertEquals(true, injectedStepCCrash)
            assertEquals(true, Files.exists(journalDir.resolve(ClientJournalWriteCodecV1.FILE_NAME)))
        } finally {
            file2.closeOwner()
        }

        // 3. Recover seg-2 compaction, commit 4 trailing loose ops, verify multi-segment lookups + duplicate conflicts,
        //    and verify tampering earlier segment 1 (chained into segment 2) fails closed.
        val (file3, journal3) = assertNotNull(openShared(enroll = false, recoverWrites = true))
        try {
            for (i in ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT until seg2Ops.size) {
                recordAndAck(journal3, seg2Ops[i])
            }
            val finalNames = Files.list(archiveDir).use { s -> s.map { it.fileName.toString() }.toList().sorted() }
            assertEquals(true, ClientArchiveSegmentCodecV2.segmentName(1L) in finalNames)
            assertEquals(true, ClientArchiveSegmentCodecV2.segmentName(2L) in finalNames)
            assertEquals(true, (beginOp.value + ".v1.enc") in finalNames) // documentary still loose
            assertEquals(7, finalNames.size) // seg-1 + seg-2 + 1 documentary loose + 4 trailing loose

            for (op in listOf(beginOp, seg1Ops.first(), seg1Ops.last(), seg2Ops.first(), seg2Ops.last())) {
                val found = assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal3.find(op)).value
                assertNotNull(found)
                assertEquals(true, found.acknowledged)
            }
            val (dupSeg1, _) = intentAndResult(seg1Ops[17])
            assertEquals(JournalWrite.IDENTITY_CONFLICT, journal3.stage(dupSeg1))
            val (dupSeg2, _) = intentAndResult(seg2Ops[17])
            assertEquals(JournalWrite.IDENTITY_CONFLICT, journal3.stage(dupSeg2))
        } finally {
            file3.closeOwner()
        }

        // Tampering with earlier segment 1 must break hash chain and fail closed on reopen.
        val seg1Path = archiveDir.resolve(ClientArchiveSegmentCodecV2.segmentName(1L))
        val seg1Backup = Files.readAllBytes(seg1Path)
        val seg1Tampered = seg1Backup.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        Files.write(seg1Path, seg1Tampered)
        Files.setPosixFilePermissions(seg1Path, PosixFilePermissions.fromString("rw-------"))
        assertEquals(null, openShared(enroll = false, recoverWrites = true))

        // Deleting earlier segment 1 must also fail closed.
        Files.delete(seg1Path)
        assertEquals(null, openShared(enroll = false, recoverWrites = true))

        // Restoring seg-1 restores clean reopen.
        Files.write(seg1Path, seg1Backup)
        Files.setPosixFilePermissions(seg1Path, PosixFilePermissions.fromString("rw-------"))
        val (file4, journal4) = assertNotNull(openShared(enroll = false, recoverWrites = true))
        try {
            assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal4.find(seg1Ops.first())).value)
            assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal4.find(seg2Ops.first())).value)
        } finally {
            file4.closeOwner()
        }
    }

    @Test
    fun jvmEncryptedIntentJournalRecoversInterruptedCompactionStep1AndStep2AndRejectsTamper(): Unit = runBlocking {
        val dir = tempRoot("pos-jvm-compact-crash-")
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val journalId = id(511)
        val keyId = id(512)
        val processContext = DomainId.random()
        val custody = JvmClientJournalCustody {
            JvmClientJournalCustodyView(dir, owner, journalId, keyId, processContext, key) { true }
        }
        val archiveDir = dir.resolve("archive")
        val ops = List(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT + 4) { OperationId.random() }
        val savedLooseBytes = LinkedHashMap<OperationId, ByteArray>()

        val opened1 = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.createNew(custody)).journal
        try {
            for (i in 0 until ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT - 1) {
                recordAndAck(opened1, ops[i])
            }
            // Capture 8 genuine encrypted loose archives before compaction deletes them.
            for (i in 0 until 8) {
                savedLooseBytes[ops[i]] = Files.readAllBytes(archiveDir.resolve(ops[i].value + ".v1.enc"))
            }
            for (i in ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT - 1 until ops.size) {
                recordAndAck(opened1, ops[i])
            }
        } finally {
            opened1.close()
        }

        val seg1Name = ClientArchiveSegmentCodecV2.segmentName(1L)
        val seg1Path = archiveDir.resolve(seg1Name)
        val seg1Digest = sha256(Files.readAllBytes(seg1Path)).value

        // 1. Simulate Step 2/3 crash: manifest has seg-1 committed, but 8 compacted loose files remain on disk.
        for ((opId, bytes) in savedLooseBytes) {
            val loosePath = archiveDir.resolve(opId.value + ".v1.enc")
            Files.write(loosePath, bytes)
            Files.setPosixFilePermissions(loosePath, PosixFilePermissions.fromString("rw-------"))
        }
        val openedStep2 = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.openExisting(custody)).journal
        try {
            val namesAfterRecovery = Files.list(archiveDir).use { s -> s.map { it.fileName.toString() }.toList().sorted() }
            assertEquals(5, namesAfterRecovery.size) // seg-1 + 4 trailing loose; all 8 stale loose deleted
            for (opId in savedLooseBytes.keys) {
                assertEquals(false, Files.exists(archiveDir.resolve(opId.value + ".v1.enc")))
                assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(openedStep2.find(opId)).value)
            }
        } finally {
            openedStep2.close()
        }

        // Tampered leftover loose file must STILL fail closed on reopen.
        val tamperedOp = savedLooseBytes.keys.first()
        val tamperedPath = archiveDir.resolve(tamperedOp.value + ".v1.enc")
        val tamperedLoose = savedLooseBytes.getValue(tamperedOp).copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        Files.write(tamperedPath, tamperedLoose)
        Files.setPosixFilePermissions(tamperedPath, PosixFilePermissions.fromString("rw-------"))
        assertIs<JvmClientJournalOpenResult.Unavailable>(JvmEncryptedClientIntentJournal.openExisting(custody))
        Files.delete(tamperedPath)

        // 2. Simulate Step 1 crash: uncommitted seg-2 exists alongside the 4 intact loose files while manifest
        //    still has sealedSegmentCount = 1 and sealedHeadDigest = seg1Digest.
        val seg2Name = ClientArchiveSegmentCodecV2.segmentName(2L)
        val seg2Path = archiveDir.resolve(seg2Name)
        fun jvmAad(purpose: String): ByteArray = listOf(
            "ukkera.client-intents/v1",
            owner.scope.organizationId.value,
            owner.scope.companyId.value,
            owner.scope.branchId.value,
            owner.actorId.value,
            owner.deviceId.value,
            journalId.value,
            keyId.value,
            purpose,
        ).joinToString("\n").encodeToByteArray()

        fun jvmDecrypt(encrypted: ByteArray, purpose: String): ByteArray {
            val nonce = encrypted.copyOfRange(4, 16)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, nonce))
            cipher.updateAAD(jvmAad(purpose))
            return cipher.doFinal(encrypted, 16, encrypted.size - 16)
        }

        fun jvmEncrypt(plain: ByteArray, purpose: String): ByteArray {
            val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, nonce))
            cipher.updateAAD(jvmAad(purpose))
            val ct = cipher.doFinal(plain)
            return ByteBuffer.allocate(4 + nonce.size + ct.size).putInt(0x55434931).put(nonce).put(ct).array()
        }

        val trailingOps = ops.takeLast(4).sortedBy { it.value }
        val seg2Entries = trailingOps.map { opId ->
            val enc = Files.readAllBytes(archiveDir.resolve(opId.value + ".v1.enc"))
            opId to jvmDecrypt(enc, "archive/${opId.value}")
        }
        val seg2Plain = ClientArchiveSegmentCodecV2.encode(2L, seg1Digest, seg2Entries)
        val seg2Cipher = jvmEncrypt(seg2Plain, "archive-segment/$seg2Name")
        Files.write(seg2Path, seg2Cipher)
        Files.setPosixFilePermissions(seg2Path, PosixFilePermissions.fromString("rw-------"))

        val openedStep1 = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.openExisting(custody)).journal
        try {
            assertEquals(false, Files.exists(seg2Path)) // uncommitted segment cleaned up
            for (opId in trailingOps) {
                assertEquals(true, Files.exists(archiveDir.resolve(opId.value + ".v1.enc")))
                assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(openedStep1.find(opId)).value)
            }
        } finally {
            openedStep1.close()
        }

        // Tampered uncommitted seg-2 must fail closed on reopen.
        val badSeg2 = seg2Cipher.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        Files.write(seg2Path, badSeg2)
        Files.setPosixFilePermissions(seg2Path, PosixFilePermissions.fromString("rw-------"))
        assertIs<JvmClientJournalOpenResult.Unavailable>(JvmEncryptedClientIntentJournal.openExisting(custody))
    }

    @Test
    fun jvmJournalPrunesSealedSegmentsOlderThanNinetyDaysAndReopensCleanly(): Unit = runBlocking {
        val dir = tempRoot("pos-jvm-prune-90d-")
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val journalId = id(601)
        val keyId = id(602)
        val processContextId = id(603)
        val custody = JvmClientJournalCustody {
            JvmClientJournalCustodyView(dir, owner, journalId, keyId, processContextId, key) { true }
        }
        val archiveDir = dir.resolve("archive")
        val oldTime = UtcInstant.parseCanonical("2026-08-01T10:00:00Z")
        val recentTime = UtcInstant.parseCanonical("2026-12-10T10:00:00Z")
        val cutoff = UtcInstant.parseCanonical("2026-09-15T00:00:00Z") // 90 days before 2026-12-14

        val journal = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.createNew(custody)).journal
        val oldOps = mutableListOf<OperationId>()
        val recentOps = mutableListOf<OperationId>()
        val pendingOp = OperationId.random()
        try {
            // Segment 1 (256 ops): strictly older than 90-day cutoff.
            repeat(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) {
                val opId = OperationId.random()
                val (staged, baseResult) = intentAndResult(opId)
                val result = baseResult.copy(recordedAt = oldTime)
                assertEquals(JournalWrite.DURABLE, journal.stage(staged))
                assertEquals(JournalWrite.DURABLE, journal.markDispatched(opId))
                assertEquals(JournalWrite.DURABLE, journal.remember(opId, result))
                assertEquals(JournalWrite.DURABLE, journal.acknowledge(opId, result))
                oldOps += opId
            }
            // Segment 2 (256 ops): recent (within 90-day window).
            repeat(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) {
                val opId = OperationId.random()
                val (staged, baseResult) = intentAndResult(opId)
                val result = baseResult.copy(recordedAt = recentTime)
                assertEquals(JournalWrite.DURABLE, journal.stage(staged))
                assertEquals(JournalWrite.DURABLE, journal.markDispatched(opId))
                assertEquals(JournalWrite.DURABLE, journal.remember(opId, result))
                assertEquals(JournalWrite.DURABLE, journal.acknowledge(opId, result))
                recentOps += opId
            }
            // Keep one active pending intent — must NEVER be pruned.
            val (pendingStaged, _) = intentAndResult(pendingOp)
            assertEquals(JournalWrite.DURABLE, journal.stage(pendingStaged))

            val seg1Path = archiveDir.resolve(ClientArchiveSegmentCodecV2.segmentName(1L))
            val seg2Path = archiveDir.resolve(ClientArchiveSegmentCodecV2.segmentName(2L))
            assertEquals(true, Files.exists(seg1Path))
            assertEquals(true, Files.exists(seg2Path))

            val pruned = assertIs<ClientArchivePruneResult.Pruned>(
                journal.pruneArchivedSegmentsOlderThan(cutoff = cutoff, minimumRetainedSegments = 1),
            )
            assertEquals(1L, pruned.prunedSegments)
            assertEquals(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT.toLong(), pruned.prunedOperations)
            assertEquals(true, pruned.reclaimedBytes > 0L)
            assertEquals(false, Files.exists(seg1Path))
            assertEquals(true, Files.exists(seg2Path))

            // Second prune call finds nothing else eligible (seg-2 is recent and protected by minimumRetainedSegments=1).
            assertIs<ClientArchivePruneResult.NothingEligible>(
                journal.pruneArchivedSegmentsOlderThan(cutoff = cutoff, minimumRetainedSegments = 1),
            )
        } finally {
            journal.close()
        }

        // Cold reopen MUST verify seg-2 against manifest.prunedHeadDigest and keep pendingOp + recentOps intact!
        val reopened = assertIs<JvmClientJournalOpenResult.Opened>(JvmEncryptedClientIntentJournal.openExisting(custody)).journal
        try {
            val pending = assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(reopened.pending()).value
            assertEquals(listOf(pendingOp), pending.map { it.operationId })
            assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(reopened.find(recentOps.first())).value)
            assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(reopened.find(recentOps.last())).value)
            assertEquals(null, assertIs<JournalRead.Value<StoredClientIntentV1?>>(reopened.find(oldOps.first())).value)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun jcaAndroidEncryptedClientIntentJournalPrunesSegmentsOlderThanCutoffAndSurvivesColdReopen() = runBlocking {
        val root = tempRoot("jca-prune-e2e-")
        val keys = MemoryDesktopKeys()
        val facts = object : DesktopJournalPlatformFacts {
            override val targetDigest = "c".repeat(64)
            override val volumeId = "0123abcd-0000-4000-8000-00000000abcf"
            override fun requireCurrent() = Unit
        }
        val journalId = id(910)
        val keyId = id(911)

        fun openShared(enroll: Boolean, recoverWrites: Boolean): Pair<TestIntentFile, AndroidEncryptedClientIntentJournal> {
            val work = ClientJournalWork(checkNotNull(ClientJournalProcessLease.acquire(journalId)), JvmClientJournalProcess())
            val binding = object : ClientJournalBindingFacts {
                override val rootName = "intents-prune"
                override val aeadDomain = "ukkera.test.jca-prune.aead.v1"
                override val headDigestDomain = "ukkera.test.jca-prune.head.v1"
                override val keyAliasNamespace = "ukkera.test.jca-prune.key/"
                override val headAliasNamespace = "ukkera.test.jca-prune.head/"
                override fun isCurrent() = true
                override fun permitsEnrollment() = enroll
                override fun requireCoordinates(
                    owner: LocalClientDeviceIdentity,
                    actor: DomainId?,
                    journalId: DomainId,
                    keyId: DomainId,
                    protection: SelfOwnedKeyProtectionV1,
                ) = Unit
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
                            file.openNative(enroll = enroll, recoverWrites = recoverWrites)
                            AndroidEncryptedClientIntentJournal.validateExisting(file)
                            file.admitNativeHead(enroll)
                            file.assertContinuity()
                        }
                        override fun discard(value: Unit) { file.closeNative() }
                        override fun clearInputs() = Unit
                    }
                }
            }
            assertIs<ClientJournalOutcome.Value<Unit>>(outcome)
            return file to AndroidEncryptedClientIntentJournal.fromExisting(file)
        }

        val oldTime = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")
        val recentTime = UtcInstant.parseCanonical("2026-12-01T00:00:00Z")
        val cutoff = UtcInstant.parseCanonical("2026-09-01T00:00:00Z")
        val oldOps = List(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) { OperationId.random() }
        val recentOps = List(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT) { OperationId.random() }
        val pendingOp = OperationId.random()

        // Use a ~500-char bilingual note per old entry (~2.9 KiB/entry) so all 256 entries pack into
        // Segment 1 at ~740 KiB (> 256 KiB loose-entry delete cap and safely < 1 MiB segment max).
        val largeNote = "X".repeat(500)
        fun stageAndAckAt(
            journal: AndroidEncryptedClientIntentJournal,
            opId: OperationId,
            recordedAt: UtcInstant,
            note: String = "Synthetic archive census op",
        ) = runBlocking {
            val (baseStaged, recordedBase) = intentAndResult(opId)
            val staged = if (note == "Synthetic archive census op") {
                baseStaged
            } else {
                baseStaged.copy(label = JournalTextV1(note, note))
            }
            val recorded = recordedBase.copy(recordedAt = recordedAt)
            assertEquals(JournalWrite.DURABLE, journal.stage(staged))
            assertEquals(JournalWrite.DURABLE, journal.markDispatched(opId))
            assertEquals(JournalWrite.DURABLE, journal.remember(opId, recorded))
            assertEquals(JournalWrite.DURABLE, journal.acknowledge(opId, recorded))
        }

        val (file1, journal1) = openShared(enroll = true, recoverWrites = false)
        try {
            oldOps.forEach { stageAndAckAt(journal1, it, oldTime, largeNote) }
            recentOps.forEach { stageAndAckAt(journal1, it, recentTime) }
            val (pendingStaged, _) = intentAndResult(pendingOp)
            assertEquals(JournalWrite.DURABLE, journal1.stage(pendingStaged))

            val composite = com.ukkera.pos.app.gateway.setup.CompositeLocalClientArchivePruner {
                listOfNotNull(journal1.clientArchivePrunerOrNull())
            }
            val pruned = assertIs<com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Pruned>(
                composite.pruneOlderThan(cutoff = cutoff, minimumRetainedSegments = 1),
            )
            assertEquals(1L, pruned.prunedSegmentCount)
            assertEquals(ClientArchiveSegmentCodecV2.SEGMENT_TRIGGER_COUNT.toLong(), pruned.prunedOperationCount)
            assertEquals(true, pruned.reclaimedBytes > 256L * 1024L, "Expected >256 KiB segment to be pruned cleanly, got ${pruned.reclaimedBytes}")

            // Second prune at the same cutoff must return NothingEligible (seg-2 is recent and tail).
            assertEquals(
                com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.NothingEligible,
                composite.pruneOlderThan(cutoff = cutoff, minimumRetainedSegments = 1),
            )
        } finally {
            journal1.close()
            file1.closeOwner()
        }

        // Cold reopen MUST verify seg-2 against manifest.prunedHeadDigest and keep pending + recent intact.
        val (file2, journal2) = openShared(enroll = false, recoverWrites = false)
        try {
            val pending = assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(journal2.pending()).value
            assertEquals(listOf(pendingOp), pending.map { it.operationId })
            assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal2.find(recentOps.first())).value)
            assertNotNull(assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal2.find(recentOps.last())).value)
            assertEquals(null, assertIs<JournalRead.Value<StoredClientIntentV1?>>(journal2.find(oldOps.first())).value)
        } finally {
            journal2.close()
            file2.closeOwner()
        }
    }

    @Test
    fun compositeClientArchivePrunerHandlesEmptyAndAggregatesOutcomes() = runBlocking {
        val cutoff = UtcInstant.parseCanonical("2026-09-01T00:00:00Z")
        val empty = com.ukkera.pos.app.gateway.setup.CompositeLocalClientArchivePruner { emptyList() }
        assertEquals(
            com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.NothingEligible,
            empty.pruneOlderThan(cutoff, 1),
        )
        val combined = com.ukkera.pos.app.gateway.setup.CompositeLocalClientArchivePruner {
            listOf(
                com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner { _, _ ->
                    com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Pruned(1L, 256L, 4096L)
                },
                com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner { _, _ ->
                    com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.NothingEligible
                },
                com.ukkera.pos.app.gateway.setup.LocalClientArchivePruner { _, _ ->
                    com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Pruned(2L, 512L, 8192L)
                },
            )
        }
        val result = assertIs<com.ukkera.pos.app.gateway.setup.LocalClientArchivePruneOutcomeV1.Pruned>(
            combined.pruneOlderThan(cutoff, 1),
        )
        assertEquals(3L, result.prunedSegmentCount)
        assertEquals(768L, result.prunedOperationCount)
        assertEquals(12288L, result.reclaimedBytes)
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

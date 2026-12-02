package com.ukkera.pos.database

import com.ukkera.pos.app.gateway.ClientJournalBindingFacts
import com.ukkera.pos.app.gateway.ClientJournalFileCore
import com.ukkera.pos.app.gateway.ClientJournalKind
import com.ukkera.pos.app.gateway.ClientJournalNative
import com.ukkera.pos.app.gateway.ClientJournalOutcome
import com.ukkera.pos.app.gateway.ClientJournalPhysicalLoans
import com.ukkera.pos.app.gateway.ClientJournalProcessLease
import com.ukkera.pos.app.gateway.ClientJournalTask
import com.ukkera.pos.app.gateway.ClientJournalWork
import com.ukkera.pos.app.gateway.DesktopClientJournalNative
import com.ukkera.pos.app.gateway.DesktopClientJournalStorage
import com.ukkera.pos.app.gateway.JvmClientJournalProcess
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.MAX_CLIENT_INTENT_MANIFEST_BYTES
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.DomainId
import java.io.IOException
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Real encrypted journal and lock through the production work owner with a controlled native-release cut. */
class DesktopJournalOwnerCloseSupportingTest {
    @Test
    fun cancelledWaiterKeepsExactJournalUntilObservedCloseAndReopen() = runBlocking {
        exerciseClose(fail = false)
    }

    @Test
    fun cancelledWaiterKeepsFailedJournalExclusiveAfterOtherClose() = runBlocking {
        exerciseClose(fail = true)
    }

    private suspend fun exerciseClose(fail: Boolean) = withTimeout(30_000L) {
        assumeTrue(System.getProperty("os.name").equals("Linux", ignoreCase = true))
        val root = Files.createTempDirectory("pos-journal-close-supporting-")
        System.err.println("Supporting encrypted originals retained at $root")
        val storage = LanProcessJournalSupport.storage(root)
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val owner = LocalClientDeviceIdentity(scope, DomainId.random())
        val originalActor = DomainId.random()
        val originalId = DomainId.random()
        val originalKey = DomainId.random()
        val gate = ReleaseGate(fail)
        val original = open(storage, owner, originalActor, originalId, originalKey, enroll = true, release = gate)
        val otherId = DomainId.random()
        val other = open(storage, owner, DomainId.random(), otherId, DomainId.random(), enroll = true)
        val loan = checkNotNull(original.loans.capture())
        val originalDirectory = storage.parent.resolve(ROOT_NAME).resolve(originalId.value)
        val manifest = originalDirectory.resolve(ClientJournalFileCore.MANIFEST)
        val originalLock = checkNotNull(original.retainedLock())
        val otherLock = checkNotNull(other.retainedLock())
        val expected = byteArrayOf(4, 2)
        try {
            assertIs<ClientJournalOutcome.Value<Unit>>(original.run {
                original.file.replaceManifest(expected, MAX_CLIENT_INTENT_MANIFEST_BYTES)
            })
            val beforeClose = Files.readAllBytes(manifest)
            val waiter = async { original.file.closeOwner() }
            withTimeout(5_000L) { while (!loan.denied) delay(5) }
            assertFalse(gate.entered.isCompleted, "Close must wait for this owner's counted loan")
            assertEquals(ClientJournalOutcome.Unavailable, original.run { error("Retired work must not execute") })
            assertTrue(loan.release())
            withTimeout(5_000L) { gate.entered.await() }

            waiter.cancelAndJoin()
            val observer = async(start = CoroutineStart.UNDISPATCHED) { runCatching { original.file.closeOwner() } }
            assertFalse(observer.isCompleted)
            requireHeld(originalId, original, originalLock)
            other.file.closeOwner()
            checkNotNull(ClientJournalProcessLease.acquire(otherId)).releaseUnused()
            assertFalse(otherLock.isValid)
            requireHeld(originalId, original, originalLock)

            gate.release.countDown()
            val observed = observer.await()
            assertContentEquals(beforeClose, Files.readAllBytes(manifest))
            if (fail) {
                assertEquals("Client journal native close remains unconfirmed",
                    assertIs<IllegalStateException>(observed.exceptionOrNull()).message)
                assertEquals("Client journal native close remains unconfirmed",
                    assertFailsWith<IllegalStateException> { original.file.closeOwner() }.message)
                requireHeld(originalId, original, originalLock)
            } else {
                observed.getOrThrow()
                original.file.closeOwner()
                assertFalse(originalLock.isValid)
                val reopened = open(storage, owner, originalActor, originalId, originalKey, enroll = false)
                try {
                    val result = reopened.run { reopened.file.readManifest(MAX_CLIENT_INTENT_MANIFEST_BYTES) }
                    assertContentEquals(expected, assertIs<ClientJournalOutcome.Value<ByteArray>>(result).value)
                } finally { reopened.file.closeOwner() }
            }
            assertEquals(1, gate.attempts.get())
        } finally {
            gate.release.countDown()
            loan.release()
            withContext(NonCancellable) {
                try { other.file.closeOwner() } finally {
                    // Failed release retains the original lease and FD until test process exit.
                    val outcome = runCatching { original.file.closeOwner() }
                    if (!fail) outcome.getOrThrow()
                }
            }
        }
    }

    private fun requireHeld(id: DomainId, journal: Opened, originalLock: FileLock) {
        val conflictingLease = ClientJournalProcessLease.acquire(id)
        conflictingLease?.releaseUnused()
        assertNull(conflictingLease)
        assertTrue(journal.retainedLock() === originalLock && originalLock.isValid && originalLock.channel().isOpen)
    }

    private suspend fun open(storage: DesktopClientJournalStorage, owner: LocalClientDeviceIdentity, actor: DomainId,
        journalId: DomainId, keyId: DomainId, enroll: Boolean, release: ReleaseGate? = null): Opened {
        val lease = checkNotNull(ClientJournalProcessLease.acquire(journalId))
        val work = ClientJournalWork(lease, JvmClientJournalProcess())
        val actual = DesktopClientJournalNative(storage.parent, work, storage.keys, storage.facts)
        val native = if (release == null) actual else object : ClientJournalNative by actual {
            override fun release() {
                release.attempts.incrementAndGet()
                release.entered.complete(Unit)
                check(release.release.await(15, TimeUnit.SECONDS))
                if (release.fail) throw IOException("Synthetic journal release failure")
                actual.release()
            }
        }
        val file = object : ClientJournalFileCore(owner, actor, journalId, keyId, SelfOwnedKeyProtectionV1.OS_ISOLATED,
            work, StorageBinding(owner, actor, journalId, keyId, enroll), native) {
            override fun initialManifest(): ByteArray = byteArrayOf(1)
        }
        lease.retain(file, work)
        val opened = Opened(file, work, ClientJournalPhysicalLoans(), actual)
        assertIs<ClientJournalOutcome.Value<Unit>>(opened.run {
            file.openNative(enroll, recoverWrites = false)
            file.visitArchives { _, _ -> }
            file.admitNativeHead(enroll)
            work.attachSuccessfulOwner(opened.loans)
        })
        return opened
    }

    private class Opened(val file: ClientJournalFileCore, private val work: ClientJournalWork,
        val loans: ClientJournalPhysicalLoans, private val native: DesktopClientJournalNative) {
        // Read the exact lock without opening a second FD against its inode.
        fun retainedLock(): FileLock? = native.javaClass.getDeclaredField("lock")
            .apply { isAccessible = true }.get(native) as? FileLock

        suspend fun <T> run(body: () -> T): ClientJournalOutcome<T> =
            work.run { object : ClientJournalTask<T> {
                override fun execute(): T = body()
                override fun discard(value: T) = Unit
                override fun clearInputs() = Unit
            } }
    }

    private class ReleaseGate(val fail: Boolean) {
        val entered = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val attempts = AtomicInteger()
    }

    private class StorageBinding(private val owner: LocalClientDeviceIdentity, private val actor: DomainId,
        private val journalId: DomainId,
        private val keyId: DomainId, private val enroll: Boolean) : ClientJournalBindingFacts {
        override fun isCurrent() = true // This controlled binding tests storage ownership only.
        override fun permitsEnrollment() = enroll
        override fun requireCoordinates(owner: LocalClientDeviceIdentity, actorId: DomainId?, journalId: DomainId,
            keyId: DomainId, protection: SelfOwnedKeyProtectionV1) {
            check(owner == this.owner && actorId == actor && journalId == this.journalId && keyId == this.keyId &&
                protection == SelfOwnedKeyProtectionV1.OS_ISOLATED)
        }
        override val rootName = ROOT_NAME
        override val keyAliasNamespace = "supporting.journal-close-key/"
        override val headAliasNamespace = "supporting.journal-close-head/"
        override val aeadDomain = "ukkera.supporting.journal-close-aead/v1"
        override val headDigestDomain = "ukkera.supporting.journal-close-head/v1"
        override val fixedKind = ClientJournalKind.INTENTS
        override val employeeEnrollmentCommitment: String? = null
        override val pairedDeviceEnrollmentCommitment: String? = null
        override val pairedActorEnrollmentCommitment: String? = null
    }

    private companion object { const val ROOT_NAME = "supporting-journal-close" }
}

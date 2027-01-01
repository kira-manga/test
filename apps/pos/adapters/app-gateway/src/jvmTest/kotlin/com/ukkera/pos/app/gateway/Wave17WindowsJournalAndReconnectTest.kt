package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionLifecycle
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.independent.applicationauthenticationattachment.AppAuthenticationFrozen
import com.ukkera.pos.app.gateway.independent.applicationauthenticationattachment.ControlledAppAuthenticationService
import com.ukkera.pos.app.gateway.independent.applicationauthenticationattachment.ControlledAppCredentials
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.DomainId
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave17WindowsJournalAndReconnectTest {
    private val tempDirs = mutableListOf<Path>()

    @AfterTest
    fun cleanup() {
        tempDirs.forEach { it.toFile().deleteRecursively() }
        tempDirs.clear()
        LocalEndpointBranchGateway.transportReconnectGraceMillis = 15_000L
    }

    @Test
    fun windowsParentOwnerPolicyPermitsAdminAndSystemParentsWhileRejectingForeignOwners() {
        val userSid = "S-1-5-21-3623811015-3361044348-30300820-1001"
        val foreignSid = "S-1-5-21-3623811015-3361044348-30300820-1002"

        // Windows (!unix): user SID, Administrators (S-1-5-32-544), and SYSTEM (S-1-5-18) allowed for parent.
        assertTrue(isPermittedDesktopJournalParentOwner(userSid, userSid, isUnix = false))
        assertTrue(isPermittedDesktopJournalParentOwner("S-1-5-32-544", userSid, isUnix = false))
        assertTrue(isPermittedDesktopJournalParentOwner("S-1-5-18", userSid, isUnix = false))
        assertFalse(isPermittedDesktopJournalParentOwner(foreignSid, userSid, isUnix = false))
        assertFalse(isPermittedDesktopJournalParentOwner("", userSid, isUnix = false))

        // POSIX (unix): parent owner must strictly match expectedOwner.
        assertTrue(isPermittedDesktopJournalParentOwner("1000", "1000", isUnix = true))
        assertFalse(isPermittedDesktopJournalParentOwner("0", "1000", isUnix = true))
        assertFalse(isPermittedDesktopJournalParentOwner("S-1-5-32-544", "1000", isUnix = true))
    }

    @Test
    fun openCustodyCreatesRootBeforeDataKeyAndEmitsStaticReasonCodesWithoutLeakingPathsOrSids() {
        val parent = Files.createTempDirectory("w17-journal-root-order").also { tempDirs.add(it) }
        // Place a regular file at the root directory path so root verification/creation fails.
        Files.writeString(parent.resolve("test-journals"), "blocker")
        val id = DomainId("00000000-0000-4000-8000-000000000077")
        val work = ClientJournalWork(checkNotNull(ClientJournalProcessLease.acquire(id)), JvmClientJournalProcess())
        var createdKeys = 0
        val keys = object : DesktopJournalKeys {
            override fun keyNames(prefix: String): List<String> = emptyList()
            override fun keyExists(name: String): Boolean = false
            override fun createKey(name: String, protection: SelfOwnedKeyProtectionV1) { createdKeys++ }
            override fun deleteKey(name: String) = Unit
            override fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any = "TEST"
            override fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> = error("unused")
            override fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray = error("unused")
        }
        val facts = object : DesktopJournalPlatformFacts {
            override val targetDigest: String = "a".repeat(64)
            override val volumeId: String = "vol-1"
            override fun requireCurrent() = Unit
        }
        val native = DesktopClientJournalNative(parent, work, keys, facts)
        val failure = assertFailsWith<IllegalStateException> {
            runBlocking {
                work.run {
                    object : ClientJournalTask<Unit> {
                        override fun execute() {
                            native.openCustody(
                                rootName = "test-journals",
                                journalId = id,
                                archive = false,
                                enroll = true,
                                enrollChecks = {},
                                createDataKey = { keys.createKey("alias-1", SelfOwnedKeyProtectionV1.OS_ISOLATED) },
                            )
                        }
                        override fun discard(value: Unit) = Unit
                        override fun clearInputs() = Unit
                    }
                }
            }
            // Also verify direct openCustody message outside work.run (work.run maps to Unavailable).
            native.openCustody(
                rootName = "test-journals",
                journalId = id,
                archive = false,
                enroll = true,
                enrollChecks = {},
                createDataKey = { keys.createKey("alias-1", SelfOwnedKeyProtectionV1.OS_ISOLATED) },
            )
        }
        assertEquals(0, createdKeys, "Root directory failure must never strand an orphaned OS data key")
        val msg = failure.message.orEmpty()
        assertTrue(msg.startsWith("client.journal.unavailable:"), "Expected static reason code, got: $msg")
        assertFalse(msg.contains(parent.toString()), "Reason code must never contain filesystem paths")
        runBlocking { work.requestClose { native.release() }.await() }
    }

    @Test
    fun expectedOwnerMismatchFailsWithStaticParentOwnerReasonCode() {
        val parent = Files.createTempDirectory("w17-journal-owner-mismatch").also { tempDirs.add(it) }
        val id = DomainId("00000000-0000-4000-8000-000000000078")
        val work = ClientJournalWork(checkNotNull(ClientJournalProcessLease.acquire(id)), JvmClientJournalProcess())
        val keys = object : DesktopJournalKeys {
            override fun keyNames(prefix: String): List<String> = emptyList()
            override fun keyExists(name: String): Boolean = false
            override fun createKey(name: String, protection: SelfOwnedKeyProtectionV1) = Unit
            override fun deleteKey(name: String) = Unit
            override fun inspectKey(name: String, protection: SelfOwnedKeyProtectionV1): Any = "TEST"
            override fun encrypt(name: String, aad: ByteArray, plaintext: ByteArray): Pair<ByteArray, ByteArray> = error("unused")
            override fun decrypt(name: String, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray = error("unused")
        }
        val facts = object : DesktopJournalPlatformFacts {
            override val targetDigest: String = "b".repeat(64)
            override val volumeId: String = "vol-2"
            override val expectedOwner: String = "nonexistent-foreign-owner"
            override fun requireCurrent() = Unit
        }
        val native = DesktopClientJournalNative(parent, work, keys, facts)
        val failure = assertFailsWith<IllegalStateException> {
            native.openCustody(
                rootName = "test-journals",
                journalId = id,
                archive = false,
                enroll = true,
                enrollChecks = {},
                createDataKey = {},
            )
        }
        assertEquals("client.journal.unavailable:parent_owner_mismatch", failure.message)
        runBlocking { work.requestClose { native.release() }.await() }
    }

    @Test
    fun inPlaceTransportRecoveryPreservesActiveSessionWithRetryLaterAndVerifiesMasterOnRebind() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val events = mutableListOf<String>()
        val service = ControlledAppAuthenticationService(events)
        val journal = ControlledAppCredentials(AppAuthenticationFrozen.owner, events)
        val stableBinding = LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random())
        val labels = LocalBranchDisplayLabels(AppAuthenticationFrozen.scope, "Company A", "Branch A")

        var conn1Live = true
        val conn1 = LocalAuthenticationOnlyConnection(
            service,
            AppAuthenticationFrozen.connectionId,
            AppAuthenticationFrozen.owner,
            labels,
        ) { conn1Live }
        val connections = MutableStateFlow<LocalAuthenticationClientConnection?>(conn1)
        val reconnecting = MutableStateFlow(false)
        val gateway = LocalEndpointBranchGateway.authenticationOnlyRebindable(
            connections = connections,
            credentials = journal,
            reconnecting = reconnecting,
            stableRemoteBinding = stableBinding,
            dispatcher = dispatcher,
        )
        try {
            val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                gateway.signIn(AppAuthenticationFrozen.login.value, AppAuthenticationFrozen.password()),
            )
            val session = signedIn.session
            val initialAttachment = session.attachmentKey
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)

            // 1. Socket drops on background return -> enter bounded reconnect grace (no withdraw!).
            gateway.markTransportReconnecting(true)
            reconnecting.value = true
            conn1Live = false
            connections.value = null
            advanceTimeBy(2_500L) // Past 2 ticks of the 1s watchdog!
            runCurrent()

            // Session remains ACTIVE (NOT destroyed with AUTHORITY_UNAVAILABLE), while RPCs return RETRY_LATER.
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)
            val duringReconnect = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
            assertEquals(LocalServiceProblem.RETRY_LATER, duringReconnect.problem)
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)

            // 2. Socket reconnects with a NEW connectionId for the exact same pinned Master & device.
            val conn2 = LocalAuthenticationOnlyConnection(
                service,
                AppAuthenticationFrozen.successorConnectionId,
                AppAuthenticationFrozen.owner,
                labels,
            ) { true }
            gateway.rebindRemoteConnection(
                newConnection = conn2,
                onPublishLive = { connections.value = conn2 },
                onComplete = { reconnecting.value = false },
            )
            runCurrent()

            // Session stayed alive, attachment advanced monotonically, and Master verified Current!
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)
            assertNotEquals(initialAttachment, session.attachmentKey)
            assertTrue(session.isCurrent())
            assertIs<LocalSessionCheckResult.Current>(session.current())
        } finally {
            gateway.closeAndAwait()
            journal.close()
            service.destroyOwnedResults()
        }
    }

    @Test
    fun inPlaceTransportRecoveryImmediatelyRevokesSessionIfMasterRevokedEmployeeWhileDisconnected() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val events = mutableListOf<String>()
        val service = ControlledAppAuthenticationService(events)
        val journal = ControlledAppCredentials(AppAuthenticationFrozen.owner, events)
        val stableBinding = LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random())
        val labels = LocalBranchDisplayLabels(AppAuthenticationFrozen.scope, "Company A", "Branch A")

        var conn1Live = true
        val conn1 = LocalAuthenticationOnlyConnection(
            service,
            AppAuthenticationFrozen.connectionId,
            AppAuthenticationFrozen.owner,
            labels,
        ) { conn1Live }
        val connections = MutableStateFlow<LocalAuthenticationClientConnection?>(conn1)
        val reconnecting = MutableStateFlow(false)
        val gateway = LocalEndpointBranchGateway.authenticationOnlyRebindable(
            connections = connections,
            credentials = journal,
            reconnecting = reconnecting,
            stableRemoteBinding = stableBinding,
            dispatcher = dispatcher,
        )
        try {
            val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                gateway.signIn(AppAuthenticationFrozen.login.value, AppAuthenticationFrozen.password()),
            )
            val session = signedIn.session

            // Enter reconnect grace.
            gateway.markTransportReconnecting(true)
            reconnecting.value = true
            conn1Live = false
            connections.value = null
            runCurrent()
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)

            // Master revoked the employee/session while disconnected: current() and refresh() are Denied!
            service.currentResult = { LocalSessionViewResult.Denied }
            service.refreshResult = {
                com.ukkera.pos.security.LocalAuthenticationResult.Denied(
                    com.ukkera.pos.security.LocalAuthenticationDenial.AUTHENTICATION_REFUSED,
                )
            }
            val conn2 = LocalAuthenticationOnlyConnection(
                service,
                AppAuthenticationFrozen.successorConnectionId,
                AppAuthenticationFrozen.owner,
                labels,
            ) { true }
            gateway.rebindRemoteConnection(
                newConnection = conn2,
                onPublishLive = { connections.value = conn2 },
                onComplete = { reconnecting.value = false },
            )
            runCurrent()

            assertEquals(
                LocalSessionLifecycle.REAUTHENTICATION_REQUIRED,
                session.lifecycle?.value,
                "Post-reconnect Master verification must immediately revoke a revoked employee",
            )
            assertFalse(session.isCurrent())
        } finally {
            gateway.closeAndAwait()
            journal.close()
            service.destroyOwnedResults()
        }
    }

    @Test
    fun inPlaceTransportRecoveryGraceExpiryEndsSessionFailClosed() = runTest {
        LocalEndpointBranchGateway.transportReconnectGraceMillis = 150L
        val dispatcher = StandardTestDispatcher(testScheduler)
        val events = mutableListOf<String>()
        val service = ControlledAppAuthenticationService(events)
        val journal = ControlledAppCredentials(AppAuthenticationFrozen.owner, events)
        val stableBinding = LocalClientAuthenticationBinding.RemoteOriginalAttachment(DomainId.random())
        val labels = LocalBranchDisplayLabels(AppAuthenticationFrozen.scope, "Company A", "Branch A")

        var conn1Live = true
        val conn1 = LocalAuthenticationOnlyConnection(
            service,
            AppAuthenticationFrozen.connectionId,
            AppAuthenticationFrozen.owner,
            labels,
        ) { conn1Live }
        val connections = MutableStateFlow<LocalAuthenticationClientConnection?>(conn1)
        val reconnecting = MutableStateFlow(false)
        val gateway = LocalEndpointBranchGateway.authenticationOnlyRebindable(
            connections = connections,
            credentials = journal,
            reconnecting = reconnecting,
            stableRemoteBinding = stableBinding,
            dispatcher = dispatcher,
        )
        try {
            val signedIn = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                gateway.signIn(AppAuthenticationFrozen.login.value, AppAuthenticationFrozen.password()),
            )
            val session = signedIn.session

            gateway.markTransportReconnecting(true)
            reconnecting.value = true
            conn1Live = false
            connections.value = null
            // Wait past the 150ms real monotonic grace window, then advance the 1s watchdog.
            Thread.sleep(200L)
            advanceTimeBy(1_500L)
            runCurrent()

            assertEquals(
                LocalSessionLifecycle.AUTHORITY_UNAVAILABLE,
                session.lifecycle?.value,
                "Expired reconnect grace must end session fail-closed",
            )
            assertFalse(session.isCurrent())
        } finally {
            gateway.closeAndAwait()
            journal.close()
            service.destroyOwnedResults()
        }
    }
}

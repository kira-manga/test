package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.BufferedInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

class LocalLanPairingExchangeTest {
    private val scope = BranchScope(
        DomainId("11000000-0000-4000-8000-000000000001"),
        DomainId("22000000-0000-4000-8000-000000000002"),
        DomainId("33000000-0000-4000-8000-000000000003"),
    )

    @Test
    fun directLanCourierExchangesAllFourPairingDocumentsAndRejectsWrongToken(): Unit = runBlocking {
        val token = "0123456789abcdef0123456789abcdef"
        var notifications = 0
        val courierState = LanPairingCourierState(token) { notifications++ }
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = startLanPairingServer("127.0.0.1", courierState, serverScope)
        try {
            val invite = LocalLanPairingInviteV1(scope, server.boundAddress, server.boundPort, token)
            assertFalse(invite.toString().contains(token), "Invite toString() must redact pairingToken")
            val wrongInvite = invite.copy(pairingToken = "fedcba9876543210fedcba9876543210")

            // Wrong token rejected
            val bad = executeLanPairingClientRequest(wrongInvite, LanPairingVerb.GET_CHALLENGE)
            assertIs<LanPairingClientResult.Failed>(bad)

            // Pending before challenge published
            assertEquals(LanPairingClientResult.Pending, executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE))

            // 1. Client uploads identity (I)
            val idPayload = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
            assertIs<LanPairingClientResult.Ok>(executeLanPairingClientRequest(invite, LanPairingVerb.PUT_IDENTITY, idPayload))
            assertTrue(courierState.hasIdentity())
            assertContentEquals(idPayload, courierState.copyIdentity())

            // 2. Master publishes challenge (C), client fetches it
            val challengePayload = byteArrayOf(9, 10, 11, 12, 13)
            courierState.publishChallenge(challengePayload)
            val fetchedC = assertIs<LanPairingClientResult.Ok>(executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE))
            assertContentEquals(challengePayload, fetchedC.bytes)

            // 3. Client uploads possession (P)
            val posPayload = byteArrayOf(42, 43, 44, 45)
            assertIs<LanPairingClientResult.Ok>(executeLanPairingClientRequest(invite, LanPairingVerb.PUT_POSSESSION, posPayload))
            assertTrue(courierState.hasPossession())
            assertContentEquals(posPayload, courierState.copyPossession())

            // 4. Master publishes approved root (A), client fetches it
            assertEquals(LanPairingClientResult.Pending, executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED))
            val approvedPayload = byteArrayOf(99, 98, 97, 96, 95)
            courierState.publishApprovedMaster(approvedPayload)
            val fetchedA = assertIs<LanPairingClientResult.Ok>(executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED))
            assertContentEquals(approvedPayload, fetchedA.bytes)
            assertTrue(notifications >= 4)
        } finally {
            server.close()
            courierState.clearSecrets()
            serverScope.cancel()
        }
    }

    @Test
    fun rejectsOversizedPreAuthFramesCarriageReturnSpamAndExpiredSessions(): Unit = runBlocking {
        val token = "0123456789abcdef0123456789abcdef"
        val courierState = LanPairingCourierState(token) {}
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = startLanPairingServer("127.0.0.1", courierState, serverScope)
        try {
            // 1. Pre-auth 2.2 MB frame rejected immediately without sending any body bytes
            Socket("127.0.0.1", server.boundPort).use { s ->
                s.soTimeout = 3_000
                s.getOutputStream().write("$LAN_PAIRING_PROTOCOL_MAGIC\nwrongtoken\nGET_CHALLENGE\n2200000\n".encodeToByteArray())
                s.getOutputStream().flush()
                val reply = BufferedInputStream(s.getInputStream()).readAllBytes().decodeToString()
                assertEquals("UNAUTHORIZED\n0\n", reply)
            }

            // 2. Valid token with oversized verb length rejected immediately before reading payload
            Socket("127.0.0.1", server.boundPort).use { s ->
                s.soTimeout = 3_000
                s.getOutputStream().write("$LAN_PAIRING_PROTOCOL_MAGIC\n$token\nGET_CHALLENGE\n2200000\n".encodeToByteArray())
                s.getOutputStream().flush()
                val reply = BufferedInputStream(s.getInputStream()).readAllBytes().decodeToString()
                assertEquals("TOO_LARGE\n0\n", reply)
            }

            // 3. Repeated \r spam closes connection without spinning
            Socket("127.0.0.1", server.boundPort).use { s ->
                s.soTimeout = 3_000
                s.getOutputStream().write(ByteArray(128) { '\r'.code.toByte() })
                s.getOutputStream().flush()
                val reply = BufferedInputStream(s.getInputStream()).readAllBytes()
                assertEquals(0, reply.size)
            }
        } finally {
            server.close()
            courierState.clearSecrets()
            serverScope.cancel()
        }

        // 4. Expired session TTL returns EXPIRED
        val shortState = LanPairingCourierState(token, ttl = 1.milliseconds) {}
        Thread.sleep(20)
        assertTrue(shortState.isExpired())
        assertEquals("EXPIRED\n0\n", shortState.handleRequest(token, "GET_CHALLENGE", ByteArray(0)).decodeToString())

        // 5. Approved grace window expires cleanly after GET_APPROVED
        val graceState = LanPairingCourierState(token, approvedGraceWindow = 1.milliseconds) {}
        graceState.publishApprovedMaster("approved".encodeToByteArray())
        assertTrue(graceState.handleRequest(token, "GET_APPROVED", ByteArray(0)).decodeToString().startsWith("OK\n"))
        Thread.sleep(20)
        assertTrue(graceState.isExpired())
        assertEquals("EXPIRED\n0\n", graceState.handleRequest(token, "GET_APPROVED", ByteArray(0)).decodeToString())
    }

    @Test
    fun enforcesConcurrentConnectionCap(): Unit = runBlocking {
        val token = "0123456789abcdef0123456789abcdef"
        val courierState = LanPairingCourierState(token) {}
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = startLanPairingServer("127.0.0.1", courierState, serverScope)
        val holders = mutableListOf<Socket>()
        try {
            // Occupy all LAN_PAIRING_MAX_CONCURRENT_CONNECTIONS (4) slots with silent open sockets
            repeat(LAN_PAIRING_MAX_CONCURRENT_CONNECTIONS) {
                val s = Socket("127.0.0.1", server.boundPort)
                s.getOutputStream().write("$LAN_PAIRING_PROTOCOL_MAGIC\n".encodeToByteArray())
                s.getOutputStream().flush()
                holders += s
            }
            Thread.sleep(150)
            // 5th concurrent connection must be rejected immediately (EOF without response)
            Socket("127.0.0.1", server.boundPort).use { fifth ->
                fifth.soTimeout = 2_000
                fifth.getOutputStream().write("$LAN_PAIRING_PROTOCOL_MAGIC\n$token\nGET_CHALLENGE\n0\n".encodeToByteArray())
                fifth.getOutputStream().flush()
                val reply = BufferedInputStream(fifth.getInputStream()).readAllBytes()
                assertEquals(0, reply.size, "5th concurrent connection must be dropped immediately when cap is full")
            }
        } finally {
            holders.forEach { runCatching { it.close() } }
            server.close()
            courierState.clearSecrets()
            serverScope.cancel()
        }
    }

    @Test
    fun clientRequestPropagatesCancellationException(): Unit = runBlocking {
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { silentServer ->
            val invite = LocalLanPairingInviteV1(scope, "127.0.0.1", silentServer.localPort, "0123456789abcdef0123456789abcdef")
            var sawCancellation = false
            val job = launch(Dispatchers.IO) {
                try {
                    executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE)
                } catch (cancelled: CancellationException) {
                    sawCancellation = true
                    throw cancelled
                }
            }
            val accepted = silentServer.accept()
            try {
                job.cancel()
                withTimeout(2_000) { job.join() }
                assertTrue(sawCancellation, "CancellationException must propagate promptly from executeLanPairingClientRequest")
            } finally {
                runCatching { accepted.close() }
            }
        }
    }

    @Test
    fun cancellingServerScopeUnblocksAcceptAndClosesPortPromptly(): Unit = runBlocking {
        val token = "0123456789abcdef0123456789abcdef"
        val courierState = LanPairingCourierState(token) {}
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = startLanPairingServer("127.0.0.1", courierState, serverScope)
        try {
            // Confirm the accept loop is actively serving before cancelling the parent scope.
            val invite = LocalLanPairingInviteV1(scope, server.boundAddress, server.boundPort, token)
            assertEquals(LanPairingClientResult.Pending, executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE))
            // Cancel parent scope directly WITHOUT calling server.close().
            serverScope.cancel()
            withTimeout(2_000) {
                serverScope.coroutineContext[Job]?.join()
            }
            assertFailsWith<Exception>("Server port must close promptly after parent scope cancellation") {
                Socket("127.0.0.1", server.boundPort).close()
            }
        } finally {
            server.close()
            courierState.clearSecrets()
            serverScope.cancel()
        }
    }

    @Test
    fun longPollWakesPromptlyWhenChallengeAndApprovalArePublished(): Unit = runBlocking {
        val token = "0123456789abcdef0123456789abcdef"
        val courierState = LanPairingCourierState(token) {}
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val server = startLanPairingServer("127.0.0.1", courierState, serverScope)
        try {
            val invite = LocalLanPairingInviteV1(scope, server.boundAddress, server.boundPort, token)

            // Start GET_CHALLENGE before Master publishes; publish 150ms later and assert prompt wake-up.
            val challengeBytes = byteArrayOf(7, 8, 9, 10)
            val challengeMark = TimeSource.Monotonic.markNow()
            val challengeDeferred = async(Dispatchers.IO) {
                executeLanPairingClientRequest(invite, LanPairingVerb.GET_CHALLENGE)
            }
            delay(150L)
            courierState.publishChallenge(challengeBytes)
            val challengeResult = assertIs<LanPairingClientResult.Ok>(withTimeout(2_000L) { challengeDeferred.await() })
            assertContentEquals(challengeBytes, challengeResult.bytes)
            assertTrue(
                challengeMark.elapsedNow().inWholeMilliseconds < 2_000L,
                "Long-poll GET_CHALLENGE must wake promptly instead of waiting full long-poll interval",
            )

            // Start GET_APPROVED before Master publishes; publish 150ms later and assert prompt wake-up.
            val approvedBytes = byteArrayOf(21, 22, 23, 24)
            val approvedMark = TimeSource.Monotonic.markNow()
            val approvedDeferred = async(Dispatchers.IO) {
                executeLanPairingClientRequest(invite, LanPairingVerb.GET_APPROVED)
            }
            delay(150L)
            courierState.publishApprovedMaster(approvedBytes)
            val approvedResult = assertIs<LanPairingClientResult.Ok>(withTimeout(2_000L) { approvedDeferred.await() })
            assertContentEquals(approvedBytes, approvedResult.bytes)
            assertTrue(
                approvedMark.elapsedNow().inWholeMilliseconds < 2_000L,
                "Long-poll GET_APPROVED must wake promptly instead of waiting full long-poll interval",
            )
        } finally {
            server.close()
            courierState.clearSecrets()
            serverScope.cancel()
        }
    }

    @Test
    fun rejectsPublicIpBindAddress() {
        val courierState = LanPairingCourierState("0123456789abcdef0123456789abcdef") {}
        val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            assertFailsWith<IllegalArgumentException> {
                startLanPairingServer("8.8.8.8", courierState, serverScope)
            }
        } finally {
            serverScope.cancel()
        }
    }
}

package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteAuthenticationService
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlinx.coroutines.*

/** Self-authored, NOT independent. REN v1.0.3 uses the genuine native/Room/SDK
 * three-process fixture. The only fault port is an opaque TCP forwarder in the
 * isolated switch namespace; it cannot inspect, authorize, decrypt, or manufacture an RPC reply.
 * Linux SOFTWARE custody is not installed-platform or full frozen qualification. */
internal object LanAuthenticationRenewalSupport {
    const val ENABLE_PROPERTY = "ukkera.lan.authenticationRenewalSupporting"
    const val MAPPING_VERSION = "authentication-renewal-tcp-supporting-v1.0.3"
    fun enabled(): Boolean = java.lang.Boolean.getBoolean(ENABLE_PROPERTY)
    fun mappingVersion(): String = if (LanInitialQueryStressSupport.enabled()) LanInitialQueryStressSupport.MAPPING_VERSION else MAPPING_VERSION

    data class Issued(val authentication: LocalRpcRemoteAuthenticationService, val tokens: LocalSessionTokens)

    suspend fun runMaster(master: LanGenuineProcessEndpoint.LanGenuineMaster, exchange: LanFixtureExchange,
        actors: Map<String, DomainId>) = master.withOwner { _, credentials ->
        val administration = master.service.originalLocalClient().administration
        val actor = checkNotNull(actors["client1"])
        val device = LocalDevicePairingSdkIdentityV2.decode(exchange.await("client1.sdk")).target.admission.deviceId
        suspend fun sessions(): List<LocalSessionRecord> {
            val result = administration.readAdministration(credentials,
                LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, actor))
            check(result is LocalAdministrationReadResult.Available) { "REN protected account observation: $result" }
            return checkNotNull(result.view.accountDetail).retainedSessions.also { rows ->
                check(rows.all { it.actorId == actor && it.deviceId == device && it.scope == master.coordinates.scope })
            }
        }
        val normal = sessionData(exchange.awaitText("renewal.client1.normal"))
        val initial = sessionData(exchange.awaitText("renewal.client1.initial"))
        val rows = sessions()
        check(rows.size == 2 && rows.single { it.sessionId == initial.first }.status == SessionStatus.REVOKED)
        val active = rows.single { it.status == SessionStatus.ACTIVE }
        check(active.sessionId == normal.first && active.generation.value == normal.second && normal.second > initial.second)
        exchange.putText("renewal.normal-master", "exact-two-retained-generations-one-active")
        exchange.await("renewal.loss.sent")
        val lost = withTimeout(180_000L) {
            while (true) {
                val observed = sessions()
                val successor = observed.singleOrNull { it.status == SessionStatus.ACTIVE && it.generation.value > normal.second }
                if (successor != null) {
                    check(observed.size == 3 && observed.single { it.sessionId == normal.first }.status == SessionStatus.REVOKED)
                    return@withTimeout successor
                }
                delay(50)
            }
            @Suppress("UNREACHABLE_CODE") error("unreachable")
        }
        exchange.putText("renewal.loss.committed", "protected-master-rotation-committed-before-downstream-cut")
        val recovered = sessionData(exchange.awaitText("renewal.client1.reauthenticated"))
        val finalRows = sessions()
        check(finalRows.size == 4 && finalRows.count { it.status == SessionStatus.ACTIVE } == 1)
        check(finalRows.single { it.sessionId == lost.sessionId }.status == SessionStatus.REVOKED)
        check(finalRows.single { it.status == SessionStatus.ACTIVE }.let {
            it.sessionId == recovered.first && it.generation.value == recovered.second && recovered.second > lost.generation.value
        })
        exchange.putText("renewal.client2.recheck", "explicit-relogin-committed-no-device-census-change")
        exchange.await("renewal.client2.unchanged")
        exchange.putText("renewal.master.verified", "four-original-sessions-one-active-no-duplicate-issuance-unaffected-client2")
    }

    suspend fun runClient(role: String, exchange: LanFixtureExchange, owner: LocalOriginalRpcClientOwner,
        authentication: LocalRpcRemoteAuthenticationService, initial: LocalSessionTokens,
        endpoint: RpcEndpoint, login: String, password: () -> CharArray): Issued {
        if (role == "client2") {
            exchange.await("renewal.client2.recheck")
            check(owner.transportConnectedNow() && authentication.isCurrent())
            val current = authentication.current(LocalGatewayCredentials(authentication.connectionId, initial.access))
            check(current is LocalSessionViewResult.Current && current.view.sessionId == initial.view.sessionId &&
                current.view.generation == initial.view.generation)
            exchange.putText("renewal.client2.unchanged", "same-original-authentication-session-current-after-client1-cut-and-relogin")
            exchange.await("renewal.master.verified")
            return Issued(authentication, initial)
        }
        check(role == "client1")
        val secrets = mutableListOf(initial)
        var returned: LocalSessionTokens? = null
        try {
            check(owner.transportConnectedNow() && authentication.isCurrent())
            exchange.putText("renewal.client1.initial", sessionData(initial.view))
            val results = coroutineScope {
                val start = CompletableDeferred<Unit>()
                val requests = List(2) { async {
                    start.await()
                    authentication.refresh(LocalGatewayCredentials(authentication.connectionId, initial.refresh))
                } }
                start.complete(Unit)
                requests.awaitAll()
            }
            results.filterIsInstance<LocalAuthenticationResult.Authenticated>().forEach { secrets += it.tokens }
            val winner = results.filterIsInstance<LocalAuthenticationResult.Authenticated>().single().tokens
            check(results.count { it is LocalAuthenticationResult.Denied || it == LocalAuthenticationResult.Unavailable } == 1)
            requireRotation(initial, winner)
            check(owner.transportConnectedNow() && authentication.isCurrent())
            val current = authentication.current(LocalGatewayCredentials(authentication.connectionId, winner.access))
            check(current is LocalSessionViewResult.Current && current.view.sessionId == winner.view.sessionId &&
                current.view.workExpiresAt == initial.view.workExpiresAt)
            check(authentication.current(LocalGatewayCredentials(authentication.connectionId, initial.access)) == LocalSessionViewResult.Denied)
            refused(authentication.refresh(LocalGatewayCredentials(authentication.connectionId, initial.refresh)))
            exchange.putText("renewal.client1.normal", sessionData(winner.view))
            exchange.await("renewal.normal-master")
            coroutineScope {
                exchange.putText("renewal.proxy.hold", "hold-downstream-before-the-one-refresh")
                exchange.await("renewal.proxy.held")
                val pending = async {
                    try { Result.success(authentication.refresh(LocalGatewayCredentials(authentication.connectionId, winner.refresh))) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (failure: Exception) { Result.failure(failure) }
                }
                exchange.putText("renewal.loss.sent", "one-explicit-refresh-no-automatic-retry")
                exchange.await("renewal.loss.committed")
                check(!pending.isCompleted) { "REN committed refresh reply escaped the opaque downstream gate" }
                exchange.putText("renewal.proxy.drop", "actual-commit-observed-close-gated-sockets-before-forwarding")
                exchange.await("renewal.proxy.dropped")
                val outcome = pending.await()
                val reply = outcome.getOrNull()
                if (reply is LocalAuthenticationResult.Authenticated) { secrets += reply.tokens }
                val failure = outcome.exceptionOrNull()
                val transportLoss = when (failure) {
                    is RpcFailure -> failure.kind in setOf(RpcFailureKind.NotConnected, RpcFailureKind.Closed, RpcFailureKind.DeadlineExceeded)
                    is IllegalStateException -> failure.message == "Selected original Client is retired" &&
                        failure.stackTrace.any { it.className == "com.ukkera.pos.rpc.LocalRpcOriginalClientOwner" &&
                            it.methodName.startsWith("authenticationExchange") }
                    else -> false
                }
                if (failure != null && !transportLoss) throw failure
                check(reply == LocalAuthenticationResult.Unavailable || transportLoss) {
                    "REN lost committed refresh must be unavailable/unknown, never safely denied or successful: $reply"
                }
                exchange.putText("renewal.loss.unavailable", "master-commit-observed-no-successful-reply-no-safe-rollback")
            }
            val oldConnection = authentication.connectionId
            owner.recoverTransport() // Production awaits CLOSED for the whole original role.
            check(!authentication.isCurrent())
            owner.connect(endpoint)
            val fresh = owner.authenticationService()
            check(fresh !== authentication && fresh.connectionId != oldConnection)
            val secret = password()
            val result = try { fresh.signIn(fresh.connectionId, LocalLoginIdentifier(login), secret, true) }
                finally { secret.fill('\u0000') }
            check(result is LocalAuthenticationResult.Authenticated) { "REN explicit local password recovery: $result" }
            val recovered = result.tokens.also(secrets::add)
            check(recovered.view.actorId == initial.view.actorId && recovered.view.deviceId == initial.view.deviceId &&
                recovered.view.scope == initial.view.scope && recovered.view.sessionId != winner.view.sessionId)
            val actual = fresh.current(LocalGatewayCredentials(fresh.connectionId, recovered.access))
            check(actual is LocalSessionViewResult.Current && actual.view.sessionId == recovered.view.sessionId)
            check(authentication.current(LocalGatewayCredentials(oldConnection, recovered.access)) == LocalSessionViewResult.Unavailable)
            check(fresh.current(LocalGatewayCredentials(fresh.connectionId, winner.access)) == LocalSessionViewResult.Denied)
            refused(fresh.refresh(LocalGatewayCredentials(fresh.connectionId, winner.refresh)))
            exchange.putText("renewal.client1.reauthenticated", sessionData(recovered.view))
            exchange.await("renewal.master.verified")
            returned = recovered
            return Issued(fresh, recovered)
        } finally { secrets.filter { it !== returned }.forEach(LocalSessionTokens::destroy) }
    }

    suspend fun verifyUi(role: String, exchange: LanFixtureExchange, session: BranchUiSession) {
        if (role != "client1") return
        val before = session.current()
        check(before is LocalSessionCheckResult.Current && before.attachmentKey != null)
        val refreshed = session.refresh()
        check(refreshed is LocalSessionCheckResult.Current && refreshed.attachmentKey != null &&
            refreshed.attachmentKey != before.attachmentKey && refreshed.attachmentKey == session.attachmentKey)
        val current = session.current()
        check(session.isCurrent() && current is LocalSessionCheckResult.Current && current.attachmentKey == refreshed.attachmentKey)
        check(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)) is LocalReadResult.Available)
        exchange.putText("renewal.client1.ui-refreshed", "actual-native-journal-durable-refresh-fresh-attachment-and-protected-read")
    }

    fun verifyAfterClosed(exchange: LanFixtureExchange) {
        for (label in listOf("renewal.normal-master", "renewal.loss.committed", "renewal.loss.unavailable",
            "renewal.master.verified", "renewal.client2.unchanged", "renewal.client1.ui-refreshed",
            "master.closed", "client1.closed", "client2.closed", "renewal.proxy.closed", "client1.live-update", "client2.live-update"))
            check(exchange.read(label) != null) { "REN required original marker missing: $label" }
        exchange.putText("renewal.verified", "actual-three-process-rotation-lost-reply-explicit-relogin-native-ui-refresh-two-live-updates-three-closes")
    }

    private fun requireRotation(before: LocalSessionTokens, after: LocalSessionTokens) {
        check(before.view.actorId == after.view.actorId && before.view.deviceId == after.view.deviceId &&
            before.view.scope == after.view.scope && before.view.login == after.view.login &&
            before.view.workExpiresAt == after.view.workExpiresAt && before.view.sessionId != after.view.sessionId &&
            before.view.generation.value < after.view.generation.value)
        check(before.access.useBytes(::sha256) != after.access.useBytes(::sha256))
        check(before.refresh.useBytes(::sha256) != after.refresh.useBytes(::sha256))
    }
    private fun refused(reply: LocalAuthenticationResult) =
        check(reply == LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED)) { "REN old refresh was not refused: $reply" }
    private fun sessionData(view: LocalSessionView) = "${view.sessionId.value}/${view.generation.value}"
    private fun sessionData(data: String): Pair<DomainId, Long> = data.split('/').let {
        check(it.size == 2); DomainId(it[0]) to it[1].toLong()
    }

    /** Opaque real TCP impairment. SDK pins, pairing, authentication and bytes are unchanged.
     * There is one finite hold; downstream sockets close BEFORE held bytes can be released. */
    class ReplyGate(address: String, private val target: RpcEndpoint) : AutoCloseable {
        private val lock = ReentrantLock()
        private val released = lock.newCondition()
        private val sockets = mutableListOf<Socket>()
        private val workers = mutableListOf<Thread>()
        private var holding = false
        private var closed = false
        private val connections = AtomicLong()
        private val server = ServerSocket().apply { bind(InetSocketAddress(InetAddress.getByName(address), 0)) }
        val endpoint = RpcEndpoint(address, server.localPort)
        private val acceptor = thread(name = "renewal-opaque-tcp-accept", isDaemon = true) {
            try {
                while (!server.isClosed) {
                    val client = server.accept()
                    val master = Socket()
                    lock.withLock {
                        if (closed) { client.close(); master.close(); return@thread }
                        check(connections.incrementAndGet() <= 8) { "REN unexpected unbounded TCP connections" }
                        sockets += client; sockets += master
                    }
                    master.connect(InetSocketAddress(target.address, target.port), 10_000)
                    lock.withLock {
                        workers += thread(name = "renewal-opaque-to-master", isDaemon = true) { pipe(client, master, false) }
                        workers += thread(name = "renewal-opaque-to-client", isDaemon = true) { pipe(master, client, true) }
                    }
                }
            } catch (_: java.io.IOException) { /* The actual SDK/test assertions observe failure. */ }
        }

        fun holdReplies() = lock.withLock { check(!closed && !holding && sockets.isNotEmpty()); holding = true }
        fun dropHeldConnections() = lock.withLock {
            check(!closed && holding)
            sockets.forEach { runCatching { it.close() } }
            holding = false
            released.signalAll()
        }
        private fun pipe(source: Socket, destination: Socket, downstream: Boolean) {
            val buffer = ByteArray(16_384)
            try {
                val input = source.getInputStream()
                val output = destination.getOutputStream()
                while (true) {
                    val size = input.read(buffer)
                    if (size < 0) break
                    lock.withLock {
                        while (downstream && holding && !closed && !destination.isClosed) released.await()
                        if (closed || destination.isClosed) return
                        output.write(buffer, 0, size)
                    }
                }
            } catch (_: java.io.IOException) { /* Actual TCP close; no synthetic protocol reply. */ }
            finally { buffer.fill(0); runCatching { source.close() }; runCatching { destination.close() } }
        }
        override fun close() {
            lock.withLock {
                closed = true
                runCatching { server.close() }
                sockets.forEach { runCatching { it.close() } }
                holding = false
                released.signalAll()
            }
            acceptor.join(5_000)
            val threads = lock.withLock { workers.toList() }
            threads.forEach { it.join(5_000) }
            check(!acceptor.isAlive && threads.none { it.isAlive }) { "REN opaque TCP worker close unconfirmed" }
        }
    }
}


/** Fault process only: no SDK, native identity, credential, principal or business service. */
internal object LanAuthenticationReplyGateEndpoint {
    @JvmStatic fun main(arguments: Array<String>): Unit = runBlocking {
        require(arguments.size in 1..2)
        val stopWait = arguments.getOrNull(1)?.toLong() ?: 180_000L
        require(stopWait in 180_000L..600_000L)
        val exchange = LanFixtureExchange(java.nio.file.Path.of(arguments.first()).resolve("exchange"))
        withTimeout(600_000L) {
            exchange.await("network.ready")
            val master = RpcEndpoint("10.203.16.1", exchange.awaitText("master.endpoint").toInt())
            val gate = LanAuthenticationRenewalSupport.ReplyGate("10.203.16.4", master)
            try {
                exchange.putText("renewal.proxy.endpoint", gate.endpoint.port.toString())
                exchange.await("renewal.proxy.hold")
                gate.holdReplies()
                exchange.putText("renewal.proxy.held", "opaque-master-to-client-bytes-gated")
                exchange.await("renewal.proxy.drop")
                gate.dropHeldConnections()
                exchange.putText("renewal.proxy.dropped", "both-directions-closed-before-held-bytes-can-be-released")
                // This sidecar owns the network until whole-case native shutdown completes.
                // Only the explicitly mapped stress mode uses the existing process ceiling.
                withTimeout(stopWait) {
                    while (exchange.read("renewal.proxy.stop") == null) delay(50)
                }
            } finally { gate.close() }
            exchange.putText("renewal.proxy.closed", "listener-sockets-and-workers-confirmed-closed")
        }
    }
}

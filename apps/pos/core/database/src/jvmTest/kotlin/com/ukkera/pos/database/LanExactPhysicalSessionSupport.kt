package com.ukkera.pos.database

import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcIdentityBinding
import com.ukkera.pos.rpc.LocalRpcRemoteAuthenticationService
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.store.LocalCashQueryV1
import com.ukkera.pos.sales.store.LocalCashReadCodec
import com.ukkera.pos.sales.store.LocalCashReadResultV1
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionTokens
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.types.DomainId
import dev.p2pkit.rpc.RpcAuthorizationScope
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcPhysicalSessionClosure
import java.io.OutputStream
import java.io.PrintStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/** Self-authored supporting checks. Actual POS services and SDK callbacks in the existing JVM LAN
 * fixture. Reflection reads the production adapter's retained objects under its own mutex. It
 * supplies no callback context, credential, peer, authority, or result. */
internal object LanExactPhysicalSessionSupport {
    const val ENABLE_PROPERTY = "ukkera.lan.exactPhysicalSessionSupporting"
    const val MAPPING_VERSION = "lan-exact-physical-session-supporting-v1.0.0"

    fun enabled(): Boolean = java.lang.Boolean.getBoolean(ENABLE_PROPERTY)

    data class Reattached(val authentication: LocalRpcRemoteAuthenticationService, val tokens: LocalSessionTokens,
        val directory: LocalRpcRemoteDirectoryClient)

    /** Snapshot only the exact scope selected by the normal identity procedure. */
    private data class IdentityScope(val peer: LocalMasterRpcRegisteredPeer, val scope: RpcAuthorizationScope,
        val binding: LocalRpcIdentityBinding) {
        val physical get() = peer.physicalSession
    }

    private fun field(owner: Any, name: String): Any =
        checkNotNull(owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner))

    private suspend fun identityScope(ingress: Any, sessionId: DomainId, actor: DomainId): IdentityScope =
        (field(ingress, "gate") as Mutex).withLock {
            val entries = field(ingress, "entries") as List<*>
            val entry = entries.filterNotNull().single {
                val scope = field(it, "scope") as RpcAuthorizationScope
                scope.resource == "pos.session.current" && scope.session.sessionId == sessionId.value
            }
            val scope = field(entry, "scope") as RpcAuthorizationScope
            check(scope.session.principal == actor.value && scope.session.isActive)
            val peer = field(entry, "peer") as LocalMasterRpcRegisteredPeer
            check(peer.physicalSession === field(entry, "physical") && peer.isCurrent())
            val binding = field(entry, "binding") as LocalRpcIdentityBinding
            check(binding.physicalClosure === peer.physicalSession.closure)
            IdentityScope(peer, scope, binding)
        }

    private fun sameAdmission(a: LocalDeviceAdmission, b: LocalDeviceAdmission): Boolean {
        val left = ProtectedLocalSecurityCodec.encodeAdmission(a)
        val right = ProtectedLocalSecurityCodec.encodeAdmission(b)
        return try { left.contentEquals(right) } finally { left.fill(0); right.fill(0) }
    }

    suspend fun runMaster(master: LanGenuineProcessEndpoint.LanGenuineMaster, host: DesktopOriginalRpcHostOwner,
        exchange: LanFixtureExchange, actors: Map<String, DomainId>, fault: LanSdkRetirementFault? = null) {
        val ingress = field(field(host, "owner"), "sessionIngress")
        val registration = field(ingress, "registration") as LocalMasterRpcPeerRegistration
        suspend fun scope(role: String, stage: String): IdentityScope = identityScope(ingress,
            DomainId(exchange.awaitText("physical.$role.$stage")), actors.getValue(role))
        val old = scope("client1", "original")
        val other = scope("client2", "original")
        check(old.physical !== other.physical && old.scope.session !== other.scope.session)
        for ((role, scope) in listOf("client1" to old, "client2" to other)) {
            val admitted = LocalDevicePairingSdkIdentityV2.decode(exchange.await("$role.sdk"))
            check(scope.physical.peer.fingerprint == admitted.fingerprint && scope.physical.peer.peerId == admitted.peerId)
            check(sameAdmission(scope.peer.association.admission, admitted.target.admission) && scope.peer.association.isCurrent())
        }
        master.withOwner { endpoint, credentials ->
            val view = endpoint.current(credentials)
            check(view is LocalSessionViewResult.Current && view.view.actorId == master.coordinates.firstActorId &&
                view.view.deviceId == master.coordinates.deviceId && view.view.scope == master.coordinates.scope)
        }
        exchange.putText("physical.master.original", "actual-exact-sdk-scopes-and-fresh-protected-cohost")

        CallbackWindow.install().use { probe ->
            val cancellation = probe.enter(exchange, "cancel")
            cancellation.use { exchange.await("physical.cancel.waiter-cancelled") }
            cancellation.requireResumed()
            exchange.putText("physical.cancel.released", "actual-delayed-authentication-released-after-caller-cancellation")
            exchange.await("physical.cancel.original-read")
            check(scope("client1", "original").scope.session === old.scope.session)
            check(old.physical.isConnected && old.scope.session.isActive)

            val retirement = probe.enter(exchange, "retire")
            retirement.use {
                supervisorScope {
                    fault?.armOriginal()
                    val close = async { old.binding.retire() }
                    try {
                        withTimeout(3_000L) { while (old.scope.session.isActive) delay(5) }
                        exchange.putText("physical.retire.revoked", "exact-sdk-application-scope-revoked-before-old-callback-release")
                    } finally { retirement.close() }
                    if (fault == null) close.await() else {
                        try {
                            withTimeout(5_000L) { fault.entered.await() }
                            check(old.physical.closure.value == RpcPhysicalSessionClosure.Closing && !close.isCompleted)
                            check(!old.scope.session.isActive && !old.physical.isConnected)
                            check(other.physical.isConnected && other.scope.session.isActive)
                            close.cancel()
                            val observer = async(start = CoroutineStart.UNDISPATCHED) { runCatching { old.binding.retire() } }
                            check(!observer.isCompleted)
                            fault.release.complete(Unit)
                            val observed = withTimeout(15_000L) { observer.await() }
                            close.join()
                            check(close.isCancelled)
                            if (fault.variant == LanSdkRetirementFault.Variant.INCOMPLETE) {
                                exchange.putText("physical.retire.sdk-outcome",
                                    "closure=${old.physical.closure.value}; " +
                                        "failure=${observed.exceptionOrNull()?.javaClass?.simpleName ?: "none"}")
                            }
                            fault.requireOutcome(observed.exceptionOrNull())
                            exchange.putText("physical.retire.waiter-cancelled",
                                "cancelled-original-waiter-independent-observer-saw-owned-socket-outcome")
                        } finally { fault.release.complete(Unit) }
                    }
                }
            }
            retirement.requireResumed()
        }
        if (fault?.variant == LanSdkRetirementFault.Variant.INCOMPLETE) {
            check(!old.scope.session.isActive && !old.peer.isCurrent() &&
                old.physical.closure.value == RpcPhysicalSessionClosure.Incomplete)
            check(registration.register(old.physical) == null)
            fault.requireOutcome(runCatching { old.binding.retire() }.exceptionOrNull())
            exchange.putText("physical.retire.exact-incomplete", "same-causal-sdk-failure-retained")
            exchange.await("physical.client2.after-repeated-retirement")
            check(scope("client2", "original").scope.session === other.scope.session)
            exchange.putText("physical.master.verified", "independent-protected-client-still-current")
            exchange.await("client1.closed")
            exchange.await("client2.closed")
            other.binding.retire()
            check(other.physical.closure.value == RpcPhysicalSessionClosure.Closed &&
                old.physical.closure.value == RpcPhysicalSessionClosure.Incomplete)
            fault.requireOutcome(runCatching { old.binding.retire() }.exceptionOrNull())
            exchange.putText("physical.other.exact-closed", "sibling-close-does-not-confirm-failed-original")
            return
        }
        check(!old.scope.session.isActive && old.physical.closure.value == RpcPhysicalSessionClosure.Closed)
        check(registration.register(old.physical) == null)
        exchange.putText("physical.retire.exact-closed", "original-physical-confirmed-closed-and-ineligible-for-registration")

        val fresh = scope("client1", "successor")
        check(fresh.physical !== old.physical && fresh.scope.session !== old.scope.session &&
            fresh.peer.nativePeer.connectionId != old.peer.nativePeer.connectionId && fresh.physical.peer == old.physical.peer &&
            sameAdmission(fresh.peer.association.admission, old.peer.association.admission))
        old.binding.retire()
        fault?.requireOutcome(null)
        check(old.physical.closure.value == RpcPhysicalSessionClosure.Closed && registration.register(old.physical) == null)
        check(fresh.physical.isConnected && other.physical.isConnected &&
            fresh.scope.session.isActive && other.scope.session.isActive)
        exchange.putText("physical.master.successor", "same-sdk-peer-distinct-physical-and-application-scope; " +
            "repeated-generation=${fresh.physical.generation == old.physical.generation}")
        exchange.await("physical.client1.after-repeated-retirement")
        exchange.await("physical.client2.after-repeated-retirement")
        check(scope("client1", "successor").scope.session === fresh.scope.session)
        check(scope("client2", "original").scope.session === other.scope.session)
        exchange.putText("physical.master.verified", "successor-and-unaffected-original-both-current-after-exact-original-retirement")
    }

    suspend fun runClient(role: String, exchange: LanFixtureExchange, owner: LocalOriginalRpcClientOwner,
        authentication: LocalRpcRemoteAuthenticationService, initial: LocalSessionTokens,
        directory: LocalRpcRemoteDirectoryClient, selectedEndpoint: RpcEndpoint, password: () -> CharArray): Reattached? {
        val access = LocalGatewayCredentials(authentication.connectionId, initial.access)
        val incomplete = LanSdkRetirementFault.selected() == LanSdkRetirementFault.Variant.INCOMPLETE
        exchange.putText("physical.$role.original", initial.view.sessionId.value)
        if (role == "client2") {
            exchange.await(if (incomplete) "physical.retire.exact-incomplete" else "physical.master.successor")
            verifyRead(directory, access, initial)
            exchange.putText("physical.$role.after-repeated-retirement", "same-authenticated-original-physical-owner")
            exchange.await("physical.master.verified")
            return null
        }
        exchange.await("physical.cancel.start")
        coroutineScope {
            val waiting = async { directory.read(access, ownCash) }
            exchange.await("physical.cancel.entered")
            check(!waiting.isCompleted)
            waiting.cancelAndJoin()
            check(waiting.isCancelled)
        }
        exchange.putText("physical.cancel.waiter-cancelled", "caller-cancelled-with-actual-sdk-authentication-held")
        exchange.await("physical.cancel.released")
        verifyRead(directory, access, initial)
        exchange.putText("physical.cancel.original-read", "same-original-auth-and-protected-read-after-cancellation")

        exchange.await("physical.retire.start")
        coroutineScope {
            val delayed = async { runCatching { directory.read(access, ownCash) } }
            exchange.await("physical.retire.entered")
            val result = delayed.await()
            val failure = result.exceptionOrNull()
            val disconnectedOriginal = failure is IllegalStateException &&
                failure.message == "Selected original Client is retired" &&
                !directory.isCurrent() && failure.stackTrace.any {
                    it.className.startsWith("com.ukkera.pos.rpc.LocalRpcOriginalClientOwner") &&
                        (it.methodName.startsWith("directoryExchange") || it.methodName.startsWith("directoryOwned"))
                }
            val transportFailure = (failure as? RpcFailure)?.kind in setOf(
                RpcFailureKind.Unauthorized, RpcFailureKind.Closed, RpcFailureKind.NotConnected, RpcFailureKind.UnknownOutcome)
            if (result.getOrNull() !is ReadReply.Unavailable && !disconnectedOriginal && !transportFailure)
                throw IllegalStateException("Retired original callback did not settle as unavailable", failure)
            // Socket close can make delivery uncertain. Neither this observation nor successful cleanup
            // says an already admitted operation was safely rejected or reversed.
            exchange.putText("physical.retire.response-kind", when {
                disconnectedOriginal -> "original-client-retired"
                transportFailure -> "sdk-${(failure as RpcFailure).kind.name}"
                else -> "unavailable"
            })
        }
        exchange.putText("physical.retire.no-read-data", "delayed-original-disclosed-no-private-result")
        if (incomplete) {
            exchange.await("physical.retire.exact-incomplete")
            withTimeout(5_000L) { while (owner.transportConnectedNow()) delay(10) }
            check(!authentication.isCurrent() && !directory.isCurrent())
            return null
        }
        exchange.await("physical.retire.exact-closed")

        val original = checkNotNull(owner.original.value).identity
        val recovered = owner.recoverTransport()
        check(recovered.appId == original.appId && recovered.peerId == original.peerId && recovered.fingerprint == original.fingerprint)
        check(!authentication.isCurrent() && !directory.isCurrent())
        owner.connect(selectedEndpoint)
        val auth = owner.authenticationService()
        check(auth !== authentication && auth.connectionId != authentication.connectionId)
        val secret = password()
        val result = try { auth.signIn(auth.connectionId, LocalLoginIdentifier(initial.view.login.value), secret, true) }
        finally { secret.fill('\u0000') }
        check(result is LocalAuthenticationResult.Authenticated) { "Fresh explicit sign-in refused after SDK reconstruction" }
        val tokens = result.tokens
        var retained = false
        try {
            check(tokens.view.actorId == initial.view.actorId && tokens.view.deviceId == initial.view.deviceId &&
                tokens.view.scope == initial.view.scope && tokens.view.sessionId != initial.view.sessionId &&
                tokens.view.generation.value > initial.view.generation.value)
            check(authentication.current(access) == LocalSessionViewResult.Unavailable)
            check(auth.current(LocalGatewayCredentials(auth.connectionId, initial.access)) == LocalSessionViewResult.Denied)
            val freshDirectory = owner.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            val freshAccess = LocalGatewayCredentials(auth.connectionId, tokens.access)
            verifyRead(freshDirectory, freshAccess, tokens)
            exchange.putText("physical.$role.successor", tokens.view.sessionId.value)
            exchange.await("physical.master.successor")
            verifyRead(freshDirectory, freshAccess, tokens)
            exchange.putText("physical.$role.after-repeated-retirement", "fresh-exact-physical-session-stays-authorized")
            exchange.await("physical.master.verified")
            retained = true
            return Reattached(auth, tokens, freshDirectory)
        } finally { if (!retained) tokens.destroy() }
    }

    private val ownCash = LocalCashReadCodec.request(LocalCashQueryV1.OwnCash)

    private suspend fun verifyRead(directory: LocalRpcRemoteDirectoryClient, credentials: LocalGatewayCredentials,
        expected: LocalSessionTokens) {
        val current = directory.current(credentials)
        check(current is LocalSessionViewResult.Current && current.view.sessionId == expected.view.sessionId &&
            current.view.actorId == expected.view.actorId && current.view.deviceId == expected.view.deviceId &&
            current.view.scope == expected.view.scope && current.view.generation == expected.view.generation)
        val read = directory.read(credentials, ownCash)
        check(read is ReadReply.Data && LocalCashReadCodec.decode(read.payload) == LocalCashReadResultV1.NotConfigured(expected.view.actorId))
    }

    fun verifyAfterClosed(exchange: LanFixtureExchange) {
        val required = listOf("physical.master.original", "physical.cancel.entered", "physical.cancel.waiter-cancelled",
            "physical.cancel.original-read", "physical.retire.entered", "physical.retire.revoked", "physical.retire.exact-closed",
            "physical.retire.no-read-data", "physical.master.successor", "physical.client1.after-repeated-retirement",
            "physical.client2.after-repeated-retirement", "physical.master.verified", "client1.live-update", "client2.live-update",
            "master.closed", "client1.closed", "client2.closed")
        for (marker in required) check(exchange.read(marker) != null) { "Missing exact physical session marker: $marker" }
        exchange.putText("physical.verified", "exact-original-callback-revocation-confirmed-close-same-key-reconstruction-and-two-current-clients")
    }

    /** Bounds the diagnostic pause below the SDK deadline and never holds a native/Room loan.
     * The selected trace is emitted after the original identity check on a reused binding. */
    private class CallbackWindow private constructor(private val original: PrintStream) : AutoCloseable {
        class Hold : AutoCloseable {
            val entered = CompletableDeferred<Unit>()
            val resumed = CompletableDeferred<Boolean>()
            val release = CountDownLatch(1)
            override fun close() = release.countDown()
            suspend fun requireResumed() { check(withTimeout(5_000L) { resumed.await() }) { "Diagnostic callback barrier expired" } }
        }

        private val armed = AtomicReference<Hold?>(null)
        private val output = object : PrintStream(OutputStream.nullOutputStream(), true) {
            override fun println(message: String?) { original.println(message); observe(message.orEmpty()) }
            override fun println(value: Any?) { original.println(value); observe(value?.toString().orEmpty()) }
            override fun write(bytes: ByteArray, offset: Int, length: Int) = original.write(bytes, offset, length)
            override fun write(value: Int) = original.write(value)
            override fun flush() = original.flush()
        }

        private fun observe(message: String) {
            val hold = armed.get() ?: return
            if (!message.contains("LAN RPC read timing:") || !message.contains("phase=AUTHENTICATE; stage=SCOPED_BINDING;") ||
                !message.endsWith("final=false") || Thread.currentThread().stackTrace.none {
                    it.className == "com.ukkera.pos.rpc.LocalRpcMasterSessionIngress" && it.methodName.startsWith("authenticateOwned")
                } || !armed.compareAndSet(hold, null)) return
            hold.entered.complete(Unit)
            hold.resumed.complete(hold.release.await(3, TimeUnit.SECONDS))
        }

        suspend fun enter(exchange: LanFixtureExchange, phase: String): Hold {
            val hold = Hold()
            check(armed.compareAndSet(null, hold))
            try {
                exchange.putText("physical.$phase.start", "one-normal-protected-read-on-original-connection")
                withTimeout(15_000L) { hold.entered.await() }
                exchange.putText("physical.$phase.entered", "actual-sdk-identity-authentication-original-scope-checked")
                return hold
            } catch (failure: Throwable) {
                armed.compareAndSet(hold, null)
                hold.close()
                throw failure
            }
        }

        override fun close() {
            armed.getAndSet(null)?.close()
            System.setErr(original)
            output.flush()
        }

        companion object {
            fun install() = CallbackWindow(System.err).also { System.setErr(it.output) }
        }
    }
}

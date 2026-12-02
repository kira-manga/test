package com.ukkera.pos.database

import dev.p2pkit.core.P2pError
import dev.p2pkit.core.P2pKit
import dev.p2pkit.core.dsl.P2pKitBuilder
import dev.p2pkit.core.dsl.jvmSecureIdentityStore
import dev.p2pkit.core.security.JvmSecureIdentityStore
import dev.p2pkit.core.transport.DataTransport
import dev.p2pkit.core.transport.HasLocalTcpEndpoint
import dev.p2pkit.core.transport.RawConnection
import dev.p2pkit.core.transport.TransportContext
import dev.p2pkit.core.transport.TransportFactory
import dev.p2pkit.core.transport.TransportPair
import dev.p2pkit.provisioning.desktop.jvm
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.transport.lan.LanRole
import dev.p2pkit.transport.lan.OrganizationLan
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * One bounded test cut below the official SDK session, on the first accepted Master socket.
 * The executor allows Client 2 to dial only after Client 1 has authenticated on that socket.
 * Identity, handshake, application authority, all payload I/O and the real JVM close still
 * come from the pinned production adapters. Failed acknowledgement is injected after actual I/O.
 */
internal class LanSdkRetirementFault(val variant: Variant) {
    enum class Variant(val mappingVersion: String) {
        CONFIRMED("lan-sdk-retirement-confirmed-supporting-v1.0.0"),
        INCOMPLETE("lan-sdk-retirement-incomplete-supporting-v1.0.0"),
    }

    private val accepted = AtomicInteger()
    private val armed = AtomicBoolean()
    private val closes = AtomicInteger()
    private val returned = AtomicBoolean()
    private val acknowledgementFailure = IOException("Synthetic original socket close acknowledgement failure")
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()

    fun armOriginal() {
        check(accepted.get() == 2 && closes.get() == 0 && armed.compareAndSet(false, true)) {
            "Expected exactly two accepted sockets with the authenticated original first"
        }
    }

    fun requireOutcome(failure: Throwable?) {
        check(closes.get() == 1 && returned.get()) { "The actual original socket close was not observed exactly once" }
        when (variant) {
            Variant.CONFIRMED -> check(failure == null) { "Original socket close did not confirm: ${failure?.javaClass?.simpleName}" }
            Variant.INCOMPLETE -> check(failure is P2pError.ConnectionFailed &&
                generateSequence<Throwable>(failure) { it.cause }.take(12).any { it === acknowledgementFailure }) {
                "SDK close did not retain the injected original transport failure: ${failure?.javaClass?.simpleName}"
            }
        }
    }

    private fun incoming(raw: RawConnection): RawConnection {
        if (accepted.incrementAndGet() != 1) return raw
        return object : RawConnection by raw {
            override suspend fun close() {
                val ordinal = closes.incrementAndGet()
                val selected = armed.get() && ordinal == 1
                if (selected) {
                    entered.complete(Unit)
                    release.await()
                }
                raw.close()
                if (selected) {
                    returned.set(true)
                    if (variant == Variant.INCOMPLETE) throw acknowledgementFailure
                }
            }
        }
    }

    /** The published platform uses a private factory constructor. Only the test wires its exact
     * original strict LAN factory through a public transport decorator, as in the SDK SPI tests. */
    fun platform(identityStore: JvmSecureIdentityStore): RpcPlatform {
        val platformConstructor = RpcPlatform::class.java.getConstructor(Function1::class.java)
        return platformConstructor.newInstance({ settings: Any ->
            val type = settings.javaClass
            val lan = type.getMethod("getLan").invoke(settings) as OrganizationLan
            val role = type.getMethod("getRole").invoke(settings) as LanRole
            val factory = Class.forName("dev.p2pkit.transport.lan.JvmOrganizationLanFactory")
                .getDeclaredConstructor(OrganizationLan::class.java, LanRole::class.java)
                .apply { isAccessible = true }.newInstance(lan, role) as TransportFactory
            P2pKit.create {
                type.getMethod("configure", P2pKitBuilder::class.java).invoke(settings, this)
                jvmSecureIdentityStore(identityStore)
                transports {
                    register(object : TransportFactory {
                        override val descriptor = factory.descriptor
                        override fun build(context: TransportContext): TransportPair {
                            val pair = factory.build(context)
                            val actual = checkNotNull(pair.data)
                            val endpoint = actual as HasLocalTcpEndpoint
                            val wrapped = object : DataTransport by actual, HasLocalTcpEndpoint {
                                override val tcpPort = endpoint.tcpPort
                                override fun incomingConnections(): Flow<RawConnection> =
                                    actual.incomingConnections().map(::incoming)
                            }
                            return pair.copy(data = wrapped)
                        }
                    })
                }
                networkProvisioning { jvm() }
            }
        }) as RpcPlatform
    }

    companion object {
        const val PROPERTY = "ukkera.lan.sdkRetirementFaultSupporting"
        fun selected(): Variant? = System.getProperty(PROPERTY)?.takeIf(String::isNotEmpty)?.let(Variant::valueOf)

        fun verifyIncomplete(exchange: LanFixtureExchange) {
            for (marker in listOf("physical.master.original", "physical.cancel.original-read",
                "physical.retire.no-read-data", "physical.retire.waiter-cancelled", "physical.retire.exact-incomplete",
                "physical.client2.after-repeated-retirement", "physical.other.exact-closed",
                "physical.master.verified", "master.close-unconfirmed", "client1.closed", "client2.closed")) {
                check(exchange.read(marker) != null) { "Missing SDK failed-retirement marker $marker" }
            }
            check(exchange.read("master.closed") == null && exchange.read("physical.client1.successor") == null)
            exchange.putText("physical.verified", "exact-original-close-failure-retained-and-independent-peer-closed")
        }
    }
}

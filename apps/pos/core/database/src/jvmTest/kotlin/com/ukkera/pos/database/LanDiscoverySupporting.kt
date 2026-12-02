package com.ukkera.pos.database

import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalMasterSdkOriginal
import com.ukkera.pos.security.sha256
import dev.p2pkit.core.AppId
import dev.p2pkit.core.FeatureState
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcHost
import dev.p2pkit.rpc.RpcHostState
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.RpcTrustPurpose
import dev.p2pkit.rpc.RpcTrustStore
import dev.p2pkit.rpc.jvm
import dev.p2pkit.transport.lan.OrganizationLan
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Supporting LAN-S03/S09 observations using actual SDK advertisements and paired POS Clients. */
internal object LanDiscoverySupporting {
    const val PROPERTY = "ukkera.lan.discoverySupporting"
    const val RELOCATION_PROPERTY = "ukkera.lan.masterRelocationSupporting"
    const val INITIAL_MASTER_ADDRESS = "10.203.17.1"
    const val RELOCATED_MASTER_ADDRESS = "10.203.17.4"

    enum class Variant(val mappingVersion: String) {
        DISCOVERY("lan-discovery-supporting-v1.0.1"),
        NUMERIC("lan-numeric-fallback-supporting-v1.0.1"),
    }

    fun variant(): Variant? = System.getProperty(PROPERTY)?.takeIf(String::isNotEmpty)?.let(Variant::valueOf)

    fun relocating(): Boolean = java.lang.Boolean.getBoolean(RELOCATION_PROPERTY)

    fun requireRelocationMapping(args: Array<String>) {
        require(args.size == 1)
        val mapping = Path.of(args.single()).toRealPath()
        require(Files.size(mapping) in 1..65_536)
        val repo = mapping.parent.parent.parent
        val frozen = Json.parseToJsonElement(Files.readString(mapping)).jsonObject
        check(frozen.getValue("status").jsonPrimitive.content == "FROZEN_BEFORE_FIRST_EXECUTION")
        check(frozen.getValue("mapping_version").jsonPrimitive.content == "lan-master-relocation-supporting-v1.0.0")
        val inputs = frozen.getValue("independent_design_inputs").jsonObject
        check(inputs.keys == setOf("qa/pos/designs/lan-master-client-v1/cases.json",
            "qa/pos/designs/lan-master-client-v1/fixtures.json", "qa/pos/designs/lan-master-client-v1/freeze.json"))
        for ((file, digest) in inputs) {
            check(sha256(Files.readAllBytes(repo.resolve(file))).value == digest.jsonPrimitive.content)
        }
    }

    private suspend fun createOtherHost(root: Path, lifetime: CoroutineScope, lan: OrganizationLan,
        original: LocalMasterSdkOriginal, clients: Set<PeerFingerprint>): RpcHost =
        RpcHost.create(RpcPlatform.jvm(LanPersistentIdentityStore(root)), lifetime) {
            appId = original.appId
            deviceName = original.exactDeviceName
            this.lan = lan
            advertise = true
            allowNearbyPairing = false
            // A distinct synthetic host with no POS procedures. Pin rejection must not
            // depend on this host refusing the already generated test Client identities.
            trustStore = object : RpcTrustStore {
                override suspend fun load(appId: AppId, purpose: RpcTrustPurpose): Set<PeerFingerprint> {
                    check(appId == original.appId && purpose == RpcTrustPurpose.HostClients)
                    return clients
                }

                override suspend fun replace(appId: AppId, purpose: RpcTrustPurpose, fingerprints: Set<PeerFingerprint>) {
                    check(fingerprints == load(appId, purpose))
                }
            }
        }

    /** This SDK-only Host has its own process, network namespace and signing identity. */
    @JvmStatic fun main(arguments: Array<String>): Unit = runBlocking {
        val relocating = relocating()
        require((variant() != null) != relocating)
        require(arguments.size == 6 && arguments[0] == "other-host")
        val root = Path.of(arguments[1])
        val interfaceName = arguments[2]
        val address = arguments[3]
        val exchange = LanFixtureExchange(root.resolve("exchange"), arguments[5].toLong())
        exchange.putText("other-host.boot", ProcessHandle.current().pid().toString())
        withTimeout(arguments[4].toLong()) {
            exchange.await("network.ready")
            val prefix = if (relocating) "recovery." else ""
            val original = LocalMasterSdkOriginal.decode(exchange.await("${prefix}master.sdk"))
            val clients = listOf("client1", "client2").map { role ->
                LocalDevicePairingSdkIdentityV2.decode(exchange.await("$prefix$role.sdk"))
            }
            check(clients.all { it.appId == original.appId && it.fingerprint != original.fingerprint })
            val fingerprints = clients.map { it.fingerprint }.toSet()
            check(fingerprints.size == clients.size)
            val lan = if (relocating) {
                check(address == INITIAL_MASTER_ADDRESS)
                OrganizationLan(listOf("10.203.17.0/24"), interfaceName, address,
                    exchange.awaitText("master.initial.port").toInt())
            } else OrganizationLan(listOf("10.203.16.0/24"), interfaceName, address)
            val host = createOtherHost(root.resolve("other-host"), this, lan, original, fingerprints)
            try {
                val identity = host.localIdentity
                check(identity.peerId != original.peerId && identity.fingerprint != original.fingerprint)
                check(identity.deviceName == original.exactDeviceName)
                host.start()
                check(host.state.value == RpcHostState.Running && host.advertisingState.value == FeatureState.Active)
                val actual = host.endpoint()
                check(actual.address == address && (!relocating || actual.port == lan.listenPort))
                exchange.putText("other-host.fingerprint", identity.fingerprint.value)
                exchange.putText("other-host.address", actual.address)
                exchange.putText("other-host.port", actual.port.toString())
                exchange.await("other-host.release")
            } finally {
                withContext(NonCancellable) {
                    host.close()
                    check(host.state.value == RpcHostState.Closed)
                }
            }
        }
        exchange.putText("other-host.closed", "confirmed-sdk-role-close")
    }

    suspend fun connect(variant: Variant, role: String, client: LocalOriginalRpcClientOwner,
        original: LocalMasterSdkOriginal, endpoint: RpcEndpoint, exchange: LanFixtureExchange) {
        val fingerprint = exchange.awaitText("other-host.fingerprint")
        client.startDiscovery()
        val candidates = withTimeout(30_000L) {
            client.discoveredMasters.first { entries ->
                entries.any { it.fingerprint == fingerprint } &&
                    (variant == Variant.NUMERIC || entries.any { it.matchesOriginalMaster })
            }
        }
        val other = candidates.single { it.fingerprint == fingerprint }
        check(other.displayName == original.exactDeviceName && !other.matchesOriginalMaster)
        refuseSelection("Discovered Master differs from the paired original") {
            client.connectDiscovered(other.candidateId)
        }
        check(!client.transportConnectedNow())
        refuseSelection("Selected original Client is not connected") { client.authenticationService() }
        exchange.putText("$role.discovery-other-refused", "same-label-other-key-no-connection-or-authentication-service")

        when (variant) {
            Variant.DISCOVERY -> {
                val candidate = candidates.single { it.matchesOriginalMaster }
                check(candidate.fingerprint == original.fingerprint.value && candidate.displayName == original.exactDeviceName)
                val selected = if (role == "client2") {
                    client.recoverTransport()
                    check(client.discoveredMasters.value.isEmpty() && !client.transportConnectedNow())
                    refuseSelection("Discovered Master is no longer current") { client.connectDiscovered(candidate.candidateId) }
                    client.startDiscovery()
                    val replacement = withTimeout(30_000L) {
                        client.discoveredMasters.first { entries -> entries.any { it.matchesOriginalMaster } }
                            .single { it.matchesOriginalMaster }
                    }
                    check(replacement.fingerprint == candidate.fingerprint && replacement.candidateId != candidate.candidateId)
                    exchange.putText("$role.discovery-stale-refused", "confirmed-old-role-close-fresh-candidate-required")
                    replacement
                } else candidate
                client.connectDiscovered(selected.candidateId)
                exchange.putText("$role.discovery-connected", "actual-selected-original-opaque-candidate")
            }
            Variant.NUMERIC -> {
                check(candidates.none { it.matchesOriginalMaster })
                val wrongPort = exchange.awaitText("other-host.port").toInt()
                val wrongAddress = exchange.awaitText("other-host.address")
                check(wrongAddress != endpoint.address && wrongPort in 1..65535)
                refuseWrongHost(client, RpcEndpoint(wrongAddress, wrongPort))
                exchange.putText("$role.numeric-wrong-host-refused", "sdk-authentication")
                client.connect(endpoint)
                exchange.putText("$role.numeric-connected", "unadvertised-original-explicit-endpoint-after-confirmed-close")
            }
        }
        check(client.transportConnectedNow())
    }

    suspend fun refuseWrongHost(client: LocalOriginalRpcClientOwner, endpoint: RpcEndpoint) {
        try {
            client.connect(endpoint)
            error("Original pin unexpectedly accepted the other Host")
        } catch (failure: RpcFailure) {
            check(failure.kind == RpcFailureKind.Authentication) { "Unexpected wrong endpoint refusal: $failure" }
        }
        check(!client.transportConnectedNow())
        client.recoverTransport()
        check(client.discoveredMasters.value.isEmpty() && !client.transportConnectedNow())
    }

    private suspend fun refuseSelection(message: String, select: suspend () -> Unit) {
        try { select() }
        catch (failure: IllegalStateException) {
            check(failure.message == message) { "Unexpected selection refusal: ${failure.message}" }
            return
        }
        error("Unexpected successful selection")
    }
}

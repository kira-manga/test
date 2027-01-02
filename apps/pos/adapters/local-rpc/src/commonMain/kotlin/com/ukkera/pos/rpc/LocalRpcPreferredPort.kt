package com.ukkera.pos.rpc

import com.ukkera.pos.security.BranchScope
import dev.p2pkit.transport.lan.OrganizationLan

public const val PREFERRED_MASTER_LAN_PORT_MIN: Int = 49_152
public const val PREFERRED_MASTER_LAN_PORT_MAX: Int = 59_999

/**
 * Derives a deterministic preferred TCP listen port in `49152..59999` from a branch's [BranchScope].
 *
 * When a Master starts with `listenPort = 0`, it tries this stable port first so paired LAN clients
 * can reconnect immediately to their cached `address:port` after a Master restart, falling back to
 * ephemeral port `0` if the preferred port is already occupied.
 */
public fun derivePreferredMasterLanPort(scope: BranchScope): Int {
    val key = "${scope.organizationId.value}|${scope.companyId.value}|${scope.branchId.value}"
    var hash = -3750763034362895579L // FNV-1a 64-bit offset basis (0xcbf29ce484222325)
    for (ch in key) {
        hash = (hash xor ch.code.toLong()) * 1099511628211L // FNV-1a 64-bit prime (0x100000001b3)
    }
    val span = (PREFERRED_MASTER_LAN_PORT_MAX - PREFERRED_MASTER_LAN_PORT_MIN + 1).toLong()
    val offset = ((hash ushr 1) % span).toInt()
    return PREFERRED_MASTER_LAN_PORT_MIN + offset
}

internal fun OrganizationLan.withPreferredPortOrOriginal(preferredListenPort: Int?): OrganizationLan {
    if (listenPort != 0) return this
    val port = preferredListenPort ?: return this
    if (port !in PREFERRED_MASTER_LAN_PORT_MIN..PREFERRED_MASTER_LAN_PORT_MAX) return this
    return OrganizationLan(allowedSubnets, interfaceName, localAddress, port)
}

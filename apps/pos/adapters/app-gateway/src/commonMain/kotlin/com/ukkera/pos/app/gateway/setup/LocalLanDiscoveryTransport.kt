package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalLanPairingBeaconV1
import kotlinx.coroutines.CoroutineScope

/** Active handle for either a Master LAN discovery beacon or a Client LAN discovery scanner. */
public interface LanDiscoveryHandle {
    public fun close()
}

/**
 * Starts a non-secret UDP LAN beacon broadcaster on the Master (UDP port 47471) that
 * advertises [beacon] every 1.5s and replies immediately to Client `UKKPROBE1` probes.
 */
internal expect fun startLanDiscoveryBroadcaster(
    beacon: LocalLanPairingBeaconV1,
    scope: CoroutineScope,
): LanDiscoveryHandle

/**
 * Starts a Client LAN discovery scanner (UDP port 47471) that sends `UKKPROBE1` probes and
 * invokes [onDiscovered] for every valid private-LAN Master [LocalLanPairingBeaconV1].
 */
internal expect fun startLanDiscoveryScanner(
    scope: CoroutineScope,
    onDiscovered: (LocalLanPairingBeaconV1) -> Unit,
): LanDiscoveryHandle

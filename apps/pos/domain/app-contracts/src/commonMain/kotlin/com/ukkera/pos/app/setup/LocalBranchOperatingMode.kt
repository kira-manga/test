package com.ukkera.pos.app.setup

/**
 * Explicit store operating mode persisted locally on the Master branch:
 * - [SOLO]: single-device mode; no LAN Host, no UDP/pairing courier, remote client sign-in and
 *   self-registration denied while local Master and cohost Owner operations continue normally.
 * - [TEAM]: multi-device mode; LAN Host, device pairing, and remote client workflows enabled.
 */
public enum class LocalBranchOperatingMode {
    SOLO,
    TEAM,
}

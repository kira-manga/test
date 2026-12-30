package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText

/** Live UI state for Direct Over-LAN Auto-Discovery & 6-Digit Confirmation Code pairing. */
public data class LocalLanPairingCourierView(
    public val active: Boolean = false,
    public val invite: LocalLanPairingInviteV1? = null,
    public val identityReceivedOnLan: Boolean = false,
    public val challengePublishedOnLan: Boolean = false,
    public val possessionReceivedOnLan: Boolean = false,
    public val approvedMasterPublishedOnLan: Boolean = false,
    public val statusMessage: LocalText? = null,
    public val statusCaution: Boolean = false,
    /** Bluetooth-style 6-digit numeric comparison code ("XXX XXX") shown on both Master and Client. */
    public val matchCode: String? = null,
    /** Human-friendly display name of the external Client requesting pairing. */
    public val incomingDeviceName: String? = null,
    /** Optional host:port string shown ONLY when the user expands the quiet manual router fallback. */
    public val manualHostPortHint: String? = null,
)

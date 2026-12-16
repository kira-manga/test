package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText

/** Live UI state for the optional Direct Over-LAN QR/Code pairing courier (pure transport convenience). */
public data class LocalLanPairingCourierView(
    public val active: Boolean = false,
    public val invite: LocalLanPairingInviteV1? = null,
    public val identityReceivedOnLan: Boolean = false,
    public val challengePublishedOnLan: Boolean = false,
    public val possessionReceivedOnLan: Boolean = false,
    public val approvedMasterPublishedOnLan: Boolean = false,
    public val statusMessage: LocalText? = null,
    public val statusCaution: Boolean = false,
)

package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText

/** Platform-accurate display label for OS-isolated key custody. Presentation only; never a security claim. */
internal expect fun localPlatformOsIsolatedCustodyLabel(): LocalText

package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1

/** Platform-accurate display label for OS-isolated key custody. Presentation only; never a security claim. */
internal expect fun localPlatformOsIsolatedCustodyLabel(): LocalText

@androidx.compose.runtime.Composable
internal expect fun supportedKeyProtection(): List<SelfOwnedKeyProtectionV1>

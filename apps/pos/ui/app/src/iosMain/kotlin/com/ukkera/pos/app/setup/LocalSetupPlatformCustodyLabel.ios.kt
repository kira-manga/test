package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posLocalText

internal actual fun localPlatformOsIsolatedCustodyLabel(): LocalText = posLocalText(Res.string.pos_setup_os_isolated_apple_keychain_software_en, Res.string.pos_setup_os_isolated_apple_keychain_software_ar)

@androidx.compose.runtime.Composable
internal actual fun supportedKeyProtection(): List<SelfOwnedKeyProtectionV1> = buildList {
    add(SelfOwnedKeyProtectionV1.OS_ISOLATED)
    if (platform.Foundation.NSProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"] == null) {
        add(SelfOwnedKeyProtectionV1.SECURE_HARDWARE)
    }
}

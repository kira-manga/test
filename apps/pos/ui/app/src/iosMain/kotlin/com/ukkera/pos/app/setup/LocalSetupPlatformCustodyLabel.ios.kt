package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1

internal actual fun localPlatformOsIsolatedCustodyLabel(): LocalText = LocalText(
    "OS-isolated Apple Keychain (software permitted)",
    "سلسلة مفاتيح Apple المعزولة بالنظام (يسمح بالتنفيذ البرمجي)",
)

@androidx.compose.runtime.Composable
internal actual fun supportedKeyProtection(): List<SelfOwnedKeyProtectionV1> = buildList {
    add(SelfOwnedKeyProtectionV1.OS_ISOLATED)
    if (platform.Foundation.NSProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"] == null) {
        add(SelfOwnedKeyProtectionV1.SECURE_HARDWARE)
    }
}

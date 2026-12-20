package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1

internal actual fun localPlatformOsIsolatedCustodyLabel(): LocalText {
    val osName = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        osName.contains("win") -> LocalText(
            "OS-isolated Windows CNG / DPAPI (software permitted)",
            "تخزين Windows CNG / DPAPI المعزول بالنظام (يسمح بالتنفيذ البرمجي)",
        )
        osName.contains("mac") || osName.contains("darwin") -> LocalText(
            "OS-isolated macOS Keychain (software permitted)",
            "سلسلة مفاتيح macOS المعزولة بالنظام (يسمح بالتنفيذ البرمجي)",
        )
        osName.contains("linux") -> LocalText(
            "OS-isolated Linux user vault (0700/0600, software permitted)",
            "خزنة مستخدم Linux المعزولة بالنظام (0700/0600، يسمح بالتنفيذ البرمجي)",
        )
        else -> LocalText(
            "OS-isolated Desktop keystore (software permitted)",
            "مخزن مفاتيح سطح المكتب المعزول بالنظام (يسمح بالتنفيذ البرمجي)",
        )
    }
}

@androidx.compose.runtime.Composable
internal actual fun supportedKeyProtection(): List<SelfOwnedKeyProtectionV1> =
    listOf(SelfOwnedKeyProtectionV1.OS_ISOLATED)

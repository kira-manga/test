package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posLocalText

internal actual fun localPlatformOsIsolatedCustodyLabel(): LocalText {
    val osName = System.getProperty("os.name").orEmpty().lowercase()
    return when {
        osName.contains("win") -> posLocalText(Res.string.pos_setup_os_isolated_windows_cng_dpapi_softwa_en, Res.string.pos_setup_os_isolated_windows_cng_dpapi_softwa_ar)
        osName.contains("mac") || osName.contains("darwin") -> posLocalText(Res.string.pos_setup_os_isolated_macos_keychain_software_en, Res.string.pos_setup_os_isolated_macos_keychain_software_ar)
        osName.contains("linux") -> posLocalText(Res.string.pos_setup_os_isolated_linux_user_vault_0700_06_en, Res.string.pos_setup_os_isolated_linux_user_vault_0700_06_ar)
        else -> posLocalText(Res.string.pos_setup_os_isolated_desktop_keystore_softwar_en, Res.string.pos_setup_os_isolated_desktop_keystore_softwar_ar)
    }
}

@androidx.compose.runtime.Composable
internal actual fun supportedKeyProtection(): List<SelfOwnedKeyProtectionV1> =
    listOf(SelfOwnedKeyProtectionV1.OS_ISOLATED)

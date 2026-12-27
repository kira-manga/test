package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posLocalText

internal actual fun localPlatformOsIsolatedCustodyLabel(): LocalText = posLocalText(Res.string.pos_setup_os_isolated_androidkeystore_software_en, Res.string.pos_setup_os_isolated_androidkeystore_software_ar)

@androidx.compose.runtime.Composable
internal actual fun supportedKeyProtection(): List<SelfOwnedKeyProtectionV1> {
    val manager = androidx.compose.ui.platform.LocalContext.current.packageManager
    val hasHardwareKeystore = android.os.Build.VERSION.SDK_INT < 31 ||
        manager.hasSystemFeature("android.hardware.hardware_keystore") ||
        manager.hasSystemFeature("android.hardware.strongbox_keystore")
    return buildList {
        add(SelfOwnedKeyProtectionV1.OS_ISOLATED)
        if (hasHardwareKeystore) add(SelfOwnedKeyProtectionV1.SECURE_HARDWARE)
        if (android.os.Build.VERSION.SDK_INT >= com.ukkera.pos.security.AndroidNativeKeyPolicy.MINIMUM_EXACT_STRONGBOX_API &&
            manager.hasSystemFeature("android.hardware.strongbox_keystore")
        ) {
            add(SelfOwnedKeyProtectionV1.STRONGBOX)
        }
    }
}

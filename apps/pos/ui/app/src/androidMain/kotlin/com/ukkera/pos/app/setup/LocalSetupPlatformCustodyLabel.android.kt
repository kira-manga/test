package com.ukkera.pos.app.setup

import com.ukkera.pos.app.LocalText

internal actual fun localPlatformOsIsolatedCustodyLabel(): LocalText = LocalText(
    "OS-isolated AndroidKeyStore (software permitted)",
    "AndroidKeyStore معزول بالنظام (يسمح بالتنفيذ البرمجي)",
)

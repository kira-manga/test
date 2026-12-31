package com.ukkera.pos.security

internal actual fun offlineInstallationPasswordHasher(
    pepper: DeviceProtectedPepper,
    parameters: PasswordHashParameters,
): LocalPasswordHasher? = JvmLocalPasswordHasher(pepper, parameters)

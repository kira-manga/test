package com.ukkera.pos.app

import java.nio.file.Path
import java.nio.file.Paths

/**
 * Resolves the OS-native per-user application data directory for desktop hosts:
 * - Windows: `%LOCALAPPDATA%\UkkeraPOS` (fallback: `%USERPROFILE%\AppData\Local\UkkeraPOS`)
 * - macOS: `~/Library/Application Support/UkkeraPOS`
 * - Linux / Unix: `$XDG_DATA_HOME/ukkera-pos` (fallback: `~/.local/share/ukkera-pos`)
 */
internal fun desktopUkkeraDataRoot(): Path {
    val osName = System.getProperty("os.name").orEmpty().lowercase()
    val home = System.getProperty("user.home").orEmpty()
    return when {
        osName.contains("win") -> {
            val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
            if (localAppData != null) Paths.get(localAppData, "UkkeraPOS")
            else Paths.get(home, "AppData", "Local", "UkkeraPOS")
        }
        osName.contains("mac") || osName.contains("darwin") -> {
            Paths.get(home, "Library", "Application Support", "UkkeraPOS")
        }
        else -> {
            val xdgDataHome = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
            if (xdgDataHome != null) Paths.get(xdgDataHome, "ukkera-pos")
            else Paths.get(home, ".local", "share", "ukkera-pos")
        }
    }
}

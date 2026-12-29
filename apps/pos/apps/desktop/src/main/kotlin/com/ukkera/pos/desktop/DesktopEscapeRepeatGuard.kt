package com.ukkera.pos.desktop

/**
 * One Escape press is one Back. The operating system repeats KeyDown while a key is held, and
 * without this a held Escape would leave several screens. [reset] covers a release that happened
 * while another window had focus, so the next press is never swallowed.
 */
internal class DesktopEscapeRepeatGuard {
    private var held = false

    /** Returns true when this event is only an auto-repeat and must be consumed. */
    fun consumes(escape: Boolean, down: Boolean): Boolean {
        if (!escape) return false
        val repeated = down && held
        held = down
        return repeated
    }

    fun reset() { held = false }
}

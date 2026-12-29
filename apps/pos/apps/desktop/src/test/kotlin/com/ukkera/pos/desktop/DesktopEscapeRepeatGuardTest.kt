package com.ukkera.pos.desktop

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopEscapeRepeatGuardTest {
    @Test fun heldEscapeIsOneBackAndTheNextPressStillWorks() {
        val guard = DesktopEscapeRepeatGuard()
        assertFalse(guard.consumes(escape = true, down = true))
        assertTrue(guard.consumes(escape = true, down = true))
        assertTrue(guard.consumes(escape = true, down = true))
        assertFalse(guard.consumes(escape = true, down = false))
        assertFalse(guard.consumes(escape = true, down = true))
    }

    @Test fun otherKeysPassAndLostReleaseIsRecovered() {
        val guard = DesktopEscapeRepeatGuard()
        assertFalse(guard.consumes(escape = false, down = true))
        assertFalse(guard.consumes(escape = false, down = true))
        assertFalse(guard.consumes(escape = true, down = true))
        guard.reset()
        assertFalse(guard.consumes(escape = true, down = true))
    }
}

package com.ukkera.pos.security

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowsKnownFolderParentOwnershipTest {
    @Test
    fun interactiveUserRequiresExactSelfOwnership() {
        val userSid = "S-1-5-21-3623811015-3361044348-30300820-1001"
        assertTrue(isPermittedWindowsKnownFolderParentOwner(userSid, userSid))
        assertFalse(isPermittedWindowsKnownFolderParentOwner(userSid, "S-1-5-18"))
        assertFalse(isPermittedWindowsKnownFolderParentOwner(userSid, "S-1-5-32-544"))
        assertFalse(isPermittedWindowsKnownFolderParentOwner(userSid, "S-1-5-19"))
        assertFalse(isPermittedWindowsKnownFolderParentOwner(userSid, "S-1-5-21-3623811015-3361044348-30300820-1002"))
    }

    @Test
    fun builtInServiceAccountsAcceptSystemOrAdministratorsParentFolderOwnerOnly() {
        for (serviceSid in listOf("S-1-5-19", "S-1-5-20")) {
            assertTrue(isPermittedWindowsKnownFolderParentOwner(serviceSid, serviceSid))
            assertTrue(isPermittedWindowsKnownFolderParentOwner(serviceSid, "S-1-5-18"))
            assertTrue(isPermittedWindowsKnownFolderParentOwner(serviceSid, "S-1-5-32-544"))
            // Foreign accounts, Everyone, Users, and sibling service accounts remain strictly refused.
            assertFalse(isPermittedWindowsKnownFolderParentOwner(serviceSid, "S-1-1-0"))
            assertFalse(isPermittedWindowsKnownFolderParentOwner(serviceSid, "S-1-5-32-545"))
            assertFalse(isPermittedWindowsKnownFolderParentOwner(serviceSid, "S-1-5-21-1000-2000-3000-1001"))
        }
        assertFalse(isPermittedWindowsKnownFolderParentOwner("S-1-5-19", "S-1-5-20"))
        assertFalse(isPermittedWindowsKnownFolderParentOwner("S-1-5-20", "S-1-5-19"))
    }

    @Test
    fun blankSidsAreRefused() {
        assertFalse(isPermittedWindowsKnownFolderParentOwner("", "S-1-5-18"))
        assertFalse(isPermittedWindowsKnownFolderParentOwner("S-1-5-19", ""))
        assertFalse(isPermittedWindowsKnownFolderParentOwner(" ", " "))
    }
}

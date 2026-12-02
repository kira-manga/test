package com.ukkera.pos.database

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopClientTargetHandle
import com.ukkera.pos.security.DesktopClientTargetKey
import com.ukkera.pos.security.DesktopClientTargetPlatform
import com.ukkera.pos.security.DesktopDevicePairingTarget
import com.ukkera.pos.types.DomainId
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

/** Production desktop target and file locking with a controlled close failure in a software key. */
class DesktopTargetCloseFailureSupportingTest {
    @Test
    fun repeatedCloseRetainsFailedOriginalAndDoesNotBlockAnotherTarget() {
        val root = Files.createTempDirectory("desktop-target-close-failure-")
        System.err.println("Supporting original target files retained at $root")
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actual = LanLinuxClientTargetPlatform(LanProcessNativeSupport.privateDirectory(root.resolve("failed")))
        val fault = IOException("Synthetic pairing-key close outcome unknown")
        var failedKeyCloses = 0
        var replacementKeyOpens = 0
        val platform = object : DesktopClientTargetPlatform by actual {
            override fun createKey(preparationId: DomainId, keyId: DomainId): DesktopClientTargetKey {
                val key = actual.createKey(preparationId, keyId)
                return object : DesktopClientTargetKey by key {
                    override fun close() {
                        failedKeyCloses++
                        throw fault
                    }
                }
            }

            override fun openKey(preparationId: DomainId, keyId: DomainId, originalPoint: ByteArray): DesktopClientTargetKey {
                replacementKeyOpens++
                return actual.openKey(preparationId, keyId, originalPoint)
            }
        }
        val target = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")))
        target.descriptor()
        assertSame(fault, assertFailsWith<IOException> { target.closeNow() })
        assertSame(fault, assertFailsWith<IOException> { target.closeNow() })
        assertFails { target.original() }
        assertFails { DesktopDevicePairingTarget.openExisting(platform).use { it.descriptor() } }
        assertEquals(1, failedKeyCloses)
        assertEquals(0, replacementKeyOpens)

        val unrelated = LanLinuxClientTargetPlatform(LanProcessNativeSupport.privateDirectory(root.resolve("independent")))
        val second = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(unrelated, scope, setOf("POS_CLIENT")))
        val original = second.original()
        second.closeNow()
        second.closeNow()
        DesktopDevicePairingTarget.openExisting(unrelated).use { reopened ->
            assertEquals(original, reopened.original())
        }
    }
}

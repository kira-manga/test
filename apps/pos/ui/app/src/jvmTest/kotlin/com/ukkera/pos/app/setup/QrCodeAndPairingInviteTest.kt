package com.ukkera.pos.app.setup

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QrCodeAndPairingInviteTest {
    private val scope = BranchScope(
        DomainId("11000000-0000-4000-8000-000000000001"),
        DomainId("22000000-0000-4000-8000-000000000002"),
        DomainId("33000000-0000-4000-8000-000000000003"),
    )

    @Test
    fun qrCodeMatrixFollowsIsoStructureAndEncodesInviteUri() {
        val invite = LocalLanPairingInviteV1(
            scope = scope,
            hostAddress = "192.168.1.42",
            hostPort = 49152,
            pairingToken = "0123456789abcdef0123456789abcdef",
        )
        val uri = invite.toQrUri()
        val qr = QrCodeMatrixV1.encodeUtf8(uri)
        assertTrue(qr.version in 1..12)
        assertEquals(17 + 4 * qr.version, qr.size)
        // Top-left, top-right, bottom-left finder centers must be dark
        assertTrue(qr.isDark(3, 3))
        assertTrue(qr.isDark(qr.size - 4, 3))
        assertTrue(qr.isDark(3, qr.size - 4))
        // Mandatory dark module at (8, size - 8)
        assertTrue(qr.isDark(8, qr.size - 8))
        // Deterministic encoding
        val qr2 = QrCodeMatrixV1.encodeUtf8(uri)
        assertEquals(qr.size, qr2.size)
        for (y in 0 until qr.size) {
            for (x in 0 until qr.size) {
                assertEquals(qr.isDark(x, y), qr2.isDark(x, y))
            }
        }
        assertFailsWith<IllegalArgumentException> { QrCodeMatrixV1.encodeUtf8("") }
    }

    @Test
    fun pairingInviteRoundTripsUriAndCopyableCodeAndRejectsPublicIps() {
        val invite = LocalLanPairingInviteV1(
            scope = scope,
            hostAddress = "10.0.12.7",
            hostPort = 54321,
            pairingToken = "abcdef0123456789abcdef0123456789",
        )
        assertEquals("ABCD-EF01", invite.shortVerificationCode)

        val fromUri = assertNotNull(LocalLanPairingInviteV1.parse(invite.toQrUri()))
        assertEquals(invite, fromUri)

        val fromCode = assertNotNull(LocalLanPairingInviteV1.parse("  ${invite.toCopyableCode()}\n"))
        assertEquals(invite, fromCode)

        assertFalse(LocalLanPairingInviteV1.isAllowedLanInviteHost("8.8.8.8"))
        assertFalse(LocalLanPairingInviteV1.isAllowedLanInviteHost("1.1.1.1"))
        assertFalse(LocalLanPairingInviteV1.isAllowedLanInviteHost("172.32.0.1"))
        assertTrue(LocalLanPairingInviteV1.isAllowedLanInviteHost("172.16.5.9"))
        assertTrue(LocalLanPairingInviteV1.isAllowedLanInviteHost("127.0.0.1"))
        assertNull(LocalLanPairingInviteV1.parse("not-a-valid-invite"))
    }

    @Test
    fun desktopCustodyLabelNeverSaysAndroidKeyStore() {
        val label = localPlatformOsIsolatedCustodyLabel()
        assertFalse(label.english.contains("AndroidKeyStore", ignoreCase = true))
        assertFalse(label.arabic.contains("AndroidKeyStore", ignoreCase = true))
    }

    @Test
    fun exactEgpMajorUnitParsingConvertsWithoutFloatRounding() {
        assertEquals(500_000L, parseEgpMajorToMinor("5000"))
        assertEquals(25_050L, parseEgpMajorToMinor("250.50"))
        assertEquals(0L, parseEgpMajorToMinor("0"))
        assertFailsWith<IllegalArgumentException> { parseEgpMajorToMinor("-10") }
        assertFailsWith<Exception> { parseEgpMajorToMinor("12.345") }
    }
}

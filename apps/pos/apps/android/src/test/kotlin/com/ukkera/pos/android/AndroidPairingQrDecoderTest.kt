package com.ukkera.pos.android

import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.QrCodeMatrixV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.DomainId
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AndroidPairingQrDecoderTest {
    private fun sampleInvite(): LocalLanPairingInviteV1 = LocalLanPairingInviteV1(
        scope = BranchScope(
            organizationId = DomainId("11111111-1111-4111-8111-111111111111"),
            companyId = DomainId("22222222-2222-4222-8222-222222222222"),
            branchId = DomainId("33333333-3333-4333-8333-333333333333"),
        ),
        hostAddress = "192.168.1.42",
        hostPort = 48721,
        pairingToken = "0123456789abcdef0123456789abcdef",
    )

    private fun renderLuma(payload: String, scale: Int = 8, quietZone: Int = 4): Pair<ByteArray, Int> {
        val matrix = QrCodeMatrixV1.encodeUtf8(payload)
        val totalModules = matrix.size + quietZone * 2
        val imageSize = totalModules * scale
        val luma = ByteArray(imageSize * imageSize) { 0xFF.toByte() }
        for (row in 0 until matrix.size) {
            for (col in 0 until matrix.size) {
                if (matrix.isDark(col, row)) {
                    val startX = (col + quietZone) * scale
                    val startY = (row + quietZone) * scale
                    for (dy in 0 until scale) {
                        val rowOffset = (startY + dy) * imageSize + startX
                        for (dx in 0 until scale) {
                            luma[rowOffset + dx] = 0x00.toByte()
                        }
                    }
                }
            }
        }
        return luma to imageSize
    }

    private fun rotate90Cw(luma: ByteArray, size: Int): ByteArray {
        val out = ByteArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                out[x * size + (size - 1 - y)] = luma[y * size + x]
            }
        }
        return out
    }

    @Test
    fun masterGeneratedPairingQrDecodesBackToExactLanInviteIncludingRotations() {
        val invite = sampleInvite()
        val encodedUri = invite.toQrUri()
        val (luma0, size) = renderLuma(encodedUri)
        val luma90 = rotate90Cw(luma0, size)
        val luma180 = rotate90Cw(luma90, size)
        val luma270 = rotate90Cw(luma180, size)

        for ((angle, frame) in listOf(0 to luma0, 90 to luma90, 180 to luma180, 270 to luma270)) {
            val decoded = AndroidPairingQrDecoder.decodeLuma(frame, size, size)
            assertNotNull(decoded, "ZXing decoder must decode Master's QrCodeMatrixV1 output at $angle deg")
            assertEquals(encodedUri, decoded)
            assertEquals(invite, LocalLanPairingInviteV1.parse(decoded))
        }
        // Copyable code also round-trips cleanly.
        assertEquals(invite, LocalLanPairingInviteV1.parse(invite.toCopyableCode()))
    }

    @Test
    fun yPlaneExtractorHandlesRowPaddingPixelStrideAndShortBufferSafely() {
        val invite = sampleInvite()
        val encodedUri = invite.toQrUri()
        val (luma, size) = renderLuma(encodedUri)

        // Case 1: rowStride > width (e.g., 32 bytes padding per row)
        val paddedRowStride = size + 32
        val padded = ByteArray(paddedRowStride * size) { 0x7F.toByte() }
        for (y in 0 until size) {
            System.arraycopy(luma, y * size, padded, y * paddedRowStride, size)
        }
        assertEquals(
            encodedUri,
            AndroidPairingQrDecoder.decodeYPlane(ByteBuffer.wrap(padded), size, size, paddedRowStride, pixelStride = 1),
        )

        // Case 2: pixelStride = 2 with row padding
        val interleavedRowStride = size * 2 + 16
        val interleaved = ByteArray(interleavedRowStride * size) { 0x55.toByte() }
        for (y in 0 until size) {
            for (x in 0 until size) {
                interleaved[y * interleavedRowStride + x * 2] = luma[y * size + x]
            }
        }
        assertEquals(
            encodedUri,
            AndroidPairingQrDecoder.decodeYPlane(ByteBuffer.wrap(interleaved), size, size, interleavedRowStride, pixelStride = 2),
        )

        // Case 3: truncated buffer or invalid strides must return null without throwing
        assertNull(AndroidPairingQrDecoder.decodeYPlane(ByteBuffer.wrap(ByteArray(10)), size, size, size, pixelStride = 1))
        assertNull(AndroidPairingQrDecoder.decodeYPlane(ByteBuffer.wrap(luma), size, size, rowStride = 0, pixelStride = 1))
        assertNull(AndroidPairingQrDecoder.decodeYPlane(ByteBuffer.wrap(luma), size, size, rowStride = size, pixelStride = 0))
    }

    @Test
    fun blankFrameReturnsNullWithoutThrowing() {
        val blank = ByteArray(64 * 64) { 0xFF.toByte() }
        assertNull(AndroidPairingQrDecoder.decodeLuma(blank, 64, 64))
    }
}

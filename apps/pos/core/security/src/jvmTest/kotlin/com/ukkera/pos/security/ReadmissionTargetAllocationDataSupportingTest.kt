package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Self-authored, NOT independent; NDR-SAME-ORIGINAL-RESPONSE v1.0.0.
 * Synthetic DATA signatures only; these codec checks never establish native custody. */
class ReadmissionTargetAllocationDataSupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString(16).padStart(12, '0'))
    private fun digest(n: Int) = PayloadDigest(n.toString(16).repeat(64))
    private fun allocation(variant: TargetWireVariant) = TargetReadmissionResponseAllocation(1, id(1),
        SelfOwnedOctetsV1(ByteArray(32) { 12 }, 32), digest(1), digest(2), digest(3), digest(4), digest(5), digest(6),
        id(2), digest(7), id(3), id(4), digest(8), digest(9), if (variant == TargetWireVariant.ANDROID_V1)
            TargetBoot.Android(2) else TargetBoot.Desktop(2, "00000000-0000-4000-8000-000000000011"), 100)

    @Test fun allocationAndSignedReadyRoundTripBothPlatformProfiles() {
        for (variant in TargetWireVariant.entries) {
            val value = allocation(variant)
            val bytes = TargetWire.readmissionAllocation(value, variant)
            assertTrue(TargetWire.isReadmissionAllocation(bytes, variant))
            assertEquals(value, TargetWire.decodeReadmissionAllocation(bytes, variant))
            val priorReady = byteArrayOf(1, 2, 3)
            val message = TargetWire.readmissionAllocationReadyMessage(priorReady, bytes, variant)
            val fields = TargetWire.decodeReadmissionAllocationReadyMessage(SelfOwnedOctetsV1(message,
                DevicePairingTargetLimitsV1.ALLOCATION_READY_MAX - 1024), variant)
            assertContentEquals(priorReady, fields.ready.copyBytes())
            assertContentEquals(bytes, fields.allocation.copyBytes())
            val signed = TargetAllocationReady(SelfOwnedOctetsV1(message,
                DevicePairingTargetLimitsV1.ALLOCATION_READY_MAX - 1024), SelfOwnedOctetsV1(ByteArray(64) { 3 }, 64))
            assertEquals(signed, TargetWire.decodeReadmissionAllocationReady(TargetWire.readmissionAllocationReady(signed, variant), variant))
        }
    }

    @Test fun mixedOldUnknownAndTrailingProfilesAreRefused() {
        for (variant in TargetWireVariant.entries) {
            val other = TargetWireVariant.entries.single { it != variant }
            val bytes = TargetWire.readmissionAllocation(allocation(variant), variant)
            assertFailsWith<IllegalArgumentException> { TargetWire.decodeReadmissionAllocation(bytes, other) }
            assertFailsWith<IllegalArgumentException> { TargetWire.decodeAllocation(bytes, variant) }
            assertFailsWith<IllegalArgumentException> { TargetWire.decodeReadmissionAllocation(bytes + 0.toByte(), variant) }
            assertFailsWith<IllegalArgumentException> { TargetWire.isReadmissionAllocation(selfOwnedEncode("unknown-allocation/v1") {}, variant) }
            val message = TargetWire.readmissionAllocationReadyMessage(byteArrayOf(1), bytes, variant)
            val held = SelfOwnedOctetsV1(message, DevicePairingTargetLimitsV1.ALLOCATION_READY_MAX - 1024)
            assertFailsWith<IllegalArgumentException> { TargetWire.decodeAllocationReadyMessage(held, variant) }
            assertFailsWith<IllegalArgumentException> { TargetWire.decodeReadmissionAllocationReadyMessage(held, other) }
            val signed = TargetAllocationReady(held, SelfOwnedOctetsV1(ByteArray(64), 64))
            val ready = TargetWire.readmissionAllocationReady(signed, variant)
            assertFailsWith<IllegalArgumentException> { TargetWire.decodeAllocationReady(ready, variant) }
            assertFailsWith<IllegalArgumentException> { TargetWire.decodeReadmissionAllocationReady(ready, other) }
            assertFailsWith<IllegalArgumentException> { TargetWire.decodeReadmissionAllocationReady(ready + 0.toByte(), variant) }
        }
    }

    @Test fun boundsAndAliasedNewIdentitiesAreRefused() {
        val value = allocation(TargetWireVariant.ANDROID_V1)
        assertFailsWith<IllegalArgumentException> { value.copy(index = 0) }
        assertFailsWith<IllegalArgumentException> { value.copy(index = DevicePairingTargetLimitsV1.MAXIMUM_RESPONSE_CYCLES) }
        assertFailsWith<IllegalArgumentException> { value.copy(observedElapsed = -1) }
        assertFailsWith<IllegalArgumentException> { value.copy(nonce = SelfOwnedOctetsV1(ByteArray(31), 32)) }
        assertFailsWith<IllegalArgumentException> { value.copy(originalActionId = value.previousPairingActionId) }
        assertFailsWith<IllegalArgumentException> { value.copy(originalRequestId = value.responseId) }
    }
}

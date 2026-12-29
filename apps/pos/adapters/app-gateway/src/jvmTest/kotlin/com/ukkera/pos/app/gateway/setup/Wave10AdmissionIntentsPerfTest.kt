package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingApproval
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingDefinition
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingProfileV1
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingTargetDescriptor
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.NativeDevicePairingApprovedHeadV1
import com.ukkera.pos.security.NativeDevicePairingBodyV1
import com.ukkera.pos.security.NativeDevicePairingConsentV1
import com.ukkera.pos.security.NativeDevicePairingHeadV1
import com.ukkera.pos.security.NativeDevicePairingOriginV1
import com.ukkera.pos.security.NativeDevicePairingRecordV1
import com.ukkera.pos.security.NativeDevicePairingWireV1
import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedOctetsV1
import com.ukkera.pos.security.SelfOwnedTargetDescriptorV1
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

/**
 * Wave 10 Phase 2.6 performance & tamper-detection regressions for [LocalDeviceAdmissionIntents]:
 * verifies `original()`, `retainApproval()`, and `retainApplied()` perform O(1) targeted reads
 * of only `${actionId}.*.v1` even when 20 historical devices are present, while still calling
 * `storage.verify()` and rejecting tampered files, rogue filenames, or duplicate request IDs.
 */
class Wave10AdmissionIntentsPerfTest {
    private class CountingIntentStorage : LocalSetupIntentStorage {
        val entries = linkedMapOf<String, ByteArray>()
        val readNames = mutableListOf<String>()
        var verifyCalls: Int = 0
        var failVerify: Boolean = false

        fun resetCounts() {
            readNames.clear()
            verifyCalls = 0
        }

        override fun names(): List<String>? = entries.keys.toList().takeIf { it.isNotEmpty() }

        override fun read(name: String): ByteArray {
            readNames += name
            return requireNotNull(entries[name]).copyOf()
        }

        override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) {
            val existing = entries[name]
            if (existing != null) {
                check(allowExactExisting && existing.contentEquals(bytes))
                return
            }
            entries[name] = bytes.copyOf()
        }

        override fun verify() {
            verifyCalls++
            check(!failVerify && entries.isNotEmpty())
        }
    }

    private data class DeviceFixture(
        val action: LocalDevicePairingAction,
        val approval: LocalDevicePairingApproval,
    )

    private val scope = BranchScope(fixedId(1), fixedId(2), fixedId(3))
    private val installationId = fixedId(4)
    private val cohostDeviceId = fixedId(5)
    private val context = LocalDeviceAdmissionIntents.Context(installationId, scope, cohostDeviceId)
    private val dataOwner = Any()

    private val coordinates = SelfOwnedAllocationCoordinatesV1(
        allocationId = fixedId(10),
        scope = scope,
        installationId = installationId,
        assignmentId = fixedId(11),
        deviceId = cohostDeviceId,
        storageInstanceId = fixedId(12),
        storageKeyId = fixedId(13),
        pepperKeyId = fixedId(14),
        targetSigningKeyId = fixedId(15),
        firstActorId = fixedId(16),
    )
    private val observation = LocalAuthenticationObservation(fixedId(17), MonotonicMoment(fixedId(18), 0L))
    private val preparedHead = NativeDevicePairingHeadV1(
        "Synthetic Perf Company",
        "Synthetic Head",
        "head.perf",
        accountRevision = 0L,
        credentialRevision = 0L,
        retainedRevision = 0L,
        osBootCount = 0,
        observation = observation,
        deadlineElapsedMillis = 300_000L,
    )
    private val origin = NativeDevicePairingOriginV1(
        coordinates = coordinates,
        allocationDigest = slotDigest("allocation"),
        bindingDigest = slotDigest("binding"),
        installationRequestId = fixedId(19),
        installationDefinitionDigest = slotDigest("install-def"),
        installationReceiptDigest = slotDigest("install-receipt"),
        authorityEpoch = Revision(0),
        preparationParent = NativeHistoryRecordedHeadV2(
            1L, slotDigest("hist"), slotDigest("gen"), 0L, 0L,
            slotDigest("cmd"), slotDigest("role"), slotDigest("rec"),
        ),
        preparationAnchorDigest = slotDigest("anchor"),
        rootId = fixedId(20),
        rootKeyId = fixedId(21),
        rootDocumentDigest = slotDigest("root-doc"),
        foundingActionId = fixedId(22),
        headAuthorityId = fixedId(23),
        headEnrollmentId = fixedId(24),
        rootFingerprint = slotDigest("root-fp").value,
    )

    private fun deviceFixture(index: Int, requestIdOverride: DomainId? = null): DeviceFixture {
        val base = 1000 + index * 20
        val actionId = fixedId(base + 1)
        val requestId = requestIdOverride ?: fixedId(base + 2)
        val deviceId = fixedId(base + 3)
        val keyId = fixedId(base + 4)
        val acquisitionId = fixedId(base + 5)
        val preparationId = fixedId(base + 6)
        val consentId = fixedId(base + 7)
        val point = ByteArray(65) { pos -> if (pos == 0) 4.toByte() else ((index + pos) and 0x7f).toByte() }
        val target = try {
            LocalDevicePairingTargetDescriptor.capture(
                LocalDeviceAdmission(
                    scope, deviceId, Revision(0), true, keyId.value, sha256(point).value,
                    setOf("stock.read", "orders.write"),
                ),
                keyId,
                point,
            )
        } finally {
            point.fill(0)
        }
        val tag = buildString {
            for (shift in listOf(12, 8, 4, 0)) append('a' + ((index ushr shift) and 0xf))
        }
        val fpBody = tag + "a".repeat(48)
        val peerBody = tag + "b".repeat(47) + "a"
        val appBody = tag + "c".repeat(47) + "a"
        val sdk = LocalDevicePairingSdkIdentityV2.capture(
            acquisitionId,
            preparationId,
            target,
            SelfOwnedTargetDescriptorV1(
                "synthetic.pos.perf.device$index",
                12_000 + index,
                slotDigest("apk-$index").value,
                slotDigest("android-$index").value,
            ),
            AppId("pos.perf.local"),
            PeerId("p2id2-$peerBody"),
            PeerFingerprint("p2f1-$fpBody"),
            "p2pkit:v2:p2a1-$appBody:p2f1-$fpBody",
        )
        val retained = listOf(
            LocalDeviceAdmission(
                scope, cohostDeviceId, Revision(0), true,
                coordinates.targetSigningKeyId.value, slotDigest("master-key").value, emptySet(),
            ),
        )
        val serviceData = "perf-service-data-$index".encodeToByteArray()
        val requested = try {
            LocalDevicePairingDefinition.captureSdkBound(requestId, target, serviceData, retained, sdk)
        } finally {
            serviceData.fill(0)
        }
        val body = NativeDevicePairingBodyV1(
            actionId,
            origin,
            SelfOwnedOctetsV1(requested.copyWireBytes(), LocalDevicePairingProfileV1.MAXIMUM_DEFINITION_BYTES),
            preparedHead,
            SelfOwnedOctetsV1(ByteArray(32) { (index + 1).toByte() }, 32),
        )
        val challenge = LocalDevicePairingChallenge.fromNative(body)
        val sig = ByteArray(64) { ((index % 200) + 1).toByte() }
        val possession = try { LocalDevicePairingPossession.capture(challenge, sig) } finally { sig.fill(0) }
        val proved = NativeDevicePairingRecordV1(
            body,
            LocalDevicePairingPhase.TARGET_PROVED,
            SelfOwnedOctetsV1(possession.copyWireBytes(), LocalDevicePairingProfileV1.MAXIMUM_POSSESSION_BYTES),
        )
        val actionMsg = NativeDevicePairingWireV1.actionMessage(proved)
        val consentDigest = try { sha256(actionMsg) } finally { actionMsg.fill(0) }
        val approved = NativeDevicePairingRecordV1(
            body,
            LocalDevicePairingPhase.APPROVED,
            proved.possession,
            NativeDevicePairingConsentV1(consentId, consentDigest, observation, 0L, 0L, 0L, 0, 300_000L),
            NativeDevicePairingApprovedHeadV1(0L, 0L, 0L, 0, 300_000L),
            SelfOwnedOctetsV1(ByteArray(64) { ((index % 200) + 2).toByte() }, 64),
        )
        return DeviceFixture(
            action = LocalDevicePairingAction(dataOwner, proved),
            approval = LocalDevicePairingApproval(approved),
        )
    }

    @Test
    fun singleActionOperationsReadOnlyTargetFilesWith20HistoricalDevicesAndRejectTampering() {
        val storage = CountingIntentStorage()
        val intents = LocalDeviceAdmissionIntents(storage)

        // Seed 20 completed historical devices (100 files on disk).
        val historical = (1..20).map { idx ->
            val fixture = deviceFixture(idx)
            val retained = intents.retainOriginal(context, fixture.action)
            intents.markHeadAttempt(retained.identity)
            intents.retainApproval(retained.identity, fixture.approval)
            intents.markAdmissionAttempt(retained.identity)
            intents.retainApplied(retained.identity, retained.identity.requestId)
        }
        assertEquals(100, storage.entries.size)

        // Device #21: verify original(), retainApproval(), and retainApplied() stay O(1).
        val fixture21 = deviceFixture(21)
        val retained21 = intents.retainOriginal(context, fixture21.action)
        val id21 = retained21.identity
        val prefix21 = "${id21.actionId.value}."
        intents.markHeadAttempt(id21)

        // 1. original(id21) must read ONLY device 21's files (2 files: intent + head), never the 100 historical files.
        storage.resetCounts()
        val observed = intents.original(id21)
        assertTrue(observed.headAttempted)
        assertEquals(2, storage.readNames.size, "Expected O(1) read of only intent+head, got: ${storage.readNames}")
        assertTrue(storage.readNames.all { it.startsWith(prefix21) })
        assertEquals(1, storage.verifyCalls)

        // 2. retainApproval(id21, approval21) must read ONLY device 21's files before & after write.
        storage.resetCounts()
        val approved = intents.retainApproval(id21, fixture21.approval)
        assertEquals(fixture21.approval.authorityDigest.value, approved.authorityDigest)
        assertTrue(storage.readNames.size <= 6, "Expected O(1) reads during retainApproval, got ${storage.readNames.size}")
        assertTrue(storage.readNames.all { it.startsWith(prefix21) })
        assertTrue(storage.verifyCalls >= 2)

        // 3. markAdmissionAttempt + retainApplied(id21) must read ONLY device 21's files during retainApplied.
        intents.markAdmissionAttempt(id21)
        storage.resetCounts()
        val applied = intents.retainApplied(id21, id21.requestId)
        assertEquals(LocalDeviceAdmissionIntents.Terminal.APPLIED, applied.terminal)
        assertTrue(storage.readNames.size <= 10, "Expected O(1) reads during retainApplied, got ${storage.readNames.size}")
        assertTrue(storage.readNames.all { it.startsWith(prefix21) })
        assertTrue(storage.verifyCalls >= 2)

        // 4. Tampering with a target action file is rejected on the O(1) path.
        val approvalFile = "${id21.actionId.value}.approval.v1"
        val goodApprovalBytes = checkNotNull(storage.entries[approvalFile]).copyOf()
        storage.entries[approvalFile] = goodApprovalBytes.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
        assertFails { intents.original(id21) }
        storage.entries[approvalFile] = goodApprovalBytes

        // 5. Stray/invalid filenames in the directory are still rejected on the O(1) path.
        storage.entries["rogue.tmp"] = byteArrayOf(1, 2, 3)
        assertFails { intents.original(id21) }
        storage.entries.remove("rogue.tmp")

        // 6. storage.verify() failures are still enforced on the O(1) path.
        storage.failVerify = true
        assertFails { intents.original(id21) }
        storage.failVerify = false

        // 7. Duplicate requestId with a new actionId is still rejected before any file is written.
        val duplicateRequest = deviceFixture(22, requestIdOverride = historical.first().identity.requestId)
        val countBefore = storage.entries.size
        assertFails { intents.retainOriginal(context, duplicateRequest.action) }
        assertEquals(countBefore, storage.entries.size)
    }

    private companion object {
        fun fixedId(value: Int): DomainId = DomainId(
            "30000000-0000-4000-8000-" + value.toString(16).padStart(12, '0'),
        )

        fun slotDigest(label: String): PayloadDigest = sha256("wave10-intents-perf:$label".encodeToByteArray())
    }
}

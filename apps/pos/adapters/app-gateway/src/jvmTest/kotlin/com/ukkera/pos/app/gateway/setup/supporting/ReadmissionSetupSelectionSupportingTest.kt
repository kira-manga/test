package com.ukkera.pos.app.gateway.setup.supporting

import com.ukkera.pos.app.gateway.setup.*
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcWire
import com.ukkera.pos.app.gateway.setup.ipc.IpcReadmissionSelection
import com.ukkera.pos.app.gateway.setup.ipc.IpcView
import com.ukkera.pos.app.setup.*
import com.ukkera.pos.security.*
import com.ukkera.pos.security.independent.masterboundpairing.MasterBoundPairingDataFixture as Data
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.test.*

/** Self-authored, NOT independent; RUI01/RUI06 v1.0.0 supporting DATA/controlled storage.
 * No native custody, protected census, signature, admission, transport or employee grant. */
class ReadmissionSetupSelectionSupportingTest {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString(16).padStart(12, '0'))
    private val sdk get() = Data.sdk()
    private val context get() = Data.master().allocation.coordinates.let {
        LocalDeviceAdmissionIntents.Context(it.installationId, it.scope, it.deviceId)
    }
    private fun selection(mode: LocalDeviceReadmissionModeV1) = LocalSetupDeviceReadmissionSelection(
        if (mode == LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL) sdk.target.admission.deviceId else id(0xf902), mode)
    private class Storage : LocalSetupIntentStorage {
        val entries = linkedMapOf<String, ByteArray>()
        override fun names(): List<String>? = entries.keys.toList().takeIf { it.isNotEmpty() }
        override fun read(name: String): ByteArray = checkNotNull(entries[name]).copyOf()
        override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) {
            val old = entries[name]
            require(old == null || allowExactExisting && old.contentEquals(bytes))
            entries[name] = bytes.copyOf()
        }
        override fun verify() { }
        fun replaceFields(name: String, transform: (MutableList<String>) -> Unit) {
            val fields = read(name).decodeToString().split('\n').dropLast(2).toMutableList()
            transform(fields)
            val body = fields.joinToString("\n", postfix = "\n").encodeToByteArray()
            entries[name] = body + "sha256:${com.ukkera.pos.security.sha256(body).value}\n".encodeToByteArray()
            body.fill(0)
        }
    }

    @Test fun explicitModeAndWithdrawnOriginalSurviveAcknowledgementAndReopenForBothChoices() {
        for (mode in LocalDeviceReadmissionModeV1.entries) {
            val storage = Storage(); val choice = selection(mode)
            val journal = LocalFreshDevicePairingIntents(Storage(), storage)
            val first = journal.beginMaster(context, id(0xf901), sdk, choice)
            assertEquals(choice, first.identity.readmission)
            assertFalse(first.preparationAttempted)
            assertNull(first.actionId)
            val before = storage.entries.mapValues { it.value.toList() }
            val reopened = LocalFreshDevicePairingIntents(Storage(), storage)
            assertEquals(first, reopened.master(context, id(0xf901)))
            assertEquals(before, storage.entries.mapValues { it.value.toList() })
            val pending = reopened.markMasterPreparation(context, id(0xf901))
            assertTrue(pending.preparationAttempted)
            assertNull(pending.actionId) // A UI marker is not a native action or an approval.
            assertEquals(choice, LocalFreshDevicePairingIntents(Storage(), storage).master(context, id(0xf901)).identity.readmission)
        }
    }

    @Test fun markersCannotSubstituteAnotherReadmissionModeOrWithdrawnDevice() {
        for (wrongDevice in listOf(false, true)) {
            val storage = Storage(); val journal = LocalFreshDevicePairingIntents(Storage(), storage)
            journal.beginMaster(context, id(0xf901), sdk, selection(LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL))
            journal.markMasterPreparation(context, id(0xf901))
            storage.replaceFields("${id(0xf901).value}.prepare.v1") { fields ->
                if (wrongDevice) fields[14] = id(0xf903).value else fields[13] = LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL.name
            }
            assertFails { LocalFreshDevicePairingIntents(Storage(), storage).masters(context) }
        }
    }

    @Test fun oldInitialIntentGrammarRemainsDistinctFromReadmission() {
        val storage = Storage(); val journal = LocalFreshDevicePairingIntents(Storage(), storage)
        val first = journal.beginMaster(context, id(0xf901), sdk)
        assertNull(first.identity.readmission)
        assertEquals(first, LocalFreshDevicePairingIntents(Storage(), storage).master(context, id(0xf901)))
        storage.replaceFields("${id(0xf901).value}.intent.v1") { fields ->
            fields += LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL.name
            fields += sdk.target.admission.deviceId.value
        }
        assertFails { LocalFreshDevicePairingIntents(Storage(), storage).masters(context) }
    }

    @Test fun contradictoryModeAndForeignMasterContextRefuseBeforeAnyIntentWrite() {
        for (choice in listOf(
            LocalSetupDeviceReadmissionSelection(id(0xf902), LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL),
            LocalSetupDeviceReadmissionSelection(sdk.target.admission.deviceId, LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL),
            LocalSetupDeviceReadmissionSelection(context.cohostDeviceId, LocalDeviceReadmissionModeV1.REPLACE_ORIGINAL))) {
            val storage = Storage()
            assertFails { LocalFreshDevicePairingIntents(Storage(), storage).beginMaster(context, id(0xf901), sdk, choice) }
            assertTrue(storage.entries.isEmpty())
        }
        val storage = Storage()
        val foreign = context.copy(scope = BranchScope(id(0xfa01), id(0xfa02), id(0xfa03)))
        assertFails { LocalFreshDevicePairingIntents(Storage(), storage).beginMaster(foreign, id(0xf901), sdk,
            selection(LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL)) }
        assertTrue(storage.entries.isEmpty())
    }

    @Test fun explicitRequestDataRemainsSeparateFromOrdinaryInitialEligibility() {
        val old = sdk.target.admission
        val withdrawn = LocalDeviceAdmission(old.scope, old.deviceId, Revision(1), false,
            old.publicKeyIdentifier, old.publicFingerprint, old.capabilities)
        val origin = LocalDeviceReadmissionOriginV1.capture(id(0xfb01), id(0xfb02), PayloadDigest("1".repeat(64)),
            old, sdk, Data.master())
        val input = LocalDeviceReadmissionDefinitionV1.capture(id(0xfb03), LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL,
            origin, withdrawn, sdk, listOf(Data.retainedAdmission(), withdrawn))
        assertTrue(isExplicitSetupReadmissionDefinition(LocalDevicePairingDefinition.captureReadmission(input)))
        assertFalse(isExplicitSetupReadmissionDefinition(Data.definition()))
        assertEquals(Revision(2), input.admission.revision)
        assertEquals(Revision(0), input.target.admission.revision)
    }

    @Test fun desktopProjectionRoundTripsExplicitSelectionWithoutAuthorityOrNativeObjects() {
        for (mode in LocalDeviceReadmissionModeV1.entries) {
            val choice = selection(mode)
            val original = LocalSetupFreshDeviceMasterOriginal(context, id(0xf901), choice)
            val view = LocalSetupView(phase = LocalSetupPhase.FRESH_DEVICE_PAIRING,
                freshDevicePairing = original.projection(LocalSetupFreshDevicePairingStage.MASTER_IDENTITY_IMPORT))
            val encoded = DesktopSetupIpcWire.json.encodeToString(IpcView.serializer(), IpcView.of(view))
            val restored = DesktopSetupIpcWire.json.decodeFromString(IpcView.serializer(), encoded).value()
            assertEquals(choice, restored.freshDevicePairing?.readmission)
            assertNull(restored.freshDevicePairing?.challenge)
            assertFalse(restored.freshDevicePairing?.preparationAttempted ?: true)
            assertFalse(restored.localClientConnected)
        }
        assertFails { IpcReadmissionSelection(id(0xf902).value, "UNKNOWN_READMISSION").value() }
    }
}

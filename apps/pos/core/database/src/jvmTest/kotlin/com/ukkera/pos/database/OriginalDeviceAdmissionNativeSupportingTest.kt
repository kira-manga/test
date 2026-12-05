package com.ukkera.pos.database

import androidx.sqlite.SQLITE_DATA_BLOB
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.security.*
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.store.UnavailableRetailJournalParticipantsSource
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.types.Revision
import java.util.HexFormat
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

/** Self-authored, NOT independent. IAD v1.0.2; genuine initial native/SDK
 * admission, protected Room and cold history using the existing SOFTWARE fixture.
 * Frozen inputs: qa/pos/original-admission-native-supporting-v1.0.2.json.
 * No whole ODA case, hardware key, installed UI or TCP reply-loss qualification. */
class OriginalDeviceAdmissionNativeSupportingTest {
    @Test fun initialAdmissionOriginalRetryAndColdDoNotCreateEmployeeOrDuplicateEffects() = runBlocking {
        withTimeout(300_000L) {
            val f = DeviceReadmissionNativeEffectsSupportingTest.Fixture("initial-original-recovery")
            try {
                f.install()
                val target = f.target("initial-target")
                val sdk = target.acquireSdkIdentity(f.masterSdk.appId, "Synthetic initial admission")
                val approval = f.initial(target, sdk)
                assertNull(approval.requested.readmission)
                val before = f.data()
                assertEquals(1, before.admissions.size)
                val rowsBefore = rows(f)
                assertEquals(1, rowsBefore.getValue("protected_local_account").size)

                // Deliberately discard a SETTLED service reply; not a transport-loss claim.
                f.original().admitOriginalDevice(approval)
                assertEquals(approval.requested.request.requestId,
                    assertIs<LocalProvisioningStatus.Applied>(f.original()
                        .lookupOriginalDeviceAdmission(approval.originalActionId)).eventId)
                val after = f.data()
                assertEquals(2, after.admissions.size)
                val admitted = after.admissions.single { it.deviceId == sdk.target.admission.deviceId }
                assertEquals(Revision(0), admitted.revision)
                assertContentEquals(LocalDeviceAdmissionPlaintextCodecV1.encode(sdk.target.admission),
                    LocalDeviceAdmissionPlaintextCodecV1.encode(admitted))
                assertContentEquals(LocalDeviceAdmissionPlaintextCodecV1.encode(before.admissions.single()),
                    LocalDeviceAdmissionPlaintextCodecV1.encode(after.admissions.single { it.deviceId != admitted.deviceId }))
                val rowsAfter = rows(f)
                assertEquals(rowsBefore.keys, rowsAfter.keys)
                val expectedInserts = mapOf("protected_device_admission" to 1,
                    "protected_login_throttle" to 1, "protected_local_auth_event" to 1)
                for ((table, old) in rowsBefore) {
                    val actual = rowsAfter.getValue(table)
                    if (table in expectedInserts) {
                        assertEquals(old.size + expectedInserts.getValue(table), actual.size, table)
                        assertTrue(actual.containsAll(old), "Existing protected rows changed: $table")
                    } else assertEquals(old, actual, "Admission changed unrelated protected/business table: $table")
                }
                repeat(3) { f.apply(approval) }
                assertEquals(after.originalRecordDigest, f.data().originalRecordDigest)
                assertEquals(rowsAfter, rows(f))
                f.importApproval(target, approval)
                f.cold(listOf(approval), after)
                assertEquals(rowsAfter, rows(f))
                println("IAD01 initial admission/exact lookup/three retries/no grants/cold PASS; originals retained at ${f.root}")
            } finally { f.close() }
        }
    }

    @Test fun foreignMasterCannotConsumeApprovedOriginalOrChangeItsOwnState() = runBlocking {
        withTimeout(300_000L) {
            val first = DeviceReadmissionNativeEffectsSupportingTest.Fixture("initial-original-owner")
            val second = DeviceReadmissionNativeEffectsSupportingTest.Fixture("initial-foreign-master")
            try {
                first.install()
                val target = first.target("initial-target")
                val sdk = target.acquireSdkIdentity(first.masterSdk.appId, "Synthetic original owner")
                val approval = first.initial(target, sdk)
                assertNull(approval.requested.readmission)
                first.close() // Actual single live provisioner lease; preserve its pending approval.
                second.install()
                assertNotEquals(approval.requested.request.scope, second.master.coordinates.scope)
                val nativeBefore = second.data()
                val before = rows(second)
                assertEquals(LocalCredentialAdministrationResult.Denied, second.original().admitOriginalDevice(approval))
                assertEquals(nativeBefore.originalRecordDigest, second.data().originalRecordDigest)
                assertEquals(before, rows(second))
                second.close()
                withExisting(first) { service ->
                    val original = service.originalLocalClient()
                    val retained = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                        original.recoverDevicePairingApproval(approval.originalActionId)).value
                    assertEquals(approval.authorityDigest, retained.authorityDigest)
                    assertEquals(approval.requested.definitionDigest, retained.requested.definitionDigest)
                    assertContentEquals(approval.copyAuthorityCertificate(), retained.copyAuthorityCertificate())
                    val census = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                        service.readDeviceAdmissionDataForReadmission(original)).value
                    assertEquals(1, census.admissions.size)
                    val originalRows = rows(first)
                    val refused = original.admitOriginalDevice(approval)
                    assertTrue(refused == LocalCredentialAdministrationResult.Denied ||
                        refused == LocalCredentialAdministrationResult.Unavailable)
                    assertEquals(originalRows, rows(first))
                    assertEquals(census.originalRecordDigest, assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
                        service.readDeviceAdmissionDataForReadmission(original)).value.originalRecordDigest)
                }
                println("IAD02 foreign refusal/cold obsolete-approval refusal/original DATA preserved PASS; originals retained at ${first.root} and ${second.root}")
            } finally { try { second.close() } finally { first.close() } }
        }
    }

    @Test fun newInitialAdmissionAfterOtherDeviceWithdrawalPreservesBothOriginalsThroughCold() = runBlocking {
        withTimeout(300_000L) {
            val f = DeviceReadmissionNativeEffectsSupportingTest.Fixture("initial-after-withdrawal")
            try {
                f.install()
                val a = f.target("old-target")
                val sdkA = a.acquireSdkIdentity(f.masterSdk.appId, "Synthetic old target")
                val approvalA = f.initial(a, sdkA)
                f.apply(approvalA); f.importApproval(a, approvalA)
                f.withdraw(sdkA.target.admission.deviceId, Revision(0))
                val b = f.target("new-target")
                val sdkB = b.acquireSdkIdentity(f.masterSdk.appId, "Synthetic new initial target")
                val approvalB = f.initial(b, sdkB)
                assertNull(approvalB.requested.readmission)
                val before = f.data()
                assertEquals(2, before.admissions.size)
                val old = before.admissions.single { it.deviceId == sdkA.target.admission.deviceId }
                assertFalse(old.admitted); assertEquals(Revision(1), old.revision)
                f.apply(approvalB)
                val after = f.data()
                assertEquals(3, after.admissions.size)
                val fresh = after.admissions.single { it.deviceId == sdkB.target.admission.deviceId }
                assertTrue(fresh.admitted); assertEquals(Revision(0), fresh.revision)
                assertContentEquals(LocalDeviceAdmissionPlaintextCodecV1.encode(old),
                    LocalDeviceAdmissionPlaintextCodecV1.encode(after.admissions.single { it.deviceId == old.deviceId }))
                repeat(3) { f.apply(approvalB) }
                assertEquals(after.originalRecordDigest, f.data().originalRecordDigest)
                f.importApproval(b, approvalB)
                f.cold(listOf(approvalA, approvalB), after)
                println("IAD03 fresh initial after withdrawal/retry/unchanged old/cold PASS; originals retained at ${f.root}")
            } finally { f.close() }
        }
    }

    private suspend fun <T> withExisting(f: DeviceReadmissionNativeEffectsSupportingTest.Fixture,
        block: suspend (AndroidSelfOwnedMasterService) -> T): T {
        val opened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(
            LanLinuxOriginalOs(f.root.resolve("master")), SelfOwnedNativeProfileV1.LIVE))
        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            opened.context.readOriginalBusinessPublications()).value
        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = UnavailableRetailJournalParticipantsSource, nativePublications = publications)
        val service = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(f.master.factory.fromOriginalContext(opened.context,
            registry.commands, registry.reads, UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports,
            registry.stockProjection, registry.historyProducer)).service
        try {
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
            return block(service)
        } finally { assertTrue(service.quiesceAndClose()) }
    }

    /** Read-only state observation; never fed into production authority. */
    private fun rows(f: DeviceReadmissionNativeEffectsSupportingTest.Fixture): Map<String, List<String>> {
        val file = f.root.resolve("master/native-data/ukkera-self-owned-target-v1/database/master.db")
        return BundledSQLiteDriver().open(file.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { db ->
            val tables = buildList {
                db.prepare("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name").use { row ->
                    while (row.step()) {
                        val name = row.getText(0)
                        if (name.startsWith("protected_") || name in setOf("branch_authority", "operation_result",
                                "aggregate_state", "unique_claim", "journal_envelope", "audit_event", "outbox_intent")) add(name)
                    }
                }
            }
            tables.associateWith { table ->
                require(table.matches(Regex("[a-z][a-z0-9_]+")))
                db.prepare("SELECT * FROM `$table`").use { row ->
                    buildList {
                        while (row.step()) add(List(row.getColumnCount()) { column ->
                            when (val type = row.getColumnType(column)) {
                                SQLITE_DATA_BLOB -> "blob:${HexFormat.of().formatHex(row.getBlob(column))}"
                                SQLITE_DATA_NULL -> "null"
                                else -> "$type:${row.getText(column)}"
                            }
                        }.joinToString("\u0000"))
                    }.sorted()
                }
            }
        }
    }
}

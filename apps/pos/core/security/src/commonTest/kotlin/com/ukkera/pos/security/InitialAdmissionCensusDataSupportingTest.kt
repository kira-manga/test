package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.test.*

/** Self-authored, NOT independent. Complete-census DATA controls; no native source,
 * SQL, ownership, head approval, permission or grant is established by these inputs. */
class InitialAdmissionCensusDataSupportingTest {
    private val scope = BranchScope(id(1), id(2), id(3))
    private val master = row(4)
    private val old = row(5, 1, false)
    private val target = row(6)
    private val expected = listOf(master, old)

    @Test fun withdrawnAndReinstatedRetainedRowsMatchOnlyTheirCompleteActualData() {
        assertTrue(matches(expected.map { copy(it) }))
        val reinstated = listOf(master, row(5, 2, true))
        assertTrue(initialDeviceAdmissionCensusDataMatches(master, target, reinstated, reinstated.map { copy(it) }))
    }

    @Test fun originalMasterMustRemainAdmittedAtItsExactOriginalRevision() {
        for (changed in listOf(row(4, 1, false), row(4, 2, true))) {
            assertFalse(matches(listOf(changed, old)))
            assertFalse(initialDeviceAdmissionCensusDataMatches(changed, target, listOf(changed, old), listOf(changed, old)))
        }
    }

    @Test fun originalMasterKeyFingerprintAndCapabilitiesCannotBeReplaced() {
        for (changed in listOf(copy(master, key = "other"), copy(master, fingerprint = "other"),
            copy(master, capabilities = setOf("DIFFERENT")))) assertFalse(matches(listOf(changed, old)))
    }

    @Test fun everyRetainedRowFieldMustMatchTheApprovedCurrentCensus() {
        for (changed in listOf(copy(old, revision = 2), copy(old, admitted = true), copy(old, key = "changed"),
            copy(old, fingerprint = "changed"), copy(old, capabilities = setOf("CHANGED"))))
            assertFalse(matches(listOf(master, changed)))
    }

    @Test fun newTargetMustBeARevisionZeroAdmissionAbsentFromCurrentRows() {
        for (changed in listOf(copy(target, revision = 1), copy(target, admitted = false), copy(master)))
            assertFalse(initialDeviceAdmissionCensusDataMatches(master, changed, expected, expected))
        val already = expected + target
        assertFalse(initialDeviceAdmissionCensusDataMatches(master, target, already, already))
    }

    @Test fun nativeKeyOrFingerprintCollisionCannotSelectAnotherExistingDevice() {
        for (changed in listOf(copy(target, key = old.publicKeyIdentifier), copy(target, fingerprint = old.publicFingerprint)))
            assertFalse(initialDeviceAdmissionCensusDataMatches(master, changed, expected, expected))
    }

    @Test fun emptyMissingExtraDuplicateOrUnorderedCensusIsNotAnExactSource() {
        for (changed in listOf(emptyList(), listOf(master), expected + row(7), listOf(master, old, old), expected.reversed()))
            assertFalse(matches(changed))
        assertFalse(initialDeviceAdmissionCensusDataMatches(master, target, expected.reversed(), expected.reversed()))
    }

    @Test fun scopeOrIdentitySubstitutionCannotBeAdoptedFromEqualLabels() {
        val foreign = scope.copy(branchId = id(9))
        assertFalse(matches(listOf(master, copy(old, scope = foreign))))
        assertFalse(matches(listOf(master, row(8, 1, false))))
        assertFalse(initialDeviceAdmissionCensusDataMatches(master, copy(target, scope = foreign), expected, expected))
    }

    private fun matches(actual: List<LocalDeviceAdmission>) =
        initialDeviceAdmissionCensusDataMatches(master, target, expected, actual)
    private fun row(n: Int, revision: Long = 0, admitted: Boolean = true) = LocalDeviceAdmission(scope, id(n),
        Revision(revision), admitted, "key$n", "fingerprint$n", setOf("POS_CLIENT"))
    private fun copy(value: LocalDeviceAdmission, scope: BranchScope = value.scope, revision: Long = value.revision.value,
        admitted: Boolean = value.admitted, key: String? = value.publicKeyIdentifier,
        fingerprint: String? = value.publicFingerprint, capabilities: Set<String> = value.capabilities) =
        LocalDeviceAdmission(scope, value.deviceId, Revision(revision), admitted, key, fingerprint, capabilities)
    private companion object {
        fun id(n: Int) = DomainId("00000000-0000-4000-8000-" + n.toString().padStart(12, '0'))
    }
}

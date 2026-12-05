package com.ukkera.pos.database

import com.ukkera.pos.security.LocalBranchInstallationDefinition
import com.ukkera.pos.security.OfflineInstallationNativeOwner
import java.nio.file.Path

/**
 * Future-run provenance references, NOT verification/authority by construction. No such run
 * has been admitted or performed in this packet. A different reviewer/lead must authenticate
 * these artifacts, the full source/runtime cut, isolated environment and actual binding before
 * invoking the harness. A matching hash string is neither owner approval nor native evidence.
 */
internal class BootstrapRunEvidence(
    val executionId: String,
    val independentReviewSha256: String,
    val runAdmissionSha256: String,
    val exactSourceManifestSha256: String,
    val compiledRuntimeManifestSha256: String,
    val wiringSealSha256: String,
    val networkIsolationEvidenceSha256: String,
) {
    init {
        require(executionId.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")))
        listOf(independentReviewSha256, runAdmissionSha256, exactSourceManifestSha256,
            compiledRuntimeManifestSha256, wiringSealSha256, networkIsolationEvidenceSha256).forEach(::requireHash)
    }
    override fun toString(): String = "BootstrapRunEvidence([TRACE_REFERENCES_NOT_APPROVAL])"
}

/**
 * Deliberately no default/accepting/native provider, DB seed, fabricated package or runtime
 * qualification. All missing bindings are blockers today. The two first-account aliases
 * supported by the candidate do NOT decide BF-A02's authorized activation sequence.
 */
internal class BootstrapNativeBinding(
    val evidence: BootstrapRunEvidence,
    val frozenContractResolutionSha256: String,
    val nativeOwnerQualificationSha256: String,
    val supervisorQualificationSha256: String,
    val fixtureArtifactSha256: String,
    val nativeBindingSourceSha256: String,
    val owner: OfflineInstallationNativeOwner,
    val retirement: LocalMasterRetirement,
    val databasePath: Path,
    val branchAlias: String,
    val firstAccountAlias: String,
    val definition: LocalBranchInstallationDefinition,
    val maximumConcurrentAuthentication: Int,
) {
    init {
        listOf(frozenContractResolutionSha256, nativeOwnerQualificationSha256,
            supervisorQualificationSha256, fixtureArtifactSha256, nativeBindingSourceSha256).forEach(::requireHash)
        // Capacity is an externally declared profile input, never copied from implementation
        // bounds or treated as a measured/supervised capacity proof.
        require(maximumConcurrentAuthentication > 0)
    }
    override fun toString(): String = "BootstrapNativeBinding([REDACTED_NOT_QUALIFICATION_BY_TYPE])"
}

internal enum class BootstrapRejectedVariant {
    UNSIGNED_OR_UNTRUSTED_ISSUER,
    SIGNED_SCOPE_OR_ENVIRONMENT_CHANGED,
    ONE_BYTE_BODY_TAMPER,
    TRUNCATED_ARTIFACT,
    MISSING_DEPENDENCY,
    UNSUPPORTED_SCHEMA_OR_CONTRACT,
}

internal class BootstrapRejectedArtifactBinding(
    val evidence: BootstrapRunEvidence,
    val frozenContractResolutionSha256: String,
    val nativeOwnerQualificationSha256: String,
    val supervisorQualificationSha256: String,
    val artifactPairAndVariantManifestSha256: String,
    val nativeBindingSourceSha256: String,
    val variant: BootstrapRejectedVariant,
    val branchAlias: String,
    val firstAccountAlias: String,
    val validControlOwner: OfflineInstallationNativeOwner,
    val rejectedOwner: OfflineInstallationNativeOwner,
    val retirement: LocalMasterRetirement,
) {
    init {
        listOf(frozenContractResolutionSha256, nativeOwnerQualificationSha256,
            supervisorQualificationSha256, artifactPairAndVariantManifestSha256,
            nativeBindingSourceSha256).forEach(::requireHash)
    }
    override fun toString(): String = "BootstrapRejectedArtifactBinding([REDACTED_NOT_QUALIFICATION_BY_TYPE])"
}

/** No PASS or full-assertion success value exists in this component-only candidate. */
internal enum class BootstrapSliceOutcome { SUPPORTED_PARTIAL, FAILED_PARTIAL, INCONCLUSIVE }

internal class BootstrapSliceObservation(
    val frozen: BootstrapFrozenAnchor,
    val sliceId: String,
    val outcome: BootstrapSliceOutcome,
    val observationCode: String,
) {
    val fullAssertionCovered: Boolean = false
    val fullCaseCovered: Boolean = false
    val fullAssertionStatus: String = "PARTIAL"
    val fullCaseStatus: String = "PARTIAL"
    val nativePlatformAcceptance: String = "NOT_RUN_UNVERIFIED"
    val applicationBusinessAcceptance: String = "NOT_ESTABLISHED"
    override fun toString(): String = "BootstrapSliceObservation([ID_BOUND_COMPONENT_RESULT_ONLY])"
}

/**
 * No raw passwords, tokens, protected payloads, native observations/signatures, provider error
 * text, approval documents or terminal transcript are returned. A runner must serialize only
 * the fixed codes/anchor hashes/provenance, preserving setup failures separately from cases.
 * Future results live in a NEW unique execution directory, never this stage/frozen design.
 */
internal class BootstrapHarnessResult private constructor(
    val evidence: BootstrapRunEvidence?,
    observations: List<BootstrapSliceObservation>,
    val disposition: String,
    val code: String,
    val nativeReapRequired: Boolean,
) {
    val observations: List<BootstrapSliceObservation> = observations.toList()
    val designVersion: String = FrozenBootstrapInputs.DESIGN
    val freezeSha256: String = FrozenBootstrapInputs.FREEZE_SHA256
    val fullCasesPassed: Int = 0
    val fullAssertionsPassed: Int = 0
    val centralBackendStatus: String = "HELD_NOT_RUN"
    override fun toString(): String = "BootstrapHarnessResult([COMPONENT_ONLY_REDACTED])"

    internal companion object {
        fun blocked(code: String): BootstrapHarnessResult =
            BootstrapHarnessResult(null, emptyList(), "BLOCKED_NOT_RUN", code, false)

        fun setupFailure(evidence: BootstrapRunEvidence, code: String, nativeReapRequired: Boolean,
            prior: List<BootstrapSliceObservation> = emptyList()): BootstrapHarnessResult =
            BootstrapHarnessResult(evidence, prior, "SETUP_OR_LIFETIME_FAILURE_PRESERVED", code, nativeReapRequired)

        fun observed(evidence: BootstrapRunEvidence, observations: List<BootstrapSliceObservation>,
            code: String, nativeReapRequired: Boolean = false): BootstrapHarnessResult =
            BootstrapHarnessResult(evidence, observations, "COMPONENT_OBSERVATIONS_ONLY", code, nativeReapRequired)
    }
}

private fun requireHash(value: String) {
    require(value.matches(Regex("[0-9a-f]{64}")) && value.any { it != '0' }) { "Pinned evidence reference required" }
}

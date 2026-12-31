package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalPendingOperation
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.CompanyBusinessPublicationProfileV1
import com.ukkera.pos.security.CompanyBusinessPublicationReference
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.OperationId

/** Shared native publication failure thrown across all 6 company-publication gateways. */
internal class LocalPublicationFailure(
    val problem: LocalServiceProblem,
    val nativeReason: SelfOwnedInstallationFailureV1?,
) : Exception()

internal fun <T> unwrapNativePublication(result: LocalCompanyAuthorityResult<T>): T = when (result) {
    is LocalCompanyAuthorityResult.Value -> result.value
    is LocalCompanyAuthorityResult.Unavailable -> throw LocalPublicationFailure(
        problem = when (result.nativeReason) {
            SelfOwnedInstallationFailureV1.AUTHENTICATION_REFUSED -> LocalServiceProblem.DENIED
            SelfOwnedInstallationFailureV1.THROTTLED,
            SelfOwnedInstallationFailureV1.BUSY,
            SelfOwnedInstallationFailureV1.CAPACITY_EXHAUSTED -> LocalServiceProblem.RETRY_LATER
            SelfOwnedInstallationFailureV1.INVALID_INPUT -> LocalServiceProblem.INVALID_INPUT
            SelfOwnedInstallationFailureV1.STATE_UNCERTAIN -> LocalServiceProblem.STORAGE_UNCERTAIN
            else -> LocalServiceProblem.UNAVAILABLE
        },
        nativeReason = result.nativeReason,
    )
}

internal suspend fun retainedPublicationReferences(
    publications: LocalCompanyBusinessPublications,
): List<CompanyBusinessPublicationReference> {
    val references = unwrapNativePublication(publications.retained())
    if (references.size > CompanyBusinessPublicationProfileV1.MAXIMUM_PUBLICATIONS ||
        references.map { it.originalActionId }.distinct().size != references.size ||
        references.map { it.publicationId }.distinct().size != references.size
    ) unavailable()
    return references.toList()
}

internal fun pendingPublicationOperation(
    entry: StoredClientIntentV1,
    allowed: Boolean,
): LocalPendingOperation = LocalPendingOperation(
    operationId = entry.operationId,
    action = entry.localAction,
    label = entry.label.ui(),
    summary = entry.summary.map { it.ui() },
    submitAllowed = allowed && entry.recorded == null && !entry.acknowledged,
    phase = entry.localPhase,
    recordedDecision = entry.recorded?.let {
        if (it.committed) LocalRecordedDecision.APPLIED else LocalRecordedDecision.REJECTED
    },
)

internal fun publicationStageFailureResult(
    component: String,
    eventPrefix: String,
    operationId: OperationId,
    definiteNotStaged: Boolean,
    problem: LocalServiceProblem,
    nativeReason: SelfOwnedInstallationFailureV1? = null,
    stage: String? = null,
): LocalStageResult {
    val fields = buildMap {
        if (stage != null) put("stage", stage)
        put("problem", problem.name)
        if (nativeReason != null) put("nativeReason", nativeReason.name)
    }
    PosDiag.warn(
        component = component,
        event = if (definiteNotStaged) "${eventPrefix}_not_staged" else "${eventPrefix}_uncertain",
        fields = fields,
    )
    return if (definiteNotStaged) LocalStageResult.NotStaged(problem) else LocalStageResult.Uncertain(operationId)
}

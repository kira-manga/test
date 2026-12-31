package com.ukkera.pos.app

import com.ukkera.pos.security.LocalSetupCompositionMode

/**
 * Shared presentation host lifecycle core for Desktop ([DesktopAppHost]) and iOS ([IosAppHost]).
 * Preserves closed/closing fencing, independent negative-cleanup retries via [LocalSessionCleanup],
 * and exact owner-retirement tracking so failed teardown holders remain retryable without
 * reopening already-retired peers.
 */
internal class LocalPresentationHostCore<R : AutoCloseable, D : AutoCloseable>(
    val runtime: UkkeraRuntime,
    val reports: R?,
    val documents: D?,
) {
    private var reportBinding: AutoCloseable? = null
    private var documentBinding: AutoCloseable? = null
    private var bindingOwner: Any? = null
    var closed: Boolean = false
        private set
    var closing: Boolean = false
        private set
    private var reportOwnerRetired: Boolean = false
    private var documentOwnerRetired: Boolean = false

    fun bind(
        owner: Any,
        bindReports: (R) -> AutoCloseable,
        bindDocuments: (D) -> AutoCloseable,
        bindDocumentsFirst: Boolean = false,
    ) {
        var attaching = false
        try {
            endBindings()
            bindingOwner = owner
            attaching = true
            if (bindDocumentsFirst) {
                documentBinding = documents?.let(bindDocuments)
                reportBinding = reports?.let(bindReports)
            } else {
                reportBinding = reports?.let(bindReports)
                documentBinding = documents?.let(bindDocuments)
            }
        } catch (failure: Throwable) {
            val cleanup = LocalSessionCleanup()
            cleanup.attempt { throw failure }
            // endBindings already attempted both old peers. Retain a failed old
            // holder without repeating that close; release any newly bound peers.
            if (attaching) cleanup.attempt { endBindings() }
            cleanup.attempt { runtime.lock(runtime.navigator.token()) }
            cleanup.throwIfFailed()
            throw failure
        }
    }

    fun endBindingsIfOwner(owner: Any) {
        if (bindingOwner === owner) endBindings()
    }

    fun endBindings() {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { reportBinding?.close(); reportBinding = null }
        cleanup.attempt { documentBinding?.close(); documentBinding = null }
        if (reportBinding == null && documentBinding == null) bindingOwner = null
        cleanup.throwIfFailed()
    }

    fun lockForBackground() {
        if (closed) return
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { endBindings() }
        cleanup.attempt { runtime.lock(runtime.navigator.token()) }
        cleanup.throwIfFailed()
    }

    fun close(
        onBindingsEnded: () -> Unit = {},
        closeRuntimeFirst: Boolean = true,
    ) {
        closed = true // Fence presentation admission before attempting independent negative cleanup.
        closing = true
        try {
            val cleanup = LocalSessionCleanup()
            cleanup.attempt { endBindings() }
            onBindingsEnded()
            if (closeRuntimeFirst) {
                cleanup.attempt { runtime.close() }
            }
            if (!documentOwnerRetired) {
                cleanup.attempt {
                    documents?.close()
                    documentOwnerRetired = true
                }
            }
            if (!reportOwnerRetired) {
                cleanup.attempt {
                    reports?.close()
                    reportOwnerRetired = true
                }
            }
            if (!closeRuntimeFirst) {
                cleanup.attempt { runtime.close() }
            }
            // Failed holders remain for an explicit retry; returned peers are not reopened.
            cleanup.throwIfFailed()
        } finally {
            closing = false
        }
    }
}

/**
 * Instantiates missing default platform report/document/route-checkpoint adapters while preserving
 * any injected providers, and cleans up created adapters if [UkkeraRuntime] initialization throws.
 */
internal inline fun <R, D> composeLocalPresentationHost(
    dependencies: AppDependencies,
    expectedFamily: PlatformFamily,
    createReports: (LocalSetupCompositionMode) -> R,
    createDocuments: () -> D,
    createRouteCheckpointStore: () -> PrivateRouteCheckpointStore,
): LocalPresentationHostCore<R, D> where R : LocalBranchReportFileDelivery, R : AutoCloseable, D : LocalNativePurchasingDocumentFiles, D : AutoCloseable {
    require(dependencies.platform.family == expectedFamily)
    var reports: R? = null
    var documents: D? = null
    return try {
        if (dependencies.branchReportFiles === UnavailableLocalBranchReportFiles) {
            reports = createReports(dependencies.compositionMode)
        }
        if (dependencies.documentFiles === UnavailableLocalPurchasingDocumentFiles) {
            documents = createDocuments()
        }
        val routeCheckpointStore = if (
            dependencies.compositionMode == LocalSetupCompositionMode.LIVE &&
            dependencies.routeCheckpointStore === NoOpPrivateRouteCheckpointStore
        ) {
            createRouteCheckpointStore()
        } else {
            dependencies.routeCheckpointStore
        }
        val runtime = UkkeraRuntime(
            dependencies.copy(
                branchReportFiles = reports ?: dependencies.branchReportFiles,
                documentFiles = documents ?: dependencies.documentFiles,
                routeCheckpointStore = routeCheckpointStore,
                mediaLoader = dependencies.mediaLoader,
            ),
        )
        LocalPresentationHostCore(runtime = runtime, reports = reports, documents = documents)
    } catch (failure: Throwable) {
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { throw failure }
        cleanup.attempt { reports?.close() }
        cleanup.attempt { documents?.close() }
        cleanup.throwIfFailed()
        throw failure
    }
}

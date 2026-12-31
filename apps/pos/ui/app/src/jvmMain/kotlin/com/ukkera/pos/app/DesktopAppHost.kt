package com.ukkera.pos.app

import com.ukkera.pos.app.files.DesktopLocalBranchReportFiles
import com.ukkera.pos.app.files.DesktopLocalBranchReportStorageV1
import com.ukkera.pos.app.files.DesktopLocalPurchasingDocumentFiles
import com.ukkera.pos.security.LocalSetupCompositionMode
import java.awt.EventQueue
import java.awt.Window

/**
 * Owns desktop presentation resources only. Closing this host does not stop a supervised
 * Master or prove native database/key/transport retirement. Trusted dependencies supply those
 * owners separately; the default application remains unconfigured.
 */
class DesktopAppHost private constructor(
    private val core: LocalPresentationHostCore<DesktopLocalBranchReportFiles, DesktopLocalPurchasingDocumentFiles>,
) : AutoCloseable {
    val runtime: UkkeraRuntime get() = core.runtime

    constructor(dependencies: AppDependencies) : this(compose(dependencies))

    /** Only disposal of the exact current window attachment can release its bindings. */
    fun bind(window: Window): AutoCloseable {
        check(EventQueue.isDispatchThread() && !core.closed)
        val owner = Any()
        core.bind(
            owner = owner,
            bindReports = { it.bind(window) },
            bindDocuments = { it.bind(window) },
            bindDocumentsFirst = false,
        )
        return AutoCloseable {
            check(EventQueue.isDispatchThread())
            core.endBindingsIfOwner(owner)
        }
    }

    override fun close() {
        check(EventQueue.isDispatchThread() && !core.closing)
        core.close(closeRuntimeFirst = true)
    }

    private companion object {
        fun compose(
            dependencies: AppDependencies,
        ): LocalPresentationHostCore<DesktopLocalBranchReportFiles, DesktopLocalPurchasingDocumentFiles> =
            composeLocalPresentationHost(
                dependencies = dependencies,
                expectedFamily = PlatformFamily.DESKTOP,
                createReports = { mode ->
                    DesktopLocalBranchReportFiles(
                        if (mode == LocalSetupCompositionMode.TRAINING) DesktopLocalBranchReportStorageV1.TRAINING
                        else DesktopLocalBranchReportStorageV1.LIVE,
                    )
                },
                createDocuments = ::DesktopLocalPurchasingDocumentFiles,
                createRouteCheckpointStore = ::DesktopPrivateRouteCheckpointStore,
            )
    }
}

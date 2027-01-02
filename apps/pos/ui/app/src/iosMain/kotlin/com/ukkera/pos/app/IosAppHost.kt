package com.ukkera.pos.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.ComposeUIViewController
import com.ukkera.pos.app.files.IosLocalBranchReportFiles
import com.ukkera.pos.app.files.IosLocalBranchReportStorageV1
import com.ukkera.pos.app.files.IosLocalPurchasingDocumentFiles
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.types.PosBackgroundGraceStore
import com.ukkera.pos.types.posMonotonicMillis
import platform.Foundation.NSThread
import platform.UIKit.UIColor
import platform.UIKit.UIViewController

/** Swift retains one host per scene. Native presentation lifetimes never grant authority. */
class IosAppHost private constructor(
    private val core: LocalPresentationHostCore<IosLocalBranchReportFiles, IosLocalPurchasingDocumentFiles>,
) {
    private var controller: UIViewController? = null

    constructor() : this(AppDependencies(platform = PlatformCapabilities(PlatformFamily.IOS)))
    /** Trusted native composition supplies real adapters; unavailable business services stay held. */
    constructor(dependencies: AppDependencies) : this(compose(dependencies))

    val sharedRuntime: UkkeraRuntime get() = core.runtime

    fun makeViewController(): UIViewController = makeViewController { UkkeraApp(it) }

    fun makeViewController(content: @Composable (UkkeraRuntime) -> Unit): UIViewController {
        check(NSThread.isMainThread && !core.closed)
        if (controller != null) lockForBackground()
        return ComposeUIViewController { content(core.runtime) }.also {
            it.view.backgroundColor = UIColor(red = 0.969, green = 0.976, blue = 0.976, alpha = 1.0)
            controller = it
            resumeForForeground()
        }
    }

    /** Attach an existing scene [UIViewController] for presentation-bound file adapters without creating a second Compose host. */
    fun bindViewController(viewController: UIViewController) {
        check(NSThread.isMainThread && !core.closed)
        if (controller != null && controller !== viewController) lockForBackground()
        controller = viewController
        resumeForForeground()
    }

    /** Rebind presentation after scene activation; the shared runtime remains locked. */
    fun resumeForForeground() {
        check(NSThread.isMainThread)
        if (core.closed) return
        val retained = controller ?: return
        core.bind(
            owner = retained,
            bindReports = { it.bind(retained) },
            bindDocuments = { it.bind(retained) },
            bindDocumentsFirst = true,
        )
    }

    /**
     * Releases transient presentation bindings and pauses background runtime polling without
     * immediately locking the session; elapsed background time is enforced against
     * [PosBackgroundGraceStore] on [resumeFromBackground].
     */
    fun pauseForBackground() {
        pauseForBackground(posMonotonicMillis())
    }

    fun pauseForBackground(nowMonotonicMs: Long) {
        check(NSThread.isMainThread)
        core.pauseForBackground(nowMonotonicMs)
    }

    /**
     * Checks elapsed background time against [PosBackgroundGraceStore.current] and rebinds
     * foreground presentation if a scene controller is attached.
     * Returns `true` if the session stayed unlocked within grace, `false` if locked.
     */
    fun resumeFromBackground(): Boolean = resumeFromBackground(posMonotonicMillis())

    fun resumeFromBackground(nowMonotonicMs: Long): Boolean {
        check(NSThread.isMainThread)
        if (core.closed) return false
        val preserved = core.resumeFromBackground(nowMonotonicMs)
        resumeForForeground()
        return preserved
    }

    fun lockForBackground() {
        check(NSThread.isMainThread)
        core.lockForBackground()
    }

    /** Only disposal of this exact scene controller can release its bindings. */
    fun releaseViewController(retiring: UIViewController) {
        check(NSThread.isMainThread)
        if (controller !== retiring) return
        try { lockForBackground() }
        finally { controller = null }
    }

    fun close() {
        check(!core.closing) { "iOS presentation cleanup is already in progress" }
        core.close(
            onBindingsEnded = { controller = null },
            closeRuntimeFirst = false,
        )
    }

    private companion object {
        /** Preserve injected providers; instantiate only missing platform file adapters. */
        fun compose(
            dependencies: AppDependencies,
        ): LocalPresentationHostCore<IosLocalBranchReportFiles, IosLocalPurchasingDocumentFiles> =
            composeLocalPresentationHost(
                dependencies = dependencies,
                expectedFamily = PlatformFamily.IOS,
                createReports = { mode ->
                    IosLocalBranchReportFiles(
                        if (mode == LocalSetupCompositionMode.TRAINING) IosLocalBranchReportStorageV1.TRAINING
                        else IosLocalBranchReportStorageV1.LIVE,
                    )
                },
                createDocuments = ::IosLocalPurchasingDocumentFiles,
                createRouteCheckpointStore = ::IosPrivateRouteCheckpointStore,
            )
    }
}

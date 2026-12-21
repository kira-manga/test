@file:OptIn(
    kotlinx.cinterop.ExperimentalForeignApi::class,
    kotlin.experimental.ExperimentalNativeApi::class,
)

package com.ukkera.pos.ios

import com.ukkera.pos.app.ui.AppLanguage
import kotlin.concurrent.AtomicInt
import kotlin.native.ref.WeakReference
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusDenied
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVAuthorizationStatusRestricted
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoOrientationLandscapeLeft
import platform.AVFoundation.AVCaptureVideoOrientationLandscapeRight
import platform.AVFoundation.AVCaptureVideoOrientationPortrait
import platform.AVFoundation.AVCaptureVideoOrientationPortraitUpsideDown
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.Foundation.NSThread
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.UIAction
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIButton
import platform.UIKit.UIButtonTypeSystem
import platform.UIKit.UIColor
import platform.UIKit.UIControlEventTouchUpInside
import platform.UIKit.UIControlStateNormal
import platform.UIKit.UIFont
import platform.UIKit.UIInterfaceOrientationLandscapeLeft
import platform.UIKit.UIInterfaceOrientationLandscapeRight
import platform.UIKit.UIInterfaceOrientationPortraitUpsideDown
import platform.UIKit.UILabel
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UISemanticContentAttributeForceLeftToRight
import platform.UIKit.UISemanticContentAttributeForceRightToLeft
import platform.UIKit.UIView
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posResolvedText

/**
 * Pure lifecycle/single-shot guard for QR scan callbacks so backgrounding or dismissal can never
 * deliver a stale scanned code into a detached setup session.
 */
internal class IosPairingQrScanSession {
    private val state = AtomicInt(0) // 0 = active, 1 = finished/cancelled
    private var callback: ((String) -> Unit)? = null

    fun begin(onScanned: (String) -> Unit) {
        callback = onScanned
        state.value = 0
    }

    fun tryDeliver(rawCode: String): Boolean {
        val trimmed = rawCode.trim()
        if (trimmed.isEmpty()) return false
        if (!state.compareAndSet(0, 1)) return false
        val target = callback
        callback = null
        target?.invoke(trimmed)
        return target != null
    }

    fun cancel() {
        state.value = 1
        callback = null
    }

    val isActive: Boolean get() = state.value == 0
}

/**
 * Native iOS `AVCaptureSession` + `AVMetadataObjectTypeQRCode` pairing QR scanner presented modally
 * over [IosPosSceneHost]'s active `UIViewController`. Gracefully falls back with a bilingual alert
 * on denied camera permissions or camera-less devices (e.g., iOS Simulator).
 */
internal class IosPairingQrScanner {
    private var presenter: UIViewController? = null
    private var presentedModal: UIViewController? = null
    private var activeCaptureSession: AVCaptureSession? = null
    private var activeDelegate: MetadataDelegate? = null
    private val sessionQueue = dispatch_queue_create("com.ukkera.pos.qr.session", null)
    private val scanSession = IosPairingQrScanSession()
    private val requestGeneration = AtomicInt(0)

    fun bind(controller: UIViewController) {
        check(NSThread.isMainThread) { "IosPairingQrScanner.bind must run on Main" }
        presenter = controller
    }

    fun unbind(controller: UIViewController) {
        check(NSThread.isMainThread) { "IosPairingQrScanner.unbind must run on Main" }
        if (presenter === controller) {
            dismiss()
            presenter = null
        }
    }

    /** Full teardown for scene-host disposal: stops camera, dismisses modals, and releases presenter. */
    fun close() {
        dismiss()
        if (NSThread.isMainThread) {
            presenter = null
        }
    }

    fun startScan(language: AppLanguage, onScanned: (String) -> Unit) {
        check(NSThread.isMainThread) { "IosPairingQrScanner.startScan must run on Main" }
        dismiss()
        val host = visiblePresenter() ?: return
        val generation = requestGeneration.addAndGet(1)
        scanSession.begin(onScanned)

        when (AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) {
            AVAuthorizationStatusAuthorized -> presentCameraController(host, language, generation)
            AVAuthorizationStatusNotDetermined -> {
                AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
                    dispatch_async(dispatch_get_main_queue()) {
                        if (requestGeneration.value != generation || !scanSession.isActive) return@dispatch_async
                        val currentHost = visiblePresenter() ?: run {
                            scanSession.cancel()
                            return@dispatch_async
                        }
                        if (granted) {
                            presentCameraController(currentHost, language, generation)
                        } else {
                            scanSession.cancel()
                            showFallbackAlert(
                currentHost, language,
                titleEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_permission_required_en, Res.string.pos_platform_camera_permission_required_ar),
                titleAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_permission_required_en, Res.string.pos_platform_camera_permission_required_ar),
                messageEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_access_was_not_granted_enable_en, Res.string.pos_platform_camera_access_was_not_granted_enable_ar),
                messageAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_access_was_not_granted_enable_en, Res.string.pos_platform_camera_access_was_not_granted_enable_ar),
            )
                        }
                    }
                }
            }
            AVAuthorizationStatusDenied, AVAuthorizationStatusRestricted -> {
                scanSession.cancel()
                showFallbackAlert(
                host, language,
                titleEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_permission_required_en, Res.string.pos_platform_camera_permission_required_ar),
                titleAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_permission_required_en, Res.string.pos_platform_camera_permission_required_ar),
                messageEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_access_is_disabled_for_ukkera_en, Res.string.pos_platform_camera_access_is_disabled_for_ukkera_ar),
                messageAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_access_is_disabled_for_ukkera_en, Res.string.pos_platform_camera_access_is_disabled_for_ukkera_ar),
            )
            }
            else -> {
                scanSession.cancel()
                showFallbackAlert(
                host, language,
                titleEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_unavailable_en, Res.string.pos_platform_camera_unavailable_ar),
                titleAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_unavailable_en, Res.string.pos_platform_camera_unavailable_ar),
                messageEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_unable_to_access_camera_hardware_pas_en, Res.string.pos_platform_unable_to_access_camera_hardware_pas_ar),
                messageAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_unable_to_access_camera_hardware_pas_en, Res.string.pos_platform_unable_to_access_camera_hardware_pas_ar),
            )
            }
        }
    }

    /** Immediately stops any running `AVCaptureSession`, dismisses modals synchronously, and cancels callbacks. */
    fun dismiss() {
        requestGeneration.addAndGet(1)
        scanSession.cancel()
        val session = activeCaptureSession
        activeCaptureSession = null
        activeDelegate = null
        if (session != null) {
            dispatch_async(sessionQueue) {
                if (session.running) session.stopRunning()
            }
        }
        val modal = presentedModal
        presentedModal = null
        if (modal != null && NSThread.isMainThread) {
            (modal as? QrScannerViewController)?.detachPreviewSession()
            modal.dismissViewControllerAnimated(false, completion = null)
        }
    }

    private fun presentCameraController(host: UIViewController, language: AppLanguage, generation: Int) {
        val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo)
        if (device == null) {
            scanSession.cancel()
            showFallbackAlert(
                host, language,
                titleEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_unavailable_en, Res.string.pos_platform_camera_unavailable_ar),
                titleAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_unavailable_en, Res.string.pos_platform_camera_unavailable_ar),
                messageEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_no_camera_hardware_is_available_on_t_en, Res.string.pos_platform_no_camera_hardware_is_available_on_t_ar),
                messageAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_no_camera_hardware_is_available_on_t_en, Res.string.pos_platform_no_camera_hardware_is_available_on_t_ar),
            )
            return
        }
        val input = AVCaptureDeviceInput.deviceInputWithDevice(device, error = null)
        val session = AVCaptureSession()
        val metadataOutput = AVCaptureMetadataOutput()
        if (input == null || !session.canAddInput(input) || !session.canAddOutput(metadataOutput)) {
            scanSession.cancel()
            showFallbackAlert(
                host, language,
                titleEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_unavailable_en, Res.string.pos_platform_camera_unavailable_ar),
                titleAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_unavailable_en, Res.string.pos_platform_camera_unavailable_ar),
                messageEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_unable_to_start_qr_capture_session_p_en, Res.string.pos_platform_unable_to_start_qr_capture_session_p_ar),
                messageAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_unable_to_start_qr_capture_session_p_en, Res.string.pos_platform_unable_to_start_qr_capture_session_p_ar),
            )
            return
        }
        session.addInput(input)
        session.addOutput(metadataOutput)
        if (metadataOutput.availableMetadataObjectTypes.contains(AVMetadataObjectTypeQRCode)) {
            metadataOutput.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
        } else {
            scanSession.cancel()
            showFallbackAlert(
                host, language,
                titleEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_qr_scanning_unsupported_en, Res.string.pos_platform_qr_scanning_unsupported_ar),
                titleAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_qr_scanning_unsupported_en, Res.string.pos_platform_qr_scanning_unsupported_ar),
                messageEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_this_camera_does_not_report_qr_metad_en, Res.string.pos_platform_this_camera_does_not_report_qr_metad_ar),
                messageAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_this_camera_does_not_report_qr_metad_en, Res.string.pos_platform_this_camera_does_not_report_qr_metad_ar),
            )
            return
        }

        val delegate = MetadataDelegate { code ->
            // Atomically claim this generation so duplicate queued callbacks on main queue are ignored.
            if (!requestGeneration.compareAndSet(generation, generation + 1)) return@MetadataDelegate
            val modal = presentedModal
            presentedModal = null
            activeCaptureSession = null
            activeDelegate = null
            (modal as? QrScannerViewController)?.detachPreviewSession()
            dispatch_async(sessionQueue) {
                if (session.running) session.stopRunning()
            }
            if (modal != null) {
                modal.dismissViewControllerAnimated(true) {
                    scanSession.tryDeliver(code)
                }
            } else {
                scanSession.tryDeliver(code)
            }
        }
        metadataOutput.setMetadataObjectsDelegate(delegate, queue = dispatch_get_main_queue())

        val arabic = language == AppLanguage.ARABIC
        val modal = QrScannerViewController(
            captureSession = session,
            arabic = arabic,
            onCancel = { dismiss() },
        ).apply {
            modalPresentationStyle = UIModalPresentationFullScreen
        }

        activeCaptureSession = session
        activeDelegate = delegate
        presentedModal = modal
        host.presentViewController(modal, animated = true, completion = null)

        dispatch_async(sessionQueue) {
            if (requestGeneration.value == generation) {
                session.startRunning()
            }
        }
    }

    private fun showFallbackAlert(
        host: UIViewController,
        language: AppLanguage,
        titleEn: String,
        titleAr: String,
        messageEn: String,
        messageAr: String,
    ) {
        val arabic = language == AppLanguage.ARABIC
        val alertGeneration = requestGeneration.value
        val weakSelf = WeakReference(this)
        val alert = UIAlertController.alertControllerWithTitle(
            title = if (arabic) titleAr else titleEn,
            message = if (arabic) messageAr else messageEn,
            preferredStyle = UIAlertControllerStyleAlert,
        )
        alert.addAction(
            UIAlertAction.actionWithTitle(
                title = posResolvedText(language, Res.string.pos_platform_ok_en, Res.string.pos_platform_ok_ar),
                style = UIAlertActionStyleDefault,
                handler = { _ ->
                    val scanner = weakSelf.get()
                    if (scanner != null && scanner.requestGeneration.value == alertGeneration) {
                        scanner.presentedModal = null
                    }
                },
            ),
        )
        presentedModal = alert
        host.presentViewController(alert, animated = true, completion = null)
    }

    private fun visiblePresenter(): UIViewController? {
        var current = presenter ?: return null
        while (true) {
            val next = current.presentedViewController ?: break
            current = next
        }
        if (current.isBeingPresented() || current.isBeingDismissed() || current.viewIfLoaded?.window == null) {
            return null
        }
        return current
    }

    private class MetadataDelegate(
        private val onQrDetected: (String) -> Unit,
    ) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
        override fun captureOutput(
            output: AVCaptureOutput,
            didOutputMetadataObjects: List<*>,
            fromConnection: AVCaptureConnection,
        ) {
            val firstQr = didOutputMetadataObjects
                .asSequence()
                .filterIsInstance<AVMetadataMachineReadableCodeObject>()
                .firstOrNull { it.type == AVMetadataObjectTypeQRCode && !it.stringValue.isNullOrBlank() }
                ?: return
            val value = firstQr.stringValue ?: return
            onQrDetected(value)
        }
    }

    private class QrScannerViewController(
        private val captureSession: AVCaptureSession,
        private val arabic: Boolean,
        private val onCancel: () -> Unit,
    ) : UIViewController(nibName = null, bundle = null) {
        private var previewLayer: AVCaptureVideoPreviewLayer? = null

        fun detachPreviewSession() {
            previewLayer?.session = null
        }

        override fun viewDidLoad() {
            super.viewDidLoad()
            view.backgroundColor = UIColor.blackColor
            view.semanticContentAttribute = if (arabic) {
                UISemanticContentAttributeForceRightToLeft
            } else {
                UISemanticContentAttributeForceLeftToRight
            }

            val layer = AVCaptureVideoPreviewLayer.layerWithSession(captureSession).apply {
                videoGravity = AVLayerVideoGravityResizeAspectFill
                frame = view.bounds
            }
            view.layer.addSublayer(layer)
            previewLayer = layer

            val topBanner = UIView().apply {
                translatesAutoresizingMaskIntoConstraints = false
                backgroundColor = UIColor.colorWithRed(0.08, 0.24, 0.20, 0.85)
            }
            view.addSubview(topBanner)

            val titleLabel = UILabel().apply {
                translatesAutoresizingMaskIntoConstraints = false
                text = posResolvedText(if (arabic) AppLanguage.ARABIC else AppLanguage.ENGLISH, Res.string.pos_setup_scan_master_qr_code_en, Res.string.pos_setup_scan_master_qr_code_ar)
                textColor = UIColor.whiteColor
                font = UIFont.boldSystemFontOfSize(20.0)
                textAlignment = NSTextAlignmentCenter
                numberOfLines = 0
            }
            val subtitleLabel = UILabel().apply {
                translatesAutoresizingMaskIntoConstraints = false
                text = posResolvedText(if (arabic) AppLanguage.ARABIC else AppLanguage.ENGLISH, Res.string.pos_platform_point_the_camera_at_the_qr_code_show_6109a5_en, Res.string.pos_platform_point_the_camera_at_the_qr_code_show_6109a5_ar)
                textColor = UIColor.whiteColor.colorWithAlphaComponent(0.88)
                font = UIFont.systemFontOfSize(14.0)
                textAlignment = NSTextAlignmentCenter
                numberOfLines = 0
            }
            topBanner.addSubview(titleLabel)
            topBanner.addSubview(subtitleLabel)

            val reticle = UIView().apply {
                translatesAutoresizingMaskIntoConstraints = false
                userInteractionEnabled = false
                backgroundColor = UIColor.clearColor
                this.layer.borderColor = UIColor.whiteColor.CGColor
                this.layer.borderWidth = 3.0
                this.layer.cornerRadius = 18.0
            }
            view.addSubview(reticle)

            // Capture cancelHandler in a local val so UIAction does not capture this@QrScannerViewController.
            val cancelHandler = onCancel
            val cancelAction = UIAction.actionWithTitle(
                title = posResolvedText(if (arabic) AppLanguage.ARABIC else AppLanguage.ENGLISH, Res.string.pos_platform_cancel_enter_code_manually_en, Res.string.pos_platform_cancel_enter_code_manually_ar),
                image = null,
                identifier = null,
                handler = { _ -> cancelHandler() },
            )
            val cancelButton = UIButton.buttonWithType(UIButtonTypeSystem).apply {
                translatesAutoresizingMaskIntoConstraints = false
                setTitle(
                    posResolvedText(if (arabic) AppLanguage.ARABIC else AppLanguage.ENGLISH, Res.string.pos_platform_cancel_enter_code_manually_en, Res.string.pos_platform_cancel_enter_code_manually_ar),
                    forState = UIControlStateNormal,
                )
                addAction(cancelAction, forControlEvents = UIControlEventTouchUpInside)
                backgroundColor = UIColor.colorWithRed(0.08, 0.24, 0.20, 0.92)
                tintColor = UIColor.whiteColor
                this.layer.cornerRadius = 12.0
            }
            view.addSubview(cancelButton)

            val safe = view.safeAreaLayoutGuide
            NSLayoutConstraint.activateConstraints(
                listOf(
                    topBanner.topAnchor.constraintEqualToAnchor(view.topAnchor),
                    topBanner.leadingAnchor.constraintEqualToAnchor(view.leadingAnchor),
                    topBanner.trailingAnchor.constraintEqualToAnchor(view.trailingAnchor),
                    titleLabel.topAnchor.constraintEqualToAnchor(safe.topAnchor, constant = 14.0),
                    titleLabel.leadingAnchor.constraintEqualToAnchor(topBanner.leadingAnchor, constant = 20.0),
                    titleLabel.trailingAnchor.constraintEqualToAnchor(topBanner.trailingAnchor, constant = -20.0),
                    subtitleLabel.topAnchor.constraintEqualToAnchor(titleLabel.bottomAnchor, constant = 6.0),
                    subtitleLabel.leadingAnchor.constraintEqualToAnchor(topBanner.leadingAnchor, constant = 20.0),
                    subtitleLabel.trailingAnchor.constraintEqualToAnchor(topBanner.trailingAnchor, constant = -20.0),
                    subtitleLabel.bottomAnchor.constraintEqualToAnchor(topBanner.bottomAnchor, constant = -14.0),

                    reticle.centerXAnchor.constraintEqualToAnchor(view.centerXAnchor),
                    reticle.centerYAnchor.constraintEqualToAnchor(view.centerYAnchor),
                    reticle.widthAnchor.constraintEqualToConstant(240.0),
                    reticle.heightAnchor.constraintEqualToConstant(240.0),

                    cancelButton.leadingAnchor.constraintEqualToAnchor(safe.leadingAnchor, constant = 24.0),
                    cancelButton.trailingAnchor.constraintEqualToAnchor(safe.trailingAnchor, constant = -24.0),
                    cancelButton.bottomAnchor.constraintEqualToAnchor(safe.bottomAnchor, constant = -20.0),
                    cancelButton.heightAnchor.constraintEqualToConstant(52.0),
                ),
            )
        }

        override fun viewDidLayoutSubviews() {
            super.viewDidLayoutSubviews()
            previewLayer?.frame = view.bounds
            updatePreviewOrientation()
        }

        override fun viewDidDisappear(animated: Boolean) {
            super.viewDidDisappear(animated)
            if (isBeingDismissed()) {
                detachPreviewSession()
            }
        }

        private fun updatePreviewOrientation() {
            val connection = previewLayer?.connection ?: return
            if (!connection.isVideoOrientationSupported()) return
            val interfaceOrientation = view.window?.windowScene?.interfaceOrientation ?: return
            val videoOrientation = when (interfaceOrientation) {
                UIInterfaceOrientationLandscapeLeft -> AVCaptureVideoOrientationLandscapeLeft
                UIInterfaceOrientationLandscapeRight -> AVCaptureVideoOrientationLandscapeRight
                UIInterfaceOrientationPortraitUpsideDown -> AVCaptureVideoOrientationPortraitUpsideDown
                else -> AVCaptureVideoOrientationPortrait
            }
            connection.videoOrientation = videoOrientation
        }
    }
}

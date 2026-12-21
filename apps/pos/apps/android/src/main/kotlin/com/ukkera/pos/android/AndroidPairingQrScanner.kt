package com.ukkera.pos.android

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.Size
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.ukkera.pos.app.ui.AppLanguage
import java.nio.ByteBuffer
import java.util.EnumMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posResolvedText

/**
 * Offline ZXing QR decoder operating on the Y (luminance) plane of CameraX `YUV_420_888` frames.
 * Pure, stateless, and free of Google Play Services dependencies so branch pairing works fully offline.
 */
internal object AndroidPairingQrDecoder {
    private val hints: Map<DecodeHintType, Any> = EnumMap<DecodeHintType, Any>(DecodeHintType::class.java).apply {
        put(DecodeHintType.POSSIBLE_FORMATS, listOf(BarcodeFormat.QR_CODE))
        put(DecodeHintType.TRY_HARDER, true)
    }

    /** Extracts a tight width*height Y-plane buffer (stripping row/pixel stride padding) and decodes any QR code. */
    fun decodeImageProxy(image: ImageProxy, reader: QRCodeReader = QRCodeReader()): String? {
        val plane = image.planes.firstOrNull() ?: return null
        return decodeYPlane(
            buffer = plane.buffer,
            width = image.width,
            height = image.height,
            rowStride = plane.rowStride,
            pixelStride = plane.pixelStride,
            reader = reader,
        )
    }

    /** Pure Y-plane extractor with bounds checks for arbitrary HAL `rowStride` and `pixelStride` layouts. */
    internal fun decodeYPlane(
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        reader: QRCodeReader = QRCodeReader(),
    ): String? {
        if (width <= 0 || height <= 0 || rowStride <= 0 || pixelStride <= 0) return null
        val totalPixelsLong = width.toLong() * height.toLong()
        if (totalPixelsLong <= 0L || totalPixelsLong > 16_777_216L) return null
        val luma = ByteArray(totalPixelsLong.toInt())
        val dup = buffer.duplicate().apply { rewind() }
        if (pixelStride == 1 && rowStride == width) {
            if (dup.remaining() < luma.size) return null
            dup.get(luma, 0, luma.size)
        } else {
            val rowBuffer = ByteArray(rowStride)
            for (row in 0 until height) {
                val remaining = dup.remaining()
                if (remaining <= 0) break
                val toRead = minOf(rowStride, remaining)
                dup.get(rowBuffer, 0, toRead)
                val destOffset = row * width
                if (pixelStride == 1) {
                    System.arraycopy(rowBuffer, 0, luma, destOffset, minOf(width, toRead))
                } else {
                    var col = 0
                    while (col < width) {
                        val srcIndex = col * pixelStride
                        if (srcIndex >= toRead) break
                        luma[destOffset + col] = rowBuffer[srcIndex]
                        col++
                    }
                }
            }
        }
        return decodeLuma(luma, width, height, reader)
    }

    /** Decodes a QR code from a tightly packed grayscale luminance array (`width * height` bytes). */
    fun decodeLuma(
        luma: ByteArray,
        width: Int,
        height: Int,
        reader: QRCodeReader = QRCodeReader(),
    ): String? {
        if (width <= 0 || height <= 0 || luma.size < width * height) return null
        val source = PlanarYUVLuminanceSource(
            luma,
            width,
            height,
            0,
            0,
            width,
            height,
            false,
        )
        return try {
            reader.decode(BinaryBitmap(HybridBinarizer(source)), hints)?.text?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        } finally {
            reader.reset()
        }
    }
}

/**
 * In-Activity CameraX QR scanner controller for Fast LAN Pairing.
 *
 * Uses a full-screen `FLAG_SECURE` modal `Dialog` hosted by [MainActivity] so launching the camera
 * viewfinder never triggers `MainActivity.onStop()` or locks the active local setup session, while
 * still guaranteeing immediate camera/executor release and callback invalidation on `dismiss()`.
 */
internal class AndroidPairingQrScannerController(
    private val activity: ComponentActivity,
    private val requestCameraPermission: () -> Unit,
) {
    private var pendingCallback: ((String) -> Unit)? = null
    private var pendingLanguage: AppLanguage = AppLanguage.ENGLISH
    private var activeDialog: Dialog? = null
    private var activeAlert: AlertDialog? = null
    private var activeProvider: ProcessCameraProvider? = null
    private var activeExecutor: ExecutorService? = null
    private val activeSessionToken = AtomicLong(0L)

    fun startScan(language: AppLanguage, onScanned: (String) -> Unit) {
        dismiss()
        if (activity.isFinishing || activity.isDestroyed) return
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            openCameraDialog(language, onScanned)
        } else {
            pendingLanguage = language
            pendingCallback = onScanned
            requestCameraPermission()
        }
    }

    fun onPermissionResult(granted: Boolean) {
        val callback = pendingCallback ?: return
        pendingCallback = null
        val language = pendingLanguage
        if (!granted) {
            showFallbackAlert(
                language = language,
                titleEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_permission_required_en, Res.string.pos_platform_camera_permission_required_ar),
                titleAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_permission_required_en, Res.string.pos_platform_camera_permission_required_ar),
                messageEn = posResolvedText(AppLanguage.ENGLISH, Res.string.pos_platform_camera_access_was_not_granted_you_ca_en, Res.string.pos_platform_camera_access_was_not_granted_you_ca_ar),
                messageAr = posResolvedText(AppLanguage.ARABIC, Res.string.pos_platform_camera_access_was_not_granted_you_ca_en, Res.string.pos_platform_camera_access_was_not_granted_you_ca_ar),
            )
            return
        }
        openCameraDialog(language, callback)
    }

    /** Stops CameraX, shuts down the decoder executor, dismisses any modal, and clears callbacks. */
    fun dismiss() {
        activeSessionToken.incrementAndGet()
        pendingCallback = null
        runCatching { activeProvider?.unbindAll() }
        activeProvider = null
        runCatching { activeExecutor?.shutdownNow() }
        activeExecutor = null
        runCatching { activeDialog?.dismiss() }
        activeDialog = null
        runCatching { activeAlert?.dismiss() }
        activeAlert = null
    }

    private fun openCameraDialog(language: AppLanguage, onScanned: (String) -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        val sessionToken = activeSessionToken.incrementAndGet()
        val delivered = AtomicBoolean(false)
        val arabic = language == AppLanguage.ARABIC
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val root = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            layoutDirection = if (arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        }

        val previewView = PreviewView(activity).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        root.addView(previewView)

        val reticleSize = dp(240)
        val reticle = View(activity).apply {
            layoutParams = FrameLayout.LayoutParams(reticleSize, reticleSize, Gravity.CENTER)
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(3), Color.WHITE)
                cornerRadius = dp(18).toFloat()
            }
        }
        root.addView(reticle)

        val baseTopPad = dp(16)
        val baseSidePad = dp(20)
        val baseBottomPad = dp(16)
        val topBar = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.argb(185, 16, 48, 40))
            setPadding(baseSidePad, dp(40), baseSidePad, baseTopPad)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            )
        }
        val titleView = TextView(activity).apply {
            text = posResolvedText(language, Res.string.pos_setup_scan_master_qr_code_en, Res.string.pos_setup_scan_master_qr_code_ar)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        }
        val subtitleView = TextView(activity).apply {
            text = posResolvedText(language, Res.string.pos_platform_point_the_camera_at_the_qr_code_show_en, Res.string.pos_platform_point_the_camera_at_the_qr_code_show_ar)
            setTextColor(Color.argb(225, 240, 245, 243))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(6), 0, 0)
        }
        val statusView = TextView(activity).apply {
            visibility = View.GONE
            setTextColor(Color.rgb(255, 214, 165))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(8), 0, 0)
        }
        topBar.addView(titleView)
        topBar.addView(subtitleView)
        topBar.addView(statusView)
        root.addView(topBar)

        val bottomBar = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.argb(185, 16, 48, 40))
            setPadding(baseSidePad, baseBottomPad, baseSidePad, dp(32))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            )
        }
        val cancelButton = Button(activity).apply {
            text = posResolvedText(language, Res.string.pos_platform_cancel_enter_code_manually_en, Res.string.pos_platform_cancel_enter_code_manually_ar)
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            minHeight = dp(48)
            minimumHeight = dp(48)
            setPadding(dp(24), dp(12), dp(24), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.rgb(24, 92, 74))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener { dismiss() }
        }
        bottomBar.addView(cancelButton)
        root.addView(bottomBar)

        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            topBar.setPadding(
                baseSidePad + bars.left,
                baseTopPad + bars.top,
                baseSidePad + bars.right,
                baseTopPad,
            )
            bottomBar.setPadding(
                baseSidePad + bars.left,
                baseBottomPad,
                baseSidePad + bars.right,
                baseBottomPad + bars.bottom,
            )
            insets
        }

        val dialog = Dialog(activity, android.R.style.Theme_Black_NoTitleBar_Fullscreen).apply {
            setContentView(root)
            setCancelable(true)
            setOnCancelListener { dismiss() }
            window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        activeDialog = dialog
        dialog.show()
        ViewCompat.requestApplyInsets(root)

        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "ukkera-qr-decoder").apply { isDaemon = true }
        }
        activeExecutor = executor

        val providerFuture = ProcessCameraProvider.getInstance(activity)
        providerFuture.addListener(
            {
                if (activeSessionToken.get() != sessionToken || activeDialog !== dialog) return@addListener
                if (activity.isFinishing || activity.isDestroyed) return@addListener
                try {
                    val provider = providerFuture.get()
                    activeProvider = provider
                    val preview = Preview.Builder().build().apply {
                        setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val resolutionSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                            ),
                        )
                        .build()
                    val reader = QRCodeReader()
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(resolutionSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(executor) { imageProxy ->
                                try {
                                    if (delivered.get() || activeSessionToken.get() != sessionToken) return@setAnalyzer
                                    val decoded = try {
                                        AndroidPairingQrDecoder.decodeImageProxy(imageProxy, reader)
                                    } catch (_: Exception) {
                                        null
                                    }
                                    if (decoded != null && delivered.compareAndSet(false, true)) {
                                        activity.runOnUiThread {
                                            if (activeSessionToken.get() != sessionToken) return@runOnUiThread
                                            dismiss()
                                            onScanned(decoded)
                                        }
                                    }
                                } finally {
                                    imageProxy.close()
                                }
                            }
                        }
                    val selector = when {
                        provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                        provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                        else -> null
                    }
                    if (selector == null) {
                        statusView.text = posResolvedText(language, Res.string.pos_platform_no_camera_is_available_on_this_devic_en, Res.string.pos_platform_no_camera_is_available_on_this_devic_ar)
                        statusView.visibility = View.VISIBLE
                        return@addListener
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(activity, selector, preview, analysis)
                } catch (_: Exception) {
                    statusView.text = posResolvedText(language, Res.string.pos_platform_unable_to_start_the_camera_close_thi_en, Res.string.pos_platform_unable_to_start_the_camera_close_thi_ar)
                    statusView.visibility = View.VISIBLE
                }
            },
            ContextCompat.getMainExecutor(activity),
        )
    }

    private fun showFallbackAlert(
        language: AppLanguage,
        titleEn: String,
        titleAr: String,
        messageEn: String,
        messageAr: String,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val arabic = language == AppLanguage.ARABIC
        lateinit var alert: AlertDialog
        alert = AlertDialog.Builder(activity)
            .setTitle(if (arabic) titleAr else titleEn)
            .setMessage(if (arabic) messageAr else messageEn)
            .setPositiveButton(posResolvedText(language, Res.string.pos_platform_ok_en, Res.string.pos_platform_ok_ar)) { d, _ -> d.dismiss() }
            .setOnDismissListener {
                if (activeAlert === alert) activeAlert = null
            }
            .create()
        alert.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        alert.window?.decorView?.layoutDirection = if (arabic) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        activeAlert = alert
        alert.show()
    }
}

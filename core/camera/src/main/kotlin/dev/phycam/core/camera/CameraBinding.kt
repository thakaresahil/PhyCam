package dev.phycam.core.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.os.Build
import android.util.Size
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.ExperimentalZeroShutterLag
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executor

/** The latest preview frame's exposure time and ISO, as the camera reports them. */
class ExposureStats {
    @Volatile var exposureNanos = 0L
    @Volatile var iso = 0
}

/**
 * Binds the chosen camera's preview to [previewView], feeds small 4:3 frames to [analyzer] and hands
 * back the camera (for zoom) and the still-capture use case through [onBound].
 * Preview and analysis share the 4:3 aspect so analysis coordinates map straight onto the preview.
 * [shot] picks the still capture: an extension binding for HDR or NIGHT, zero-shutter-lag for Fusion
 * bursts, best quality (Ultra HDR on Android 14+ where offered) for Plain. [stats] gets each preview
 * frame's exposure. With [analyze] false no analysis stream is bound, which saves the camera work.
 */
@OptIn(ExperimentalCamera2Interop::class, ExperimentalZeroShutterLag::class)
fun bindCamera(
    context: Context,
    front: Boolean,
    shot: Shot,
    lifecycleOwner: LifecycleOwner,
    previewView: PreviewView,
    analysisExecutor: Executor,
    analyzer: ImageAnalysis.Analyzer,
    analyze: Boolean,
    stats: ExposureStats,
    onBound: (Camera, ImageCapture) -> Unit,
) {
    val providerFuture = ProcessCameraProvider.getInstance(context)
    providerFuture.addListener({
        val provider = providerFuture.get()
        val aspect = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val previewBuilder = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspect).build())
        Camera2Interop.Extender(previewBuilder).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                result.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.let { stats.exposureNanos = it }
                result.get(CaptureResult.SENSOR_SENSITIVITY)?.let { stats.iso = it }
            }
        })
        val preview = previewBuilder
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspect)
                    .setResolutionStrategy(
                        ResolutionStrategy(ANALYSIS_SIZE, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                    )
                    .build(),
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also { it.setAnalyzer(analysisExecutor, analyzer) }

        val base = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        fun bind(selector: CameraSelector) {
            val captureBuilder = ImageCapture.Builder()
                .setCaptureMode(if (shot == Shot.FUSION) ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG else ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            if (shot == Shot.FUSION) {
                // Fusion merges YUV planes, so skip the camera's JPEG encode and our decode.
                // shortcut: setBufferFormat is CameraX-internal API; frames fall back to JPEG if a release drops it.
                @SuppressLint("RestrictedApi")
                captureBuilder.setBufferFormat(ImageFormat.YUV_420_888)
            }
            if (shot != Shot.FUSION && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR in ImageCapture.getImageCaptureCapabilities(provider.getCameraInfo(selector)).supportedOutputFormats
            ) {
                captureBuilder.setOutputFormat(ImageCapture.OUTPUT_FORMAT_JPEG_ULTRA_HDR)
            }
            val capture = captureBuilder
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(aspect)
                        .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                        .build(),
                )
                .build()
            provider.unbindAll()
            val camera = if (analyze) {
                provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis, capture)
            } else {
                provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            }
            onBound(camera, capture)
        }
        val mode = shot.extensionMode()
        if (mode == null) {
            bind(base)
        } else {
            val extensions = ExtensionsManager.getInstanceAsync(context, provider)
            extensions.addListener({ bind(extensions.get().getExtensionEnabledCameraSelector(base, mode)) }, ContextCompat.getMainExecutor(context))
        }
    }, ContextCompat.getMainExecutor(context))
}

private val ANALYSIS_SIZE = Size(640, 480)

/** Stops the camera and frame analysis, so no frame arrives after the screen has gone. */
fun unbindCamera(context: Context) {
    ProcessCameraProvider.getInstance(context).addListener(
        { ProcessCameraProvider.getInstance(context).get().unbindAll() },
        ContextCompat.getMainExecutor(context),
    )
}

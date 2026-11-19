package dev.phycam.core.camera

import android.content.Context
import android.util.Size
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executor

/**
 * Binds the chosen camera's preview to [previewView], feeds small 4:3 frames to [analyzer] and hands
 * back the camera (for zoom) and the still-capture use case through [onBound].
 * Preview and analysis share the 4:3 aspect so analysis coordinates map straight onto the preview.
 */
fun bindCamera(
    context: Context,
    front: Boolean,
    lifecycleOwner: LifecycleOwner,
    previewView: PreviewView,
    analysisExecutor: Executor,
    analyzer: ImageAnalysis.Analyzer,
    onBound: (Camera, ImageCapture) -> Unit,
) {
    val providerFuture = ProcessCameraProvider.getInstance(context)
    providerFuture.addListener({
        val provider = providerFuture.get()
        val aspect = AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val preview = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspect).build())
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

        val capture = ImageCapture.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspect)
                    .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                    .build(),
            )
            .build()

        provider.unbindAll()
        val camera = provider.bindToLifecycle(
            lifecycleOwner,
            if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA,
            preview, analysis, capture,
        )
        onBound(camera, capture)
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

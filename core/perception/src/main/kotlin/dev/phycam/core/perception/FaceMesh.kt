package dev.phycam.core.perception

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import dev.phycam.core.model.FaceFrame
import dev.phycam.core.model.Landmark
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The 478-point face mesh with expression scores and head angles. Call from one thread; close when done.
 * Pass [gpu] false for a single still: the GPU delegate takes seconds to start.
 */
class FaceMesh(context: Context, gpu: Boolean = true) : AutoCloseable {
    private val landmarker: FaceLandmarker = try {
        create(context, if (gpu) Delegate.GPU else Delegate.CPU)
    } catch (e: RuntimeException) {
        Log.w(TAG, "GPU delegate unavailable, using CPU", e)
        create(context, Delegate.CPU)
    }
    private var lastMs = 0L

    /** The face in [upright], or null. Timestamps are forced to rise, as the model needs. */
    fun detect(upright: Bitmap, timestampNanos: Long): FaceFrame? {
        lastMs = maxOf(timestampNanos / 1_000_000, lastMs + 1)
        val result = landmarker.detectForVideo(BitmapImageBuilder(upright).build(), lastMs)
        val points = result.faceLandmarks().firstOrNull() ?: return null
        val blend = result.faceBlendshapes().orElse(null)?.firstOrNull().orEmpty().associate { it.categoryName() to it.score() }
        val m = result.facialTransformationMatrixes().orElse(null)?.firstOrNull() ?: return null
        // The pose matrix places the face well in front of the camera; its translation tells us the layout.
        val columnMajor = abs(m[14]) >= abs(m[11])
        fun r(row: Int, col: Int) = if (columnMajor) m[col * 4 + row] else m[row * 4 + col]
        // Camera axes: x right, y up, z toward the viewer; the face looks along its own +z.
        val (fx, fy, fz) = Triple(r(0, 2), r(1, 2), r(2, 2))
        return FaceFrame(
            points = points.map { Landmark(it.x(), it.y(), it.z()) },
            blendshapes = blend,
            yaw = Math.toDegrees(atan2(fx, fz).toDouble()).toFloat(),
            pitch = Math.toDegrees(atan2(fy, hypot(fx, fz)).toDouble()).toFloat(),
            roll = Math.toDegrees(atan2(r(0, 1), r(1, 1)).toDouble()).toFloat(),
        )
    }

    override fun close() = landmarker.close()

    private companion object {
        const val TAG = "FaceMesh"
        const val MODEL = "face_landmarker.task"

        fun create(context: Context, delegate: Delegate): FaceLandmarker = FaceLandmarker.createFromOptions(
            context,
            FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).setDelegate(delegate).build())
                .setRunningMode(RunningMode.VIDEO)
                .setNumFaces(1)
                .setOutputFaceBlendshapes(true)
                .setOutputFacialTransformationMatrixes(true)
                .build(),
        )
    }
}

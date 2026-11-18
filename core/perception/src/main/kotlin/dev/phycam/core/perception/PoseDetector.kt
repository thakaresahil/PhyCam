package dev.phycam.core.perception

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.PoseFrame

/** Pose found in one frame, with the upright frame size its normalised landmarks refer to. */
data class PoseDetection(val pose: PoseFrame?, val imageWidth: Int, val imageHeight: Int)

/** Runs the pose model on camera frames. Call from one thread only; close when done. */
class PoseDetector(context: Context) : AutoCloseable {

    private val landmarker: PoseLandmarker = try {
        create(context, Delegate.GPU)
    } catch (e: RuntimeException) {
        Log.w(TAG, "GPU delegate unavailable, using CPU", e)
        create(context, Delegate.CPU)
    }

    fun detect(image: ImageProxy): PoseDetection {
        val upright = image.toBitmap().rotate(image.imageInfo.rotationDegrees)
        val result = landmarker.detectForVideo(
            BitmapImageBuilder(upright).build(),
            image.imageInfo.timestamp / 1_000_000,
        )
        val pose = result.landmarks().firstOrNull()?.let { points ->
            PoseFrame(
                timestampNanos = image.imageInfo.timestamp,
                landmarks = points.map {
                    Landmark(it.x(), it.y(), it.z(), it.visibility().orElse(0f))
                },
            )
        }
        return PoseDetection(pose, upright.width, upright.height)
    }

    override fun close() = landmarker.close()

    private companion object {
        const val TAG = "PoseDetector"
        const val MODEL = "pose_landmarker_lite.task"

        fun create(context: Context, delegate: Delegate): PoseLandmarker =
            PoseLandmarker.createFromOptions(
                context,
                PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).setDelegate(delegate).build())
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumPoses(1)
                    .build(),
            )

        fun Bitmap.rotate(degrees: Int): Bitmap =
            if (degrees == 0) this
            else Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees.toFloat()) }, true)
    }
}

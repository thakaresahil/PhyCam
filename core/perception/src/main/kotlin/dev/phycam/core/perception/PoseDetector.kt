package dev.phycam.core.perception

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.PoseFrame
import java.nio.ByteOrder

/**
 * Pose found in one frame, with the upright frame size its normalised landmarks refer to, and the
 * person's shape as a coarse [maskWidth] × [maskHeight] mask (0 to 1), when the model gave one.
 */
class PoseDetection(
    val pose: PoseFrame?,
    val imageWidth: Int,
    val imageHeight: Int,
    val mask: FloatArray? = null,
    val maskWidth: Int = 0,
    val maskHeight: Int = 0,
)

/** Runs the pose model on camera frames. Call from one thread only; close when done. */
class PoseDetector(context: Context) : AutoCloseable {

    private val landmarker: PoseLandmarker = try {
        create(context, Delegate.GPU)
    } catch (e: RuntimeException) {
        Log.w(TAG, "GPU delegate unavailable, using CPU", e)
        create(context, Delegate.CPU)
    }

    /** [timestampNanos] must increase from call to call. */
    fun detect(upright: Bitmap, timestampNanos: Long): PoseDetection {
        val result = landmarker.detectForVideo(BitmapImageBuilder(upright).build(), timestampNanos / 1_000_000)
        val pose = result.landmarks().firstOrNull()?.let { points ->
            PoseFrame(
                timestampNanos = timestampNanos,
                landmarks = points.map {
                    Landmark(it.x(), it.y(), it.z(), it.visibility().orElse(0f))
                },
            )
        }
        if (pose == null) return PoseDetection(null, upright.width, upright.height)
        val image = result.segmentationMasks().orElse(null)?.firstOrNull()
            ?: return PoseDetection(pose, upright.width, upright.height)
        // Every MASK_STEP-th pixel is plenty for an outline and keeps the copy small.
        val full = ByteBufferExtractor.extract(image).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val w = image.width / MASK_STEP
        val h = image.height / MASK_STEP
        val mask = FloatArray(w * h) { k -> full.get((k / w) * MASK_STEP * image.width + (k % w) * MASK_STEP) }
        return PoseDetection(pose, upright.width, upright.height, mask, w, h)
    }

    override fun close() = landmarker.close()

    private companion object {
        const val TAG = "PoseDetector"
        const val MODEL = "pose_landmarker_full.task"
        const val MASK_STEP = 4

        fun create(context: Context, delegate: Delegate): PoseLandmarker =
            PoseLandmarker.createFromOptions(
                context,
                PoseLandmarker.PoseLandmarkerOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).setDelegate(delegate).build())
                    .setRunningMode(RunningMode.VIDEO)
                    .setNumPoses(1)
                    .setOutputSegmentationMasks(true)
                    .build(),
            )
    }
}

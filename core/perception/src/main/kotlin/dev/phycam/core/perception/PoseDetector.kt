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
        // Averaging MASK_STEP blocks keeps the copy small and turns the hard mask edge into a soft ramp,
        // so the traced outline runs smooth instead of in pixel stairs.
        val bytes = ByteBufferExtractor.extract(image).order(ByteOrder.nativeOrder())
        val floats = bytes.asFloatBuffer()
        // The vivo's GPU delegate returns RGBA bytes (mask in alpha) under a float label; the CPU path gives floats.
        // shortcut: sniffed from the values, since the image's format says float either way; drop if MediaPipe fixes it.
        val rgba = (0 until floats.limit() step 97).any { val f = floats.get(it); f.isNaN() || f < -0.01f || f > 1.01f }
        fun at(i: Int) = if (rgba) (bytes.get(i * 4 + 3).toInt() and 0xFF) / 255f else floats.get(i)
        val w = image.width / MASK_STEP
        val h = image.height / MASK_STEP
        val mask = FloatArray(w * h)
        for (y in 0 until h * MASK_STEP) for (x in 0 until w * MASK_STEP) {
            mask[(y / MASK_STEP) * w + x / MASK_STEP] += at(y * image.width + x)
        }
        val area = (MASK_STEP * MASK_STEP).toFloat()
        val soft = FloatArray(w * h) { k ->
            val (cx, cy) = k % w to k / w
            var sum = 0f
            for (dy in -1..1) for (dx in -1..1) sum += mask[(cy + dy).coerceIn(0, h - 1) * w + (cx + dx).coerceIn(0, w - 1)]
            sum / (9 * area)
        }
        return PoseDetection(pose, upright.width, upright.height, soft, w, h)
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

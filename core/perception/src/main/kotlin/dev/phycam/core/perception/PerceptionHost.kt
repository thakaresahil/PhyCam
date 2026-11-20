package dev.phycam.core.perception

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import dev.phycam.core.model.FaceFrame
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * One app-wide home for the pose, scene and face models, so camera switches and the review screen
 * don't reload them. Each model lives on one thread: pose on [poseThread], scene and face on
 * [sceneThread]; call them only from there. Loaded on first use, released [RELEASE_AFTER_MS] after the
 * app goes to the background, or at once on low memory.
 */
object PerceptionHost {
    val poseThread: ExecutorService = Executors.newSingleThreadExecutor()
    val sceneThread: ExecutorService = Executors.newSingleThreadExecutor()

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var pose: PoseDetector? = null
    private var scene: SceneSegmenter? = null
    private var face: FaceMesh? = null

    // Kept across loads: the pose model needs rising timestamps, and front and back cameras may use different clocks.
    private var lastPoseNanos = 0L

    fun init(context: Context) {
        app = context.applicationContext
    }

    /** Starts loading all three on their threads; GPU compilation takes seconds the first time. */
    fun warmUp() {
        poseThread.execute { poseDetector() }
        sceneThread.execute { segmenter() }
    }

    /** On [poseThread]. Timestamps are forced to rise. */
    fun detectPose(upright: Bitmap, timestampNanos: Long): PoseDetection {
        lastPoseNanos = maxOf(timestampNanos, lastPoseNanos + 1_000_000)
        return poseDetector().detect(upright, lastPoseNanos)
    }

    /** On [sceneThread]. */
    fun segmenter(): SceneSegmenter = scene ?: SceneSegmenter(app).also { scene = it }

    /** On [sceneThread]. */
    fun detectFace(upright: Bitmap, timestampNanos: Long): FaceFrame? = (face ?: FaceMesh(app).also { face = it }).detect(upright, timestampNanos)

    private fun poseDetector() = pose ?: PoseDetector(app).also { pose = it }

    private val release = Runnable { releaseNow() }

    fun onBackground() = main.postDelayed(release, RELEASE_AFTER_MS)

    fun onForeground() = main.removeCallbacks(release)

    /** Closes each model on its own thread, after any run already queued there. */
    fun releaseNow() {
        main.removeCallbacks(release)
        poseThread.execute {
            pose?.close()
            pose = null
        }
        sceneThread.execute {
            scene?.close()
            face?.close()
            scene = null
            face = null
        }
    }

    private const val RELEASE_AFTER_MS = 60_000L
}

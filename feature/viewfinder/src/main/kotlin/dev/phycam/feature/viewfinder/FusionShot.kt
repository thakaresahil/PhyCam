package dev.phycam.feature.viewfinder

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import dev.phycam.core.camera.ExposureStats
import dev.phycam.core.camera.fusionBurst
import dev.phycam.core.camera.saveBitmap
import dev.phycam.core.coach.SceneGrid
import dev.phycam.core.look.Finishing
import dev.phycam.core.look.Fusion
import dev.phycam.core.look.PersonMask
import dev.phycam.core.look.YuvFrame
import dev.phycam.core.perception.MultiClassSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext

/**
 * Fusion: a six-frame burst merged into one low-noise photo, tone mapped, finished by region (skin from
 * the selfie mattes, sky from the last [scene]) and saved. [onProgress] runs 0 to 1. Returns the photo
 * and how long the merge took after the last frame, in ms.
 */
internal suspend fun fusionShot(
    context: Context,
    capture: ImageCapture,
    camera: Camera,
    stats: ExposureStats,
    scene: SceneGrid?,
    onProgress: (Float) -> Unit,
): Pair<Uri?, Long> {
    val burst = capture.fusionBurst(context, camera, stats, FRAMES) { n -> onProgress(n * CAPTURE_SHARE / FRAMES) }
    var frames = burst.frames
    val rotation = burst.rotationDegrees
    return withContext(Dispatchers.Default) {
        val start = System.nanoTime()
        var pyramids = frames.map { Fusion.Pyramid(it) }
        val base = pyramids.indices.maxBy { pyramids[it].sharpness }
        // Skin mattes from the base frame, found while the merge runs.
        val skinJob = async { skinMask(context, frames[base], rotation) }
        val alignments = frames.indices.map { if (it == base) null else Fusion.align(frames[base], pyramids[base], frames[it], pyramids[it]) }
        pyramids = emptyList()
        onProgress(0.6f)
        val planes = Fusion.merge(frames, base, alignments)
        frames = emptyList() // let the frames go before finishing needs the memory
        Fusion.toneMap(planes, burst.underexposedEv)
        onProgress(0.8f)
        val skin = skinJob.await()
        Finishing.apply(planes, skin, scene?.let(::skyMask), rotation)
        onProgress(0.9f)
        val bitmap = Bitmap.createBitmap(planes.width, planes.height, Bitmap.Config.ARGB_8888)
        val band = IntArray(planes.width * YuvFrame.BAND)
        for (top in 0 until planes.height step YuvFrame.BAND) {
            val rows = minOf(YuvFrame.BAND, planes.height - top)
            planes.toArgb(top, rows, band)
            bitmap.setPixels(band, 0, planes.width, 0, top, planes.width, rows)
        }
        val uri = saveBitmap(context, bitmap, rotation)
        bitmap.recycle()
        uri to (System.nanoTime() - start) / 1_000_000
    }
}

private fun skinAt(face: PersonMask, body: PersonMask, i: Int): Float {
    val u = (i % face.width + 0.5f) / face.width
    val v = (i / face.width + 0.5f) / face.height
    return minOf(face.at(u, v) + body.at(u, v), 1f)
}

/** Face and body skin from the selfie mattes, run on a small upright copy of [frame] (turned [rotation] degrees). */
private fun skinMask(context: Context, frame: YuvFrame, rotation: Int): PersonMask {
    val turned = rotation == 90 || rotation == 270
    val uprightW = if (turned) frame.height else frame.width
    val uprightH = if (turned) frame.width else frame.height
    val scale = SEGMENT_SIDE.toFloat() / maxOf(uprightW, uprightH)
    val w = (uprightW * scale).toInt()
    val h = (uprightH * scale).toInt()
    val pixels = IntArray(w * h) { i ->
        val u = (i % w + 0.5f) / w
        val v = (i / w + 0.5f) / h
        val (su, sv) = when (rotation) {
            90 -> v to 1 - u
            180 -> 1 - u to 1 - v
            270 -> 1 - v to u
            else -> u to v
        }
        frame.argbAt((su * frame.width).toInt().coerceIn(0, frame.width - 1), (sv * frame.height).toInt().coerceIn(0, frame.height - 1))
    }
    val small = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    val m = MultiClassSegmenter(context).use { it.mattes(small) }
    small.recycle()
    return PersonMask(m.faceSkin.width, m.faceSkin.height, FloatArray(m.faceSkin.width * m.faceSkin.height) { i -> skinAt(m.faceSkin, m.bodySkin, i) })
}

private fun skyMask(scene: SceneGrid): PersonMask? {
    val sky = scene.names.indexOfFirst { it.substringBefore(',').trim() == "sky" }.takeIf { it >= 0 } ?: return null
    return PersonMask(scene.width, scene.height, FloatArray(scene.labels.size) { if ((scene.labels[it].toInt() and 0xFF) == sky) 1f else 0f }).blurred()
}

private const val FRAMES = 6
private const val CAPTURE_SHARE = 0.4f
private const val SEGMENT_SIDE = 512

package dev.phycam.feature.viewfinder

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.ImageCapture
import dev.phycam.core.camera.fusionBurst
import dev.phycam.core.camera.saveBitmap
import dev.phycam.core.coach.SceneGrid
import dev.phycam.core.gallery.PendingPhotos
import dev.phycam.core.look.Finishing
import dev.phycam.core.look.Fusion
import dev.phycam.core.look.PersonMask
import dev.phycam.core.look.YuvFrame
import dev.phycam.core.perception.MultiClassSegmenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Fusion: a six-frame burst merged into one low-noise photo, tone mapped and finished by region (skin
 * from the selfie mattes, sky from the last [scene]). The sharpest frame is saved at once and returned,
 * so the review can open; the merge then runs in the background and overwrites it, with the photo
 * listed in [PendingPhotos] until then. [onProgress] runs 0 to 1 over the capture.
 */
internal suspend fun fusionShot(context: Context, capture: ImageCapture, scene: SceneGrid?, onProgress: (Float) -> Unit): Uri? {
    val (frames, rotation) = capture.fusionBurst(FRAMES) { n -> onProgress(n.toFloat() / FRAMES) }
    return withContext(Dispatchers.Default) {
        val pyramids = frames.map { Fusion.Pyramid(it) }
        val base = pyramids.indices.maxBy { pyramids[it].sharpness }
        val first = bitmapOf(frames[base].width, frames[base].height) { x, y -> frames[base].argbAt(x, y) }
            .let { b -> saveBitmap(context, b, rotation).also { b.recycle() } } ?: return@withContext null
        PendingPhotos.add(first)
        PendingPhotos.scope.launch {
            try {
                // Skin mattes from the base frame, found while the merge runs.
                val skinJob = async { skinMask(context, frames[base], rotation) }
                val sky = scene?.let(::skyMask)
                val photo = try {
                    GpuFusion.finish(frames, base, pyramids, sky, rotation) { runBlocking { skinJob.await() } }
                } catch (e: Exception) {
                    // No ES 3.1 or a driver refusing a pass: the CPU path below gives the same photo, only slower.
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    null
                } ?: run {
                    val alignments = frames.indices.map { if (it == base) null else Fusion.align(frames[base], pyramids[base], frames[it], pyramids[it]) }
                    val planes = Fusion.merge(frames, base, alignments)
                    Fusion.toneMap(planes)
                    Finishing.apply(planes, skinJob.await(), sky, rotation)
                    bitmapOf(planes.width, planes.height) { x, y -> planes.argbAt(x, y) }
                }
                saveBitmap(context, photo, rotation, replace = first).also { photo.recycle() }
            } catch (e: Exception) {
                // An uncaught error here would take the app down; the sharp single frame stays as the photo.
                if (e is kotlinx.coroutines.CancellationException) throw e
            } finally {
                PendingPhotos.remove(first)
            }
        }
        first
    }
}

private inline fun bitmapOf(width: Int, height: Int, crossinline at: (Int, Int) -> Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val band = IntArray(width * YuvFrame.BAND)
    for (top in 0 until height step YuvFrame.BAND) {
        val rows = minOf(YuvFrame.BAND, height - top)
        for (i in 0 until width * rows) band[i] = at(i % width, top + i / width)
        bitmap.setPixels(band, 0, width, 0, top, width, rows)
    }
    return bitmap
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
private const val SEGMENT_SIDE = 512

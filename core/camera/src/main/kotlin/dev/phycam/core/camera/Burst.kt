package dev.phycam.core.camera

import android.content.ContentValues
import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import dev.phycam.core.look.YuvFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/** One burst still: its JPEG file in the app cache, and how far it must turn to stand upright. */
data class BurstShot(val file: File, val rotationDegrees: Int, val timestampNanos: Long)

/**
 * Takes [count] full-resolution stills back to back, kept in memory between shots and written to the
 * app cache, replacing the previous burst. [onShot] gets the number taken so far.
 */
suspend fun ImageCapture.burst(context: Context, count: Int, onShot: (Int) -> Unit): List<BurstShot> {
    val dir = File(context.cacheDir, "burst").apply { deleteRecursively(); mkdirs() }
    return (1..count).map { n ->
        val image = takeInMemory(context)
        val shot = withContext(Dispatchers.IO) {
            image.use {
                val buffer = it.planes[0].buffer
                val bytes = ByteArray(buffer.remaining()).also(buffer::get)
                val file = File(dir, "shot_$n.jpg").apply { writeBytes(bytes) }
                BurstShot(file, it.imageInfo.rotationDegrees, it.imageInfo.timestamp)
            }.also { shot ->
                // The in-memory JPEG is not turned upright; record the turn so viewers show it right.
                ExifInterface(shot.file.path).apply {
                    setAttribute(ExifInterface.TAG_ORIENTATION, exifOrientation(shot.rotationDegrees).toString())
                    saveAttributes()
                }
            }
        }
        onShot(n)
        shot
    }
}

/**
 * The Fusion burst: [count] full-size frames, all requested at once so the camera never waits on us,
 * each turned into planes as it arrives (YUV straight from the camera when bound for Fusion, so no
 * JPEG round trip). Returns the frames and how far they turn to stand upright.
 */
suspend fun ImageCapture.fusionBurst(count: Int, onShot: (Int) -> Unit): Pair<List<YuvFrame>, Int> {
    val converter = Executors.newSingleThreadExecutor()
    try {
        return suspendCancellableCoroutine { cont ->
            val frames = arrayOfNulls<YuvFrame>(count)
            var done = 0
            var rotation = 0
            var failed = false
            // Callbacks all run on the one converter thread, so these counters need no locking.
            repeat(count) { n ->
                takePicture(converter, object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        image.use {
                            rotation = it.imageInfo.rotationDegrees
                            if (!failed) frames[n] = it.toYuvFrame()
                        }
                        done++
                        onShot(done)
                        if (done == count && !failed) cont.resume(frames.map { f -> f!! } to rotation)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        if (!failed) {
                            failed = true
                            cont.resumeWithException(exception)
                        }
                    }
                })
            }
        }
    } finally {
        converter.shutdown()
    }
}

/** The image's crop as planes: copied straight from YUV, or decoded when the camera sent a JPEG. */
private fun ImageProxy.toYuvFrame(): YuvFrame {
    if (format == ImageFormat.JPEG) {
        val buffer = planes[0].buffer
        val bytes = ByteArray(buffer.remaining()).also(buffer::get)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        return YuvFrame.fromArgb(bitmap.width, bitmap.height) { top, rows, out -> bitmap.getPixels(out, 0, bitmap.width, 0, top, bitmap.width, rows) }
            .also { bitmap.recycle() }
    }
    val crop = cropRect
    val w = crop.width()
    val h = crop.height()
    val y = ByteArray(w * h)
    val yPlane = planes[0]
    val yBuffer = yPlane.buffer
    for (r in 0 until h) {
        yBuffer.position((crop.top + r) * yPlane.rowStride + crop.left)
        yBuffer.get(y, r * w, w)
    }
    val cw = (w + 1) / 2
    val ch = (h + 1) / 2
    fun chroma(plane: ImageProxy.PlaneProxy): ByteArray {
        val out = ByteArray(cw * ch)
        val buffer = plane.buffer
        val row = ByteArray(plane.rowStride)
        for (r in 0 until ch) {
            val start = (crop.top / 2 + r) * plane.rowStride
            val length = minOf(plane.rowStride, buffer.capacity() - start)
            buffer.position(start)
            buffer.get(row, 0, length)
            for (c in 0 until cw) out[r * cw + c] = row[(crop.left / 2 + c) * plane.pixelStride]
        }
        return out
    }
    return YuvFrame(w, h, y, chroma(planes[1]), chroma(planes[2]))
}

private suspend fun ImageCapture.takeInMemory(context: Context): ImageProxy = suspendCancellableCoroutine { cont ->
    takePicture(
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) = cont.resume(image)
            override fun onError(exception: ImageCaptureException) = cont.resumeWithException(exception)
        },
    )
}

private fun exifOrientation(degrees: Int) = when (degrees) {
    90 -> ExifInterface.ORIENTATION_ROTATE_90
    180 -> ExifInterface.ORIENTATION_ROTATE_180
    270 -> ExifInterface.ORIENTATION_ROTATE_270
    else -> ExifInterface.ORIENTATION_NORMAL
}

/**
 * Encodes [bitmap] as a JPEG tagged to turn [rotationDegrees] upright, and saves it to Pictures/PhyCam,
 * or over the photo at [replace] when given.
 */
fun saveBitmap(context: Context, bitmap: Bitmap, rotationDegrees: Int, replace: Uri? = null): Uri? {
    val file = File(context.cacheDir, "fusion_${System.nanoTime()}.jpg")
    try {
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, exifOrientation(rotationDegrees).toString())
            saveAttributes()
        }
        if (replace == null) return saveJpeg(context, file)
        return try {
            context.contentResolver.openOutputStream(replace, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            replace
        } catch (e: Exception) {
            null // the first version stays in the gallery
        }
    } finally {
        file.delete()
    }
}

private const val JPEG_QUALITY = 95

/** Copies a JPEG into Pictures/PhyCam. Returns its Uri, or null when it could not be saved. */
fun saveJpeg(context: Context, file: File): Uri? {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "PhyCam_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PhyCam")
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    return try {
        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        uri
    } catch (e: Exception) {
        resolver.delete(uri, null, null) // no half-written photo left in the gallery
        null
    }
}

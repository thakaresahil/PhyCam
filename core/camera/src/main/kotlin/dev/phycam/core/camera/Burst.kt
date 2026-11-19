package dev.phycam.core.camera

import android.content.ContentValues
import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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

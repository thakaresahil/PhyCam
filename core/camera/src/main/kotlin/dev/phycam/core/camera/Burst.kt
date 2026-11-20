package dev.phycam.core.camera

import android.content.ContentValues
import android.content.Context
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import dev.phycam.core.look.Fusion
import dev.phycam.core.look.YuvFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.log2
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

/** A Fusion burst: the frames, how far they turn to stand upright, and how many EV darker than the preview they came out. */
class FusionBurst(val frames: List<YuvFrame>, val rotationDegrees: Int, val underexposedEv: Float)

/**
 * The Fusion burst: [count] full-size frames at −0.7 EV, each decoded to planes as soon as it arrives;
 * exposure is put back afterwards. How much darker the frames really are is measured from their EXIF
 * against the preview's last exposure in [stats], since zero-shutter-lag frames may predate the change.
 */
suspend fun ImageCapture.fusionBurst(context: Context, camera: Camera, stats: ExposureStats, count: Int, onShot: (Int) -> Unit): FusionBurst {
    val previewLight = stats.exposureNanos.toDouble() * stats.iso
    val exposure = camera.cameraInfo.exposureState
    val previous = exposure.exposureCompensationIndex
    if (exposure.isExposureCompensationSupported) {
        val index = (-Fusion.EV / exposure.exposureCompensationStep.toFloat()).roundToInt()
        // The future only completes once auto-exposure settles, which never happens while the motion floor
        // has it switched off; don't let that hold the shot.
        withTimeoutOrNull(EV_SETTLE_MS) {
            camera.cameraControl.setExposureCompensationIndex(index.coerceIn(exposure.exposureCompensationRange.lower, exposure.exposureCompensationRange.upper)).await(context)
        }
    }
    try {
        var rotation = 0
        var frameLight = 0.0
        // Two decodes at a time: each full-size bitmap is about 48 MB.
        val decoder = Dispatchers.Default.limitedParallelism(2)
        val frames = coroutineScope {
            (1..count).map { n ->
                val bytes = takeInMemory(context).use {
                    rotation = it.imageInfo.rotationDegrees
                    val buffer = it.planes[0].buffer
                    ByteArray(buffer.remaining()).also(buffer::get)
                }
                ExifInterface(bytes.inputStream()).let { exif ->
                    frameLight += exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0.0) * 1e9 *
                        exif.getAttributeInt(ExifInterface.TAG_ISO_SPEED_RATINGS, 0) / count
                }
                onShot(n)
                async(decoder) {
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    YuvFrame.fromArgb(bitmap.width, bitmap.height) { top, rows, out -> bitmap.getPixels(out, 0, bitmap.width, 0, top, bitmap.width, rows) }
                        .also { bitmap.recycle() }
                }
            }.awaitAll()
        }
        val darker = if (previewLight > 0 && frameLight > 0) log2(previewLight / frameLight).toFloat() else 0f
        return FusionBurst(frames, rotation, darker.coerceIn(0f, Fusion.EV))
    } finally {
        if (exposure.isExposureCompensationSupported) camera.cameraControl.setExposureCompensationIndex(previous)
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

/** Encodes [bitmap] as a JPEG tagged to turn [rotationDegrees] upright, and saves it to Pictures/PhyCam. */
fun saveBitmap(context: Context, bitmap: Bitmap, rotationDegrees: Int): Uri? {
    val file = File(context.cacheDir, "fusion.jpg")
    try {
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, exifOrientation(rotationDegrees).toString())
            saveAttributes()
        }
        return saveJpeg(context, file)
    } finally {
        file.delete()
    }
}

private const val JPEG_QUALITY = 95
private const val EV_SETTLE_MS = 1_000L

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

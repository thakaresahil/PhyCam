package dev.phycam.core.camera

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.core.content.ContextCompat

/** Saves a full-resolution JPEG to Pictures/PhyCam. [onResult] gets the photo's Uri, or null on failure. */
fun ImageCapture.saveToGallery(context: Context, onResult: (Uri?) -> Unit) {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "PhyCam_${System.currentTimeMillis()}.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PhyCam")
        }
    }
    val output = ImageCapture.OutputFileOptions.Builder(
        context.contentResolver,
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        values,
    ).setMetadata(ImageCapture.Metadata().apply { isReversedHorizontal = false }) // selfies save as others see you, not mirrored
        .build()
    takePicture(
        output,
        ContextCompat.getMainExecutor(context),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(results: ImageCapture.OutputFileResults) = onResult(results.savedUri)
            override fun onError(exception: ImageCaptureException) = onResult(null)
        },
    )
}

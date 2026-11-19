package dev.phycam.core.gallery

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi

/** Decodes a photo upright (ImageDecoder applies EXIF rotation), at most [maxSide] pixels on its long side. */
@RequiresApi(Build.VERSION_CODES.P)
fun loadPhoto(context: Context, uri: Uri, maxSide: Int = Int.MAX_VALUE): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = true
        val longSide = maxOf(info.size.width, info.size.height)
        if (longSide > maxSide) {
            decoder.setTargetSize(info.size.width * maxSide / longSide, info.size.height * maxSide / longSide)
        }
    }

/**
 * Applies [edit] to every pixel in place. It gets the ARGB pixel and its normalised position (0 to 1).
 */
fun Bitmap.editPixels(edit: (argb: Int, u: Float, v: Float) -> Int) {
    val row = IntArray(width)
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        val v = (y + 0.5f) / height
        for (x in row.indices) row[x] = edit(row[x], (x + 0.5f) / width, v)
        setPixels(row, 0, width, 0, y, width, 1)
    }
}

/**
 * Saves an edited copy of the photo at [original] to Pictures/PhyCam, leaving the original untouched.
 * Returns the copy's Uri, or null if it could not be written. Call off the main thread.
 */
@RequiresApi(Build.VERSION_CODES.P)
fun saveEditedCopy(context: Context, original: Uri, suffix: String, edit: (argb: Int, u: Float, v: Float) -> Int): Uri? {
    val bitmap = loadPhoto(context, original)
    bitmap.editPixels(edit)

    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "PhyCam_${System.currentTimeMillis()}_$suffix.jpg")
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PhyCam")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val copy = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
    val written = resolver.openOutputStream(copy)?.use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) } ?: false
    bitmap.recycle()
    if (!written) {
        resolver.delete(copy, null, null)
        return null
    }
    resolver.update(copy, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    return copy
}

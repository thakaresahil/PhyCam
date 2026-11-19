package dev.phycam.core.gallery

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import dev.phycam.core.look.Lut
import dev.phycam.core.look.PersonMask
import dev.phycam.core.look.applyProtected

/**
 * Saves a copy of the photo at [original] with [lut] applied, keeping skin inside [person] natural, next to it in Pictures/PhyCam, and leaves
 * the original untouched. Returns the copy's Uri, or null if it could not be written. Call off the main thread.
 */
@RequiresApi(Build.VERSION_CODES.P)
fun saveLookCopy(context: Context, original: Uri, lut: Lut, lookName: String, person: PersonMask?): Uri? {
    val resolver = context.contentResolver
    // ImageDecoder applies the EXIF rotation, so the copy is upright without its own EXIF.
    val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, original)) { decoder, _, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.isMutableRequired = true
    }
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        val v = y / bitmap.height.toFloat()
        for (x in row.indices) {
            row[x] = if (person == null) lut.apply(row[x]) else lut.applyProtected(row[x], person.at(x / bitmap.width.toFloat(), v))
        }
        bitmap.setPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
    }

    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "PhyCam_${System.currentTimeMillis()}_$lookName.jpg")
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

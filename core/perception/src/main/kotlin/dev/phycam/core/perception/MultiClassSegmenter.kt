package dev.phycam.core.perception

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import dev.phycam.core.look.Mattes
import dev.phycam.core.look.PersonMask
import java.nio.ByteOrder

/** Hair, face skin, body skin, clothes and person mattes for a still photo (MediaPipe selfie multi-class). */
class MultiClassSegmenter(context: Context) : AutoCloseable {
    private val segmenter = ImageSegmenter.createFromOptions(
        context,
        ImageSegmenter.ImageSegmenterOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
            .setRunningMode(RunningMode.IMAGE)
            .setOutputConfidenceMasks(true)
            .setOutputCategoryMask(false)
            .build(),
    )

    /** Mattes for [photo], run on a copy at most [side] pixels on its long side. */
    fun mattes(photo: Bitmap, side: Int = 512): Mattes {
        val scale = side.toFloat() / maxOf(photo.width, photo.height)
        val small = if (scale < 1) Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt(), (photo.height * scale).toInt(), true) else photo
        val images = segmenter.segment(BitmapImageBuilder(small).build()).confidenceMasks().get()
        if (small !== photo) small.recycle()
        val w = images[0].width
        val h = images[0].height
        fun values(i: Int) = ByteBufferExtractor.extract(images[i]).order(ByteOrder.nativeOrder()).asFloatBuffer()
            .let { b -> FloatArray(b.remaining()).also { b.get(it) } }
        fun mask(i: Int) = PersonMask(w, h, values(i))
        // Model classes: 0 background, 1 hair, 2 body skin, 3 face skin, 4 clothes, 5 other.
        // Background confidence tops out near 0.92, so 1 − background is rescaled to reach 0 off the person.
        val person = PersonMask(w, h, values(0).also { v -> for (i in v.indices) v[i] = ((1 - v[i] - FLOOR) / (1 - FLOOR)).coerceIn(0f, 1f) })
        return Mattes(person = person, hair = mask(1), faceSkin = mask(3), bodySkin = mask(2), clothes = mask(4))
    }

    override fun close() = segmenter.close()

    private companion object {
        const val MODEL = "selfie_multiclass_256x256.tflite"
        const val FLOOR = 0.085f
    }
}

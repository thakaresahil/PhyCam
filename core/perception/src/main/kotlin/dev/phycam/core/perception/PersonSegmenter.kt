package dev.phycam.core.perception

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imagesegmenter.ImageSegmenter
import dev.phycam.core.look.PersonMask
import java.nio.ByteOrder

/** A soft-edged person mask for a still photo, for studio light and skin protection. */
class PersonSegmenter(context: Context) : AutoCloseable {
    private val segmenter = ImageSegmenter.createFromOptions(
        context,
        ImageSegmenter.ImageSegmenterOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build())
            .setRunningMode(RunningMode.IMAGE)
            .setOutputConfidenceMasks(true)
            .setOutputCategoryMask(false)
            .build(),
    )

    fun mask(photo: Bitmap): PersonMask {
        val result = segmenter.segment(BitmapImageBuilder(photo).build())
        // The last confidence mask is the person class.
        val image = result.confidenceMasks().get().last()
        val floats = ByteBufferExtractor.extract(image).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val values = FloatArray(floats.remaining()).also { floats.get(it) }
        return PersonMask(image.width, image.height, values).blurred().blurred()
    }

    override fun close() = segmenter.close()

    private companion object {
        const val MODEL = "selfie_segmenter.tflite"
    }
}

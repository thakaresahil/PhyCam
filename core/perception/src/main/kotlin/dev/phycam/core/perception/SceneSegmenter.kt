package dev.phycam.core.perception

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.LiteRtException

/** Class index (0 to 149, ADE20K labels) for each cell of a [width] × [height] grid over the frame. */
class Segmentation(val width: Int, val height: Int, val labels: ByteArray, val names: List<String>) {
    /** Share of the frame covered by each class, largest first. */
    fun coverage(): List<Pair<String, Float>> {
        val counts = IntArray(names.size)
        for (b in labels) counts[b.toInt() and 0xFF]++
        return counts.indices.filter { counts[it] > 0 }
            .map { names[it] to counts[it].toFloat() / labels.size }
            .sortedByDescending { it.second }
    }
}

/** Labels walls, floors, stairs, railings, trees, sky and 144 other ADE20K classes in a frame. */
class SceneSegmenter(context: Context) : AutoCloseable {
    private val names = context.assets.open(LABELS).bufferedReader().readLines()
    var usesGpu = true
        private set
    private val model: CompiledModel = try {
        CompiledModel.create(context.assets, MODEL, CompiledModel.Options(Accelerator.GPU))
    } catch (e: LiteRtException) {
        Log.w(TAG, "GPU unavailable, using CPU", e)
        usesGpu = false
        CompiledModel.create(context.assets, MODEL, CompiledModel.Options(Accelerator.CPU))
    }
    private val inputs = model.createInputBuffers()
    private val outputs = model.createOutputBuffers()
    private val pixels = IntArray(SIZE * SIZE)
    private val rgb = FloatArray(SIZE * SIZE * 3)

    fun segment(upright: Bitmap): Segmentation {
        // shortcut: squashes the frame to a square, fine for coverage; crop or pad once we place props.
        Bitmap.createScaledBitmap(upright, SIZE, SIZE, true).getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        for ((i, p) in pixels.withIndex()) {
            rgb[i * 3] = (p shr 16 and 0xFF) / 255f
            rgb[i * 3 + 1] = (p shr 8 and 0xFF) / 255f
            rgb[i * 3 + 2] = (p and 0xFF) / 255f
        }
        inputs[0].writeFloat(rgb)
        model.run(inputs, outputs)
        val logits = outputs[0].readFloat()

        val labels = ByteArray(OUT * OUT)
        for (cell in labels.indices) {
            val base = cell * CLASSES
            var best = 0
            for (c in 1 until CLASSES) if (logits[base + c] > logits[base + best]) best = c
            labels[cell] = best.toByte()
        }
        return Segmentation(OUT, OUT, labels, names)
    }

    override fun close() {
        inputs.forEach { it.close() }
        outputs.forEach { it.close() }
        model.close()
    }

    private companion object {
        const val TAG = "SceneSegmenter"
        const val MODEL = "segformer_b0_ade20k.tflite"
        const val LABELS = "ade20k_labels.txt"
        const val SIZE = 512
        const val OUT = 128
        const val CLASSES = 150
    }
}

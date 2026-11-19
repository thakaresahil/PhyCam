package dev.phycam.core.look

/** Where the person is, as a [size] × [size] grid over the frame, 0 (not a person) to 1. */
class PersonMask(val size: Int, private val values: FloatArray) {
    /** Nearest grid cell for normalised frame coordinates (0 to 1). */
    fun at(u: Float, v: Float): Float {
        if (u !in 0f..1f || v !in 0f..1f) return 0f
        val x = (u * size).toInt().coerceAtMost(size - 1)
        val y = (v * size).toInt().coerceAtMost(size - 1)
        return values[y * size + x]
    }

    /** The mask as ARGB pixels with the mask in alpha, for the preview shader. */
    fun toAlphaPixels(): IntArray = IntArray(values.size) { (values[it] * 255f + 0.5f).toInt() shl 24 }

    companion object {
        /** From a segmentation grid of class indices, marking [personClass] cells. */
        fun fromLabels(labels: ByteArray, size: Int, personClass: Int) =
            PersonMask(size, FloatArray(labels.size) { if ((labels[it].toInt() and 0xFF) == personClass) 1f else 0f })
    }
}

/**
 * How skin-like a colour is, 0 to 1, from the YCbCr range that covers light to dark skin. Soft edges
 * keep the protection from switching on and off between neighbouring pixels.
 * The preview shader repeats this formula; keep the two in step.
 */
fun skinLikelihood(argb: Int): Float {
    val r = (argb shr 16 and 0xFF) / 255f
    val g = (argb shr 8 and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val cb = -0.168736f * r - 0.331264f * g + 0.5f * b + 0.5f
    val cr = 0.5f * r - 0.418688f * g - 0.081312f * b + 0.5f
    return smoothstep(0.50f, 0.54f, cr) * (1 - smoothstep(0.66f, 0.70f, cr)) *
        smoothstep(0.28f, 0.32f, cb) * (1 - smoothstep(0.50f, 0.54f, cb))
}

/** How much of the original colour is kept on fully protected skin. */
const val SKIN_KEEP = 0.7f

/** Applies the look, keeping skin inside the person area close to its original colour. */
fun Lut.applyProtected(argb: Int, person: Float): Int {
    val graded = apply(argb)
    val keep = person * skinLikelihood(argb) * SKIN_KEEP
    if (keep <= 0f) return graded
    fun mix(shift: Int) = ((graded shr shift and 0xFF) * (1 - keep) + (argb shr shift and 0xFF) * keep + 0.5f).toInt()
    return (argb and 0xFF000000.toInt()) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

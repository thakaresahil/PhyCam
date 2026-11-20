package dev.phycam.core.look

/** Soft maps from the multi-class selfie model, each 0 to 1 over the photo; [person] = 1 − background. */
class Mattes(val person: PersonMask, val hair: PersonMask, val faceSkin: PersonMask, val bodySkin: PersonMask, val clothes: PersonMask)

/** Where the person is, as a [width] × [height] grid over the frame, 0 (not a person) to 1. */
class PersonMask(val width: Int, val height: Int, internal val values: FloatArray) {
    init {
        require(values.size == width * height) { "Mask needs ${width * height} values, got ${values.size}" }
    }

    /** Bilinear sample at normalised frame coordinates (0 to 1); 0 outside the frame. */
    fun at(u: Float, v: Float): Float {
        if (u !in 0f..1f || v !in 0f..1f) return 0f
        val x = (u * width - 0.5f).coerceIn(0f, width - 1f)
        val y = (v * height - 0.5f).coerceIn(0f, height - 1f)
        val x0 = x.toInt().coerceAtMost(width - 2).coerceAtLeast(0)
        val y0 = y.toInt().coerceAtMost(height - 2).coerceAtLeast(0)
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val fx = x - x0
        val fy = y - y0
        fun p(cx: Int, cy: Int) = values[cy * width + cx]
        val top = p(x0, y0) + (p(x1, y0) - p(x0, y0)) * fx
        val bottom = p(x0, y1) + (p(x1, y1) - p(x0, y1)) * fx
        return top + (bottom - top) * fy
    }

    /** A copy with a 3 × 3 box blur, to soften the stair-steps of a low-resolution mask. */
    fun blurred(): PersonMask {
        val out = FloatArray(values.size)
        for (y in 0 until height) for (x in 0 until width) {
            var sum = 0f
            var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val cx = x + dx
                val cy = y + dy
                if (cx in 0 until width && cy in 0 until height) {
                    sum += values[cy * width + cx]
                    n++
                }
            }
            out[y * width + x] = sum / n
        }
        return PersonMask(width, height, out)
    }

    /** The mask as ARGB pixels with the mask in alpha, for the preview shader. */
    fun toAlphaPixels(): IntArray = IntArray(values.size) { (values[it].coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 24 }

    companion object {
        /** From a square segmentation grid of class indices, marking [personClass] cells. */
        fun fromLabels(labels: ByteArray, size: Int, personClass: Int) =
            PersonMask(size, size, FloatArray(labels.size) { if ((labels[it].toInt() and 0xFF) == personClass) 1f else 0f })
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

/**
 * Applies the look, keeping skin inside the person area close to its original colour. [skin] defaults to
 * a colour guess; pass a skin matte when there is one.
 */
fun Lut.applyProtected(argb: Int, person: Float, skin: Float = skinLikelihood(argb)): Int {
    val graded = apply(argb)
    val keep = person * skin * SKIN_KEEP
    if (keep <= 0f) return graded
    fun mix(shift: Int) = ((graded shr shift and 0xFF) * (1 - keep) + (argb shr shift and 0xFF) * keep + 0.5f).toInt()
    return (argb and 0xFF000000.toInt()) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

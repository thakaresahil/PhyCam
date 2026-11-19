package dev.phycam.core.look

/**
 * A 3D lookup table: the look sampled on a [size]³ grid, so the GPU preview and the saved photo
 * use exactly the same colours.
 */
class Lut(val size: Int, private val rgb: FloatArray) {

    /** Applies the table to one ARGB pixel with trilinear interpolation; alpha is kept. */
    fun apply(argb: Int): Int {
        val max = size - 1
        val r = (argb shr 16 and 0xFF) * max / 255f
        val g = (argb shr 8 and 0xFF) * max / 255f
        val b = (argb and 0xFF) * max / 255f
        val r0 = r.toInt().coerceAtMost(max - 1); val fr = r - r0
        val g0 = g.toInt().coerceAtMost(max - 1); val fg = g - g0
        val b0 = b.toInt().coerceAtMost(max - 1); val fb = b - b0
        var out = argb and 0xFF000000.toInt()
        for (ch in 0..2) {
            fun at(dr: Int, dg: Int, db: Int) = rgb[(((b0 + db) * size + g0 + dg) * size + r0 + dr) * 3 + ch]
            fun lerp(a: Float, c: Float, t: Float) = a + (c - a) * t
            val v = lerp(
                lerp(lerp(at(0, 0, 0), at(1, 0, 0), fr), lerp(at(0, 1, 0), at(1, 1, 0), fr), fg),
                lerp(lerp(at(0, 0, 1), at(1, 0, 1), fr), lerp(at(0, 1, 1), at(1, 1, 1), fr), fg),
                fb,
            )
            out = out or ((v * 255f + 0.5f).toInt().coerceIn(0, 255) shl (16 - ch * 8))
        }
        return out
    }

    /**
     * The table as an opaque ARGB image [size]² wide and [size] tall: blue picks the square,
     * red runs across it, green runs down. This is the layout the preview shader reads.
     */
    fun toStrip(): IntArray = IntArray(size * size * size) { i ->
        val x = i % (size * size)
        val y = i / (size * size)
        val b = x / size
        val r = x % size
        val base = ((b * size + y) * size + r) * 3
        fun byte(v: Float) = (v * 255f + 0.5f).toInt().coerceIn(0, 255)
        (0xFF shl 24) or (byte(rgb[base]) shl 16) or (byte(rgb[base + 1]) shl 8) or byte(rgb[base + 2])
    }

    companion object {
        const val SIZE = 33

        fun of(look: LookPreset, size: Int = SIZE): Lut {
            val data = FloatArray(size * size * size * 3)
            val max = (size - 1).toFloat()
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                val out = look.transform(floatArrayOf(r / max, g / max, b / max))
                out.copyInto(data, ((b * size + g) * size + r) * 3)
            }
            return Lut(size, data)
        }
    }
}

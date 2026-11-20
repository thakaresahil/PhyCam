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
        // Plain arithmetic, no local functions: this runs once per pixel of a full-size save.
        val i000 = ((b0 * size + g0) * size + r0) * 3
        val dr = 3
        val dg = size * 3
        val db = size * size * 3
        for (ch in 0..2) {
            val i = i000 + ch
            val c00 = rgb[i] + (rgb[i + dr] - rgb[i]) * fr
            val c10 = rgb[i + dg] + (rgb[i + dg + dr] - rgb[i + dg]) * fr
            val c01 = rgb[i + db] + (rgb[i + db + dr] - rgb[i + db]) * fr
            val c11 = rgb[i + db + dg] + (rgb[i + db + dg + dr] - rgb[i + db + dg]) * fr
            val c0 = c00 + (c10 - c00) * fg
            val c1 = c01 + (c11 - c01) * fg
            val v = c0 + (c1 - c0) * fb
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

/**
 * AGSL for preview shaders: `applyLut` reads the [Lut.toStrip] image (blue squares, red across, green
 * down), blending the two nearest blue squares; `skinColour` is [skinLikelihood]. The host shader
 * declares `uniform shader lut; uniform float size;`.
 */
const val LUT_AGSL = """
float skinColour(float3 c) {
    float cb = -0.168736 * c.r - 0.331264 * c.g + 0.5 * c.b + 0.5;
    float cr = 0.5 * c.r - 0.418688 * c.g - 0.081312 * c.b + 0.5;
    return smoothstep(0.50, 0.54, cr) * (1.0 - smoothstep(0.66, 0.70, cr)) *
        smoothstep(0.28, 0.32, cb) * (1.0 - smoothstep(0.50, 0.54, cb));
}

half3 applyLut(half3 c) {
    float3 v = clamp(float3(c), 0.0, 1.0) * (size - 1.0);
    float b0 = floor(v.b);
    float b1 = min(b0 + 1.0, size - 1.0);
    half3 lo = lut.eval(float2(b0 * size + v.r + 0.5, v.g + 0.5)).rgb;
    half3 hi = lut.eval(float2(b1 * size + v.r + 0.5, v.g + 0.5)).rgb;
    return mix(lo, hi, half(v.b - b0));
}
"""

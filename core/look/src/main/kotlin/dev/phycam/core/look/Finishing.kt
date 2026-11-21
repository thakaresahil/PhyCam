package dev.phycam.core.look

import java.util.stream.IntStream
import kotlin.math.exp

/**
 * Per-region finishing for a saved photo: skin gets a slightly stronger edge-preserving denoise and no sharpening,
 * the background a light one plus a fine unsharp mask, and sky a curve that keeps cloud detail.
 * [skin] and [sky] are upright masks; the planes are turned [rotation] degrees from upright.
 */
object Finishing {
    fun apply(p: Planes, skin: PersonMask?, sky: PersonMask?, rotation: Int) {
        val w = p.width
        val h = p.height
        val gw = (w + 3) / 4
        val gh = (h + 3) / 4
        val skinGrid = skin?.let { maskGrid(it, rotation, w, h) }
        val skyGrid = sky?.let { maskGrid(it, rotation, w, h) }
        fun mask(g: FloatArray?, x: Int, y: Int) = if (g == null) 0f else sampleGrid(g, gw, gh, (x + 0.5f) / (gw * 4), (y + 0.5f) / (gh * 4))
        val tmp = FloatArray(w * h)

        // Bilateral denoise, run as a row pass then a column pass (an approximation that is 7× cheaper).
        IntStream.range(0, h).parallel().forEach { y ->
            for (x in 0 until w) tmp[y * w + x] = bilateral(p.y, y * w, x, w, 1, mask(skinGrid, x, y))
        }
        IntStream.range(0, h).parallel().forEach { y ->
            for (x in 0 until w) p.y[y * w + x] = bilateral(tmp, x, y, h, w, mask(skinGrid, x, y))
        }

        // Fine unsharp mask away from skin and sky, then the sky curve.
        IntStream.range(0, h).parallel().forEach { y ->
            for (x in 0 until w) {
                var s = 0f
                for (k in -2..2) s += p.y[y * w + (x + k).coerceIn(0, w - 1)] * SHARP_KERNEL[k + 2]
                tmp[y * w + x] = s
            }
        }
        IntStream.range(0, h).parallel().forEach { y ->
            for (x in 0 until w) {
                val i = y * w + x
                val skinW = mask(skinGrid, x, y)
                val skyW = mask(skyGrid, x, y)
                var blur = 0f
                for (k in -2..2) blur += tmp[(y + k).coerceIn(0, h - 1) * w + x] * SHARP_KERNEL[k + 2]
                var l = p.y[i] + SHARP_AMOUNT * (1 - skinW) * (1 - skyW) * (p.y[i] - blur)
                l -= SKY_PULL * skyW * ((l - SKY_FROM) / (1 - SKY_FROM)).coerceIn(0f, 1f)
                p.y[i] = l.coerceIn(0f, 1f)
            }
        }

        // Chroma noise is the blotchy kind; a 3 × 3 average at half size clears it without softening edges.
        val cw = p.chromaWidth
        val ch = p.chromaHeight
        p.u.copyInto(tmp)
        boxInto(tmp, p.u, cw, ch)
        p.v.copyInto(tmp)
        boxInto(tmp, p.v, cw, ch)
    }

    /** [m] resampled onto a quarter-size grid ((w + 3) / 4 × (h + 3) / 4) in the planes' own orientation, read bilinear so it never steps. */
    fun maskGrid(m: PersonMask, rotation: Int, w: Int, h: Int): FloatArray {
        val gw = (w + 3) / 4
        val gh = (h + 3) / 4
        return FloatArray(gw * gh) { i ->
            val u = (i % gw * 4 + 2f) / w
            val v = (i / gw * 4 + 2f) / h
            when (rotation) {
                90 -> m.at(1 - v, u)
                180 -> m.at(1 - u, 1 - v)
                270 -> m.at(v, 1 - u)
                else -> m.at(u, v)
            }
        }
    }

    /** Bilateral filter of one sample along a line: [start] + [at] × [stride] in [src], the line [n] long. */
    private fun bilateral(src: FloatArray, start: Int, at: Int, n: Int, stride: Int, skin: Float): Float {
        val centre = src[start + at * stride]
        var sum = 0f
        var total = 0f
        val skinLut = SKIN_RANGE_LUT
        val bgLut = BG_RANGE_LUT
        val spatial = SPATIAL
        for (k in -RADIUS..RADIUS) {
            var j = at + k
            if (j < 0) j = 0 else if (j >= n) j = n - 1
            val v = src[start + j * stride]
            val diff = v - centre
            var d = ((if (diff < 0) -diff else diff) * LUT_SCALE).toInt()
            if (d >= LUT_SIZE) d = LUT_SIZE - 1
            val bg = bgLut[d]
            val wt = spatial[k + RADIUS] * (bg + (skinLut[d] - bg) * skin)
            sum += v * wt
            total += wt
        }
        return sum / total
    }

    private fun boxInto(src: FloatArray, out: FloatArray, w: Int, h: Int) {
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f
            for (dy in -1..1) for (dx in -1..1) s += src[(y + dy).coerceIn(0, h - 1) * w + (x + dx).coerceIn(0, w - 1)]
            out[y * w + x] = s / 9
        }
    }

    const val RADIUS = 3
    private const val SPATIAL_SIGMA = 3f
    const val SKIN_RANGE = 0.04f
    // Only the noise the merge left: wider ranges flatten texture into blotches.
    const val BACKGROUND_RANGE = 0.03f
    const val LUT_SIZE = 512
    const val LUT_SCALE = 512f
    const val SHARP_AMOUNT = 0.4f
    const val SKY_PULL = 0.1f
    const val SKY_FROM = 0.8f
    val SPATIAL = FloatArray(2 * RADIUS + 1) { exp(-((it - RADIUS) * (it - RADIUS)) / (2 * SPATIAL_SIGMA * SPATIAL_SIGMA)) }
    private val SKIN_RANGE_LUT = FloatArray(LUT_SIZE) { exp(-((it / LUT_SCALE) * (it / LUT_SCALE)) / (2 * SKIN_RANGE * SKIN_RANGE)) }
    private val BG_RANGE_LUT = FloatArray(LUT_SIZE) { exp(-((it / LUT_SCALE) * (it / LUT_SCALE)) / (2 * BACKGROUND_RANGE * BACKGROUND_RANGE)) }

    /** Gaussian, sigma 1.2 px, five taps. */
    val SHARP_KERNEL = FloatArray(5) { exp(-((it - 2) * (it - 2)) / (2 * 1.2f * 1.2f)) }.let { k -> val s = k.sum(); FloatArray(5) { k[it] / s } }
}

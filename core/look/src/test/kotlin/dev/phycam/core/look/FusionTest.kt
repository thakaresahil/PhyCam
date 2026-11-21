package dev.phycam.core.look

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.sqrt
import kotlin.random.Random

class FusionTest {
    private val w = 256
    private val h = 192

    /** Random blobs on a 12 px grid, smoothly interpolated: texture with no repeating pattern. */
    private val blobs = Random(42).let { r -> FloatArray(40 * 40) { r.nextFloat() } }

    private fun texture(x: Int, y: Int): Float {
        val gx = (x + 200) / 12f
        val gy = (y + 200) / 12f
        val x0 = gx.toInt(); val y0 = gy.toInt()
        val fx = gx - x0; val fy = gy - y0
        fun at(i: Int, j: Int) = blobs[(j % 40) * 40 + i % 40]
        val top = at(x0, y0) * (1 - fx) + at(x0 + 1, y0) * fx
        val bottom = at(x0, y0 + 1) * (1 - fx) + at(x0 + 1, y0 + 1) * fx
        return 60f + 120f * (top + (bottom - top) * fy)
    }

    /** The texture shifted by ([dx], [dy]) with noise of [noise] levels, grey chroma, and an optional bright block. */
    private fun frame(seed: Int, dx: Int = 0, dy: Int = 0, noise: Float = 6f, block: Pair<Int, Int>? = null): YuvFrame {
        val random = Random(seed)
        fun scene(x: Int, y: Int): Float {
            if (block != null && x in block.first until block.first + 40 && y in block.second until block.second + 40) return 240f
            return texture(x - dx, y - dy)
        }
        val y = ByteArray(w * h) { i -> (scene(i % w, i / w) + (random.nextFloat() - 0.5f) * 2 * noise).toInt().coerceIn(0, 255).toByte() }
        val c = ByteArray(((w + 1) / 2) * ((h + 1) / 2)) { 128.toByte() }
        return YuvFrame(w, h, y, c, c.copyOf())
    }

    @Test
    fun `alignment finds a whole-frame shift`() {
        val a = Fusion.align(frame(1), frame(2, dx = 7, dy = -5))

        val mid = (a.tilesY / 2) * a.tilesX + a.tilesX / 2
        // Full-size refinement reads every 4th pixel, so on soft, noisy texture it lands within a pixel.
        assertThat(a.dx[mid]).isIn(6..8)
        assertThat(a.dy[mid]).isIn(-6..-4)
        assertThat(a.weightAt(w / 2, h / 2)).isGreaterThan(0.3f)
    }

    @Test
    fun `a thin line on a flat wall stays single in a still burst`() {
        // Mostly flat tiles used to drift on noise and lay the line down twice.
        fun wall(seed: Int): YuvFrame {
            val random = Random(seed)
            val y = ByteArray(w * h) { i -> ((if (i % w in 120..122) 160f else 100f) + (random.nextFloat() - 0.5f) * 12f).toInt().toByte() }
            val c = ByteArray(((w + 1) / 2) * ((h + 1) / 2)) { 128.toByte() }
            return YuvFrame(w, h, y, c, c.copyOf())
        }
        val frames = (0 until 6).map { wall(20 + it) }
        val merged = Fusion.merge(frames, 0, frames.map { Fusion.align(frames[0], it) })

        for (row in 20 until h - 20 step 10) {
            assertThat(merged.y[row * w + 121] * 255).isGreaterThan(145f)
            for (x in listOf(116, 118, 124, 126)) assertThat(merged.y[row * w + x] * 255).isLessThan(110f)
        }
    }

    @Test
    fun `merging six noisy frames cuts noise by more than 30 percent`() {
        val frames = (0 until 6).map { frame(10 + it, noise = 12f) }
        val alignments = frames.map { Fusion.align(frames[0], it) }
        val merged = Fusion.merge(frames, 0, alignments)
        val clean = frame(99, noise = 0f)

        fun error(values: (Int) -> Float): Float {
            var sq = 0.0
            for (i in 0 until w * h) sq += ((values(i) - (clean.y[i].toInt() and 0xFF)).toDouble()).let { it * it }
            return sqrt(sq / (w * h)).toFloat()
        }
        val single = error { (frames[0].y[it].toInt() and 0xFF).toFloat() }
        val fused = error { merged.y[it] * 255 }
        assertThat(fused).isLessThan(single * 0.7f)
    }

    @Test
    fun `a moving block keeps the base frame instead of ghosting`() {
        val base = frame(1, block = 64 to 64)
        val others = (2..6).map { frame(it, block = 160 to 100) }
        val frames = listOf(base) + others
        val merged = Fusion.merge(frames, 0, frames.map { Fusion.align(base, it) })

        // Where the block sat in the base frame it stays bright; where it moved to, no bright ghost appears.
        assertThat(merged.y[(84) * w + 84] * 255).isGreaterThan(200f)
        assertThat(merged.y[(120) * w + 180] * 255).isLessThan(190f)
    }

    @Test
    fun `frames that cannot be aligned stay out of the merge`() {
        // Nothing lines up (a fast swing, here a negative), so σ from the median would let every frame in.
        val base = frame(1, noise = 2f)
        val frames = listOf(base) + (2..6).map { frame(it, noise = 2f).let { f -> YuvFrame(w, h, ByteArray(w * h) { i -> (255 - (f.y[i].toInt() and 0xFF)).toByte() }, f.u, f.v) } }
        val merged = Fusion.merge(frames, 0, frames.map { Fusion.align(base, it) })

        var diff = 0.0
        for (i in 0 until w * h) diff += kotlin.math.abs(merged.y[i] * 255 - (base.y[i].toInt() and 0xFF))
        assertThat(diff / (w * h)).isLessThan(4.0)
    }

    @Test
    fun `the tone curve is monotonic, keeps black and rolls off highlights`() {
        assertThat(Fusion.curve(0f)).isEqualTo(0f)
        var last = 0f
        for (i in 1..200) {
            val v = Fusion.curve(i / 100f)
            assertThat(v).isAtLeast(last)
            last = v
        }
        assertThat(Fusion.curve(2f)).isLessThan(1f)
    }
}

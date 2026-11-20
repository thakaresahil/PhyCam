package dev.phycam.core.look

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.random.Random

class GuidedFilterTest {
    private val w = 64
    private val h = 32

    @Test
    fun `a hard step edge guided by the same step stays a step`() {
        val step = FloatArray(w * h) { if (it % w < w / 2) 0f else 1f }

        val out = guidedFilter(step, step, w, h)

        val row = 10 * w
        assertThat(out[row + w / 2 - 1]).isLessThan(0.05f)
        assertThat(out[row + w / 2]).isGreaterThan(0.95f)
    }

    @Test
    fun `a noisy alpha next to a smooth guide gets smoother`() {
        val random = Random(1)
        val noisy = FloatArray(w * h) { 0.5f + (random.nextFloat() - 0.5f) * 0.4f }
        val guide = FloatArray(w * h) { (it % w) / w.toFloat() * 0.2f + 0.4f }

        val out = guidedFilter(noisy, guide, w, h)

        assertThat(roughness(out)).isLessThan(roughness(noisy) * 0.3f)
    }

    private fun roughness(a: FloatArray): Float {
        var sum = 0f
        for (y in 0 until h) for (x in 1 until w) sum += kotlin.math.abs(a[y * w + x] - a[y * w + x - 1])
        return sum / (h * (w - 1))
    }
}

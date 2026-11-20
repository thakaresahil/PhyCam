package dev.phycam.core.look

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.sqrt
import kotlin.random.Random

class FinishingTest {
    private val w = 64
    private val h = 64

    private fun planes(value: (Int, Int) -> Float) =
        Planes(w, h, FloatArray(w * h) { value(it % w, it / w) }, FloatArray(32 * 32), FloatArray(32 * 32))

    private fun std(a: FloatArray): Float {
        val mean = a.average()
        return sqrt(a.sumOf { (it - mean) * (it - mean) } / a.size).toFloat()
    }

    @Test
    fun `a flat noisy patch gets quieter`() {
        val random = Random(3)
        val p = planes { _, _ -> 0.4f + (random.nextFloat() - 0.5f) * 0.05f }
        val before = std(p.y)

        Finishing.apply(p, skin = null, sky = null, rotation = 0)

        assertThat(std(p.y)).isLessThan(before * 0.6f)
    }

    @Test
    fun `a strong edge survives the denoise`() {
        val p = planes { x, _ -> if (x < 32) 0.2f else 0.8f }

        Finishing.apply(p, skin = null, sky = null, rotation = 0)

        assertThat(p.y[10 * w + 30]).isLessThan(0.25f)
        assertThat(p.y[10 * w + 33]).isGreaterThan(0.75f)
    }

    @Test
    fun `sky highlights come down and the rest of the sky does not`() {
        val sky = PersonMask(1, 1, floatArrayOf(1f))
        val p = planes { x, _ -> if (x < 32) 1f else 0.5f }

        Finishing.apply(p, skin = null, sky = sky, rotation = 0)

        assertThat(p.y[10 * w + 10]).isWithin(0.01f).of(0.9f)
        assertThat(p.y[10 * w + 50]).isWithin(0.01f).of(0.5f)
    }
}

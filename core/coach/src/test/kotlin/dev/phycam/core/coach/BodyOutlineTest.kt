package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.hypot

class BodyOutlineTest {
    @Test
    fun `a filled disc is traced along its rim`() {
        val n = 40
        val mask = FloatArray(n * n) { k -> if (hypot(k % n + 0.5f - 20f, k / n + 0.5f - 20f) < 10f) 1f else 0f }
        val segments = maskOutline(mask, n, n)

        assertThat(segments.size).isGreaterThan(4 * 40)
        for (p in segments.indices step 2) {
            assertThat(hypot(segments[p] * n - 20f, segments[p + 1] * n - 20f).toDouble()).isWithin(1.0).of(10.0)
        }
    }
}

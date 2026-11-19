package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.Box
import org.junit.jupiter.api.Test
import kotlin.random.Random

class PromptModeTest {
    @Test
    fun `about 25 prompts, each card line five words or fewer`() {
        assertThat(PROMPTS.size).isAtLeast(25)
        for (p in PROMPTS) assertThat(p.screen.split(' ').size).isAtMost(5)
    }

    @Test
    fun `a wall scene gets a wall prompt, an empty one a prompt that suits anywhere`() {
        repeat(20) {
            assertThat(pickPrompt(mapOf("wall" to 0.4f), Random(it)).tags).contains("wall")
            assertThat(pickPrompt(mapOf("ceiling" to 0.4f), Random(it)).tags).isEmpty()
        }
    }

    @Test
    fun `sharp detail scores higher than a flat patch`() {
        val w = 32
        val checker = IntArray(w * w) { if ((it % w + it / w) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF000000.toInt() }
        val flat = IntArray(w * w) { 0xFF808080.toInt() }
        val all = Box(0f, 0f, 1f, 1f)

        assertThat(laplacianVariance(checker, w, w, all)).isGreaterThan(1000f)
        assertThat(laplacianVariance(flat, w, w, all)).isEqualTo(0f)
    }

    @Test
    fun `the sharpest well-matched frame wins`() {
        val frames = listOf(
            BurstFrame(match = 0.9f, sharpness = 20f), // matched but blurred
            BurstFrame(match = 0.85f, sharpness = 100f), // matched and sharp
            BurstFrame(match = 0.3f, sharpness = 110f), // sharp, wrong pose
            BurstFrame(match = null, sharpness = 120f), // no one in frame
        )
        assertThat(pickBest(frames)).isEqualTo(1)
    }

    @Test
    fun `closed eyes lose to open ones of the same pose`() {
        val frames = listOf(BurstFrame(0.9f, 100f, eyesOpen = false), BurstFrame(0.9f, 90f, eyesOpen = true))
        assertThat(pickBest(frames)).isEqualTo(1)
    }

    @Test
    fun `a blink holds the auto-shutter back until the eyes open`() {
        val shutter = AutoShutter()
        val s = 1_000_000_000L
        shutter.update(0.95f, 0)
        assertThat(shutter.update(0.95f, s, blinking = true)).isFalse()
        assertThat(shutter.update(0.95f, s + s / 10)).isTrue()
    }

    @Test
    fun `auto-shutter fires once per pose and re-arms only below 70 percent`() {
        val shutter = AutoShutter()
        val s = 1_000_000_000L
        fun at(score: Float, t: Long) = shutter.update(score, t)

        assertThat(at(0.95f, 0)).isFalse()
        assertThat(at(0.95f, s)).isTrue()
        assertThat(at(0.95f, 3 * s)).isFalse()
        assertThat(at(0.8f, 4 * s)).isFalse()
        assertThat(at(0.95f, 5 * s)).isFalse() // dipped, but never under 70%
        assertThat(at(0.95f, 7 * s)).isFalse()
        at(0.6f, 8 * s)
        assertThat(at(0.92f, 9 * s)).isFalse()
        assertThat(at(0.92f, 10 * s)).isTrue()
    }
}

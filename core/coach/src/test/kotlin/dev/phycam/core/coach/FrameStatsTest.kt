package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.Box
import dev.phycam.core.model.FaceFrame
import org.junit.jupiter.api.Test
import kotlin.random.Random

class FrameStatsTest {
    private val w = 120
    private val h = 160

    private fun grey(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    private fun image(pixel: (Int, Int) -> Int) = IntArray(w * h) { pixel(it % w, it / w) }

    @Test
    fun `a face lit from the left has the brighter left cheek`() {
        val argb = image { x, _ -> grey(if (x < w / 2) 200 else 50) }
        val light = FrameStats(argb, w, h).faceLight(FaceFrame(mesh(), emptyMap(), 0f, 0f, 0f), null)
        assertThat(light.leftCheek.y).isGreaterThan(3 * light.rightCheek.y)
        assertThat(light.lightSide()).isEqualTo(Edge.LEFT)
        assertThat(light.ring).isNull()
        assertThat(light.clipped).isEqualTo(0f)
    }

    @Test
    fun `a noisy left border is a busy edge, a calm frame has none`() {
        val random = Random(1)
        val noisy = image { x, _ -> grey(if (x < w / 14) random.nextInt(256) else 128) }
        assertThat(FrameStats(noisy, w, h).busyEdge()).isEqualTo(Edge.LEFT)
        assertThat(FrameStats(image { _, _ -> grey(128) }, w, h).busyEdge()).isNull()
    }

    @Test
    fun `a dark pole on a bright sky is a vertical line`() {
        val argb = image { x, _ -> grey(if (x in 70..73) 30 else 220) }
        val x = FrameStats(argb, w, h).verticalLine(Box(0.4f, 0.1f, 0.7f, 0.4f))
        assertThat(x!!).isWithin(0.03f).of(70f / w)
        assertThat(FrameStats(image { _, _ -> grey(220) }, w, h).verticalLine(Box(0.4f, 0.1f, 0.7f, 0.4f))).isNull()
    }
}

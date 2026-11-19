package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class AnalysisPaceTest {
    private val ms = 1_000_000L

    @Test
    fun `a cool phone with someone in frame runs at full speed`() {
        assertThat(analysisPace(thermalStatus = 0, nobodyForNanos = 0)).isEqualTo(AnalysisPace(0, 500 * ms))
    }

    @Test
    fun `the hotter the phone, the slower the models`() {
        val paces = (0..4).map { analysisPace(it, nobodyForNanos = 0) }

        assertThat(paces.map { it.poseNanos }).isInOrder()
        assertThat(paces.map { it.sceneNanos }).isInOrder()
        assertThat(paces.map { it.faceNanos }).isInOrder()
        assertThat(analysisPace(3, 0).sceneNanos).isEqualTo(Long.MAX_VALUE)
        assertThat(analysisPace(3, 0).faceNanos).isEqualTo(Long.MAX_VALUE)
    }

    @Test
    fun `an empty frame slows both models but never speeds up a hot phone`() {
        val idle = analysisPace(thermalStatus = 0, nobodyForNanos = 5_000 * ms)
        assertThat(idle.poseNanos).isEqualTo(250 * ms)
        assertThat(idle.sceneNanos).isEqualTo(2_000 * ms)

        assertThat(analysisPace(thermalStatus = 3, nobodyForNanos = 5_000 * ms).sceneNanos).isEqualTo(Long.MAX_VALUE)
    }
}

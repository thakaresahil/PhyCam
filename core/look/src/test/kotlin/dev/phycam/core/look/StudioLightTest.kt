package dev.phycam.core.look

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class StudioLightTest {
    private val grey = (0xFF shl 24) or (100 shl 16) or (100 shl 8) or 100
    private fun red(c: Int) = c shr 16 and 0xFF

    @Test
    fun `off changes nothing`() {
        assertThat(StudioLight.OFF.apply(grey, person = 1f)).isEqualTo(grey)
    }

    @Test
    fun `studio brightens the subject and dims the background`() {
        assertThat(red(StudioLight.STUDIO.apply(grey, person = 1f))).isGreaterThan(100)
        assertThat(red(StudioLight.STUDIO.apply(grey, person = 0f))).isLessThan(100)
    }

    @Test
    fun `stage turns the background black and blends at soft edges`() {
        assertThat(StudioLight.STAGE.apply(grey, person = 0f) and 0xFFFFFF).isEqualTo(0)
        val edge = red(StudioLight.STAGE.apply(grey, person = 0.5f))
        assertThat(edge).isGreaterThan(0)
        assertThat(edge).isLessThan(red(StudioLight.STAGE.apply(grey, person = 1f)))
    }

    @Test
    fun `stage mono is grey`() {
        val colour = (0xFF shl 24) or (200 shl 16) or (90 shl 8) or 40
        val out = StudioLight.STAGE_MONO.apply(colour, person = 1f)

        assertThat(out shr 16 and 0xFF).isEqualTo(out and 0xFF)
    }
}

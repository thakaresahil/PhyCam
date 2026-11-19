package dev.phycam.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class LensStateTest {
    private val lens = LensState(focalMm = 5.6f, sensorWidthMm = 6.4f, sensorHeightMm = 4.8f, zoom = 1f)

    @Test
    fun `focal length in pixels for a known sensor`() {
        assertThat(lens.focalPx(480, 360)).isWithin(0.01f).of(420f)
        // Upright portrait frame of the same sensor: the long side still maps to the sensor's long side.
        assertThat(lens.focalPx(360, 480)).isWithin(0.01f).of(420f)
        assertThat(lens.copy(zoom = 2f).focalPx(480, 360)).isWithin(0.01f).of(840f)
    }

    @Test
    fun `35 mm equivalent`() {
        assertThat(lens.eq35).isWithin(0.5f).of(30f)
    }
}

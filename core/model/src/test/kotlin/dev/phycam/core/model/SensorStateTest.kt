package dev.phycam.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SensorStateTest {
    @Test
    fun `upright phone is level`() {
        val state = SensorState.fromGravity(0f, 9.81f, 0f)
        assertThat(state.rollDegrees).isWithin(0.01f).of(0f)
        assertThat(state.isUpright).isTrue()
    }

    @Test
    fun `phone turned clockwise has positive roll`() {
        // Turned 10° clockwise: gravity's "up" leans toward the device's -x side.
        val state = SensorState.fromGravity(-9.81f * 0.17365f, 9.81f * 0.98481f, 0f)
        assertThat(state.rollDegrees).isWithin(0.1f).of(10f)
    }

    @Test
    fun `phone lying flat is not upright`() {
        assertThat(SensorState.fromGravity(0f, 0.2f, 9.8f).isUpright).isFalse()
    }

    @Test
    fun `screen tipped toward the sky points the back camera down`() {
        // Top of the phone leaned 10° away from the photographer: gravity's "up" gains a +z part.
        val state = SensorState.fromGravity(0f, 9.81f * 0.98481f, 9.81f * 0.17365f)
        assertThat(state.cameraTiltDegrees).isWithin(0.1f).of(-10f)
    }
}

package dev.phycam.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SessionFrameTest {
    @Test
    fun `round-trips a frame with a body`() {
        val pose = PoseFrame(42L, BodyPart.entries.map { Landmark(it.ordinal / 33f, 0.25f, -0.1f, 0.9f) })
        val frame = SessionFrame(42L, SensorState(rollDegrees = 1.5f, pitchDegrees = -3f), pose)

        assertThat(SessionFrame.decode(frame.encode())).isEqualTo(frame)
    }

    @Test
    fun `round-trips a frame without a body`() {
        val frame = SessionFrame(7L, SensorState(rollDegrees = 0f, pitchDegrees = 0f), pose = null)

        assertThat(SessionFrame.decode(frame.encode())).isEqualTo(frame)
    }
}

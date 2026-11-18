package dev.phycam.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PoseFrameTest {
    @Test
    fun `looks up landmarks by body part`() {
        val landmarks = BodyPart.entries.map { Landmark(x = it.ordinal / 100f, y = 0.5f) }
        val frame = PoseFrame(timestampNanos = 0L, landmarks = landmarks)

        assertThat(frame[BodyPart.LEFT_KNEE].x).isEqualTo(BodyPart.LEFT_KNEE.ordinal / 100f)
    }

    @Test
    fun `rejects a frame with the wrong number of landmarks`() {
        assertThrows<IllegalArgumentException> {
            PoseFrame(timestampNanos = 0L, landmarks = listOf(Landmark(0f, 0f)))
        }
    }
}

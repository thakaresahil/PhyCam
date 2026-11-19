package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import dev.phycam.testing.fixtures.Sensors
import org.junit.jupiter.api.Test

class HoldRulesTest {
    private val body = List(33) { Landmark(0.5f, 0.5f) }

    @Test
    fun `a shaking phone is told to hold still`() {
        fun cues(shake: Float) = HoldRule().evaluate(CoachInput(body, 480, 640, Sensors.level.copy(shake = shake), null, null, setOf(Stage.HOLD), 0)).map { it.cue }
        assertThat(cues(0.5f)).containsExactly("Hold still")
        assertThat(cues(0.1f)).isEmpty()
    }

    @Test
    fun `body speed in frame heights per second`() {
        val moved = body.map { it.copy(y = it.y + 0.05f) }
        assertThat(bodySpeed(body, moved, 0.75f, 100_000_000L)!!).isWithin(1e-4f).of(0.5f)
        assertThat(bodySpeed(body, moved, 0.75f, 0L)).isNull()
    }
}

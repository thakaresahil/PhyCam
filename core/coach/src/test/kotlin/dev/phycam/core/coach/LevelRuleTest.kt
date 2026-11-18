package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.CueKind
import dev.phycam.testing.fixtures.Sensors
import org.junit.jupiter.api.Test

class LevelRuleTest {
    private val rule = LevelRule()

    @Test
    fun `stays quiet when the horizon is within tolerance`() {
        assertThat(rule.evaluate(Sensors.rolled(0.4f))).isNull()
        assertThat(rule.evaluate(Sensors.rolled(-0.5f))).isNull()
    }

    @Test
    fun `asks to level when the phone is tilted`() {
        val cue = rule.evaluate(Sensors.rolled(-3f))

        assertThat(cue?.kind).isEqualTo(CueKind.LEVEL)
        assertThat(cue?.value).isEqualTo(-3f)
    }
}

package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.Finding
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import dev.phycam.core.model.StageStatus
import dev.phycam.testing.fixtures.Sensors
import org.junit.jupiter.api.Test

class CoachEngineTest {
    private val ms = 1_000_000L
    private val body = List(33) { Landmark(0.5f, 0.5f) }

    /** A rule that reports whatever the test sets. */
    private class Fake(override val stage: Stage) : Rule {
        var findings: List<Finding> = emptyList()
        override fun evaluate(input: CoachInput) = findings
    }

    private val placement = Fake(Stage.PLACEMENT)
    private val bodyRule = Fake(Stage.BODY)
    private val engine = CoachEngine(listOf(placement, bodyRule))

    private fun at(t: Long, enabled: Set<Stage> = Stage.entries.toSet()) =
        engine.update(CoachInput(body, 480, 640, Sensors.level, null, null, enabled, t * ms))

    private fun finding(stage: Stage, key: String, severity: Float) = Finding(stage, key, severity, key)

    @Test
    fun `stage order wins over severity`() {
        placement.findings = listOf(finding(Stage.PLACEMENT, "low", 0.2f))
        bodyRule.findings = listOf(finding(Stage.BODY, "high", 0.9f))
        at(0)
        assertThat(at(600).active?.key).isEqualTo("low")
    }

    @Test
    fun `a later stage cannot lock while an earlier one is coaching`() {
        placement.findings = listOf(finding(Stage.PLACEMENT, "step back", 0.7f))
        for (t in 0L..3000L step 100) at(t)
        placement.findings = emptyList()
        bodyRule.findings = listOf(finding(Stage.BODY, "knee", 0.5f))
        at(3100)
        assertThat(at(3600).active?.key).isEqualTo("knee")
    }

    @Test
    fun `a finding shows only after holding half a second`() {
        placement.findings = listOf(finding(Stage.PLACEMENT, "a", 0.5f))
        assertThat(at(0).active).isNull()
        assertThat(at(400).active).isNull()
        assertThat(at(500).active?.key).isEqualTo("a")
    }

    @Test
    fun `a stage locks after 0_8 s clean`() {
        assertThat(at(0).stages[Stage.PLACEMENT]).isEqualTo(StageStatus.WAITING)
        assertThat(at(700).stages[Stage.PLACEMENT]).isEqualTo(StageStatus.WAITING)
        assertThat(at(800).stages[Stage.PLACEMENT]).isEqualTo(StageStatus.DONE)
    }

    @Test
    fun `a locked stage reopens only after 1_5 s at severity 0_7 or more`() {
        at(0)
        at(800)
        placement.findings = listOf(finding(Stage.PLACEMENT, "minor", 0.5f))
        for (t in 900L..4000L step 100) assertThat(at(t).active).isNull()

        placement.findings = listOf(finding(Stage.PLACEMENT, "major", 0.8f))
        assertThat(at(4100).active).isNull()
        assertThat(at(5500).active).isNull()
        val state = at(5600)
        assertThat(state.active?.key).isEqualTo("major")
        assertThat(state.stages[Stage.PLACEMENT]).isEqualTo(StageStatus.ACTIVE)
    }

    @Test
    fun `a finding flickering every 100 ms never shows`() {
        for (t in 0L until 3000L step 100) {
            placement.findings = if (t / 100 % 2 == 0L) listOf(finding(Stage.PLACEMENT, "flicker", 0.9f)) else emptyList()
            assertThat(at(t).active).isNull()
        }
    }

    @Test
    fun `disabled stages never speak`() {
        placement.findings = listOf(finding(Stage.PLACEMENT, "a", 0.9f))
        val only = setOf(Stage.BODY)
        at(0, only)
        val state = at(1000, only)
        assertThat(state.active).isNull()
        assertThat(state.speak).isNull()
        assertThat(state.stages[Stage.PLACEMENT]).isEqualTo(StageStatus.OFF)
        assertThat(state.stages[Stage.LIGHT]).isEqualTo(StageStatus.OFF)
    }

    @Test
    fun `the same words are not spoken again within four seconds`() {
        placement.findings = listOf(finding(Stage.PLACEMENT, "a", 0.5f))
        at(0)
        assertThat(at(500).speak).isEqualTo("a")
        placement.findings = listOf(finding(Stage.PLACEMENT, "b", 0.5f))
        at(600)
        assertThat(at(1100).speak).isEqualTo("b")
        placement.findings = listOf(finding(Stage.PLACEMENT, "a", 0.5f))
        at(1200)
        assertThat(at(1700).speak).isNull()
        assertThat(at(4500).speak).isEqualTo("a")
    }

    @Test
    fun `nobody in frame shows nothing and locks nothing`() {
        placement.findings = listOf(finding(Stage.PLACEMENT, "a", 0.9f))
        for (t in 0L..2000L step 100) {
            val state = engine.update(CoachInput(null, 480, 640, Sensors.level, null, null, Stage.entries.toSet(), t * ms))
            assertThat(state.active).isNull()
            assertThat(state.stages[Stage.PLACEMENT]).isEqualTo(StageStatus.WAITING)
        }
    }
}

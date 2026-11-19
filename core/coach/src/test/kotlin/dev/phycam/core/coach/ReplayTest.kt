package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.CueKind
import dev.phycam.core.model.Stage
import dev.phycam.testing.fixtures.Sessions
import org.junit.jupiter.api.Test

class ReplayTest {
    // Recorded on the vivo test phone: one person in a room, phone held about 2.5° off level.
    private val frames = Sessions.load("phone_room_10s.txt")

    @Test
    fun `real session replays in order with a body in almost every frame`() {
        assertThat(frames.size).isGreaterThan(200)
        assertThat(frames.map { it.timestampNanos }).isInStrictOrder()
        assertThat(frames.count { it.pose != null }).isAtLeast(frames.size - 2)
    }

    @Test
    fun `level rule asks to straighten the tilted phone`() {
        val cues = frames.mapNotNull { LevelRule().evaluate(it.sensors) }

        assertThat(cues.size).isGreaterThan(frames.size / 2)
        assertThat(cues.map { it.kind }.toSet()).containsExactly(CueKind.LEVEL)
    }

    @Test
    fun `body rules settle on known cues without flicker`() {
        val engine = CoachEngine(listOf(BodyRules()))
        val shown = frames.map { f ->
            engine.update(CoachInput(f.pose?.landmarks, 480, 640, f.sensors, null, null, setOf(Stage.BODY), f.timestampNanos)).active?.cue
        }

        assertThat(shown.filterNotNull().toSet()).isNotEmpty()
        assertThat(BODY_CHECKS.map { it.cue }).containsAtLeastElementsIn(shown.filterNotNull().toSet())
        assertThat(shown.zipWithNext().count { (a, b) -> a != b }).isAtMost(6)
    }
}

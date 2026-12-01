package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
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
    fun `a straight standing leg reads straight despite the model's depth`() {
        // Recorded on the vivo with the full pose model: a person standing about 2.5 m away, legs straight.
        val standing = Sessions.load("standing_knee_foot_25s.txt").mapNotNull { it.pose?.landmarks }
        val knees = standing.mapNotNull { Body(it, 0.75f).angle(BodyPart.LEFT_HIP, BodyPart.LEFT_KNEE, BodyPart.LEFT_ANKLE) }

        assertThat(knees.size).isGreaterThan(300)
        assertThat(knees.count { it > 165f }).isAtLeast(knees.size * 9 / 10)
    }

    @Test
    fun `level hips in a photo held 14 degrees off level still read as even weight`() {
        val frames = Sessions.load("standing_knee_foot_25s.txt").filter { it.pose != null }
        val even = frames.count { f -> Body(f.pose!!.landmarks, 0.75f, f.sensors.rollDegrees).tilt(BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP) < 3f }

        assertThat(even).isAtLeast(frames.size * 8 / 10)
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

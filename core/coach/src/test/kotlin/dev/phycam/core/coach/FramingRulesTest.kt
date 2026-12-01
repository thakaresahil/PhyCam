package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.FaceLight
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import dev.phycam.core.model.Tone
import dev.phycam.testing.fixtures.Sensors
import org.junit.jupiter.api.Test

class FramingRulesTest {
    /** A half-body shot: head and shoulders shifted down by [dy], hips just in frame. */
    private fun half(dy: Float = 0f): List<Landmark> {
        fun at(x: Float, y: Float) = Landmark(x, y + dy, 0f, 1f)
        val points = mapOf(
            BodyPart.NOSE to at(0.5f, 0.3f), BodyPart.LEFT_EYE to at(0.53f, 0.28f), BodyPart.RIGHT_EYE to at(0.47f, 0.28f),
            BodyPart.LEFT_EAR to at(0.56f, 0.29f), BodyPart.RIGHT_EAR to at(0.44f, 0.29f),
            BodyPart.LEFT_SHOULDER to at(0.62f, 0.45f), BodyPart.RIGHT_SHOULDER to at(0.38f, 0.45f),
            BodyPart.LEFT_HIP to at(0.57f, 0.75f), BodyPart.RIGHT_HIP to at(0.43f, 0.75f),
        )
        return BodyPart.entries.map { points[it] ?: Landmark(0.5f, 0.5f, 0f, 0f) }
    }

    private fun keys(pose: List<Landmark>, scene: SceneGrid? = null, light: FaceLight? = null, edge: Edge? = null, line: Float? = null) =
        FramingRules().evaluate(
            CoachInput(pose, 480, 640, Sensors.level, null, null, setOf(Stage.FRAMING), 0, light = light, scene = scene, busyEdge = edge, lineAboveHead = line),
        ).map { it.cue }

    @Test
    fun `eyes on the upper third with room above pass`() {
        assertThat(keys(half())).isEmpty()
    }

    @Test
    fun `headroom and eye line`() {
        assertThat(keys(half(dy = 0.2f))).containsExactly("Less space above the head", "Tilt down a little")
        assertThat(keys(half(dy = -0.21f))).containsExactly("Leave space above the head", "Tilt up a little")
    }

    @Test
    fun `a pole growing out of the head, from the scene or a line`() {
        // A 10 × 10 grid with a pole column at x 0.55, from the top down to the head.
        val labels = ByteArray(100) { if (it % 10 == 5 && it / 10 < 3) 1 else 0 }
        val scene = SceneGrid(10, 10, labels, listOf("wall", "pole"))
        assertThat(keys(half(), scene)).containsExactly("Step right, pole behind head")
        assertThat(keys(half(), line = 0.45f)).containsExactly("Step left, pole behind head")
    }

    @Test
    fun `a cluttered background with a plain wall to one side asks the photographer to step`() {
        // 60 × 60 grid: a plain wall on the left third, striped shelves everywhere else.
        val n = 60
        val labels = ByteArray(n * n) { if (it % n < n / 3) 0 else if ((it / n) % 2 == 0) 1 else 2 }
        val scene = SceneGrid(n, n, labels, listOf("wall", "shelf", "book"))
        // Stepping right brings the wall on the left in behind the subject.
        assertThat(keys(half(), scene)).contains("Step right, cleaner background")
        assertThat(keys(half(), SceneGrid(n, n, ByteArray(n * n), listOf("wall")))).isEmpty()
    }

    @Test
    fun `flat separation and busy edge`() {
        val light = FaceLight(Tone(0.5f, 0.5f, 0.5f), Tone(0.5f, 0.5f, 0.5f), 0.5f, 0.5f, 0.6f, 0.3f, face = 0.5f, ring = 0.52f, clipped = 0f)
        assertThat(keys(half(), light = light)).containsExactly("Step away from the wall")
        assertThat(keys(half(), edge = Edge.LEFT)).containsExactly("Busy edge on the left")
    }
}

package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.BodyPart.LEFT_ANKLE
import dev.phycam.core.model.BodyPart.LEFT_EAR
import dev.phycam.core.model.BodyPart.LEFT_ELBOW
import dev.phycam.core.model.BodyPart.LEFT_HIP
import dev.phycam.core.model.BodyPart.LEFT_KNEE
import dev.phycam.core.model.BodyPart.LEFT_SHOULDER
import dev.phycam.core.model.BodyPart.LEFT_WRIST
import dev.phycam.core.model.BodyPart.NOSE
import dev.phycam.core.model.BodyPart.RIGHT_ANKLE
import dev.phycam.core.model.BodyPart.RIGHT_EAR
import dev.phycam.core.model.BodyPart.RIGHT_ELBOW
import dev.phycam.core.model.BodyPart.RIGHT_HIP
import dev.phycam.core.model.BodyPart.RIGHT_KNEE
import dev.phycam.core.model.BodyPart.RIGHT_SHOULDER
import dev.phycam.core.model.BodyPart.RIGHT_WRIST
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import dev.phycam.testing.fixtures.Sensors
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

class BodyRulesTest {
    private fun failing(pose: List<Landmark>) = BODY_CHECKS.filter { it.fails(Body(pose, ASPECT)) == true }.map { it.key }

    @Test
    fun `a relaxed, angled, weight-shifted stance passes every check`() {
        assertThat(failing(pose())).isEmpty()
    }

    @ParameterizedTest
    @MethodSource("cases")
    fun `each check fails on its own problem`(key: String, changes: Map<BodyPart, Landmark>) {
        assertThat(failing(pose(changes))).contains(key)
    }

    @Test
    fun `square-on locked knees hear the knee first, then the turn`() {
        val rules = BodyRules()
        fun cue(changes: Map<BodyPart, Landmark>) =
            rules.evaluate(CoachInput(pose(changes), 480, 640, Sensors.level, null, null, setOf(Stage.BODY), 0))?.single()?.cue

        assertThat(cue(SQUARE + LOCKED)).isEqualTo("Soften one knee")
        assertThat(cue(SQUARE)).isEqualTo("Turn your body slightly")
    }

    @Test
    fun `a knee bent toward the lens counts as softened`() {
        val towardLens = LOCKED + (RIGHT_KNEE to Landmark(0.45f, 0.76f, z = -0.08f))
        assertThat(failing(pose(towardLens))).doesNotContain("body.knees.locked")
    }

    @Test
    fun `a far-off template keeps the general rules quiet`() {
        val target = pose(SQUARE).map { it.copy(x = 1 - it.x, y = it.y * 0.3f) }
        val input = CoachInput(pose(SQUARE + LOCKED), 480, 640, Sensors.level, null, target, setOf(Stage.BODY), 0)

        assertThat(BodyRules().evaluate(input)).isNull()
    }

    @Test
    fun `pass rate counts only checks that can be judged`() {
        assertThat(bodyPassRate(pose(), ASPECT)).isEqualTo(1f)
        assertThat(bodyPassRate(pose(SQUARE), ASPECT)!!).isLessThan(1f)
        assertThat(bodyPassRate(List(33) { Landmark(0.5f, 0.5f, visibility = 0f) }, ASPECT)).isNull()
    }

    companion object {
        private const val ASPECT = 0.75f

        /** A standing subject seen from the front, already posed well; [changes] break one thing at a time. */
        private val GOOD = mapOf(
            NOSE to Landmark(0.5f, 0.21f), LEFT_EAR to Landmark(0.52f, 0.17f), RIGHT_EAR to Landmark(0.48f, 0.17f),
            LEFT_SHOULDER to Landmark(0.56f, 0.3f), RIGHT_SHOULDER to Landmark(0.44f, 0.3f),
            LEFT_ELBOW to Landmark(0.66f, 0.42f), RIGHT_ELBOW to Landmark(0.36f, 0.44f),
            LEFT_WRIST to Landmark(0.62f, 0.52f), RIGHT_WRIST to Landmark(0.42f, 0.5f),
            LEFT_HIP to Landmark(0.55f, 0.6f), RIGHT_HIP to Landmark(0.45f, 0.62f),
            LEFT_KNEE to Landmark(0.56f, 0.78f), RIGHT_KNEE to Landmark(0.42f, 0.77f),
            LEFT_ANKLE to Landmark(0.57f, 0.95f), RIGHT_ANKLE to Landmark(0.46f, 0.91f),
        )

        private fun pose(changes: Map<BodyPart, Landmark> = emptyMap()) = BodyPart.entries.map {
            changes[it] ?: GOOD[it] ?: Landmark(0.5f, 0.1f, visibility = 0f)
        }

        private val SQUARE = mapOf(LEFT_SHOULDER to Landmark(0.68f, 0.3f), RIGHT_SHOULDER to Landmark(0.32f, 0.3f))
        private val LOCKED = mapOf(RIGHT_KNEE to Landmark(0.45f, 0.76f), RIGHT_ANKLE to Landmark(0.45f, 0.91f))
        private val STRAIGHT_ARMS = mapOf(LEFT_WRIST to Landmark(0.743f, 0.52f), RIGHT_WRIST to Landmark(0.30f, 0.545f))

        @JvmStatic
        fun cases() = listOf(
            "body.feet.parallel" to mapOf(RIGHT_ANKLE to Landmark(0.46f, 0.95f)),
            "body.knees.locked" to LOCKED,
            "body.weight.even" to LOCKED + mapOf(LEFT_HIP to Landmark(0.55f, 0.61f), RIGHT_HIP to Landmark(0.45f, 0.61f)),
            "body.seated.back" to mapOf(
                LEFT_HIP to Landmark(0.55f, 0.6f), RIGHT_HIP to Landmark(0.45f, 0.6f),
                LEFT_KNEE to Landmark(0.75f, 0.62f), RIGHT_KNEE to Landmark(0.73f, 0.63f),
                LEFT_SHOULDER to Landmark(0.42f, 0.33f), RIGHT_SHOULDER to Landmark(0.36f, 0.33f),
            ),
            "body.turn.square" to SQUARE,
            "body.posture.slouch" to mapOf(LEFT_EAR to Landmark(0.52f, 0.25f), RIGHT_EAR to Landmark(0.48f, 0.25f)),
            "body.arm.tight" to mapOf(LEFT_ELBOW to Landmark(0.565f, 0.45f), LEFT_WRIST to Landmark(0.56f, 0.56f)),
            "body.arms.straight" to STRAIGHT_ARMS,
            "body.limb.lens" to mapOf(LEFT_WRIST to Landmark(0.68f, 0.47f, z = -0.5f)),
            "body.mirror" to mapOf(
                RIGHT_ELBOW to Landmark(0.34f, 0.42f), RIGHT_WRIST to Landmark(0.38f, 0.52f), RIGHT_HIP to Landmark(0.45f, 0.6f),
                RIGHT_KNEE to Landmark(0.44f, 0.78f), RIGHT_ANKLE to Landmark(0.43f, 0.95f),
            ),
            "body.hands.hanging" to mapOf(LEFT_WRIST to Landmark(0.83f, 0.624f), RIGHT_WRIST to Landmark(0.248f, 0.636f)),
        ).map { (key, changes) -> org.junit.jupiter.params.provider.Arguments.of(key, changes) }
    }
}

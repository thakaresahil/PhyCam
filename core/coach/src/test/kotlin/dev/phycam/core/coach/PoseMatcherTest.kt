package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark
import dev.phycam.testing.fixtures.Sessions
import org.junit.jupiter.api.Test

class PoseMatcherTest {
    private val matcher = PoseMatcher()

    /** A front-facing standing pose; the subject's left arm is straight down unless [leftWrist] moves it. */
    private fun standing(leftWrist: Pair<Float, Float> = 0.62f to 0.55f): List<Landmark> {
        val points = mutableMapOf(
            BodyPart.LEFT_SHOULDER to (0.6f to 0.3f), BodyPart.RIGHT_SHOULDER to (0.4f to 0.3f),
            BodyPart.LEFT_ELBOW to (0.61f to 0.42f), BodyPart.RIGHT_ELBOW to (0.39f to 0.42f),
            BodyPart.LEFT_WRIST to leftWrist, BodyPart.RIGHT_WRIST to (0.38f to 0.55f),
            BodyPart.LEFT_HIP to (0.57f to 0.6f), BodyPart.RIGHT_HIP to (0.43f to 0.6f),
            BodyPart.LEFT_KNEE to (0.57f to 0.78f), BodyPart.RIGHT_KNEE to (0.43f to 0.78f),
            BodyPart.LEFT_ANKLE to (0.57f to 0.95f), BodyPart.RIGHT_ANKLE to (0.43f to 0.95f),
        )
        return BodyPart.entries.map { part -> points[part]?.let { Landmark(it.first, it.second) } ?: Landmark(0.5f, 0.1f, visibility = 0f) }
    }

    @Test
    fun `identical poses match fully with nothing to correct`() {
        val match = matcher.match(standing(), standing(), 0.75f)!!

        assertThat(match.score).isWithin(0.001f).of(1f)
        assertThat(match.corrections).isEmpty()
    }

    @Test
    fun `size and position in the frame do not matter`() {
        val smallerAndShifted = standing().map { Landmark(it.x * 0.5f + 0.2f, it.y * 0.5f + 0.1f, visibility = it.visibility) }

        assertThat(matcher.match(smallerAndShifted, standing(), 0.75f)!!.corrections).isEmpty()
    }

    @Test
    fun `a bent arm is asked to straighten when the target arm is straight`() {
        val handOnHip = standing(leftWrist = 0.55f to 0.5f)

        val match = matcher.match(subject = handOnHip, target = standing(), 0.75f)!!

        assertThat(match.corrections.first().joint).isEqualTo(Joint.LEFT_ELBOW_JOINT)
        assertThat(match.corrections.first().deltaDegrees).isGreaterThan(0f)
        assertThat(match.score).isLessThan(1f)
    }

    @Test
    fun `joints the model cannot see are ignored`() {
        val hiddenLegs = standing().mapIndexed { i, l ->
            if (BodyPart.entries[i].name.contains("KNEE")) l.copy(visibility = 0.1f) else l
        }

        val joints = matcher.match(hiddenLegs, standing(), 0.75f)!!.corrections.map { it.joint }

        assertThat(joints).containsNoneOf(Joint.LEFT_KNEE_JOINT, Joint.RIGHT_KNEE_JOINT)
    }

    @Test
    fun `no match when only the head and shoulders are in frame`() {
        val closeUp = standing().mapIndexed { i, l ->
            if (BodyPart.entries[i].name.contains("SHOULDER")) l else l.copy(visibility = 0.1f)
        }

        assertThat(matcher.match(closeUp, standing(), 0.75f)).isNull()
    }

    @Test
    fun `a real recorded pose matches itself`() {
        val pose = Sessions.load("phone_room_10s.txt").first { it.pose != null }.pose!!.landmarks

        val match = matcher.match(pose, pose, 0.75f)!!

        assertThat(match.corrections).isEmpty()
        assertThat(match.score).isWithin(0.001f).of(1f)
    }

    @Test
    fun `turn is asked for only when the target has depth and differs by over 20 degrees`() {
        fun turned(zGap: Float) = standing().mapIndexed { i, l ->
            when (BodyPart.entries[i]) {
                BodyPart.LEFT_SHOULDER -> l.copy(z = zGap / 2)
                BodyPart.RIGHT_SHOULDER -> l.copy(z = -zGap / 2)
                else -> l
            }
        }
        // Shoulders 0.2 apart in x: a 0.2 depth gap is a 45 degree turn.
        assertThat(matcher.match(turned(0f), turned(0.2f), 0.75f)!!.turnDegrees!!).isWithin(0.5f).of(45f)
        assertThat(matcher.match(turned(0.2f), turned(0f), 0.75f)!!.turnDegrees).isNull() // flat draft: no turn term
        assertThat(matcher.match(turned(0.05f), turned(0.08f), 0.75f)!!.turnDegrees).isNull()
    }
}

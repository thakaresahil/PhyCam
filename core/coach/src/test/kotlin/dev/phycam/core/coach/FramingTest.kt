package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark
import org.junit.jupiter.api.Test

class FramingTest {
    private fun pose(vararg points: Pair<BodyPart, Landmark>): List<Landmark> {
        val map = points.toMap()
        return BodyPart.entries.map { map[it] ?: Landmark(0.5f, 0.5f, visibility = 0f) }
    }

    @Test
    fun `knees on the bottom edge are a cut, feet well below it are a deliberate crop`() {
        val kneesOnEdge = pose(BodyPart.LEFT_KNEE to Landmark(0.55f, 0.99f), BodyPart.LEFT_ANKLE to Landmark(0.55f, 1.3f))

        assertThat(edgeCuts(kneesOnEdge)).containsExactly(EdgeCut(BodyPart.LEFT_KNEE, Edge.BOTTOM))
    }

    @Test
    fun `a wrist on the side edge is a cut`() {
        val cuts = edgeCuts(pose(BodyPart.RIGHT_WRIST to Landmark(-0.01f, 0.5f)))

        assertThat(cuts.single().edge).isEqualTo(Edge.LEFT)
        assertThat(cuts.single().phrase()).contains("arms")
    }

    @Test
    fun `a body well inside the frame has no cuts`() {
        assertThat(edgeCuts(pose(BodyPart.LEFT_KNEE to Landmark(0.5f, 0.8f), BodyPart.LEFT_WRIST to Landmark(0.3f, 0.5f)))).isEmpty()
    }

    private fun head(noseY: Float, shoulderHalf: Float, hipsSeen: Boolean = false) = pose(
        BodyPart.NOSE to Landmark(0.5f, noseY),
        BodyPart.LEFT_EAR to Landmark(0.58f, 0.4f), BodyPart.RIGHT_EAR to Landmark(0.42f, 0.4f),
        BodyPart.LEFT_SHOULDER to Landmark(0.5f + shoulderHalf, 0.75f), BodyPart.RIGHT_SHOULDER to Landmark(0.5f - shoulderHalf, 0.75f),
        BodyPart.LEFT_HIP to Landmark(0.55f, 1.2f, visibility = if (hipsSeen) 1f else 0f),
        BodyPart.RIGHT_HIP to Landmark(0.45f, 1.2f, visibility = if (hipsSeen) 1f else 0f),
    )

    @Test
    fun `head and shoulders without hips is a close-up`() {
        assertThat(isCloseUp(head(noseY = 0.42f, shoulderHalf = 0.2f))).isTrue()
        assertThat(isCloseUp(head(noseY = 0.42f, shoulderHalf = 0.1f, hipsSeen = true))).isFalse()
    }

    @Test
    fun `close-up tips`() {
        // Ear span is 0.16 × 0.75 = 0.12 in height units.
        assertThat(closeUpTip(head(noseY = 0.35f, shoulderHalf = 0.12f), aspect = 0.75f)).isEqualTo("Lower your chin a little")
        assertThat(closeUpTip(head(noseY = 0.42f, shoulderHalf = 0.25f), aspect = 0.75f)).isEqualTo("Turn your shoulders slightly to one side")
        assertThat(closeUpTip(head(noseY = 0.42f, shoulderHalf = 0.15f), aspect = 0.75f)).isNull()
    }
}

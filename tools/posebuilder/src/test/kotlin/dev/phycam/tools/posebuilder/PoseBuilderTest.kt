package dev.phycam.tools.posebuilder

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.PoseFrame
import dev.phycam.core.model.SensorState
import dev.phycam.core.model.SessionFrame
import org.junit.jupiter.api.Test

class PoseBuilderTest {
    @Test
    fun `draft figures stay inside the frame and have unique ids`() {
        assertThat(draftPoses.map { it.id }).containsNoDuplicates()
        for (pose in draftPoses) {
            assertThat(pose.landmarks).hasSize(33)
            pose.landmarks.forEach {
                assertThat(it.x).isIn(com.google.common.collect.Range.closed(0f, 1f))
                assertThat(it.y).isIn(com.google.common.collect.Range.closed(0f, 1f))
            }
        }
    }

    @Test
    fun `finds the held moment between walking in and walking out`() {
        val level = SensorState(0f, 0f)
        fun frame(t: Int, x: Float) = SessionFrame(t.toLong(), level, PoseFrame(t.toLong(), List(33) { Landmark(x, 0.5f) }))
        val walkIn = (0 until 20).map { frame(it, it * 0.02f) }
        val hold = (20 until 50).map { frame(it, 0.4f) }
        val walkOut = (50 until 70).map { frame(it, 0.4f + (it - 50) * 0.02f) }

        assertThat(stillestFrame(walkIn + hold + walkOut)).isIn(com.google.common.collect.Range.closed(20, 49))
    }
}

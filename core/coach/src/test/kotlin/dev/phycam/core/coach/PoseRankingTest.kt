package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.Landmark
import dev.phycam.core.poselib.PoseLibrary
import dev.phycam.core.poselib.PoseTemplate
import dev.phycam.core.poselib.ShotType
import org.junit.jupiter.api.Test

class PoseRankingTest {
    private fun pose(id: String, vararg tags: String) =
        PoseTemplate(id, id, ShotType.FULL_BODY, tags.toSet(), List(33) { Landmark(0.5f, 0.5f) })

    private val wall = pose("wall-lean", "wall", "column")
    private val steps = pose("step-sit", "stairs", "step")
    private val bench = pose("bench-edge", "bench")

    @Test
    fun `poses that use what the scene shows come first`() {
        val ranked = rankPoses(listOf(wall, steps, bench), mapOf("stairs" to 0.2f, "wall" to 0.4f, "sky" to 0.3f))

        assertThat(ranked.map { it.id }).containsExactly("wall-lean", "step-sit", "bench-edge").inOrder()
    }

    @Test
    fun `specks of a class do not count`() {
        val ranked = rankPoses(listOf(wall, bench), mapOf("bench" to 0.01f))

        assertThat(ranked.map { it.id }).containsExactly("wall-lean", "bench-edge").inOrder()
    }

    @Test
    fun `every library tag is a class the scene model knows`() {
        val known = java.io.File("../perception/src/main/assets/ade20k_labels.txt").readLines()
        val unknown = PoseLibrary.all.flatMap { it.tags }.filter { it !in known }

        assertThat(unknown).isEmpty()
    }
}

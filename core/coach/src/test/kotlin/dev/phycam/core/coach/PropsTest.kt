package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Box
import dev.phycam.core.poselib.Anchor
import dev.phycam.core.poselib.PropSide
import dev.phycam.testing.fixtures.Sessions
import org.junit.jupiter.api.Test

class PropsTest {
    private val n = 128
    private val wall = 1
    private val rail = 2
    private val pose = Sessions.load("phone_room_10s.txt").first { it.pose != null }.pose!!.landmarks

    private fun grid(label: (x: Int, y: Int) -> Int) = ByteArray(n * n) { label(it % n, it / n).toByte() }

    @Test
    fun `finds a wall on the left down to the floor`() {
        val labels = grid { x, y -> if (x < 40 && y < 100) wall else 0 }

        val prop = findProp(labels, n, n, setOf(wall))!!
        assertThat(prop.box).isEqualTo(Box(0f, 0f, 40f / n, 100f / n))
        assertThat(prop.floorAt(0.1f)).isEqualTo(100f / n)
    }

    @Test
    fun `keeps the largest patch and ignores specks`() {
        val labels = grid { x, y -> if (y in 60..67 || (x < 3 && y < 3)) rail else 0 }

        assertThat(findProp(labels, n, n, setOf(rail))!!.box).isEqualTo(Box(0f, 60f / n, 1f, 68f / n))
        assertThat(findProp(grid { x, y -> if (x < 3 && y < 3) rail else 0 }, n, n, setOf(rail))).isNull()
    }

    @Test
    fun `ghost shoulder sits on the wall edge with feet on its bottom row`() {
        val prop = findProp(grid { x, y -> if (x < 40 && y < 100) wall else 0 }, n, n, setOf(wall))!!
        val ghost = placeGhostOnProp(pose, Anchor(BodyPart.RIGHT_SHOULDER, "wall", PropSide.LEFT), prop, null, 0.75f)!!

        assertThat(ghost[BodyPart.RIGHT_SHOULDER.ordinal].x).isWithin(1e-4f).of(40f / n)
        assertThat(ghost.filter { it.visibility >= 0.5f }.maxOf { it.y }).isWithin(1e-4f).of(100f / n)
        val ys = ghost.filter { it.visibility >= 0.5f }.map { it.y }
        assertThat(ys.max() - ys.min()).isWithin(1e-4f).of(0.7f)
    }

    @Test
    fun `a wall on the right mirrors the pose so the other shoulder leans`() {
        val prop = findProp(grid { x, y -> if (x >= 88 && y < 100) wall else 0 }, n, n, setOf(wall))!!
        val ghost = placeGhostOnProp(pose, Anchor(BodyPart.RIGHT_SHOULDER, "wall", PropSide.LEFT), prop, null, 0.75f)!!

        assertThat(ghost[BodyPart.LEFT_SHOULDER.ordinal].x).isWithin(1e-4f).of(88f / n)
    }

    @Test
    fun `forearms rest on the top of a rail`() {
        val prop = findProp(grid { _, y -> if (y in 60..67) rail else 0 }, n, n, setOf(rail))!!
        val ghost = placeGhostOnProp(pose, Anchor(BodyPart.LEFT_WRIST, "railing", PropSide.BELOW), prop, pose, 0.75f)!!

        assertThat(ghost[BodyPart.LEFT_WRIST.ordinal].y).isWithin(1e-4f).of(60f / n)
        assertThat(ghost[BodyPart.LEFT_WRIST.ordinal].x).isWithin(1e-4f).of(0.5f)
    }

    @Test
    fun `against a back wall the pose stands mid-frame where the wall meets the floor`() {
        // Back wall down to row 70 in the middle, side walls reaching lower at the edges.
        val prop = findProp(grid { x, y -> if (y < 70 || ((x < 20 || x >= 108) && y < 110)) wall else 0 }, n, n, setOf(wall))!!
        val ghost = placeGhostOnProp(pose, Anchor(BodyPart.RIGHT_SHOULDER, "wall", PropSide.LEFT), prop, null, 0.75f)!!

        assertThat(ghost[BodyPart.RIGHT_SHOULDER.ordinal].x).isWithin(1e-4f).of(0.5f)
        assertThat(ghost.filter { it.visibility >= 0.5f }.maxOf { it.y }).isWithin(1e-4f).of(70f / n)
    }
}

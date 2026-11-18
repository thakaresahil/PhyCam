package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.testing.fixtures.Sessions
import org.junit.jupiter.api.Test

class GhostTest {
    private val pose = Sessions.load("phone_room_10s.txt").first { it.pose != null }.pose!!.landmarks

    @Test
    fun `a pose placed on itself does not move`() {
        val ghost = placeGhost(target = pose, subject = pose, aspect = 0.75f)!!

        ghost.zip(pose).forEach { (g, p) ->
            assertThat(g.x).isWithin(1e-5f).of(p.x)
            assertThat(g.y).isWithin(1e-5f).of(p.y)
        }
    }

    @Test
    fun `a smaller subject elsewhere in the frame gets a matching smaller ghost on their hips`() {
        val subject = pose.map { it.copy(x = it.x * 0.5f + 0.1f, y = it.y * 0.5f + 0.2f) }

        val ghost = placeGhost(target = pose, subject = subject, aspect = 0.75f)!!

        val hip = BodyPart.LEFT_HIP.ordinal
        val nose = BodyPart.NOSE.ordinal
        assertThat(ghost[nose].x).isWithin(1e-4f).of(subject[nose].x)
        assertThat(ghost[nose].y).isWithin(1e-4f).of(subject[nose].y)
        assertThat(ghost[hip].y).isWithin(1e-4f).of(subject[hip].y)
    }

    @Test
    fun `no ghost when the subject's torso is hidden`() {
        val hidden = pose.mapIndexed { i, l -> if (i == BodyPart.LEFT_HIP.ordinal) l.copy(visibility = 0f) else l }

        assertThat(placeGhost(pose, hidden, 0.75f)).isNull()
    }
}

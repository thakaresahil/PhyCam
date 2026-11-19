package dev.phycam.core.poselib

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PoseTemplateTest {
    private val template = PoseTemplate(
        id = "wall-lean",
        name = "Shoulder lean on the wall",
        shotType = ShotType.FULL_BODY,
        tags = setOf("wall", "column"),
        landmarks = List(33) { Landmark(it / 33f, 0.5f, -0.2f, 0.9f) },
    )

    @Test
    fun `round-trips through its text form`() {
        assertThat(PoseTemplate.parse(template.format())).isEqualTo(template)
    }

    @Test
    fun `round-trips an anchor whose prop name has a space`() {
        val anchored = template.copy(anchor = Anchor(BodyPart.LEFT_HIP, "screen door", PropSide.RIGHT))

        assertThat(PoseTemplate.parse(anchored.format())).isEqualTo(anchored)
    }

    @Test
    fun `rejects a template with a missing field`() {
        val noTags = template.format().lines().filterNot { it.startsWith("tags:") }.joinToString("\n")

        assertThrows<IllegalArgumentException> { PoseTemplate.parse(noTags) }
    }
}

class PoseLibraryTest {
    @Test
    fun `every bundled template loads`() {
        assertThat(PoseLibrary.all).isNotEmpty()
        assertThat(PoseLibrary.all.map { it.id }).containsNoDuplicates()
    }
}

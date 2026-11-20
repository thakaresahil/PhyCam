package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.CoachState
import dev.phycam.core.model.Finding
import dev.phycam.core.model.Stage
import dev.phycam.core.model.StageStatus
import org.junit.jupiter.api.Test

class ReviewNotesTest {
    private fun state(score: Float?, vararg open: Finding) = CoachState(
        active = open.firstOrNull(),
        stageFindings = open.toList(),
        stages = mapOf(Stage.PLACEMENT to StageStatus.DONE, Stage.LIGHT to StageStatus.DONE, Stage.FRAMING to StageStatus.ACTIVE, Stage.BODY to StageStatus.DONE),
        matchScore = score,
        open = open.toList(),
    )

    @Test
    fun `praises at most two locked stages, the pose match first`() {
        val notes = ReviewNotes.from(state(0.92f), LightPattern.LOOP)

        assertThat(notes.wentWell).containsExactly("Pose matched 92%", "Flattering loop light").inOrder()
    }

    @Test
    fun `try next time is the most severe open finding, in its long form`() {
        val notes = ReviewNotes.from(
            state(null, Finding(Stage.FRAMING, "framing.edge.busy", 0.2f, "Busy edge"), Finding(Stage.PLACEMENT, "placement.distance.back", 0.7f, "Step back")),
            null,
        )

        assertThat(notes.tryNext).isEqualTo("Step back a little so the feet have space")
    }

    @Test
    fun `no coach state gives empty notes`() {
        assertThat(ReviewNotes.from(null, null)).isEqualTo(ReviewNotes(emptyList(), null))
    }
}

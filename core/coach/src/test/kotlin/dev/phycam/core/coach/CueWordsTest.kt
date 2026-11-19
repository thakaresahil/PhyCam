package dev.phycam.core.coach

import com.google.common.truth.Truth.assertWithMessage
import dev.phycam.core.model.BodyPart
import org.junit.jupiter.api.Test

class CueWordsTest {
    @Test
    fun `every on-screen cue is five words or fewer`() {
        val cues = Joint.entries.flatMap { listOf(Correction(it, 30f).phrase(), Correction(it, -30f).phrase()) } +
            BodyPart.entries.map { EdgeCut(it, Edge.BOTTOM).phrase() } +
            listOf(STEP_BACK, "Lower your chin a little", "Angle your shoulders slightly") +
            placementCues() + BODY_CHECKS.map { it.cue } + listOf("Turn a little more", "Face me a little more")
        for (cue in cues) assertWithMessage(cue).that(cue.split(' ').size).isAtMost(5)
    }

    // Kept in step with PlacementRule by hand.
    private fun placementCues(): List<String> = listOf(
            "Lower the phone a bit", "Raise the phone a bit", "Hold the phone level", "Step closer",
            "Switch to 2×", "Keep people off the edges",
        ) + listOf("eye level", "chest height", "waist height", "thigh height", "knee height").flatMap { listOf("Lower to $it", "Raise to $it") } +
            listOf("one step", "two steps", "three steps", "four steps").map { "Step back $it" }
}

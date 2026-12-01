package dev.phycam.core.coach

import com.google.common.truth.Truth.assertWithMessage
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Hindi
import org.junit.jupiter.api.Test

class CueWordsTest {
    private val cues get() = Joint.entries.flatMap { listOf(Correction(it, 30f).phrase(), Correction(it, -30f).phrase()) } +
            BodyPart.entries.map { EdgeCut(it, Edge.BOTTOM).phrase() } +
            listOf(STEP_BACK) + PHASE_3_CUES +
            placementCues() + BODY_CHECKS.map { it.cue } + listOf("Turn a little more", "Face me a little more")

    @Test
    fun `every on-screen cue is five words or fewer`() {
        for (cue in cues) assertWithMessage(cue).that(cue.split(' ').size).isAtMost(5)
    }

    @Test
    fun `every cue and prompt has Hindi of five words or fewer on screen`() {
        for (cue in cues + PROMPTS.map { it.screen } + listOf("Golden hour, 12 min left", "Golden hour in 5 min")) {
            assertWithMessage(cue).that(Hindi.has(cue)).isTrue()
            assertWithMessage(cue).that(Hindi.of(cue).split(' ').size).isAtMost(5)
        }
        for (p in PROMPTS) assertWithMessage(p.spoken).that(Hindi.has(p.spoken)).isTrue()
        assertWithMessage("pattern").that(Hindi.of("Lower to waist height")).isEqualTo("कमर तक नीचे करें")
    }

    // Kept in step with the face, light, framing and hold rules by hand.
    private val PHASE_3_CUES = listOf(
        "Chin forward, then down", "Lift your chin a little", "Face where you're looking", "Turn back toward me slightly",
        "Relax your eyes", "Angle your shoulders slightly", "Move into the shade", "Tilt your face up slightly",
        "Turn to face the light", "Turn toward the light", "Turn off the room light", "Turn slightly toward the light",
        "Face the window a bit", "Walk a quarter turn left", "Walk a quarter turn right", "Less space above the head",
        "Leave space above the head", "Tilt up a little", "Tilt down a little", "Step right, pole behind head", "Step left, cleaner background",
        "Step away from the wall", "Busy edge on the bottom", "Hold still",
    )

    // Kept in step with PlacementRule by hand.
    private fun placementCues(): List<String> = listOf(
            "Lower the phone a bit", "Raise the phone a bit", "Hold the phone level", "Step closer",
            "Switch to 2×", "Keep people off the edges",
        ) + listOf("eye level", "chest height", "waist height", "thigh height", "knee height").flatMap { listOf("Lower to $it", "Raise to $it") } +
            listOf("one step", "two steps", "three steps", "four steps").map { "Step back $it" }
}

package dev.phycam.core.coach

import dev.phycam.core.model.CoachState
import dev.phycam.core.model.Stage
import dev.phycam.core.model.StageStatus

/** What the review card says about a shot: up to two things that went well and one to try next time. */
data class ReviewNotes(val wentWell: List<String>, val tryNext: String?) {
    companion object {
        /** From the coach as it stood at the shutter, and the light pattern on the face then, if any. */
        fun from(state: CoachState?, light: LightPattern?): ReviewNotes {
            if (state == null) return ReviewNotes(emptyList(), null)
            fun done(stage: Stage) = state.stages[stage] == StageStatus.DONE
            val score = state.matchScore
            val wentWell = listOfNotNull(
                score?.takeIf { it >= GOOD_MATCH }?.let { "Pose matched ${(it * 100).toInt()}%" } ?: "Pose looked natural".takeIf { done(Stage.BODY) },
                (light?.let(::lightPraise) ?: "Good light on the face").takeIf { done(Stage.LIGHT) },
                "Camera height and distance right".takeIf { done(Stage.PLACEMENT) },
            ).take(2)
            val worst = state.open.maxByOrNull { it.severity }
            return ReviewNotes(wentWell, worst?.let { longForm[it.key] ?: it.cue })
        }

        private const val GOOD_MATCH = 0.8f

        private fun lightPraise(p: LightPattern) = when (p) {
            LightPattern.FLAT -> "Soft, even light"
            LightPattern.BUTTERFLY -> "Butterfly light on the face"
            LightPattern.LOOP -> "Flattering loop light"
            LightPattern.REMBRANDT -> "Rembrandt light on the face"
            LightPattern.SPLIT -> "Dramatic side light"
        }

        /** Longer, reasoned wording for the review; any other finding keeps its live cue. */
        private val longForm = mapOf(
            "hold.shake" to "Hold the phone still as you press the shutter",
            "placement.tilt" to "Hold the phone level so lines stay straight",
            "placement.distance.back" to "Step back a little so the feet have space",
            "placement.distance.closer" to "Step closer so the person fills more of the frame",
            "placement.height.lower.far" to "Lower the camera so legs look longer",
            "placement.height.raise.far" to "Raise the camera so the face is not looked up at",
            "framing.headroom.none" to "Leave a little space above the head",
            "framing.headroom.much" to "Leave less empty space above the head",
            "framing.merger" to "Step aside so nothing grows out of the head",
            "framing.separation" to "Step away from the wall for a softer background",
            "light.backlit" to "Turn to face the light so the face is not dark",
            "light.top" to "Find shade or tilt the face up to soften eye shadows",
            "light.mixed" to "Turn off the room light so skin colour stays even",
            "face.chin.up" to "Bring the chin forward and down to define the jaw",
            "face.chin.down" to "Lift the chin a little to open up the face",
        )
    }
}

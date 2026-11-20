package dev.phycam.core.model

/** Coaching steps in the order they are worked through: a problem in an earlier stage is shown first. */
enum class Stage { HOLD, PLACEMENT, LIGHT, FRAMING, BODY, FACE, EXPRESSION }

enum class StageStatus { OFF, WAITING, ACTIVE, DONE }

/**
 * One problem a rule found. [key] is stable (e.g. "placement.height.lower") so timing can follow it
 * from frame to frame; [severity] runs 0 to 1.
 * shortcut: [cue] is English text; move to string resources when Hindi is added.
 */
data class Finding(val stage: Stage, val key: String, val severity: Float, val cue: String, val target: Target? = null)

/** A box in normalised upright-frame coordinates. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** What the screen draws for the active finding. Coordinates are normalised to the upright frame. */
sealed interface Target {
    /** Where the lens should be ([wantY]) and where it is now ([nowY]), as frame rows. */
    data class HeightBar(val wantY: Float, val nowY: Float, val label: String) : Target

    /** Where the body would sit at the right distance. */
    data class DistanceFrame(val box: Box) : Target

    /** The zoom step to switch to. */
    data class LensHint(val zoom: Float) : Target
}

data class CoachState(
    val active: Finding?,
    /** Everything showing in the active finding's stage, so a target can stay up while another cue leads. */
    val stageFindings: List<Finding>,
    val stages: Map<Stage, StageStatus>,
    val matchScore: Float?,
    /** Words to say now, if any; the same words are not repeated within a few seconds. */
    val speak: String? = null,
    /** Every finding showing now, in all stages, for the review notes. */
    val open: List<Finding> = emptyList(),
)

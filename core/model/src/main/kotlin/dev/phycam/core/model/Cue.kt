package dev.phycam.core.model

/** Kinds of guidance, in priority order: earlier entries win when several apply. */
enum class CueKind {
    HOLD_STILL,
    EXPOSURE,
    LEVEL,
    FRAMING,
    POSE,
    LIGHT,
}

/**
 * One piece of guidance. [value] carries the size of the correction, for example degrees of tilt;
 * its sign gives the direction.
 */
data class Cue(
    val kind: CueKind,
    val value: Float = 0f,
)

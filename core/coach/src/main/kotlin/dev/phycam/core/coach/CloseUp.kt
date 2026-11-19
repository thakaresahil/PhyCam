package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Head and shoulders fill the frame: shoulders and ears are visible but the hips are not, or the
 * shoulders span most of the frame.
 */
fun isCloseUp(pose: List<Landmark>): Boolean {
    fun seen(part: BodyPart) = pose[part.ordinal].visibility >= 0.5f
    val upper = listOf(BodyPart.LEFT_SHOULDER, BodyPart.RIGHT_SHOULDER, BodyPart.LEFT_EAR, BodyPart.RIGHT_EAR).all(::seen)
    if (!upper) return false
    val hipsHidden = !seen(BodyPart.LEFT_HIP) && !seen(BodyPart.RIGHT_HIP)
    val shoulderSpan = abs(pose[BodyPart.LEFT_SHOULDER.ordinal].x - pose[BodyPart.RIGHT_SHOULDER.ordinal].x)
    return hipsHidden || shoulderSpan > 0.5f
}

/**
 * One portrait tip for a close-up, or null when it already looks good. [aspect] is frame width / height.
 * shortcut: thresholds are first guesses from portrait practice; tune them on recorded close-ups.
 */
fun closeUpTip(pose: List<Landmark>, aspect: Float): String? {
    fun at(part: BodyPart) = pose[part.ordinal]
    fun dist(a: Landmark, b: Landmark) = hypot((a.x - b.x) * aspect, a.y - b.y)
    val earSpan = dist(at(BodyPart.LEFT_EAR), at(BodyPart.RIGHT_EAR))
    if (earSpan == 0f) return null

    val chinUp = (at(BodyPart.LEFT_EAR).y + at(BodyPart.RIGHT_EAR).y) / 2 - at(BodyPart.NOSE).y > CHIN_UP * earSpan
    val square = dist(at(BodyPart.LEFT_SHOULDER), at(BodyPart.RIGHT_SHOULDER)) > SQUARE_SHOULDERS * earSpan
    return when {
        chinUp -> "Lower your chin a little"
        square -> "Turn your shoulders slightly to one side"
        else -> null
    }
}

/** Nose this far (in ear spans) above the ear line reads as chin raised. */
private const val CHIN_UP = 0.25f

/** Shoulders this many ear spans wide means the body faces the camera square-on. */
private const val SQUARE_SHOULDERS = 2.6f

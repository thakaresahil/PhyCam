package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark
import kotlin.math.abs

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

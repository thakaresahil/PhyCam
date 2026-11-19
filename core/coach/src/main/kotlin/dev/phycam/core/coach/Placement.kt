package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.BodyPart.LEFT_ANKLE
import dev.phycam.core.model.BodyPart.LEFT_EYE
import dev.phycam.core.model.BodyPart.LEFT_HIP
import dev.phycam.core.model.BodyPart.LEFT_KNEE
import dev.phycam.core.model.BodyPart.LEFT_SHOULDER
import dev.phycam.core.model.BodyPart.RIGHT_ANKLE
import dev.phycam.core.model.BodyPart.RIGHT_EYE
import dev.phycam.core.model.BodyPart.RIGHT_HIP
import dev.phycam.core.model.BodyPart.RIGHT_KNEE
import dev.phycam.core.model.BodyPart.RIGHT_SHOULDER
import dev.phycam.core.model.Landmark
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.tan

/** Where the lens sits against the subject's body, top to bottom. */
enum class BodyLevel { ABOVE_HEAD, EYES, CHEST, WAIST, THIGH, KNEE, BELOW_KNEE }

enum class ShotType { CLOSE_UP, HALF, THREE_QUARTER, FULL, SEATED }

/**
 * Row of the horizon (lens height) in the upright frame, in pixels from the top. [pitchDegrees] is
 * positive when the camera tilts up, which moves the horizon down the image.
 */
fun horizonRow(centreY: Float, focalPx: Float, pitchDegrees: Float): Float =
    centreY + focalPx * tan(Math.toRadians(pitchDegrees.toDouble())).toFloat()

/** A body point is seen when the model is sure of it and it is inside the frame. */
internal fun List<Landmark>.seen(part: BodyPart) = this[part.ordinal].let { it.visibility >= MIN_VISIBILITY && it.y in 0f..1f && it.x in 0f..1f }

private fun List<Landmark>.midY(a: BodyPart, b: BodyPart): Float? {
    val ys = listOf(a, b).filter { seen(it) }.map { this[it.ordinal].y }
    return if (ys.isEmpty()) null else ys.average().toFloat()
}

/**
 * Eye, shoulder, hip and knee rows of a body (normalised), filling in hidden ones from typical
 * proportions. Null when the shoulders cannot be seen.
 * shortcut: fixed proportions (eye to shoulder ≈ 0.45 torso, thigh ≈ 0.95 torso); fine for adults standing upright.
 */
class BodyRows(val eyes: Float, val shoulders: Float, val hips: Float, val knees: Float) {
    private val torso get() = hips - shoulders

    fun levelAt(y: Float): BodyLevel = when {
        y < eyes - 0.25f * torso -> BodyLevel.ABOVE_HEAD
        y < shoulders -> BodyLevel.EYES
        y < shoulders + 0.5f * torso -> BodyLevel.CHEST
        y < hips + 0.1f * torso -> BodyLevel.WAIST
        y < knees - 0.15f * torso -> BodyLevel.THIGH
        y < knees + 0.15f * torso -> BodyLevel.KNEE
        else -> BodyLevel.BELOW_KNEE
    }

    /** The row to aim the lens at for [level]. */
    fun rowOf(level: BodyLevel): Float = when (level) {
        BodyLevel.ABOVE_HEAD -> eyes - 0.4f * torso
        BodyLevel.EYES -> eyes
        BodyLevel.CHEST -> shoulders + 0.25f * torso
        BodyLevel.WAIST -> shoulders + 0.8f * torso
        BodyLevel.THIGH -> (hips + knees) / 2
        BodyLevel.KNEE -> knees
        BodyLevel.BELOW_KNEE -> knees + 0.3f * torso
    }

    companion object {
        fun of(pose: List<Landmark>): BodyRows? {
            val shoulders = pose.midY(LEFT_SHOULDER, RIGHT_SHOULDER) ?: return null
            val eyes = pose.midY(LEFT_EYE, RIGHT_EYE)
            val hips = pose.midY(LEFT_HIP, RIGHT_HIP)
            val torso = when {
                hips != null -> hips - shoulders
                eyes != null -> (shoulders - eyes) / 0.45f
                else -> return null
            }
            if (torso <= 0f) return null
            return BodyRows(
                eyes = eyes ?: (shoulders - 0.45f * torso),
                shoulders = shoulders,
                hips = hips ?: (shoulders + torso),
                knees = pose.midY(LEFT_KNEE, RIGHT_KNEE) ?: (shoulders + 1.95f * torso),
            )
        }
    }
}

/**
 * Camera to subject distance in metres, from the torso (shoulder mid to hip mid, about 0.5 m and
 * steady as the body turns) or, for close-ups, the eye spacing (about 6.3 cm). Null when neither is seen.
 */
fun distanceMeters(pose: List<Landmark>, imageWidth: Int, imageHeight: Int, focalPx: Float, closeUp: Boolean): Float? {
    fun px(a: Landmark, b: Landmark) = hypot((a.x - b.x) * imageWidth, (a.y - b.y) * imageHeight)
    fun mid(a: BodyPart, b: BodyPart) = Landmark((pose[a.ordinal].x + pose[b.ordinal].x) / 2, (pose[a.ordinal].y + pose[b.ordinal].y) / 2)
    val (sizePx, meters) = if (closeUp) {
        if (!pose.seen(LEFT_EYE) || !pose.seen(RIGHT_EYE)) return null
        px(pose[LEFT_EYE.ordinal], pose[RIGHT_EYE.ordinal]) to EYE_SPACING_M
    } else {
        if (listOf(LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_HIP, RIGHT_HIP).any { !pose.seen(it) }) return null
        px(mid(LEFT_SHOULDER, RIGHT_SHOULDER), mid(LEFT_HIP, RIGHT_HIP)) to TORSO_M
    }
    return if (sizePx > 0f) focalPx * meters / sizePx else null
}

/** What kind of shot the frame holds, from which body parts are in it; null when it is unclear. */
fun shotType(pose: List<Landmark>): ShotType? {
    if (isCloseUp(pose)) return ShotType.CLOSE_UP
    fun any(a: BodyPart, b: BodyPart) = pose.seen(a) || pose.seen(b)
    val shot = when {
        any(LEFT_ANKLE, RIGHT_ANKLE) -> ShotType.FULL
        any(LEFT_KNEE, RIGHT_KNEE) -> ShotType.THREE_QUARTER
        any(LEFT_HIP, RIGHT_HIP) -> ShotType.HALF
        else -> return null
    }
    if (shot == ShotType.HALF) return shot
    return if (isSeated(pose)) ShotType.SEATED else shot
}

/** Hips bent well past standing: the subject sits. False when no hip angle can be seen. */
internal fun isSeated(pose: List<Landmark>): Boolean {
    val hipAngles = listOf(Triple(LEFT_SHOULDER, LEFT_HIP, LEFT_KNEE), Triple(RIGHT_SHOULDER, RIGHT_HIP, RIGHT_KNEE))
        .filter { (a, b, c) -> pose.seen(a) && pose.seen(b) && pose.seen(c) }
        .map { (a, b, c) -> angle(pose[a.ordinal], pose[b.ordinal], pose[c.ordinal]) }
    return hipAngles.isNotEmpty() && hipAngles.average() < SEATED_HIP_DEGREES
}

private fun angle(a: Landmark, b: Landmark, c: Landmark): Float {
    val (ux, uy) = a.x - b.x to a.y - b.y
    val (vx, vy) = c.x - b.x to c.y - b.y
    val lengths = hypot(ux, uy) * hypot(vx, vy)
    if (lengths == 0f) return 180f
    return Math.toDegrees(acos(((ux * vx + uy * vy) / lengths).coerceIn(-1f, 1f)).toDouble()).toFloat()
}

private const val MIN_VISIBILITY = 0.5f
private const val TORSO_M = 0.50f
private const val EYE_SPACING_M = 0.063f
private const val SEATED_HIP_DEGREES = 120f

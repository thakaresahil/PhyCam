package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.BodyPart.LEFT_ANKLE
import dev.phycam.core.model.BodyPart.LEFT_ELBOW
import dev.phycam.core.model.BodyPart.LEFT_HIP
import dev.phycam.core.model.BodyPart.LEFT_KNEE
import dev.phycam.core.model.BodyPart.LEFT_SHOULDER
import dev.phycam.core.model.BodyPart.LEFT_WRIST
import dev.phycam.core.model.BodyPart.RIGHT_ANKLE
import dev.phycam.core.model.BodyPart.RIGHT_ELBOW
import dev.phycam.core.model.BodyPart.RIGHT_HIP
import dev.phycam.core.model.BodyPart.RIGHT_KNEE
import dev.phycam.core.model.BodyPart.RIGHT_SHOULDER
import dev.phycam.core.model.BodyPart.RIGHT_WRIST
import dev.phycam.core.model.Landmark
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot

/** A bendable joint, named from the subject's own left and right. Angle is measured at [at]. */
enum class Joint(val from: BodyPart, val at: BodyPart, val to: BodyPart) {
    LEFT_ELBOW_JOINT(LEFT_SHOULDER, LEFT_ELBOW, LEFT_WRIST),
    RIGHT_ELBOW_JOINT(RIGHT_SHOULDER, RIGHT_ELBOW, RIGHT_WRIST),
    LEFT_SHOULDER_JOINT(LEFT_HIP, LEFT_SHOULDER, LEFT_ELBOW),
    RIGHT_SHOULDER_JOINT(RIGHT_HIP, RIGHT_SHOULDER, RIGHT_ELBOW),
    LEFT_HIP_JOINT(LEFT_SHOULDER, LEFT_HIP, LEFT_KNEE),
    RIGHT_HIP_JOINT(RIGHT_SHOULDER, RIGHT_HIP, RIGHT_KNEE),
    LEFT_KNEE_JOINT(LEFT_HIP, LEFT_KNEE, LEFT_ANKLE),
    RIGHT_KNEE_JOINT(RIGHT_HIP, RIGHT_KNEE, RIGHT_ANKLE),
}

/** How far one joint is from the target: positive means open it up (straighten), negative means bend it more. */
data class Correction(val joint: Joint, val deltaDegrees: Float)

/** [score] runs from 0 (nothing alike) to 1 (every visible joint matches). */
data class PoseMatch(val score: Float, val corrections: List<Correction>)

/**
 * Compares a subject's pose with a target by joint angles in the image plane, so size and position
 * in the frame do not matter.
 * shortcut: 2D angles miss turns toward or away from the camera; add depth or torso-turn checks when
 * real sessions show it matters.
 */
class PoseMatcher(
    private val toleranceDegrees: Float = 15f,
    private val maxCorrections: Int = 2,
) {
    /** Null when none of the subject's joints can be seen well enough to compare. */
    fun match(subject: List<Landmark>, target: List<Landmark>): PoseMatch? {
        val deltas = Joint.entries.mapNotNull { joint ->
            if (!joint.visibleIn(subject)) return@mapNotNull null
            Correction(joint, angle(target, joint) - angle(subject, joint))
        }
        if (deltas.isEmpty()) return null

        val score = deltas.map { (1f - abs(it.deltaDegrees) / FULL_MISS_DEGREES).coerceAtLeast(0f) }.average().toFloat()
        val corrections = deltas.filter { abs(it.deltaDegrees) > toleranceDegrees }
            .sortedByDescending { abs(it.deltaDegrees) }
            .take(maxCorrections)
        return PoseMatch(score, corrections)
    }

    private fun Joint.visibleIn(pose: List<Landmark>) =
        listOf(from, at, to).all { pose[it.ordinal].visibility >= MIN_VISIBILITY }

    private companion object {
        const val MIN_VISIBILITY = 0.5f
        const val FULL_MISS_DEGREES = 90f

        /** Angle at the joint between its two limbs, 0 to 180 degrees. */
        fun angle(pose: List<Landmark>, joint: Joint): Float {
            val a = pose[joint.from.ordinal]
            val b = pose[joint.at.ordinal]
            val c = pose[joint.to.ordinal]
            val (ux, uy) = a.x - b.x to a.y - b.y
            val (vx, vy) = c.x - b.x to c.y - b.y
            val lengths = hypot(ux, uy) * hypot(vx, vy)
            if (lengths == 0f) return 180f
            val cos = ((ux * vx + uy * vy) / lengths).coerceIn(-1f, 1f)
            return Math.toDegrees(acos(cos).toDouble()).toFloat()
        }
    }
}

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
import kotlin.math.atan2
import kotlin.math.sqrt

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

/**
 * [score] runs from 0 (nothing alike) to 1 (every visible joint matches). [turnDegrees] is how much
 * further the body should turn away from the camera (negative: face it more), or null when unknown.
 */
data class PoseMatch(val score: Float, val corrections: List<Correction>, val turnDegrees: Float? = null)

/**
 * Compares a subject's pose with a target by joint angles, so size and position in the frame do not
 * matter. Uses the model's depth when the target has it; stick-figure drafts (all z = 0) compare flat.
 */
class PoseMatcher(
    private val toleranceDegrees: Float = 15f,
    private val maxCorrections: Int = 2,
) {
    /** Null when none of the subject's joints can be seen well enough to compare. [aspect] is frame width / height. */
    fun match(subject: List<Landmark>, target: List<Landmark>, aspect: Float): PoseMatch? {
        val depth = target.any { it.z != 0f }
        val deltas = Joint.entries.mapNotNull { joint ->
            if (!joint.visibleIn(subject)) return@mapNotNull null
            Correction(joint, angle(target, joint, aspect, depth) - angle(subject, joint, aspect, depth))
        }
        if (deltas.isEmpty()) return null

        val turn = if (depth && shouldersVisible(subject)) turn(target) - turn(subject) else null
        val misses = deltas.map { it.deltaDegrees } + listOfNotNull(turn)
        val score = misses.map { (1f - abs(it) / FULL_MISS_DEGREES).coerceAtLeast(0f) }.average().toFloat()
        val corrections = deltas.filter { abs(it.deltaDegrees) > toleranceDegrees }
            .sortedByDescending { abs(it.deltaDegrees) }
            .take(maxCorrections)
        return PoseMatch(score, corrections, turn?.takeIf { abs(it) > TURN_TOLERANCE_DEGREES })
    }

    private fun shouldersVisible(pose: List<Landmark>) =
        listOf(LEFT_SHOULDER, RIGHT_SHOULDER).all { pose[it.ordinal].visibility >= MIN_VISIBILITY }

    private fun Joint.visibleIn(pose: List<Landmark>) =
        listOf(from, at, to).all { pose[it.ordinal].visibility >= MIN_VISIBILITY }

    private companion object {
        const val MIN_VISIBILITY = 0.5f
        const val FULL_MISS_DEGREES = 90f
        const val TURN_TOLERANCE_DEGREES = 20f

        /**
         * Angle at the joint between its two limbs, 0 to 180 degrees. x and the model's z share a scale
         * (frame width), so both are multiplied by [aspect] to match y.
         */
        fun angle(pose: List<Landmark>, joint: Joint, aspect: Float, depth: Boolean): Float {
            val a = pose[joint.from.ordinal]
            val b = pose[joint.at.ordinal]
            val c = pose[joint.to.ordinal]
            val zs = if (depth) aspect else 0f
            val (ux, uy, uz) = Triple((a.x - b.x) * aspect, a.y - b.y, (a.z - b.z) * zs)
            val (vx, vy, vz) = Triple((c.x - b.x) * aspect, c.y - b.y, (c.z - b.z) * zs)
            val lengths = sqrt(ux * ux + uy * uy + uz * uz) * sqrt(vx * vx + vy * vy + vz * vz)
            if (lengths == 0f) return 180f
            val cos = ((ux * vx + uy * vy + uz * vz) / lengths).coerceIn(-1f, 1f)
            return Math.toDegrees(acos(cos).toDouble()).toFloat()
        }

        /** How far the shoulder line turns away from the camera: 0 square-on, 90 side-on. */
        fun turn(pose: List<Landmark>): Float {
            val l = pose[LEFT_SHOULDER.ordinal]
            val r = pose[RIGHT_SHOULDER.ordinal]
            return Math.toDegrees(atan2(abs(l.z - r.z), abs(l.x - r.x)).toDouble()).toFloat()
        }
    }
}

package dev.phycam.tools.posebuilder

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark
import kotlin.math.cos
import kotlin.math.sin

/**
 * A stick figure seen by the camera, for drafting pose templates without a person to record.
 * Limb angles are in degrees from straight down; positive swings toward the image's right, which is
 * the subject's left when they face the camera. [turn] narrows the shoulders and hips as the body
 * turns away (1 = facing the camera, 0 = side-on). Scales shorten limbs that point at the camera.
 */
data class Figure(
    val torso: Float = 0f,
    val turn: Float = 1f,
    val leftUpperArm: Float = 12f, val leftForearm: Float = 8f,
    val rightUpperArm: Float = -12f, val rightForearm: Float = -8f,
    val leftThigh: Float = 4f, val leftShin: Float = 2f,
    val rightThigh: Float = -4f, val rightShin: Float = -2f,
    val leftThighScale: Float = 1f, val rightThighScale: Float = 1f,
    val hipY: Float = 330f,
) {
    /** 33 landmarks in normalised coordinates of a 480 × 640 portrait frame. */
    fun landmarks(): List<Landmark> {
        val p = mutableMapOf<BodyPart, Pair<Float, Float>>()
        fun from(origin: Pair<Float, Float>, degrees: Float, length: Float): Pair<Float, Float> {
            val r = Math.toRadians(degrees.toDouble())
            return origin.first + length * sin(r).toFloat() to origin.second + length * cos(r).toFloat()
        }

        val hip = CENTER_X to hipY
        val shoulder = from(hip, 180f - torso, TORSO)
        val across = Math.toRadians(torso.toDouble()).let { cos(it).toFloat() to sin(it).toFloat() }
        fun side(c: Pair<Float, Float>, half: Float, sign: Int) =
            c.first + sign * half * turn * across.first to c.second + sign * half * turn * across.second

        p[BodyPart.LEFT_SHOULDER] = side(shoulder, SHOULDER_HALF, +1)
        p[BodyPart.RIGHT_SHOULDER] = side(shoulder, SHOULDER_HALF, -1)
        p[BodyPart.LEFT_HIP] = side(hip, HIP_HALF, +1)
        p[BodyPart.RIGHT_HIP] = side(hip, HIP_HALF, -1)

        val nose = from(shoulder, 180f - torso, NECK_TO_NOSE)
        p[BodyPart.NOSE] = nose
        for ((part, dx, dy) in FACE) p[part] = nose.first + dx * turn to nose.second + dy

        p[BodyPart.LEFT_ELBOW] = from(p.getValue(BodyPart.LEFT_SHOULDER), leftUpperArm, UPPER_ARM)
        p[BodyPart.LEFT_WRIST] = from(p.getValue(BodyPart.LEFT_ELBOW), leftForearm, FOREARM)
        p[BodyPart.RIGHT_ELBOW] = from(p.getValue(BodyPart.RIGHT_SHOULDER), rightUpperArm, UPPER_ARM)
        p[BodyPart.RIGHT_WRIST] = from(p.getValue(BodyPart.RIGHT_ELBOW), rightForearm, FOREARM)
        for ((part, wrist, angle) in listOf(
            Triple(BodyPart.LEFT_PINKY, BodyPart.LEFT_WRIST, leftForearm),
            Triple(BodyPart.LEFT_INDEX, BodyPart.LEFT_WRIST, leftForearm),
            Triple(BodyPart.LEFT_THUMB, BodyPart.LEFT_WRIST, leftForearm),
            Triple(BodyPart.RIGHT_PINKY, BodyPart.RIGHT_WRIST, rightForearm),
            Triple(BodyPart.RIGHT_INDEX, BodyPart.RIGHT_WRIST, rightForearm),
            Triple(BodyPart.RIGHT_THUMB, BodyPart.RIGHT_WRIST, rightForearm),
        )) p[part] = from(p.getValue(wrist), angle, HAND)

        p[BodyPart.LEFT_KNEE] = from(p.getValue(BodyPart.LEFT_HIP), leftThigh, THIGH * leftThighScale)
        p[BodyPart.LEFT_ANKLE] = from(p.getValue(BodyPart.LEFT_KNEE), leftShin, SHIN)
        p[BodyPart.RIGHT_KNEE] = from(p.getValue(BodyPart.RIGHT_HIP), rightThigh, THIGH * rightThighScale)
        p[BodyPart.RIGHT_ANKLE] = from(p.getValue(BodyPart.RIGHT_KNEE), rightShin, SHIN)
        p[BodyPart.LEFT_HEEL] = p.getValue(BodyPart.LEFT_ANKLE).let { it.first to it.second + 8f }
        p[BodyPart.RIGHT_HEEL] = p.getValue(BodyPart.RIGHT_ANKLE).let { it.first to it.second + 8f }
        p[BodyPart.LEFT_FOOT_INDEX] = p.getValue(BodyPart.LEFT_ANKLE).let { it.first + 12f to it.second + 14f }
        p[BodyPart.RIGHT_FOOT_INDEX] = p.getValue(BodyPart.RIGHT_ANKLE).let { it.first - 12f to it.second + 14f }

        return BodyPart.entries.map { part -> p.getValue(part).let { Landmark(it.first / WIDTH, it.second / HEIGHT) } }
    }

    private companion object {
        const val WIDTH = 480f
        const val HEIGHT = 640f
        const val CENTER_X = 240f
        const val TORSO = 150f
        const val SHOULDER_HALF = 45f
        const val HIP_HALF = 30f
        const val NECK_TO_NOSE = 55f
        const val UPPER_ARM = 95f
        const val FOREARM = 85f
        const val HAND = 18f
        const val THIGH = 125f
        const val SHIN = 120f

        /** Face points relative to the nose, in pixels. */
        val FACE = listOf(
            Triple(BodyPart.LEFT_EYE_INNER, 5f, -8f), Triple(BodyPart.LEFT_EYE, 9f, -9f), Triple(BodyPart.LEFT_EYE_OUTER, 13f, -9f),
            Triple(BodyPart.RIGHT_EYE_INNER, -5f, -8f), Triple(BodyPart.RIGHT_EYE, -9f, -9f), Triple(BodyPart.RIGHT_EYE_OUTER, -13f, -9f),
            Triple(BodyPart.LEFT_EAR, 20f, -4f), Triple(BodyPart.RIGHT_EAR, -20f, -4f),
            Triple(BodyPart.MOUTH_LEFT, 6f, 10f), Triple(BodyPart.MOUTH_RIGHT, -6f, 10f),
        )
    }
}

package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Finding
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.hypot

/** Head angle, gaze and eyes from the face mesh; shoulder angle in close-ups from the pose. */
class FaceRules : Rule {
    override val stage = Stage.FACE

    override fun evaluate(input: CoachInput): List<Finding>? {
        val pose = input.pose!!
        val face = input.face
        val closeUp = isCloseUp(pose)
        if (face == null && !closeUp) return null
        val findings = mutableListOf<Finding>()
        if (face != null) {
            if (face.pitch > CHIN_UP) findings += Finding(stage, "face.chin.up", 0.5f, "Chin forward, then down")
            if (face.pitch < CHIN_DOWN) findings += Finding(stage, "face.chin.down", 0.4f, "Lift your chin a little")
            if (abs(eyeYaw(face.points)) > EYES_SIDE) findings += Finding(stage, "face.eyes.side", 0.4f, "Face where you're looking")
            if (abs(face.yaw) > NOSE_YAW && noseOutsideCheek(face.points)) {
                findings += Finding(stage, "face.nose.cheek", 0.4f, "Turn back toward me slightly")
            }
            if ((face.blend("eyeWideLeft") + face.blend("eyeWideRight")) / 2 > EYES_WIDE) {
                findings += Finding(stage, "face.eyes.wide", 0.3f, "Relax your eyes")
            }
        }
        if (closeUp && squareShoulders(pose, input.aspect)) findings += Finding(stage, "face.shoulders.square", 0.4f, "Angle your shoulders slightly")
        return findings
    }

    private companion object {
        const val CHIN_UP = 8f
        const val CHIN_DOWN = -20f
        const val EYES_SIDE = 15f
        const val NOSE_YAW = 35f
        const val EYES_WIDE = 0.4f
    }
}

/**
 * Eye turn inside the head in degrees, positive toward image right, averaged over both eyes: the
 * iris offset from the eye's centre, over half the eye's width.
 * shortcut: eyeball radius taken as 0.8 × half the eye opening; good to a few degrees, enough for a 15° cue.
 */
internal fun eyeYaw(points: List<Landmark>): Float {
    val eyes = listOf(33 to 133, 263 to 362)
    val irises = listOf(468, 473)
    return eyes.map { (a, b) ->
        val cx = (points[a].x + points[b].x) / 2
        val cy = (points[a].y + points[b].y) / 2
        val half = abs(points[a].x - points[b].x) / 2
        val iris = irises.minBy { hypot(points[it].x - cx, points[it].y - cy) }
        if (half == 0f) 0f else Math.toDegrees(asin(((points[iris].x - cx) / half / EYEBALL).coerceIn(-1f, 1f).toDouble())).toFloat()
    }.average().toFloat()
}

/** The nose tip pokes past the far cheek's outline: the face is turned so far the nose breaks the cheek line. */
private fun noseOutsideCheek(points: List<Landmark>): Boolean {
    val nose = points[NOSE_TIP].x
    return nose < minOf(points[SIDE_A].x, points[SIDE_B].x) || nose > maxOf(points[SIDE_A].x, points[SIDE_B].x)
}

/** Shoulders wide and level in depth: the body faces the camera square-on. */
private fun squareShoulders(pose: List<Landmark>, aspect: Float): Boolean {
    fun at(part: BodyPart) = pose[part.ordinal]
    fun dist(a: Landmark, b: Landmark) = hypot((a.x - b.x) * aspect, a.y - b.y)
    val ears = dist(at(BodyPart.LEFT_EAR), at(BodyPart.RIGHT_EAR))
    val shoulders = dist(at(BodyPart.LEFT_SHOULDER), at(BodyPart.RIGHT_SHOULDER))
    return ears > 0f && shoulders > SQUARE_SHOULDERS * ears && abs(at(BodyPart.LEFT_SHOULDER).z - at(BodyPart.RIGHT_SHOULDER).z) < SQUARE_Z
}

private const val EYEBALL = 0.8f

/** Shoulders this many ear spans wide means the body faces the camera square-on. */
private const val SQUARE_SHOULDERS = 2.6f
private const val SQUARE_Z = 0.1f


package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark
import kotlin.math.hypot

/**
 * Moves and scales a target pose so its hips sit on the subject's hips and its torso is as long as
 * theirs, ready to draw as a ghost over the subject. [aspect] is frame width / height.
 * Returns null when the subject's shoulders or hips cannot be seen.
 */
fun placeGhost(target: List<Landmark>, subject: List<Landmark>, aspect: Float): List<Landmark>? {
    val torsoParts = listOf(BodyPart.LEFT_SHOULDER, BodyPart.RIGHT_SHOULDER, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)
    if (torsoParts.any { subject[it.ordinal].visibility < 0.5f }) return null

    fun mid(pose: List<Landmark>, a: BodyPart, b: BodyPart) =
        (pose[a.ordinal].x + pose[b.ordinal].x) / 2 to (pose[a.ordinal].y + pose[b.ordinal].y) / 2
    fun torso(pose: List<Landmark>): Float {
        val (sx, sy) = mid(pose, BodyPart.LEFT_SHOULDER, BodyPart.RIGHT_SHOULDER)
        val (hx, hy) = mid(pose, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)
        return hypot((sx - hx) * aspect, sy - hy)
    }

    val targetTorso = torso(target)
    if (targetTorso == 0f) return null
    val scale = torso(subject) / targetTorso
    val (tx, ty) = mid(target, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)
    val (sx, sy) = mid(subject, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)
    return target.map { it.copy(x = sx + (it.x - tx) * scale, y = sy + (it.y - ty) * scale) }
}

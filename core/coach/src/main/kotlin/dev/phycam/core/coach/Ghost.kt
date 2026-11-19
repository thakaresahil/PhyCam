package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark
import dev.phycam.core.poselib.Anchor
import dev.phycam.core.poselib.PropSide
import kotlin.math.hypot

/**
 * Moves and scales a target pose so its hips sit on the subject's hips and its torso is as long as
 * theirs, ready to draw as a ghost over the subject. [aspect] is frame width / height.
 * Returns null when the subject's shoulders or hips cannot be seen.
 */
fun placeGhost(target: List<Landmark>, subject: List<Landmark>, aspect: Float): List<Landmark>? {
    if (TORSO_PARTS.any { subject[it.ordinal].visibility < 0.5f }) return null
    val targetTorso = torso(target, aspect)
    if (targetTorso == 0f) return null
    val scale = torso(subject, aspect) / targetTorso
    val (tx, ty) = mid(target, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)
    val (sx, sy) = mid(subject, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)
    return target.map { it.copy(x = sx + (it.x - tx) * scale, y = sy + (it.y - ty) * scale) }
}

private val TORSO_PARTS = listOf(BodyPart.LEFT_SHOULDER, BodyPart.RIGHT_SHOULDER, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)

private fun mid(pose: List<Landmark>, a: BodyPart, b: BodyPart) =
    (pose[a.ordinal].x + pose[b.ordinal].x) / 2 to (pose[a.ordinal].y + pose[b.ordinal].y) / 2

private fun torso(pose: List<Landmark>, aspect: Float): Float {
    val (sx, sy) = mid(pose, BodyPart.LEFT_SHOULDER, BodyPart.RIGHT_SHOULDER)
    val (hx, hy) = mid(pose, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)
    return hypot((sx - hx) * aspect, sy - hy)
}

/**
 * Places a target pose against a prop instead of over the subject: [anchor]'s body part sits on the
 * prop's open edge and, beside a wall-like prop, the feet stand where it meets the floor. A wall
 * with no side edge in frame (a back wall) gets the pose in the middle, standing against it. The
 * pose is mirrored when the prop is on the other side of the frame from the one it was recorded
 * with. Sized from the subject's torso when [subject] is seen, else to fill 70% of the frame height.
 */
fun placeGhostOnProp(target: List<Landmark>, anchor: Anchor, found: Prop, subject: List<Landmark>?, aspect: Float): List<Landmark>? {
    val prop = found.box
    // Beside a prop on the left half the body stands to its right, so the prop is on the body's left.
    val side = if (anchor.side == PropSide.BELOW) PropSide.BELOW else if ((prop.left + prop.right) / 2 < 0.5f) PropSide.LEFT else PropSide.RIGHT
    val (edge, ay) = when (side) {
        PropSide.LEFT -> prop.right to null
        PropSide.RIGHT -> prop.left to null
        PropSide.BELOW -> (prop.left + prop.right) / 2 to prop.top
    }
    val hasEdge = edge in EDGE_MARGIN..1 - EDGE_MARGIN
    val flip = hasEdge && side != anchor.side
    val pose = if (flip) target.mirrored() else target
    val part = if (flip) anchor.part.mirrored() else anchor.part

    val seen = pose.filter { it.visibility >= 0.5f }
    val targetTorso = torso(target, aspect)
    if (seen.isEmpty() || targetTorso == 0f) return null
    val bodySeen = subject != null && TORSO_PARTS.all { subject[it.ordinal].visibility >= 0.5f }
    val scale = if (bodySeen) torso(subject!!, aspect) / targetTorso else FILL_HEIGHT / (seen.maxOf { it.y } - seen.minOf { it.y }).coerceAtLeast(1e-3f)

    val a = pose[part.ordinal]
    val ax = if (hasEdge) edge else 0.5f
    // Beside a wall the feet set the height: the lowest seen point lands where the wall meets the floor.
    val dy = ay?.let { it - a.y * scale } ?: (found.floorAt(ax) - seen.maxOf { it.y } * scale)
    val dx = ax - a.x * scale
    return pose.map { it.copy(x = it.x * scale + dx, y = it.y * scale + dy) }
}

private fun BodyPart.mirrored(): BodyPart = when {
    name.startsWith("LEFT_") -> BodyPart.valueOf("RIGHT_" + name.removePrefix("LEFT_"))
    name.startsWith("RIGHT_") -> BodyPart.valueOf("LEFT_" + name.removePrefix("RIGHT_"))
    else -> this
}

private fun List<Landmark>.mirrored() = BodyPart.entries.map { this[it.mirrored().ordinal].let { l -> l.copy(x = 1 - l.x) } }

private const val FILL_HEIGHT = 0.7f
private const val EDGE_MARGIN = 0.05f

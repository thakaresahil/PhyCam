package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Landmark

enum class Edge { LEFT, TOP, RIGHT, BOTTOM }

/** The frame edge runs through [part]; the photo would crop the body at that joint. */
data class EdgeCut(val part: BodyPart, val edge: Edge)

private val JOINTS = listOf(
    BodyPart.LEFT_ELBOW, BodyPart.RIGHT_ELBOW, BodyPart.LEFT_WRIST, BodyPart.RIGHT_WRIST,
    BodyPart.LEFT_KNEE, BodyPart.RIGHT_KNEE, BodyPart.LEFT_ANKLE, BodyPart.RIGHT_ANKLE,
)

/**
 * Joints sitting on a frame edge, within [margin] either side of it. Joints well outside the frame
 * are a deliberate crop and are left alone.
 */
fun edgeCuts(pose: List<Landmark>, margin: Float = 0.03f): List<EdgeCut> = JOINTS.mapNotNull { part ->
    val p = pose[part.ordinal]
    if (p.visibility < 0.3f) return@mapNotNull null
    fun near(v: Float, edge: Float) = v in (edge - margin)..(edge + margin)
    val inX = p.x in -margin..1 + margin
    val inY = p.y in -margin..1 + margin
    when {
        near(p.y, 1f) && inX -> EdgeCut(part, Edge.BOTTOM)
        near(p.x, 0f) && inY -> EdgeCut(part, Edge.LEFT)
        near(p.x, 1f) && inY -> EdgeCut(part, Edge.RIGHT)
        near(p.y, 0f) && inX -> EdgeCut(part, Edge.TOP)
        else -> null
    }
}

fun EdgeCut.phrase(): String = when (part) {
    BodyPart.LEFT_ANKLE, BodyPart.RIGHT_ANKLE -> "Tilt down a little to keep the feet in"
    BodyPart.LEFT_KNEE, BodyPart.RIGHT_KNEE -> "Don't crop at the knees: show the feet or crop at mid-thigh"
    else -> "Step back so the arms aren't cut off"
}

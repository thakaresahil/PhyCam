package dev.phycam.feature.viewfinder

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.phycam.core.coach.LevelRule
import dev.phycam.core.coach.Edge
import dev.phycam.core.coach.edgeCuts
import dev.phycam.core.coach.maskOutline
import dev.phycam.core.coach.placeGhost
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.BodyPart.LEFT_ANKLE
import dev.phycam.core.model.BodyPart.LEFT_EAR
import dev.phycam.core.model.BodyPart.LEFT_ELBOW
import dev.phycam.core.model.BodyPart.LEFT_FOOT_INDEX
import dev.phycam.core.model.BodyPart.LEFT_HEEL
import dev.phycam.core.model.BodyPart.LEFT_HIP
import dev.phycam.core.model.BodyPart.LEFT_INDEX
import dev.phycam.core.model.BodyPart.LEFT_KNEE
import dev.phycam.core.model.BodyPart.LEFT_PINKY
import dev.phycam.core.model.BodyPart.LEFT_SHOULDER
import dev.phycam.core.model.BodyPart.LEFT_WRIST
import dev.phycam.core.model.BodyPart.NOSE
import dev.phycam.core.model.BodyPart.RIGHT_ANKLE
import dev.phycam.core.model.BodyPart.RIGHT_EAR
import dev.phycam.core.model.BodyPart.RIGHT_ELBOW
import dev.phycam.core.model.BodyPart.RIGHT_FOOT_INDEX
import dev.phycam.core.model.BodyPart.RIGHT_HEEL
import dev.phycam.core.model.BodyPart.RIGHT_HIP
import dev.phycam.core.model.BodyPart.RIGHT_INDEX
import dev.phycam.core.model.BodyPart.RIGHT_KNEE
import dev.phycam.core.model.BodyPart.RIGHT_PINKY
import dev.phycam.core.model.BodyPart.RIGHT_SHOULDER
import dev.phycam.core.model.BodyPart.RIGHT_WRIST
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.SensorState
import dev.phycam.core.perception.PoseDetection
import kotlin.math.hypot
import kotlin.math.min

private val levelRule = LevelRule()
private val Level = Color(0xFF4CAF50)
private val Bone = Color(0xFFFFB300)
private val Cut = Color(0xFFE53935)
private val GridLine = Color.White.copy(alpha = 0.3f)
private val GhostBone = Color.White.copy(alpha = 0.55f)

private val Outline = Color.Black.copy(alpha = 0.45f)
private val InnerBone = Bone.copy(alpha = 0.7f)
private val Glow = Bone.copy(alpha = 0.3f)
private val Joint = Color.White

private val bones = listOf(
    LEFT_SHOULDER to RIGHT_SHOULDER, LEFT_HIP to RIGHT_HIP,
    LEFT_SHOULDER to LEFT_HIP, RIGHT_SHOULDER to RIGHT_HIP,
    LEFT_SHOULDER to LEFT_ELBOW, LEFT_ELBOW to LEFT_WRIST,
    RIGHT_SHOULDER to RIGHT_ELBOW, RIGHT_ELBOW to RIGHT_WRIST,
    LEFT_HIP to LEFT_KNEE, LEFT_KNEE to LEFT_ANKLE,
    RIGHT_HIP to RIGHT_KNEE, RIGHT_KNEE to RIGHT_ANKLE,
    LEFT_ANKLE to LEFT_HEEL, LEFT_HEEL to LEFT_FOOT_INDEX, LEFT_ANKLE to LEFT_FOOT_INDEX,
    RIGHT_ANKLE to RIGHT_HEEL, RIGHT_HEEL to RIGHT_FOOT_INDEX, RIGHT_ANKLE to RIGHT_FOOT_INDEX,
)

/** Wrist to the knuckles between index and pinky: a short stub reads as a hand. */
private val hands = listOf(Triple(LEFT_WRIST, LEFT_INDEX, LEFT_PINKY), Triple(RIGHT_WRIST, RIGHT_INDEX, RIGHT_PINKY))

private val joints = listOf(
    LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_ELBOW, RIGHT_ELBOW, LEFT_WRIST, RIGHT_WRIST,
    LEFT_HIP, RIGHT_HIP, LEFT_KNEE, RIGHT_KNEE, LEFT_ANKLE, RIGHT_ANKLE,
)

/**
 * Everything drawn on the photo: thirds grid, ghost pose, the subject's skeleton, crop ticks and the
 * level line. [aspect] is the camera image's width / height; the preview shows it FIT_CENTER.
 */
@Composable
internal fun Overlay(
    detection: PoseDetection?,
    target: List<Landmark>?,
    /** The target already placed against a prop; drawn instead of [target] when present. */
    propGhost: List<Landmark>?,
    /** Read here, not by the caller, so a sensor tick redraws only the overlay. */
    sensors: () -> SensorState,
    mirrored: Boolean,
    aspect: Float,
    showBody: Boolean,
    showGuides: Boolean,
    showGrid: Boolean,
    modifier: Modifier,
) {
    val sensors = sensors()
    val isLevel = sensors.isUpright && levelRule.evaluate(sensors) == null
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(isLevel, showGuides) { if (isLevel && showGuides) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    val outline = remember(detection) {
        detection?.mask?.takeIf { detection.pose != null }?.let { maskOutline(it, detection.maskWidth, detection.maskHeight) }
    }

    Canvas(modifier) {
        val f = Frame(this, aspect, mirrored)
        if (showGrid) {
            for (i in 1..2) {
                val x = f.left + f.width * i / 3
                val y = f.top + f.height * i / 3
                drawLine(GridLine, Offset(x, f.top), Offset(x, f.top + f.height), strokeWidth = 1.dp.toPx())
                drawLine(GridLine, Offset(f.left, y), Offset(f.left + f.width, y), strokeWidth = 1.dp.toPx())
            }
        }
        if (!showGuides) return@Canvas
        val pose = detection?.pose?.landmarks
        val ghost = propGhost ?: pose?.let { p -> target?.let { placeGhost(it, p, aspect) } }
        if (ghost != null) drawSkeleton(ghost, f, GhostBone, 6.dp.toPx(), outlined = false)
        if (pose != null) {
            if (showBody && outline != null) {
                drawOutline(outline, f)
                drawSkeleton(pose, f, InnerBone, 2.dp.toPx())
            } else if (showBody) {
                drawSkeleton(pose, f, Bone, 4.dp.toPx())
            }
            drawEdgeCuts(pose, f, mirrored)
        }
        if (sensors.isUpright) drawLevel(sensors.rollDegrees, isLevel)
    }
}

/**
 * Where the photo sits on screen: the preview is FIT_CENTER, so the whole frame is visible.
 * The selfie preview is mirrored, so model coordinates are flipped to match it.
 */
internal class Frame(scope: DrawScope, aspect: Float, private val mirrored: Boolean) {
    val width = min(scope.size.width, scope.size.height * aspect)
    val height = width / aspect
    val left = (scope.size.width - width) / 2
    val top = (scope.size.height - height) / 2

    fun point(l: Landmark) = point(l.x, l.y)

    fun point(x: Float, y: Float) = Offset(left + (if (mirrored) 1 - x else x) * width, top + y * height)
}

private fun DrawScope.drawEdgeCuts(pose: List<Landmark>, f: Frame, mirrored: Boolean) {
    val half = 18.dp.toPx()
    for (cut in edgeCuts(pose)) {
        val p = f.point(pose[cut.part.ordinal])
        val edge = if (!mirrored) cut.edge else when (cut.edge) {
            Edge.LEFT -> Edge.RIGHT
            Edge.RIGHT -> Edge.LEFT
            else -> cut.edge
        }
        val (a, b) = when (edge) {
            Edge.LEFT -> Offset(f.left, p.y - half) to Offset(f.left, p.y + half)
            Edge.RIGHT -> Offset(f.left + f.width, p.y - half) to Offset(f.left + f.width, p.y + half)
            Edge.TOP -> Offset(p.x - half, f.top) to Offset(p.x + half, f.top)
            Edge.BOTTOM -> Offset(p.x - half, f.top + f.height) to Offset(p.x + half, f.top + f.height)
        }
        drawLine(Cut, a, b, strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** The subject's silhouette edge: a soft glow under a crisp line, drawn as one path each. */
private fun DrawScope.drawOutline(segments: FloatArray, f: Frame) {
    val path = Path()
    for (k in segments.indices step 4) {
        path.moveTo(f.point(segments[k], segments[k + 1]))
        path.lineTo(f.point(segments[k + 2], segments[k + 3]))
    }
    clipRect(f.left, f.top, f.left + f.width, f.top + f.height) {
        drawPath(path, Glow, style = Stroke(8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, Bone, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun Path.moveTo(o: Offset) = moveTo(o.x, o.y)
private fun Path.lineTo(o: Offset) = lineTo(o.x, o.y)

/**
 * Stick figure with a head, hands and feet. The live body gets a dark outline and joint dots so it
 * stays readable on bright and busy backgrounds; the ghost stays a soft flat shape.
 */
private fun DrawScope.drawSkeleton(pose: List<Landmark>, f: Frame, color: Color, width: Float, outlined: Boolean = true) {
    fun point(part: BodyPart) = f.point(pose[part.ordinal])
    fun visible(part: BodyPart) = pose[part.ordinal].visibility > MIN_VISIBILITY

    val segments = bones.filter { (a, b) -> visible(a) && visible(b) }.map { (a, b) -> point(a) to point(b) }.toMutableList()
    for ((wrist, index, pinky) in hands) {
        if (visible(wrist) && visible(index) && visible(pinky)) segments += point(wrist) to (point(index) + point(pinky)) / 2f
    }
    // Head: a ring around the ears (or nose when side-on), joined to the shoulders by a neck.
    var head: Pair<Offset, Float>? = null
    if (visible(LEFT_SHOULDER) && visible(RIGHT_SHOULDER) && visible(NOSE)) {
        val ears = listOf(LEFT_EAR, RIGHT_EAR).filter(::visible).map(::point)
        val shoulders = (point(LEFT_SHOULDER) + point(RIGHT_SHOULDER)) / 2f
        val nose = point(NOSE)
        val centre = if (ears.size == 2) (ears[0] + ears[1]) / 2f else nose
        val span = if (ears.size == 2) (ears[0] - ears[1]).getDistance() else 0f
        val radius = maxOf(span * 0.75f, (shoulders - centre).getDistance() * 0.4f)
        head = centre to radius
        val toShoulders = shoulders - centre
        val length = hypot(toShoulders.x, toShoulders.y)
        if (length > radius) segments += (centre + toShoulders * (radius / length)) to shoulders
    }
    val dots = if (outlined) joints.filter(::visible).map(::point) else emptyList()

    // Keep limbs that run past the photo's edge out of the black bars.
    clipRect(f.left, f.top, f.left + f.width, f.top + f.height) {
        val passes = if (outlined) listOf(Outline to width + 3.dp.toPx(), color to width) else listOf(color to width)
        for ((paint, w) in passes) {
            for ((a, b) in segments) drawLine(paint, a, b, strokeWidth = w, cap = StrokeCap.Round)
            head?.let { (c, r) -> drawCircle(paint, r, c, style = Stroke(w)) }
        }
        for (d in dots) {
            drawCircle(Outline, width * 0.9f + 1.5.dp.toPx(), d)
            drawCircle(Joint, width * 0.9f, d)
        }
    }
}

private fun DrawScope.drawLevel(rollDegrees: Float, isLevel: Boolean) {
    val half = size.width * 0.2f
    val c = center
    val color = if (isLevel) Level else Color.White
    // Fixed reference marks, and the true horizon counter-rotated against the phone's roll.
    drawLine(color, Offset(c.x - half - 24.dp.toPx(), c.y), Offset(c.x - half, c.y), strokeWidth = 2.dp.toPx())
    drawLine(color, Offset(c.x + half, c.y), Offset(c.x + half + 24.dp.toPx(), c.y), strokeWidth = 2.dp.toPx())
    rotate(-rollDegrees, c) {
        drawLine(color, Offset(c.x - half, c.y), Offset(c.x + half, c.y), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
    }
}

private const val MIN_VISIBILITY = 0.5f

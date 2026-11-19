package dev.phycam.feature.viewfinder

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.phycam.core.coach.LevelRule
import dev.phycam.core.coach.Edge
import dev.phycam.core.coach.edgeCuts
import dev.phycam.core.coach.placeGhost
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
import dev.phycam.core.model.SensorState
import dev.phycam.core.perception.PoseDetection
import kotlin.math.min

private val levelRule = LevelRule()
private val Level = Color(0xFF4CAF50)
private val Bone = Color(0xFFFFB300)
private val Cut = Color(0xFFE53935)
private val GhostBone = Color.White.copy(alpha = 0.55f)

private val bones = listOf(
    LEFT_SHOULDER to RIGHT_SHOULDER, LEFT_HIP to RIGHT_HIP,
    LEFT_SHOULDER to LEFT_HIP, RIGHT_SHOULDER to RIGHT_HIP,
    LEFT_SHOULDER to LEFT_ELBOW, LEFT_ELBOW to LEFT_WRIST,
    RIGHT_SHOULDER to RIGHT_ELBOW, RIGHT_ELBOW to RIGHT_WRIST,
    LEFT_HIP to LEFT_KNEE, LEFT_KNEE to LEFT_ANKLE,
    RIGHT_HIP to RIGHT_KNEE, RIGHT_KNEE to RIGHT_ANKLE,
)

@Composable
internal fun Overlay(
    detection: PoseDetection?,
    target: List<Landmark>?,
    sensors: SensorState,
    mirrored: Boolean,
    showBody: Boolean,
    modifier: Modifier,
) {
    val isLevel = sensors.isUpright && levelRule.evaluate(sensors) == null
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(isLevel) { if (isLevel) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    Canvas(modifier) {
        detection?.let { d ->
            val pose = d.pose?.landmarks ?: return@let
            val ghost = target?.let { placeGhost(it, pose, d.imageWidth.toFloat() / d.imageHeight) }
            if (ghost != null) drawSkeleton(ghost, d, mirrored, GhostBone, 10.dp.toPx())
            if (showBody) drawSkeleton(pose, d, mirrored, Bone, 4.dp.toPx())
            drawEdgeCuts(pose, d, mirrored)
        }
        if (sensors.isUpright) drawLevel(sensors.rollDegrees, isLevel)
    }
}

/**
 * Where the photo sits on screen: the preview is FIT_CENTER, so the whole frame is visible.
 * The selfie preview is mirrored, so model coordinates are flipped to match it.
 */
private class Frame(scope: DrawScope, detection: PoseDetection, private val mirrored: Boolean) {
    val scale = min(scope.size.width / detection.imageWidth, scope.size.height / detection.imageHeight)
    val width = detection.imageWidth * scale
    val height = detection.imageHeight * scale
    val left = (scope.size.width - width) / 2
    val top = (scope.size.height - height) / 2

    fun point(l: Landmark) = Offset(left + (if (mirrored) 1 - l.x else l.x) * width, top + l.y * height)
}

private fun DrawScope.drawEdgeCuts(pose: List<Landmark>, detection: PoseDetection, mirrored: Boolean) {
    val f = Frame(this, detection, mirrored)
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

private fun DrawScope.drawSkeleton(pose: List<Landmark>, detection: PoseDetection, mirrored: Boolean, color: Color, width: Float) {
    val f = Frame(this, detection, mirrored)
    fun point(part: BodyPart) = f.point(pose[part.ordinal])
    fun visible(part: BodyPart) = pose[part.ordinal].visibility > MIN_VISIBILITY

    // Keep limbs that run past the photo's edge out of the black bars.
    clipRect(f.left, f.top, f.left + f.width, f.top + f.height) {
        for ((a, b) in bones) {
            if (visible(a) && visible(b)) drawLine(color, point(a), point(b), strokeWidth = width, cap = StrokeCap.Round)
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

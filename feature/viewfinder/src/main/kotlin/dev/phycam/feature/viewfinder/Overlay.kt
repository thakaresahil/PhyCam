package dev.phycam.feature.viewfinder

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import dev.phycam.core.coach.LevelRule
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
import kotlin.math.max

private val levelRule = LevelRule()
private val Level = Color(0xFF4CAF50)
private val Bone = Color(0xFFFFB300)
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
internal fun Overlay(detection: PoseDetection?, target: List<Landmark>?, sensors: SensorState, modifier: Modifier) {
    val isLevel = sensors.isUpright && levelRule.evaluate(sensors) == null
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(isLevel) { if (isLevel) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }

    Canvas(modifier) {
        detection?.let { d ->
            val pose = d.pose?.landmarks ?: return@let
            val ghost = target?.let { placeGhost(it, pose, d.imageWidth.toFloat() / d.imageHeight) }
            if (ghost != null) drawSkeleton(ghost, d, GhostBone, 10.dp.toPx())
            drawSkeleton(pose, d, Bone, 4.dp.toPx())
        }
        if (sensors.isUpright) drawLevel(sensors.rollDegrees, isLevel)
    }
}

private fun DrawScope.drawSkeleton(pose: List<Landmark>, detection: PoseDetection, color: Color, width: Float) {
    // Same FILL_CENTER scaling the preview uses, so points land on the body.
    val scale = max(size.width / detection.imageWidth, size.height / detection.imageHeight)
    val dx = (size.width - detection.imageWidth * scale) / 2
    val dy = (size.height - detection.imageHeight * scale) / 2
    fun point(part: BodyPart) = pose[part.ordinal].let {
        Offset(it.x * detection.imageWidth * scale + dx, it.y * detection.imageHeight * scale + dy)
    }
    fun visible(part: BodyPart) = pose[part.ordinal].visibility > MIN_VISIBILITY

    for ((a, b) in bones) {
        if (visible(a) && visible(b)) drawLine(color, point(a), point(b), strokeWidth = width, cap = StrokeCap.Round)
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

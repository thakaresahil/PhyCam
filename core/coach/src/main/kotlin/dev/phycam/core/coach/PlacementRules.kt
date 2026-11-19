package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Box
import dev.phycam.core.model.Finding
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import dev.phycam.core.model.Target
import kotlin.math.abs
import kotlin.math.ceil

/** Where the camera should be for one kind of shot. [heights] are allowed lens heights, top first. */
internal data class Preset(
    val heights: List<BodyLevel>,
    val tilt: ClosedFloatingPointRange<Float>,
    val distance: ClosedFloatingPointRange<Float>,
    val lenses: List<Float>,
)

// shortcut: close-up asks for 2×, not 3×, because the zoom buttons stop at 2× and 5×; revisit with a 3× button.
internal val PRESETS = mapOf(
    ShotType.CLOSE_UP to Preset(listOf(BodyLevel.EYES), -10f..0f, 1.5f..Float.MAX_VALUE, listOf(2f, 3f)),
    ShotType.HALF to Preset(listOf(BodyLevel.CHEST), -5f..5f, 1.5f..2.5f, listOf(2f)),
    ShotType.THREE_QUARTER to Preset(listOf(BodyLevel.CHEST, BodyLevel.WAIST), -5f..5f, 2f..3.5f, listOf(1f, 2f)),
    ShotType.FULL to Preset(listOf(BodyLevel.WAIST, BodyLevel.THIGH), -5f..5f, 3f..5f, listOf(1f)),
    ShotType.SEATED to Preset(listOf(BodyLevel.CHEST), -5f..5f, 2f..3f, listOf(1f, 2f)),
)

private fun BodyLevel.label() = when (this) {
    BodyLevel.ABOVE_HEAD, BodyLevel.EYES -> "eye level"
    BodyLevel.CHEST -> "chest height"
    BodyLevel.WAIST -> "waist height"
    BodyLevel.THIGH -> "thigh height"
    BodyLevel.KNEE, BodyLevel.BELOW_KNEE -> "knee height"
}

private val STEPS = listOf("one step", "two steps", "three steps", "four steps")

/**
 * Lens height, tilt, distance and zoom for the shot in frame. Back camera only, phone held upright in
 * portrait; anything else cannot be judged.
 */
class PlacementRule : Rule {
    override val stage = Stage.PLACEMENT

    override fun evaluate(input: CoachInput): List<Finding>? {
        val pose = input.pose!!
        val lens = input.lens ?: return null
        val sensors = input.sensors
        if (lens.front || !sensors.isUpright || abs(sensors.rollDegrees) > MAX_ROLL) return null
        val shot = shotType(pose) ?: return null
        val preset = PRESETS.getValue(shot)
        val rows = BodyRows.of(pose) ?: return null
        val focalPx = lens.focalPx(input.imageWidth, input.imageHeight)
        val findings = mutableListOf<Finding>()

        // Lens height: the horizon row is where the lens sits on the body.
        val nowY = horizonRow(input.imageHeight / 2f, focalPx, sensors.cameraTiltDegrees) / input.imageHeight
        val level = rows.levelAt(nowY)
        val want = preset.heights.minBy { abs(it.ordinal - level.ordinal) }
        val gap = level.ordinal - want.ordinal
        if (gap != 0) {
            val bar = Target.HeightBar(rows.rowOf(want), nowY, want.label().substringBefore(' '))
            findings += when {
                gap == -1 -> Finding(stage, "placement.height.lower", 0.5f, "Lower the phone a bit", bar)
                gap < 0 -> Finding(stage, "placement.height.lower.far", 0.8f, "Lower to ${want.label()}", bar)
                gap == 1 -> Finding(stage, "placement.height.raise", 0.5f, "Raise the phone a bit", bar)
                else -> Finding(stage, "placement.height.raise.far", 0.8f, "Raise to ${want.label()}", bar)
            }
        }

        if (sensors.cameraTiltDegrees !in preset.tilt) findings += Finding(stage, "placement.tilt", 0.6f, "Hold the phone level")

        val d = distanceMeters(pose, input.imageWidth, input.imageHeight, focalPx, shot == ShotType.CLOSE_UP)
        val longest = preset.lenses.max()
        if (d != null && d < preset.distance.start * (1 - DISTANCE_SLACK)) {
            val steps = ceil((preset.distance.start - d) / STEP_M).toInt().coerceIn(1, STEPS.size)
            findings += Finding(stage, "placement.distance.back", 0.7f, "Step back ${STEPS[steps - 1]}", frame(pose, d / preset.distance.start))
        } else if (d != null && d > preset.distance.endInclusive * (1 + DISTANCE_SLACK) && lens.zoom >= longest * (1 - ZOOM_SLACK)) {
            findings += Finding(stage, "placement.distance.closer", 0.4f, "Step closer", frame(pose, d / preset.distance.endInclusive))
        }

        if (preset.lenses.none { abs(lens.zoom - it) <= it * ZOOM_SLACK }) {
            val suggest = preset.lenses.first()
            findings += Finding(stage, "placement.lens", 0.5f, "Switch to ${suggest.toInt()}×", Target.LensHint(suggest))
        }

        if (lens.zoom < 1f - ZOOM_SLACK && pose.indices.any { pose.seen(BodyPart.entries[it]) && pose[it].x !in EDGE..(1 - EDGE) }) {
            findings += Finding(stage, "placement.ultrawide.edge", 0.6f, "Keep people off the edges")
        }
        return findings
    }

    /** The body's box scaled about the hips (or its centre) by [scale]: where it would sit at the right distance. */
    private fun frame(pose: List<Landmark>, scale: Float): Target.DistanceFrame {
        val seen = pose.filterIndexed { i, _ -> pose.seen(BodyPart.entries[i]) }
        // Close-ups have no hips in frame; scale them about the middle of what is seen.
        val anchor = listOf(BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP).filter { pose.seen(it) }.map { pose[it.ordinal] }.ifEmpty { seen }
        val cx = anchor.map { it.x }.average().toFloat()
        val cy = anchor.map { it.y }.average().toFloat()
        fun sx(x: Float) = cx + (x - cx) * scale
        fun sy(y: Float) = cy + (y - cy) * scale
        return Target.DistanceFrame(Box(sx(seen.minOf { it.x }), sy(seen.minOf { it.y }), sx(seen.maxOf { it.x }), sy(seen.maxOf { it.y })))
    }

    private companion object {
        const val MAX_ROLL = 30f
        const val DISTANCE_SLACK = 0.2f
        const val ZOOM_SLACK = 0.1f
        const val STEP_M = 0.7f
        const val EDGE = 0.15f
    }
}

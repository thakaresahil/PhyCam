package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Finding
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import kotlin.math.hypot

/** The phone shaking: gyroscope speed averaged over 300 ms, in rad/s. */
class HoldRule : Rule {
    override val stage = Stage.HOLD

    override fun evaluate(input: CoachInput): List<Finding> =
        if (input.sensors.shake > SHAKE) listOf(Finding(stage, "hold.shake", 0.9f, "Hold still")) else emptyList()

    private companion object {
        const val SHAKE = 0.3f
    }
}

/**
 * How fast the body moves across the frame, in frame heights per second: the mean shift of the torso
 * and head points seen in both poses. Null when none are.
 */
fun bodySpeed(before: List<Landmark>, after: List<Landmark>, aspect: Float, nanos: Long): Float? {
    if (nanos <= 0) return null
    val shifts = TRACKED.filter { before.seen(it) && after.seen(it) }.map {
        hypot((after[it.ordinal].x - before[it.ordinal].x) * aspect, after[it.ordinal].y - before[it.ordinal].y)
    }
    return if (shifts.isEmpty()) null else shifts.average().toFloat() * 1e9f / nanos
}

/** Moving faster than this needs short exposures. */
const val FAST_BODY = 0.15f

private val TRACKED = listOf(BodyPart.NOSE, BodyPart.LEFT_SHOULDER, BodyPart.RIGHT_SHOULDER, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)

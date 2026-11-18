package dev.phycam.core.coach

import dev.phycam.core.model.Cue
import dev.phycam.core.model.CueKind
import dev.phycam.core.model.SensorState
import kotlin.math.abs

/**
 * Asks the photographer to level the horizon when the phone is rolled more than [toleranceDegrees].
 * The cue value is the roll to correct: positive means rotate the phone counter-clockwise.
 */
class LevelRule(private val toleranceDegrees: Float = DEFAULT_TOLERANCE_DEGREES) {

    fun evaluate(sensors: SensorState): Cue? =
        if (abs(sensors.rollDegrees) > toleranceDegrees) {
            Cue(CueKind.LEVEL, value = sensors.rollDegrees)
        } else {
            null
        }

    companion object {
        const val DEFAULT_TOLERANCE_DEGREES = 0.5f
    }
}

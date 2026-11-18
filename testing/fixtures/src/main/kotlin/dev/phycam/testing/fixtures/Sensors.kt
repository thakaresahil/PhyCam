package dev.phycam.testing.fixtures

import dev.phycam.core.model.SensorState

/** Ready-made sensor readings for tests. */
object Sensors {
    val level = SensorState(rollDegrees = 0f, pitchDegrees = 0f)

    fun rolled(degrees: Float) = level.copy(rollDegrees = degrees)

    fun pitched(degrees: Float) = level.copy(pitchDegrees = degrees)
}

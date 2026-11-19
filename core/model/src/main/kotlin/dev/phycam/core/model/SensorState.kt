package dev.phycam.core.model

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Phone orientation and motion.
 * Roll is rotation around the lens axis (0 = level horizon, positive = turned clockwise),
 * pitch is tilt toward or away from the sky (0 = upright, ±90 = lying flat).
 * Shake is the gyroscope speed averaged over the last 300 ms, in rad/s.
 */
data class SensorState(
    val rollDegrees: Float,
    val pitchDegrees: Float,
    val shake: Float = 0f,
) {
    /** Roll only means something while the phone is held roughly upright. */
    val isUpright: Boolean get() = abs(pitchDegrees) < MAX_UPRIGHT_PITCH

    /** The back camera's tilt above the horizon: pitch is positive when the screen faces up, which points the lens down. */
    val cameraTiltDegrees: Float get() = -pitchDegrees

    companion object {
        private const val MAX_UPRIGHT_PITCH = 60f

        /** From a gravity reading in device axes (x right, y up, z out of the screen), portrait. */
        fun fromGravity(x: Float, y: Float, z: Float) = SensorState(
            rollDegrees = Math.toDegrees(atan2(-x, y).toDouble()).toFloat(),
            pitchDegrees = Math.toDegrees(atan2(z, hypot(x, y)).toDouble()).toFloat(),
        )
    }
}

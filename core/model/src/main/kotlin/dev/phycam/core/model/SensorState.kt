package dev.phycam.core.model

/**
 * Phone orientation and motion.
 * Roll is rotation around the lens axis (0 = level horizon), pitch is tilt up or down (0 = upright).
 * Shake is a 0 to 1 score from the gyroscope.
 */
data class SensorState(
    val rollDegrees: Float,
    val pitchDegrees: Float,
    val shake: Float = 0f,
)

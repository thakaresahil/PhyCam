package dev.phycam.core.model

/**
 * One recorded analysis frame, for replaying real sessions in tests.
 * Text form, one line per frame: `timestamp roll pitch` then 33 × `x y z visibility`, or `-` when no body was found.
 */
data class SessionFrame(
    val timestampNanos: Long,
    val sensors: SensorState,
    val pose: PoseFrame?,
) {
    fun encode(): String = buildString {
        append(timestampNanos).append(' ').append(sensors.rollDegrees).append(' ').append(sensors.pitchDegrees)
        if (pose == null) {
            append(" -")
        } else {
            for (l in pose.landmarks) append(' ').append(l.x).append(' ').append(l.y).append(' ').append(l.z).append(' ').append(l.visibility)
        }
    }

    companion object {
        fun decode(line: String): SessionFrame {
            val parts = line.trim().split(' ')
            val timestamp = parts[0].toLong()
            val sensors = SensorState(rollDegrees = parts[1].toFloat(), pitchDegrees = parts[2].toFloat())
            val pose = if (parts[3] == "-") {
                null
            } else {
                PoseFrame(
                    timestampNanos = timestamp,
                    landmarks = parts.drop(3).map { it.toFloat() }.chunked(4).map { Landmark(it[0], it[1], it[2], it[3]) },
                )
            }
            return SessionFrame(timestamp, sensors, pose)
        }
    }
}

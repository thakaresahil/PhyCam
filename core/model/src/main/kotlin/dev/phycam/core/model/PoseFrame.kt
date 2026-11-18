package dev.phycam.core.model

/** A single body detected in one analysis frame. */
data class PoseFrame(
    val timestampNanos: Long,
    val landmarks: List<Landmark>,
) {
    init {
        require(landmarks.size == BodyPart.entries.size) {
            "Expected ${BodyPart.entries.size} landmarks, got ${landmarks.size}"
        }
    }

    operator fun get(part: BodyPart): Landmark = landmarks[part.ordinal]
}

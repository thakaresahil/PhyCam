package dev.phycam.core.poselib

import dev.phycam.core.model.Landmark

enum class ShotType { FULL_BODY, THREE_QUARTER, HALF_BODY, CLOSE_UP }

/**
 * A suggested pose: target keypoints as recorded (normalised frame coordinates), plus the scene tags
 * it suits, using ADE20K class names such as "wall", "stairs" or "railing".
 *
 * Text form, one `key: value` per line:
 * ```
 * id: wall-lean
 * name: Shoulder lean on the wall
 * shot: FULL_BODY
 * tags: wall, column
 * pose: x y z visibility … (33 landmarks)
 * ```
 */
data class PoseTemplate(
    val id: String,
    val name: String,
    val shotType: ShotType,
    val tags: Set<String>,
    val landmarks: List<Landmark>,
) {
    fun format(): String = buildString {
        appendLine("id: $id")
        appendLine("name: $name")
        appendLine("shot: ${shotType.name}")
        appendLine("tags: ${tags.joinToString(", ")}")
        appendLine("pose: " + landmarks.joinToString(" ") { "${it.x} ${it.y} ${it.z} ${it.visibility}" })
    }

    companion object {
        fun parse(text: String): PoseTemplate {
            val fields = text.lines().filter { ':' in it }.associate { line ->
                line.substringBefore(':').trim() to line.substringAfter(':').trim()
            }
            fun field(key: String) = requireNotNull(fields[key]) { "Pose template is missing '$key'" }
            val numbers = field("pose").split(' ').map { it.toFloat() }
            require(numbers.size == LANDMARKS * 4) { "Pose needs ${LANDMARKS * 4} numbers, got ${numbers.size}" }
            return PoseTemplate(
                id = field("id"),
                name = field("name"),
                shotType = ShotType.valueOf(field("shot")),
                tags = field("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
                landmarks = numbers.chunked(4).map { Landmark(it[0], it[1], it[2], it[3]) },
            )
        }

        private const val LANDMARKS = 33
    }
}

package dev.phycam.core.poselib

import dev.phycam.core.model.Landmark

enum class ShotType { FULL_BODY, THREE_QUARTER, HALF_BODY, CLOSE_UP }

/**
 * A suggested pose: target keypoints normalised by torso length, plus the scene tags it suits
 * (for example "wall", "steps", "railing").
 */
data class PoseTemplate(
    val id: String,
    val name: String,
    val shotType: ShotType,
    val tags: Set<String>,
    val landmarks: List<Landmark>,
)

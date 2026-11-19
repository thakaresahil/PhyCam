package dev.phycam.core.coach

import dev.phycam.core.poselib.PoseTemplate

/**
 * Orders poses by how well the scene supports them: a pose scores the largest share of the frame
 * covered by any of its tags. Tags below [minCoverage] do not count, and ties keep library order.
 */
fun rankPoses(
    poses: List<PoseTemplate>,
    coverage: Map<String, Float>,
    minCoverage: Float = 0.02f,
): List<PoseTemplate> = poses.sortedByDescending { pose ->
    pose.tags.maxOfOrNull { tag -> coverage[tag]?.takeIf { it >= minCoverage } ?: 0f } ?: 0f
}

package dev.phycam.tools.posebuilder

import dev.phycam.core.poselib.PoseTemplate
import dev.phycam.core.poselib.ShotType

/**
 * First library, drawn as stick figures because no one was available to pose.
 * shortcut: approximate 2D angles; replace each with a recording of a real person when possible.
 * Tags are ADE20K class names the scene model reports.
 */
val draftPoses: List<PoseTemplate> = listOf(
    draft(
        "wall-shoulder-lean", "Shoulder lean on the wall, ankles crossed", setOf("wall", "column"),
        Figure(torso = -8f, turn = 0.7f, rightUpperArm = -20f, rightForearm = 30f, leftThigh = -4f, leftShin = -14f, rightThigh = -6f, rightShin = -2f),
    ),
    draft(
        "wall-knee-up", "Back to the wall, one foot on it", setOf("wall"),
        Figure(rightThigh = -40f, rightThighScale = 0.7f, rightShin = 12f),
    ),
    draft(
        "step-sit", "Sit on a step, knees to one side", setOf("stairs", "stairway", "step"),
        Figure(turn = 0.8f, hipY = 420f, leftThigh = 60f, rightThigh = 45f, leftThighScale = 0.45f, rightThighScale = 0.45f,
            leftShin = 10f, rightShin = 5f, leftUpperArm = 15f, leftForearm = 60f, rightUpperArm = 10f, rightForearm = 50f),
        ShotType.FULL_BODY,
    ),
    draft(
        "stairs-look-back", "Walk up the steps, look back", setOf("stairs", "stairway", "step"),
        Figure(torso = 3f, turn = 0.5f, leftThigh = -20f, leftShin = 0f, rightThigh = 15f, rightShin = 25f,
            leftUpperArm = 15f, leftForearm = 25f, rightUpperArm = -15f, rightForearm = -5f),
    ),
    draft(
        "railing-forearms", "Forearms on the railing, looking out", setOf("railing", "bannister", "fence"),
        Figure(torso = 12f, turn = 0.3f, leftUpperArm = 55f, leftForearm = 80f, rightUpperArm = 50f, rightForearm = 78f),
        ShotType.THREE_QUARTER,
    ),
    draft(
        "bench-edge", "Sit on the edge of the bench, one leg out", setOf("bench", "seat", "sofa", "chair"),
        Figure(turn = 0.7f, hipY = 420f, leftThigh = 50f, leftThighScale = 0.5f, leftShin = 0f, rightThigh = -30f, rightThighScale = 0.8f,
            rightShin = -50f, leftUpperArm = 25f, leftForearm = 20f, rightUpperArm = -25f, rightForearm = -20f),
    ),
    draft(
        "walk-toward", "Walk toward the camera", setOf("path", "road", "sidewalk", "grass", "sand"),
        Figure(leftThigh = -5f, leftThighScale = 0.85f, leftShin = 5f, rightThigh = 5f, rightShin = -12f,
            leftUpperArm = 12f, leftForearm = 20f, rightUpperArm = -8f, rightForearm = -5f),
    ),
    draft(
        "path-look-back", "Look back over the shoulder", setOf("path", "road", "sidewalk", "grass", "sand"),
        Figure(turn = 0.4f, leftThigh = -12f, leftShin = -4f, rightThigh = 12f, rightShin = 18f),
    ),
    draft(
        "tree-hand-lean", "Light lean, one hand on the trunk", setOf("tree", "palm", "column"),
        Figure(torso = -5f, turn = 0.7f, rightUpperArm = -100f, rightForearm = -120f, leftThigh = 8f, leftShin = -4f, rightThigh = -8f),
    ),
    draft(
        "doorway-hand", "Stand in the doorway, hand on the frame", setOf("door", "screen door"),
        Figure(leftUpperArm = 120f, leftForearm = 160f, leftThigh = 3f, rightThigh = -10f),
    ),
)

private fun draft(id: String, name: String, tags: Set<String>, figure: Figure, shot: ShotType = ShotType.FULL_BODY) =
    PoseTemplate(id, name, shot, tags, figure.landmarks())

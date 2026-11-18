package dev.phycam.core.model

/**
 * One body keypoint in normalised image coordinates.
 * x and y run from 0 to 1 across the analysis frame; z is relative depth; visibility is 0 to 1.
 */
data class Landmark(
    val x: Float,
    val y: Float,
    val z: Float = 0f,
    val visibility: Float = 1f,
)

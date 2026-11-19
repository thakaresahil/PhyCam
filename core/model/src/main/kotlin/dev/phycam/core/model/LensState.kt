package dev.phycam.core.model

import kotlin.math.hypot
import kotlin.math.max

/**
 * The main camera's optics and the current zoom. Focal length is the 1× lens; CameraX zoom ratios are
 * relative to it even when it switches to another lens.
 */
data class LensState(
    val focalMm: Float,
    val sensorWidthMm: Float,
    val sensorHeightMm: Float,
    val zoom: Float,
    val front: Boolean = false,
) {
    /** Focal length in pixels for an upright frame of this size; the frame's long side spans the sensor's long side. */
    fun focalPx(imageWidth: Int, imageHeight: Int): Float =
        focalMm / max(sensorWidthMm, sensorHeightMm) * max(imageWidth, imageHeight) * zoom

    /** 35 mm equivalent focal length at the current zoom. */
    val eq35: Float get() = focalMm * zoom * FULL_FRAME_DIAGONAL_MM / hypot(sensorWidthMm, sensorHeightMm)

    private companion object {
        const val FULL_FRAME_DIAGONAL_MM = 43.27f
    }
}

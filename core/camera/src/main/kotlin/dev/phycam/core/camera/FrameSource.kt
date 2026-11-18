package dev.phycam.core.camera

import kotlinx.coroutines.flow.Flow

/** Metadata for one downscaled analysis frame. Pixel access is added with CameraX in milestone 1. */
data class AnalysisFrame(
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val timestampNanos: Long,
)

/** A stream of analysis frames: the live camera on a phone, or saved images in tests. */
interface FrameSource {
    val frames: Flow<AnalysisFrame>
}

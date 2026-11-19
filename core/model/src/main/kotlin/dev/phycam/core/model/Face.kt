package dev.phycam.core.model

/**
 * One face from the face mesh. [points] are the 478 mesh landmarks, normalised like [Landmark];
 * [blendshapes] are the model's 0 to 1 expression scores by name (e.g. "eyeBlinkLeft").
 * Head angles in degrees: [yaw] positive when the face turns toward image right, [pitch] positive
 * with the chin up, [roll] positive when the head tips clockwise.
 */
data class FaceFrame(
    val points: List<Landmark>,
    val blendshapes: Map<String, Float>,
    val yaw: Float,
    val pitch: Float,
    val roll: Float,
) {
    fun blend(name: String) = blendshapes[name] ?: 0f

    /** Either eye more than half shut. */
    val blinking get() = blend("eyeBlinkLeft") > BLINK || blend("eyeBlinkRight") > BLINK

    companion object {
        const val BLINK = 0.5f
    }
}

/** Luma and chroma of a patch, each 0 to 1 (YCbCr, chroma centred on 0.5). */
data class Tone(val y: Float, val cb: Float, val cr: Float)

/**
 * Light on a face, sampled in small patches placed by the mesh. Left and right are image sides.
 * [ring] is the luma of the background around the head, null without a person mask; [clipped] is the
 * share of face pixels at luma 250 or more.
 */
data class FaceLight(
    val leftCheek: Tone,
    val rightCheek: Tone,
    val sockets: Float,
    val underNose: Float,
    val irisPeak: Float,
    val irisMean: Float,
    val face: Float,
    val ring: Float?,
    val clipped: Float,
)

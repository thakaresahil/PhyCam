package dev.phycam.core.camera

import androidx.camera.extensions.ExtensionMode

/** The "Capture mode" setting. */
enum class CaptureMode(val label: String) { AUTO("Auto"), FUSION("Fusion"), PLAIN("Plain") }

/** How the next photo is taken. */
enum class Shot { HDR, NIGHT, FUSION, PLAIN }

/**
 * Picks the shot. Auto uses the camera's HDR extension, or NIGHT when the scene is [dark]; when the lens
 * has no extension that runs alongside coaching it falls back to Fusion, or Plain on phones too small for it.
 */
fun chooseShot(mode: CaptureMode, profile: DeviceProfile?, front: Boolean, dark: Boolean): Shot {
    val fusion = if (profile?.fusion == true) Shot.FUSION else Shot.PLAIN
    return when (mode) {
        CaptureMode.PLAIN -> Shot.PLAIN
        CaptureMode.FUSION -> fusion
        CaptureMode.AUTO -> when {
            profile == null -> Shot.PLAIN
            dark && profile.hasExtension(front, "NIGHT") -> Shot.NIGHT
            profile.hasExtension(front, "HDR") -> Shot.HDR
            else -> fusion
        }
    }
}

/** The CameraX extension mode to bind for [shot], or null for a normal binding. */
fun Shot.extensionMode(): Int? = when (this) {
    Shot.HDR -> ExtensionMode.HDR
    Shot.NIGHT -> ExtensionMode.NIGHT
    else -> null
}

/**
 * "Dark" for the Auto night choice: analysis-frame mean luma under 50 with an exposure of 1/30 s or
 * longer, let go only above 60 so the choice does not flap. Call once per frame.
 */
class DarkScene {
    var dark = false
        private set

    fun update(meanLuma: Float, exposureNanos: Long): Boolean {
        dark = if (dark) meanLuma < BRIGHT_AGAIN else meanLuma < DARK && exposureNanos >= LONG_EXPOSURE
        return dark
    }

    private companion object {
        const val DARK = 50f
        const val BRIGHT_AGAIN = 60f
        const val LONG_EXPOSURE = 33_000_000L
    }
}

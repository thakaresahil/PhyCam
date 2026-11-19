package dev.phycam.core.coach

import dev.phycam.core.model.FaceLight
import dev.phycam.core.model.Finding
import dev.phycam.core.model.Stage
import kotlin.math.abs
import kotlin.math.hypot

/** Light on the face, from the mesh-placed samples, and the sun's direction outdoors. */
class LightRules : Rule {
    override val stage = Stage.LIGHT

    override fun evaluate(input: CoachInput): List<Finding>? {
        val light = input.light
        val outdoors = input.scene?.outdoors == true
        val sun = sunFinding(input, outdoors)
        if (light == null) return sun
        val closeUp = isCloseUp(input.pose!!)
        val (dark, bright) = light.cheeks()
        val cheeks = (dark + bright) / 2
        val topLit = light.sockets < TOP * cheeks
        return sun.orEmpty() + listOfNotNull(
            if (!topLit) null else if (outdoors) {
                Finding(stage, "light.top", 0.7f, "Move into the shade")
            } else {
                Finding(stage, "light.top", 0.7f, "Tilt your face up slightly")
            },
            light.ring?.takeIf { light.face < BACKLIT * it }?.let { Finding(stage, "light.backlit", 0.6f, "Turn to face the light") },
            Finding(stage, "light.hard.side", 0.5f, "Turn toward the light").takeIf { bright > HARD * dark.coerceAtLeast(0.01f) },
            Finding(stage, "light.mixed", 0.4f, "Turn off the room light").takeIf {
                hypot(light.leftCheek.cb - light.rightCheek.cb, light.leftCheek.cr - light.rightCheek.cr) > MIXED
            },
            Finding(stage, "light.flat", 0.2f, "Turn slightly toward the light").takeIf {
                closeUp && !topLit && bright > 0f && (bright - dark) / bright < FLAT
            },
            Finding(stage, "light.catchlight", 0.3f, "Face the window a bit").takeIf { closeUp && light.irisPeak - light.irisMean < CATCHLIGHT },
        )
    }

    /**
     * Sun straight behind the photographer gives flat light and squinting: walk round to put it at 45°.
     * Null when the sun cannot be judged.
     */
    private fun sunFinding(input: CoachInput, outdoors: Boolean): List<Finding>? {
        val sun = input.sun ?: return null
        val heading = input.heading ?: return null
        // Overhead or set, the sun's compass direction says little.
        if (!outdoors || sun.elevation !in 0f..SUN_HIGH) return null
        // Heading is where the lens points, so the sun is behind the photographer near ±180°.
        val relative = signedDegrees(sun.azimuth - heading)
        if (abs(relative) < SUN_BEHIND) return emptyList()
        val words = if (relative > 0) "Walk a quarter turn left" else "Walk a quarter turn right"
        return listOf(Finding(stage, "light.sun.behind", 0.5f, words))
    }

    private companion object {
        const val TOP = 0.65f
        const val BACKLIT = 0.5f
        const val HARD = 3f
        const val MIXED = 0.06f
        const val FLAT = 0.08f
        const val CATCHLIGHT = 0.25f
        const val SUN_HIGH = 60f
        const val SUN_BEHIND = 135f
    }
}

/** Darker and brighter cheek luma. */
private fun FaceLight.cheeks(): Pair<Float, Float> =
    minOf(leftCheek.y, rightCheek.y) to maxOf(leftCheek.y, rightCheek.y)

/** Which image side the key light comes from, or null when it is near the front. */
fun FaceLight.lightSide(): Edge? = when {
    leftCheek.y > SIDE * rightCheek.y -> Edge.LEFT
    rightCheek.y > SIDE * leftCheek.y -> Edge.RIGHT
    else -> null
}

enum class LightPattern { FLAT, BUTTERFLY, LOOP, REMBRANDT, SPLIT }

/**
 * The portrait lighting pattern, from the cheek ratio and the shadow under the nose.
 * shortcut: ratio bands are textbook values (loop ≈ 2:1, Rembrandt ≈ 3:1, split beyond); check them on real portraits.
 */
fun FaceLight.pattern(): LightPattern {
    val (dark, bright) = cheeks()
    val ratio = bright / dark.coerceAtLeast(0.01f)
    return when {
        ratio >= 4f -> LightPattern.SPLIT
        ratio >= 2.5f -> LightPattern.REMBRANDT
        ratio >= 1.4f -> LightPattern.LOOP
        underNose < NOSE_SHADOW * (dark + bright) / 2 -> LightPattern.BUTTERFLY
        else -> LightPattern.FLAT
    }
}

private const val SIDE = 1.1f
private const val NOSE_SHADOW = 0.75f

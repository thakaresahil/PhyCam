package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.FaceLight
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import dev.phycam.core.model.Tone
import dev.phycam.testing.fixtures.Sensors
import org.junit.jupiter.api.Test

class LightRulesTest {
    private val body = List(33) { Landmark(0.5f, 0.5f, visibility = 0f) }

    /** Soft light from image left: a gentle cheek ratio, lit sockets, catchlights, a mid background. */
    private val good = FaceLight(
        leftCheek = Tone(0.6f, 0.45f, 0.58f), rightCheek = Tone(0.4f, 0.45f, 0.58f),
        sockets = 0.45f, underNose = 0.4f, irisPeak = 0.8f, irisMean = 0.3f, face = 0.5f, ring = 0.4f, clipped = 0f,
    )

    private fun outdoorsScene(): SceneGrid {
        val names = listOf("wall", "sky")
        return SceneGrid(2, 2, byteArrayOf(1, 1, 0, 0), names)
    }

    private fun keys(light: FaceLight?, scene: SceneGrid? = null, sun: SunPosition? = null, heading: Float? = null) =
        LightRules().evaluate(CoachInput(body, 480, 640, Sensors.level, null, null, setOf(Stage.LIGHT), 0, light = light, scene = scene, sun = sun, heading = heading))
            ?.map { it.key to it.cue }

    @Test
    fun `soft side light passes`() {
        assertThat(keys(good)).isEmpty()
    }

    @Test
    fun `top light says shade outdoors and tilt indoors`() {
        val top = good.copy(sockets = 0.2f)
        assertThat(keys(top)).containsExactly("light.top" to "Tilt your face up slightly")
        assertThat(keys(top, outdoorsScene())).containsExactly("light.top" to "Move into the shade")
    }

    @Test
    fun `each light problem on its own`() {
        assertThat(keys(good.copy(face = 0.3f, ring = 0.9f))?.map { it.first }).containsExactly("light.backlit")
        assertThat(keys(good.copy(rightCheek = Tone(0.15f, 0.45f, 0.58f), sockets = 0.3f))?.map { it.first }).containsExactly("light.hard.side")
        assertThat(keys(good.copy(rightCheek = Tone(0.4f, 0.55f, 0.48f)))?.map { it.first }).containsExactly("light.mixed")
    }

    @Test
    fun `sun right behind the photographer, outdoors`() {
        val sun = SunPosition(elevation = 30f, azimuth = 170f)
        assertThat(keys(null, outdoorsScene(), sun, heading = 0f)).containsExactly("light.sun.behind" to "Walk a quarter turn left")
        assertThat(keys(null, outdoorsScene(), sun, heading = 340f)).containsExactly("light.sun.behind" to "Walk a quarter turn right")
        // Backlight and side light are fine; so is anything indoors or with no face and no sun.
        assertThat(keys(null, outdoorsScene(), sun, heading = 170f)).isEmpty()
        assertThat(keys(null, null, sun, heading = 0f)).isNull()
        assertThat(keys(null)).isNull()
    }

    @Test
    fun `light side and pattern`() {
        assertThat(good.lightSide()).isEqualTo(Edge.LEFT)
        assertThat(good.pattern()).isEqualTo(LightPattern.LOOP)
        val even = good.copy(rightCheek = good.leftCheek, underNose = 0.55f)
        assertThat(even.lightSide()).isNull()
        assertThat(even.pattern()).isEqualTo(LightPattern.FLAT)
        assertThat(even.copy(underNose = 0.2f).pattern()).isEqualTo(LightPattern.BUTTERFLY)
        assertThat(good.copy(rightCheek = Tone(0.1f, 0.5f, 0.5f)).pattern()).isEqualTo(LightPattern.SPLIT)
    }
}

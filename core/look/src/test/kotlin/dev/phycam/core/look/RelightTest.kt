package dev.phycam.core.look

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class RelightTest {
    private val grey = (0xFF shl 24) or (100 shl 16) or (100 shl 8) or 100
    private fun red(c: Int) = c shr 16 and 0xFF

    /** A 2 × 1 grid: left cell background, right cell person; both normals face the camera. */
    private fun maps(normalX: Float = 0f, faceWeight: Float = 1f) = RelightMaps(
        2, 1,
        normals = IntArray(2) { (0xFF shl 24) or (byte(normalX * 0.5f + 0.5f) shl 16) or (byte(0.5f) shl 8) or byte(faceWeight) },
        mattes = intArrayOf((0xFF shl 24), (0xFF shl 24) or (255 shl 16)),
        face = null,
    )

    private fun relight(recipe: Relight, u: Float, maps: RelightMaps = maps(), light: FloatArray = floatArrayOf(0f, 0f, 1f), strength: Float = 1f, argb: Int = grey) =
        Relighter(recipe, maps, light, strength, lut = null, aspect = 2f).apply(argb, u, 0.5f)

    @Test
    fun `off and zero strength change nothing`() {
        assertThat(relight(Relight.OFF, 0.75f)).isEqualTo(grey)
        assertThat(relight(Relight.CONTOUR, 0.75f, strength = 0f)).isEqualTo(grey)
    }

    @Test
    fun `wrap shading lights a face turned to the light more than one turned away`() {
        val toward = red(relight(Relight.CONTOUR, 0.75f, maps(normalX = 0.7f), light = floatArrayOf(0.7f, 0f, 0.7f)))
        val away = red(relight(Relight.CONTOUR, 0.75f, maps(normalX = -0.7f), light = floatArrayOf(0.7f, 0f, 0.7f)))

        // shade = (n·L + 0.5) / 1.5: 0.98 toward, 0.33 away, so M = 1.29 and 0.83 at a = 0.6, k = 0.7.
        assertThat(toward).isIn(127..130)
        assertThat(away).isIn(82..84)
    }

    @Test
    fun `studio dims the background and stage blacks it out`() {
        assertThat(red(relight(Relight.STUDIO, 0.25f))).isEqualTo(85)
        assertThat(relight(Relight.STAGE, 0.25f) and 0xFFFFFF).isEqualTo(0)
    }

    @Test
    fun `high-key mono turns the background white and the subject grey`() {
        val colour = (0xFF shl 24) or (200 shl 16) or (90 shl 8) or 40
        val background = relight(Relight.HIGH_KEY_MONO, 0.25f, argb = colour)
        val subject = relight(Relight.HIGH_KEY_MONO, 0.75f, argb = colour)

        assertThat(background and 0xFFFFFF).isEqualTo(0xFFFFFF)
        assertThat(subject shr 16 and 0xFF).isEqualTo(subject and 0xFF)
    }

    @Test
    fun `highlights roll off instead of clipping`() {
        assertThat(knee(0.5f)).isEqualTo(0.5f)
        assertThat(knee(1.3f)).isLessThan(1f)
        assertThat(knee(1.0f)).isGreaterThan(0.95f)
    }

    @Test
    fun `the default contour puck sits on the brighter cheek's side and above the face`() {
        val left = FaceSpot(0.5f, 0.4f, 0.2f, emptyList(), brightSide = -1f)
        val (u, v) = Relight.CONTOUR.defaultPuck(left, aspect = 0.75f)

        assertThat(u).isLessThan(0.5f)
        assertThat(v).isLessThan(0.4f)
        val l = Relight.light(u, v, left, aspect = 0.75f)
        assertThat(Math.toDegrees(Math.asin(l[1].toDouble()))).isWithin(0.5).of(30.0)
        assertThat(Math.toDegrees(Math.atan2(l[0].toDouble(), l[2].toDouble()))).isWithin(0.5).of(-45.0)
    }
}

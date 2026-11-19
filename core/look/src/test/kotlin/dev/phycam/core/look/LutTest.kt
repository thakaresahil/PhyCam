package dev.phycam.core.look

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class LutTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    private fun channels(c: Int) = listOf(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)

    @Test
    fun `natural look leaves every colour alone`() {
        val lut = Lut.of(LookPreset.NATURAL)
        for (c in listOf(argb(0, 0, 0), argb(255, 255, 255), argb(12, 200, 77), argb(250, 3, 130))) {
            assertThat(lut.apply(c)).isEqualTo(c)
        }
    }

    @Test
    fun `table matches the look function between grid points`() {
        val look = LookPreset.COOL_CINEMATIC
        val lut = Lut.of(look)
        val color = argb(97, 151, 203)
        val exact = look.transform(floatArrayOf(97 / 255f, 151 / 255f, 203 / 255f)).map { (it * 255).toInt() }

        channels(lut.apply(color)).zip(exact).forEach { (got, want) -> assertThat(got).isWithin(3).of(want) }
    }

    @Test
    fun `mono is grey and keeps alpha`() {
        val out = Lut.of(LookPreset.MONO).apply((0x80 shl 24) or (200 shl 16) or (40 shl 8) or 90)
        val (r, g, b) = channels(out)

        assertThat(r).isEqualTo(g)
        assertThat(g).isEqualTo(b)
        assertThat(out ushr 24).isEqualTo(0x80)
    }

    @Test
    fun `warm film makes a grey warmer`() {
        val (r, _, b) = channels(Lut.of(LookPreset.WARM_FILM).apply(argb(128, 128, 128)))

        assertThat(r).isGreaterThan(b)
    }

    @Test
    fun `strip has blue squares with red across and green down`() {
        val lut = Lut.of(LookPreset.NATURAL, size = 3)
        val strip = lut.toStrip()
        // x = blue square 2 × 3 + red 1, y = green 0 → colour (0.5, 0, 1).
        assertThat(channels(strip[0 * 9 + 2 * 3 + 1])).containsExactly(128, 0, 255).inOrder()
    }
}

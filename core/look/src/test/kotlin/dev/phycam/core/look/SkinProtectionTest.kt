package dev.phycam.core.look

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class SkinProtectionTest {
    private fun argb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test
    fun `light, medium and dark skin tones read as skin`() {
        for (tone in listOf(argb(233, 190, 160), argb(198, 134, 66), argb(141, 85, 36))) {
            assertThat(skinLikelihood(tone)).isGreaterThan(0.5f)
        }
    }

    @Test
    fun `sky, foliage and grey do not`() {
        for (c in listOf(argb(90, 150, 230), argb(60, 140, 50), argb(128, 128, 128))) {
            assertThat(skinLikelihood(c)).isLessThan(0.1f)
        }
    }

    @Test
    fun `skin inside the person keeps most of its colour under a strong look`() {
        val lut = Lut.of(LookPreset.COOL_CINEMATIC)
        val skin = argb(198, 134, 66)
        fun distance(a: Int, b: Int) = listOf(16, 8, 0).sumOf { Math.abs((a shr it and 0xFF) - (b shr it and 0xFF)) }

        val unprotected = distance(lut.apply(skin), skin)
        val protected = distance(lut.applyProtected(skin, person = 1f), skin)

        assertThat(protected).isLessThan(unprotected / 2)
        assertThat(lut.applyProtected(skin, person = 0f)).isEqualTo(lut.apply(skin))
    }

    @Test
    fun `mask is read by frame position`() {
        // 2 × 2 grid with the person in the top-right cell.
        val mask = PersonMask.fromLabels(byteArrayOf(0, 12, 0, 0), size = 2, personClass = 12)

        assertThat(mask.at(0.9f, 0.1f)).isWithin(0.01f).of(1f)
        assertThat(mask.at(0.1f, 0.1f)).isWithin(0.01f).of(0f)
        assertThat(mask.at(0.5f, 0.1f)).isWithin(0.01f).of(0.5f)
        assertThat(mask.at(1.5f, 0.1f)).isEqualTo(0f)
    }

    @Test
    fun `blur softens a hard edge but keeps solid areas`() {
        // 4 × 1 strip: person on the right half.
        val mask = PersonMask(4, 1, floatArrayOf(0f, 0f, 1f, 1f)).blurred()

        assertThat(mask.at(0.125f, 0.5f)).isWithin(0.01f).of(0f)
        assertThat(mask.at(0.375f, 0.5f)).isWithin(0.01f).of(1f / 3)
        assertThat(mask.at(0.875f, 0.5f)).isWithin(0.01f).of(1f)
    }
}

package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.look.LookPreset
import org.junit.jupiter.api.Test

class LookSuggestionTest {
    @Test
    fun `beach gets rich colour, street gets cinematic, a room gets warm film`() {
        assertThat(suggestLook(mapOf("sky" to 0.4f, "sea" to 0.3f, "sand" to 0.2f))).isEqualTo(LookPreset.RICH_CONTRAST)
        assertThat(suggestLook(mapOf("road" to 0.3f, "building" to 0.4f, "sky" to 0.1f))).isEqualTo(LookPreset.COOL_CINEMATIC)
        assertThat(suggestLook(mapOf("wall" to 0.4f, "floor" to 0.2f, "person" to 0.3f))).isEqualTo(LookPreset.WARM_FILM)
    }

    @Test
    fun `natural when nothing covers enough of the frame`() {
        assertThat(suggestLook(mapOf("person" to 0.8f, "wall" to 0.1f))).isEqualTo(LookPreset.NATURAL)
        assertThat(suggestLook(emptyMap())).isEqualTo(LookPreset.NATURAL)
    }

    @Test
    fun `the look switches only after the new one wins six updates in a row`() {
        val hold = LookHysteresis()
        assertThat(hold.update(LookPreset.WARM_FILM)).isEqualTo(LookPreset.WARM_FILM)
        repeat(5) { assertThat(hold.update(LookPreset.NATURAL)).isEqualTo(LookPreset.WARM_FILM) }
        hold.update(LookPreset.WARM_FILM) // breaks the streak
        repeat(5) { assertThat(hold.update(LookPreset.NATURAL)).isEqualTo(LookPreset.WARM_FILM) }
        assertThat(hold.update(LookPreset.NATURAL)).isEqualTo(LookPreset.NATURAL)
    }
}

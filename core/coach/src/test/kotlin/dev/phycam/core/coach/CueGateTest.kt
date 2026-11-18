package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class CueGateTest {
    private val ms = 1_000_000L
    private val gate = CueGate(holdNanos = 500 * ms, repeatNanos = 4000 * ms)

    @Test
    fun `speaks only after the cue has held for half a second`() {
        assertThat(gate.update("Lift your left arm", 0)).isNull()
        assertThat(gate.update("Lift your left arm", 400 * ms)).isNull()
        assertThat(gate.update("Lift your left arm", 600 * ms)).isEqualTo("Lift your left arm")
    }

    @Test
    fun `a flickering cue is never spoken`() {
        for (t in 0 until 2000 step 100) {
            val cue = if (t / 100 % 2 == 0) "Bend your left knee" else null
            assertThat(gate.update(cue, t * ms)).isNull()
        }
    }

    @Test
    fun `does not repeat the same words within four seconds`() {
        gate.update("Stand up straighter", 0)
        assertThat(gate.update("Stand up straighter", 600 * ms)).isNotNull()
        assertThat(gate.update("Stand up straighter", 3000 * ms)).isNull()
        assertThat(gate.update("Stand up straighter", 4700 * ms)).isEqualTo("Stand up straighter")
    }
}

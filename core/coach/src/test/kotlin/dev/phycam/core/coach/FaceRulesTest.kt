package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.FaceFrame
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import dev.phycam.testing.fixtures.Sensors
import org.junit.jupiter.api.Test

/** A front-facing mesh with only the points the rules read placed; [moves] shifts some of them. */
internal fun mesh(moves: Map<Int, Landmark> = emptyMap()): List<Landmark> {
    val base = mapOf(
        1 to Landmark(0.5f, 0.5f), 234 to Landmark(0.38f, 0.48f), 454 to Landmark(0.62f, 0.48f),
        33 to Landmark(0.41f, 0.42f), 133 to Landmark(0.47f, 0.42f), 263 to Landmark(0.59f, 0.42f), 362 to Landmark(0.53f, 0.42f),
        468 to Landmark(0.44f, 0.42f), 469 to Landmark(0.45f, 0.42f), 473 to Landmark(0.56f, 0.42f), 474 to Landmark(0.57f, 0.42f),
        50 to Landmark(0.42f, 0.52f), 280 to Landmark(0.58f, 0.52f), 159 to Landmark(0.44f, 0.41f), 386 to Landmark(0.56f, 0.41f),
        164 to Landmark(0.5f, 0.56f), 10 to Landmark(0.5f, 0.3f), 152 to Landmark(0.5f, 0.68f),
    ) + moves
    return List(478) { base[it] ?: Landmark(0.5f, 0.5f) }
}

class FaceRulesTest {
    private val body = List(33) { Landmark(0.5f, 0.5f, visibility = 0f) }

    private fun keys(face: FaceFrame, pose: List<Landmark> = body) =
        FaceRules().evaluate(CoachInput(pose, 480, 640, Sensors.level, null, null, setOf(Stage.FACE), 0, face = face))?.map { it.key }

    private fun face(yaw: Float = 0f, pitch: Float = 0f, moves: Map<Int, Landmark> = emptyMap(), blend: Map<String, Float> = emptyMap()) =
        FaceFrame(mesh(moves), blend, yaw, pitch, 0f)

    @Test
    fun `a relaxed face turned toward the camera passes`() {
        assertThat(keys(face(yaw = 10f, pitch = -5f))).isEmpty()
    }

    @Test
    fun `chin up and chin down`() {
        assertThat(keys(face(pitch = 12f))).containsExactly("face.chin.up")
        assertThat(keys(face(pitch = -25f))).containsExactly("face.chin.down")
    }

    @Test
    fun `eyes looking far to the side of the face`() {
        // Both irises at the outer corner side: about 40° of eye turn.
        val side = mapOf(468 to Landmark(0.46f, 0.42f), 473 to Landmark(0.58f, 0.42f))
        assertThat(eyeYaw(mesh(side))).isGreaterThan(15f)
        assertThat(keys(face(moves = side))).containsExactly("face.eyes.side")
    }

    @Test
    fun `nose past the cheek line only counts when the head is turned far`() {
        val nosePast = mapOf(1 to Landmark(0.64f, 0.5f))
        assertThat(keys(face(yaw = 40f, moves = nosePast))).containsExactly("face.nose.cheek")
        assertThat(keys(face(yaw = 40f))).isEmpty()
    }

    @Test
    fun `wide eyes`() {
        assertThat(keys(face(blend = mapOf("eyeWideLeft" to 0.6f, "eyeWideRight" to 0.5f)))).containsExactly("face.eyes.wide")
    }

    @Test
    fun `square shoulders in a close-up, judged without a face mesh too`() {
        fun at(x: Float, y: Float, z: Float = 0f) = Landmark(x, y, z, 1f)
        val closeUp = body.toMutableList().apply {
            this[BodyPart.LEFT_EAR.ordinal] = at(0.58f, 0.4f)
            this[BodyPart.RIGHT_EAR.ordinal] = at(0.42f, 0.4f)
            this[BodyPart.LEFT_SHOULDER.ordinal] = at(0.8f, 0.75f)
            this[BodyPart.RIGHT_SHOULDER.ordinal] = at(0.2f, 0.75f)
        }
        val input = CoachInput(closeUp, 480, 640, Sensors.level, null, null, setOf(Stage.FACE), 0)
        assertThat(FaceRules().evaluate(input)?.map { it.key }).containsExactly("face.shoulders.square")
        // Angled away in depth is fine.
        closeUp[BodyPart.LEFT_SHOULDER.ordinal] = at(0.8f, 0.75f, z = 0.3f)
        assertThat(FaceRules().evaluate(input.copy(pose = closeUp))).isEmpty()
    }

    @Test
    fun `no face and no close-up cannot be judged`() {
        assertThat(FaceRules().evaluate(CoachInput(body, 480, 640, Sensors.level, null, null, setOf(Stage.FACE), 0))).isNull()
    }

    @Test
    fun `either eye half shut is a blink`() {
        assertThat(face(blend = mapOf("eyeBlinkLeft" to 0.7f)).blinking).isTrue()
        assertThat(face(blend = mapOf("eyeBlinkLeft" to 0.2f)).blinking).isFalse()
    }
}

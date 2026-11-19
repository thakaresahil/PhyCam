package dev.phycam.core.coach

import com.google.common.truth.Truth.assertThat
import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.BodyPart.LEFT_ANKLE
import dev.phycam.core.model.BodyPart.LEFT_EAR
import dev.phycam.core.model.BodyPart.LEFT_EYE
import dev.phycam.core.model.BodyPart.LEFT_HIP
import dev.phycam.core.model.BodyPart.LEFT_KNEE
import dev.phycam.core.model.BodyPart.LEFT_SHOULDER
import dev.phycam.core.model.BodyPart.NOSE
import dev.phycam.core.model.BodyPart.RIGHT_ANKLE
import dev.phycam.core.model.BodyPart.RIGHT_EAR
import dev.phycam.core.model.BodyPart.RIGHT_EYE
import dev.phycam.core.model.BodyPart.RIGHT_HIP
import dev.phycam.core.model.BodyPart.RIGHT_KNEE
import dev.phycam.core.model.BodyPart.RIGHT_SHOULDER
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.LensState
import dev.phycam.core.model.SensorState
import dev.phycam.core.model.Stage
import dev.phycam.core.model.Target
import org.junit.jupiter.api.Test

/** Synthetic standing bodies in a 480 × 640 portrait frame. */
internal object Bodies {
    private fun hidden() = Landmark(0.5f, 0.5f, visibility = 0f)

    /** Rows are normalised; parts below the frame are hidden. */
    fun standing(eyes: Float, shoulders: Float, hips: Float, knees: Float, ankles: Float, kneeX: Float = 0.06f): List<Landmark> {
        val pose = MutableList(BodyPart.entries.size) { hidden() }
        fun put(part: BodyPart, x: Float, y: Float) {
            pose[part.ordinal] = if (y in 0f..1f) Landmark(x, y) else Landmark(x, y, visibility = 0.1f)
        }
        put(NOSE, 0.5f, eyes + 0.01f)
        put(LEFT_EYE, 0.51f, eyes); put(RIGHT_EYE, 0.49f, eyes)
        put(LEFT_EAR, 0.53f, eyes); put(RIGHT_EAR, 0.47f, eyes)
        put(LEFT_SHOULDER, 0.56f, shoulders); put(RIGHT_SHOULDER, 0.44f, shoulders)
        put(LEFT_HIP, 0.54f, hips); put(RIGHT_HIP, 0.46f, hips)
        put(LEFT_KNEE, 0.5f + kneeX, knees); put(RIGHT_KNEE, 0.5f - kneeX, knees)
        put(LEFT_ANKLE, 0.54f, ankles); put(RIGHT_ANKLE, 0.46f, ankles)
        return pose
    }

    /** A full body about 4 m away on a 1× lens: torso 0.12 of the frame height. */
    val full = standing(eyes = 0.2f, shoulders = 0.26f, hips = 0.38f, knees = 0.5f, ankles = 0.62f)
    val half = standing(eyes = 0.2f, shoulders = 0.4f, hips = 0.85f, knees = 1.3f, ankles = 1.8f)
    val threeQuarter = standing(eyes = 0.1f, shoulders = 0.2f, hips = 0.5f, knees = 0.8f, ankles = 1.1f)
    val seated = standing(eyes = 0.2f, shoulders = 0.3f, hips = 0.6f, knees = 0.62f, ankles = 0.9f, kneeX = 0.3f)
}

class PlacementTest {
    @Test
    fun `horizon row follows the pitch`() {
        assertThat(horizonRow(320f, 500f, 0f)).isEqualTo(320f)
        assertThat(horizonRow(320f, 500f, 10f)).isWithin(0.5f).of(320f + 88f)
    }

    @Test
    fun `rows map to body levels`() {
        val rows = BodyRows(eyes = 0.2f, shoulders = 0.3f, hips = 0.5f, knees = 0.7f)
        assertThat(rows.levelAt(0.1f)).isEqualTo(BodyLevel.ABOVE_HEAD)
        assertThat(rows.levelAt(0.22f)).isEqualTo(BodyLevel.EYES)
        assertThat(rows.levelAt(0.35f)).isEqualTo(BodyLevel.CHEST)
        assertThat(rows.levelAt(0.45f)).isEqualTo(BodyLevel.WAIST)
        assertThat(rows.levelAt(0.6f)).isEqualTo(BodyLevel.THIGH)
        assertThat(rows.levelAt(0.7f)).isEqualTo(BodyLevel.KNEE)
        assertThat(rows.levelAt(0.9f)).isEqualTo(BodyLevel.BELOW_KNEE)
        for (level in BodyLevel.entries) assertThat(rows.levelAt(rows.rowOf(level))).isEqualTo(level)
    }

    @Test
    fun `distance from the torso`() {
        // Torso of 150 px: shoulders and hips 150 px apart in a 480 × 640 frame.
        val pose = Bodies.standing(eyes = 0.1f, shoulders = 0.2f, hips = 0.2f + 150f / 640, knees = 0.8f, ankles = 0.95f)
        val d = distanceMeters(pose, 480, 640, focalPx = 500f, closeUp = false)
        assertThat(d).isWithin(0.01f).of(1.67f)
    }

    @Test
    fun `shot type from what is visible`() {
        assertThat(shotType(Bodies.full)).isEqualTo(ShotType.FULL)
        assertThat(shotType(Bodies.half)).isEqualTo(ShotType.HALF)
        assertThat(shotType(Bodies.threeQuarter)).isEqualTo(ShotType.THREE_QUARTER)
        assertThat(shotType(Bodies.seated)).isEqualTo(ShotType.SEATED)
        val closeUp = Bodies.standing(eyes = 0.4f, shoulders = 0.85f, hips = 1.5f, knees = 2f, ankles = 2.5f)
        assertThat(shotType(closeUp)).isEqualTo(ShotType.CLOSE_UP)
    }

    // A 1× main camera: 6.4 × 4.8 mm sensor and a 5.6 mm lens give a 560 px focal length on 480 × 640.
    private val lens = LensState(focalMm = 5.6f, sensorWidthMm = 6.4f, sensorHeightMm = 4.8f, zoom = 1f)

    private fun findings(pose: List<Landmark>, tilt: Float, zoom: Float = 1f) = PlacementRule().evaluate(
        CoachInput(pose, 480, 640, SensorState(0f, pitchDegrees = -tilt), lens.copy(zoom = zoom), null, Stage.entries.toSet(), 0),
    )!!

    @Test
    fun `full body from head height asks to lower to the waist`() {
        // Horizon at the eyes (row 0.2): tilt = atan((0.2 - 0.5) × 640 / 560) ≈ -18.9°, lens pointing down.
        val found = findings(Bodies.full, tilt = -18.9f)
        val height = found.single { it.key.startsWith("placement.height") }
        assertThat(height.cue).isEqualTo("Lower to waist height")
        assertThat(height.severity).isEqualTo(0.8f)
        val bar = height.target as Target.HeightBar
        assertThat(bar.label).isEqualTo("waist")
        assertThat(bar.nowY).isWithin(0.01f).of(0.2f)
    }

    @Test
    fun `full body at waist height and level is clean`() {
        // Horizon at row 0.35 (waist) while level would need the waist at the centre; tilted ≈ 9.7° down, so only the tilt is off.
        assertThat(findings(Bodies.full, tilt = -9.7f).map { it.key }).containsExactly("placement.tilt")
        val waistCentred = Bodies.standing(eyes = 0.35f, shoulders = 0.41f, hips = 0.53f, knees = 0.65f, ankles = 0.77f)
        assertThat(findings(waistCentred, tilt = 0f)).isEmpty()
    }

    @Test
    fun `too close asks to step back and too wide a lens asks to zoom`() {
        val found = findings(Bodies.half, tilt = 0f)
        // Torso 0.45 × 640 = 288 px at 560 px focal: 0.97 m, half body wants 1.5 m.
        assertThat(found.map { it.cue }).containsAtLeast("Step back one step", "Switch to 2×")
        assertThat((found.single { it.key == "placement.lens" }.target as Target.LensHint).zoom).isEqualTo(2f)
    }
}

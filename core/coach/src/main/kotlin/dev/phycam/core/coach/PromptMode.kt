package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Box
import dev.phycam.core.model.Landmark
import kotlin.random.Random

/**
 * A small action that makes natural movement. [screen] is the card line (five words or fewer),
 * [spoken] the full instruction; [tags] are the ADE20K classes it needs, empty when it suits anywhere.
 * shortcut: English only; move to string resources when Hindi is added.
 */
data class Prompt(val screen: String, val spoken: String, val tags: Set<String> = emptySet())

private val WALKWAY = setOf("path", "road", "sidewalk", "grass", "sand", "field", "floor")

val PROMPTS = listOf(
    Prompt("Look over your shoulder", "Look over your shoulder at me."),
    Prompt("Fix your sleeve", "Fix your jacket or sleeve."),
    Prompt("Breathe out, drop shoulders", "Breathe out and drop your shoulders."),
    Prompt("Think of something funny", "Think of something that made you laugh."),
    Prompt("Look away, then back", "Look into the distance, then slowly back at me."),
    Prompt("Hand through your hair", "Run a hand through your hair."),
    Prompt("Shift your weight slowly", "Slowly shift your weight from one foot to the other."),
    Prompt("Close eyes, then open", "Close your eyes, breathe, then open them and look at me."),
    Prompt("Adjust your collar", "Adjust your collar or necklace."),
    Prompt("Look down and smile", "Look down at the ground and smile to yourself."),
    Prompt("Turn away, then back", "Turn away from me, then turn back over your shoulder."),
    Prompt("Tuck your hair back", "Tuck your hair behind your ear."),
    Prompt("Cross your arms loosely", "Cross your arms loosely and relax your hands."),
    Prompt("Hands in your pockets", "Put your hands in your pockets and lean back a little."),
    Prompt("Walk toward me slowly", "Walk slowly toward me and look down at your feet, then look up at me.", WALKWAY),
    Prompt("Walk past me", "Walk slowly across in front of me without looking at the camera.", WALKWAY),
    Prompt("Walk away, look back", "Walk away from me, then look back over your shoulder.", WALKWAY),
    Prompt("Turn slowly around", "Turn slowly in a full circle.", setOf("grass", "sand", "field")),
    Prompt("Lean on the wall", "Lean on the wall and look into the distance.", setOf("wall", "column")),
    Prompt("Push off the wall", "Lean on the wall, then push off it gently.", setOf("wall")),
    Prompt("Sit on a step", "Sit on a step and rest your forearms on your knees.", setOf("stairs", "step", "stairway")),
    Prompt("Walk down the steps", "Walk slowly down the steps toward me.", setOf("stairs", "step", "stairway")),
    Prompt("Lean on the railing", "Rest your forearms on the railing and look out.", setOf("railing", "fence", "bannister")),
    Prompt("Sit and lean forward", "Sit on the front edge and lean toward me a little.", setOf("bench", "seat", "chair", "sofa")),
    Prompt("Touch the tree", "Rest one hand on the tree and look up into the branches.", setOf("tree", "palm")),
    Prompt("Lean in the doorway", "Lean in the doorway with one hand on the frame.", setOf("door")),
    Prompt("Look out at the water", "Look out at the water, then turn back to me.", setOf("water", "sea", "lake", "river")),
)

/** A prompt that suits the scene: one using something in it when there is one, else one that suits anywhere. */
fun pickPrompt(coverage: Map<String, Float>, random: Random = Random): Prompt {
    val present = coverage.filterValues { it >= MIN_COVERAGE }.keys
    return PROMPTS.filter { it.tags.any(present::contains) }.ifEmpty { PROMPTS.filter { it.tags.isEmpty() } }.random(random)
}

/** The face if it is seen, else the torso, padded a little; null when neither is. */
fun focusBox(pose: List<Landmark>): Box? {
    fun box(parts: List<BodyPart>, pad: Float): Box? {
        val seen = parts.map { pose[it.ordinal] }.filter { it.visibility >= 0.5f }
        if (seen.size < 2) return null
        return Box(seen.minOf { it.x } - pad, seen.minOf { it.y } - pad, seen.maxOf { it.x } + pad, seen.maxOf { it.y } + pad)
    }
    val face = listOf(BodyPart.NOSE, BodyPart.LEFT_EYE, BodyPart.RIGHT_EYE, BodyPart.LEFT_EAR, BodyPart.RIGHT_EAR)
    val torso = listOf(BodyPart.LEFT_SHOULDER, BodyPart.RIGHT_SHOULDER, BodyPart.LEFT_HIP, BodyPart.RIGHT_HIP)
    return box(face, 0.03f) ?: box(torso, 0f)
}

/** Variance of the 4-neighbour Laplacian of the grey image inside [box]: higher is sharper. [argb] is [width] wide. */
fun laplacianVariance(argb: IntArray, width: Int, height: Int, box: Box): Float {
    val left = (box.left * width).toInt().coerceIn(1, width - 2)
    val right = (box.right * width).toInt().coerceIn(1, width - 2)
    val top = (box.top * height).toInt().coerceIn(1, height - 2)
    val bottom = (box.bottom * height).toInt().coerceIn(1, height - 2)
    fun grey(x: Int, y: Int) = argb[y * width + x].let { (((it shr 16) and 0xFF) * 299 + ((it shr 8) and 0xFF) * 587 + (it and 0xFF) * 114) / 1000f }
    var sum = 0.0
    var sumSq = 0.0
    var count = 0
    for (y in top..bottom) for (x in left..right) {
        val lap = 4 * grey(x, y) - grey(x - 1, y) - grey(x + 1, y) - grey(x, y - 1) - grey(x, y + 1)
        sum += lap
        sumSq += lap * lap
        count++
    }
    if (count == 0) return 0f
    val mean = sum / count
    return (sumSq / count - mean * mean).toFloat()
}

/**
 * One burst frame: how well the pose matched (template match, or body rule pass rate), null with no
 * body; [eyesOpen] null when the face was too small for the face mesh.
 */
data class BurstFrame(val match: Float?, val sharpness: Float, val eyesOpen: Boolean? = null)

/**
 * Index of the frame to keep: 0.5 × pose match + 0.3 × sharpness relative to the burst's sharpest +
 * 0.2 × eyes open. Without a face the eyes' share goes to sharpness.
 */
fun pickBest(frames: List<BurstFrame>): Int {
    val sharpest = frames.maxOf { it.sharpness }.takeIf { it > 0f } ?: 1f
    return frames.indices.maxBy {
        val f = frames[it]
        val sharp = f.sharpness / sharpest
        val eyes = when (f.eyesOpen) {
            null -> 0.2f * sharp
            true -> 0.2f
            false -> 0f
        }
        0.5f * (f.match ?: 0f) + 0.3f * sharp + eyes
    }
}

/**
 * Auto-capture: fires once when the match has held at 90% or better for a second, then waits for the
 * match to drop under 70% before it can fire again, so one pose gives one photo.
 */
class AutoShutter {
    private var armed = true
    private var since: Long? = null

    /** [blinking] holds the shot back a frame without losing the held time. */
    fun update(score: Float?, nowNanos: Long, blinking: Boolean = false): Boolean {
        val s = score ?: 0f
        if (s < REARM) armed = true
        if (!armed || s < FIRE) {
            since = null
            return false
        }
        val start = since ?: nowNanos.also { since = it }
        if (nowNanos - start < HOLD || blinking) return false
        armed = false
        since = null
        return true
    }

    private companion object {
        const val FIRE = 0.9f
        const val REARM = 0.7f
        const val HOLD = 1_000_000_000L
    }
}

private const val MIN_COVERAGE = 0.03f

package dev.phycam.core.coach

import dev.phycam.core.model.FaceFrame
import dev.phycam.core.model.FaceLight
import dev.phycam.core.model.Finding
import dev.phycam.core.model.LensState
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.SensorState
import dev.phycam.core.model.Stage
import kotlin.math.abs

/** Everything the rules look at in one analysis frame. [template] is the target pose's landmarks. */
data class CoachInput(
    val pose: List<Landmark>?,
    val imageWidth: Int,
    val imageHeight: Int,
    val sensors: SensorState,
    val lens: LensState?,
    val template: List<Landmark>?,
    val enabledStages: Set<Stage>,
    val nowNanos: Long,
    val face: FaceFrame? = null,
    val light: FaceLight? = null,
    val scene: SceneGrid? = null,
    val busyEdge: Edge? = null,
    /** Image x of a strong vertical line just above the head, if any. */
    val lineAboveHead: Float? = null,
    val sun: SunPosition? = null,
    /** Compass direction the lens points, degrees clockwise from north. */
    val heading: Float? = null,
) {
    val aspect get() = imageWidth.toFloat() / imageHeight
}

/** One coaching check. */
interface Rule {
    val stage: Stage

    /** Problems found, empty when all is well, or null when this frame cannot be judged. Called only with a pose. */
    fun evaluate(input: CoachInput): List<Finding>?
}

/** Joints sitting on the frame edge. Close-ups crop by design, so they are left alone. */
class CropRule : Rule {
    override val stage = Stage.FRAMING

    override fun evaluate(input: CoachInput): List<Finding> {
        val pose = input.pose!!
        if (isCloseUp(pose)) return emptyList()
        return edgeCuts(pose).map { it.phrase() }.distinct().map { Finding(stage, "framing.cut:$it", 0.6f, it) }
    }
}

/** Corrections toward the target pose. Keeps the last match for the score ring. */
class BodyMatchRule(private val matcher: PoseMatcher = PoseMatcher()) : Rule {
    override val stage = Stage.BODY
    var lastMatch: PoseMatch? = null
        private set

    override fun evaluate(input: CoachInput): List<Finding>? {
        val pose = input.pose!!
        val template = input.template
        lastMatch = if (template == null || isCloseUp(pose)) null else matcher.match(pose, template, input.aspect)
        if (template == null || isCloseUp(pose)) return null
        val match = lastMatch ?: return listOf(Finding(stage, "body.unseen", 0.8f, STEP_BACK))
        val turn = match.turnDegrees?.let {
            val words = if (it > 0) "Turn a little more" else "Face me a little more"
            Finding(stage, "body:$words", (abs(it) / 90f).coerceAtMost(1f), words)
        }
        return match.corrections.map {
            val words = it.phrase()
            Finding(stage, "body:$words", (abs(it.deltaDegrees) / 90f).coerceAtMost(1f), words)
        } + listOfNotNull(turn)
    }
}

/** ADE20K class index per cell of a [width] × [height] grid over the frame. */
class SceneGrid(val width: Int, val height: Int, val labels: ByteArray, val names: List<String>) {
    fun share(name: String): Float {
        val index = names.indexOf(name).takeIf { it >= 0 } ?: return 0f
        return labels.count { (it.toInt() and 0xFF) == index }.toFloat() / labels.size
    }

    /** Enough sky in frame to call it outdoors. */
    val outdoors get() = share("sky") > OUTDOORS_SKY

    private companion object {
        const val OUTDOORS_SKY = 0.1f
    }
}

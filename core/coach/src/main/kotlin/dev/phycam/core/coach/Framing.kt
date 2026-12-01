package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.Box
import dev.phycam.core.model.Finding
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import kotlin.math.abs

/**
 * The head from the pose: top 0.8 head widths (ear to ear) above the eyes, chin 0.6 below, sides at
 * the ears. Null when the eyes or ears are not seen. [aspect] is frame width / height.
 */
fun headBox(pose: List<Landmark>, aspect: Float): Box? {
    val parts = listOf(BodyPart.LEFT_EYE, BodyPart.RIGHT_EYE, BodyPart.LEFT_EAR, BodyPart.RIGHT_EAR)
    if (parts.any { !pose.seen(it) }) return null
    fun at(part: BodyPart) = pose[part.ordinal]
    val eyes = (at(BodyPart.LEFT_EYE).y + at(BodyPart.RIGHT_EYE).y) / 2
    val ears = listOf(at(BodyPart.LEFT_EAR).x, at(BodyPart.RIGHT_EAR).x)
    val width = (ears.max() - ears.min()) * aspect
    if (width <= 0f) return null
    return Box(ears.min(), eyes - HEAD_TOP * width, ears.max(), eyes + CHIN * width)
}

/** Where the area just above the head starts and ends: the head's width plus 20% each side, one head high. */
fun aboveHead(head: Box): Box {
    val w = head.right - head.left
    return Box(head.left - NEAR * w, head.top - (head.bottom - head.top), head.right + NEAR * w, head.top)
}

private val POLES = setOf("pole", "column", "tree", "palm", "streetlight")

/** Headroom, eye line, things growing out of the head, separation from the background and busy edges. */
class FramingRules : Rule {
    override val stage = Stage.FRAMING

    override fun evaluate(input: CoachInput): List<Finding> {
        val pose = input.pose!!
        val findings = mutableListOf<Finding>()
        input.busyEdge?.let { findings += Finding(stage, "framing.edge.busy", 0.2f, "Busy edge on the ${it.name.lowercase()}") }
        val face = input.light?.face
        val ring = input.light?.ring
        if (face != null && ring != null && abs(face - ring) / maxOf(face, ring, 0.01f) < SEPARATION) {
            findings += Finding(stage, "framing.separation", 0.3f, "Step away from the wall")
        }
        val head = headBox(pose, input.aspect) ?: return findings
        val shot = shotType(pose)
        val tight = shot == ShotType.CLOSE_UP || shot == ShotType.HALF
        if (tight && head.top > MUCH_HEADROOM) findings += Finding(stage, "framing.headroom.much", 0.4f, "Less space above the head")
        if (abs(head.top) < NO_HEADROOM) findings += Finding(stage, "framing.headroom.none", 0.5f, "Leave space above the head")
        val eyes = listOf(BodyPart.LEFT_EYE, BodyPart.RIGHT_EYE).filter { pose.seen(it) }.map { pose[it.ordinal].y }
        if (tight && eyes.isNotEmpty()) {
            val eyeRow = eyes.average().toFloat()
            // Tilting the camera up moves the subject down the frame.
            if (eyeRow < EYES_HIGHEST) findings += Finding(stage, "framing.eyes.third", 0.3f, "Tilt up a little")
            if (eyeRow > EYES_LOWEST) findings += Finding(stage, "framing.eyes.third", 0.3f, "Tilt down a little")
        }
        // Mirrored selfies would flip the side to step to; the photographer is the subject there anyway.
        if (input.lens?.front != true) {
            val merger = poleAbove(input.scene, head) ?: input.lineAboveHead
            if (merger != null) {
                // Stepping toward the pole's side slides the background that way, away from the head.
                val side = if (merger > (head.left + head.right) / 2) "right" else "left"
                findings += Finding(stage, "framing.merger", 0.5f, "Step $side, pole behind head")
            }
            cleanerSide(input.scene, pose)?.let { findings += Finding(stage, "framing.background", 0.3f, "Step $it, cleaner background") }
        }
        return findings
    }

    /**
     * Which way the photographer should step so a plainer patch of background lands behind the subject,
     * or null when the background behind them is already plain or neither side is clearly better.
     * Stepping right brings what is now left of the subject in behind them, and the other way round.
     */
    private fun cleanerSide(scene: SceneGrid?, pose: List<Landmark>): String? {
        scene ?: return null
        val seen = pose.filterIndexed { i, _ -> pose.seen(BodyPart.entries[i]) }
        if (seen.size < MIN_SEEN) return null
        val left = seen.minOf { it.x }
        val right = seen.maxOf { it.x }
        val pad = (right - left) * BEHIND_PAD
        val behind = Box(left - pad, seen.minOf { it.y }, right + pad, seen.maxOf { it.y })
        val w = behind.right - behind.left
        val here = clutter(scene, behind) ?: return null
        if (here < CLUTTERED) return null
        val toLeft = clutter(scene, behind.copy(left = behind.left - w, right = behind.left))
        val toRight = clutter(scene, behind.copy(left = behind.right, right = behind.right + w))
        val best = listOfNotNull(toLeft?.let { "right" to it }, toRight?.let { "left" to it }).minByOrNull { it.second } ?: return null
        return best.first.takeIf { best.second < here * CLEANER }
    }

    /**
     * Share of neighbouring background cells inside [box] whose labels differ: 0 for one plain surface,
     * higher for a cluttered patch. People are skipped. Null when too little of [box] is in frame.
     */
    private fun clutter(scene: SceneGrid, box: Box): Float? {
        val inFrame = (minOf(box.right, 1f) - maxOf(box.left, 0f)) / (box.right - box.left)
        if (inFrame < MIN_IN_FRAME) return null
        val person = scene.names.indexOf("person")
        fun label(gx: Int, gy: Int) = scene.labels[gy * scene.width + gx].toInt() and 0xFF
        val x0 = (maxOf(box.left, 0f) * scene.width).toInt()
        val x1 = (minOf(box.right, 1f) * scene.width).toInt().coerceAtMost(scene.width - 1)
        val y0 = (maxOf(box.top, 0f) * scene.height).toInt()
        val y1 = (minOf(box.bottom, 1f) * scene.height).toInt().coerceAtMost(scene.height - 1)
        var pairs = 0
        var differ = 0
        for (gy in y0 until y1) for (gx in x0 until x1) {
            val l = label(gx, gy)
            if (l == person) continue
            for ((nx, ny) in listOf(gx + 1 to gy, gx to gy + 1)) {
                val n = label(nx, ny)
                if (n == person) continue
                pairs++
                if (n != l) differ++
            }
        }
        return if (pairs < MIN_PAIRS) null else differ.toFloat() / pairs
    }

    /** Mean x of pole-like scene cells in the band just above the head, when they cover enough of it. */
    private fun poleAbove(scene: SceneGrid?, head: Box): Float? {
        scene ?: return null
        val poles = scene.names.indices.filter { scene.names[it] in POLES }.toSet()
        val band = Box(head.left, head.top - BAND * (head.bottom - head.top), head.right, head.top)
        val xs = mutableListOf<Float>()
        var cells = 0
        for (gy in (band.top * scene.height).toInt().coerceAtLeast(0)..(band.bottom * scene.height).toInt().coerceAtMost(scene.height - 1)) {
            for (gx in (band.left * scene.width).toInt().coerceAtLeast(0)..(band.right * scene.width).toInt().coerceAtMost(scene.width - 1)) {
                cells++
                if ((scene.labels[gy * scene.width + gx].toInt() and 0xFF) in poles) xs += (gx + 0.5f) / scene.width
            }
        }
        return if (cells > 0 && xs.size >= POLE_SHARE * cells) xs.average().toFloat() else null
    }

    private companion object {
        const val SEPARATION = 0.08f
        const val MUCH_HEADROOM = 0.25f
        const val NO_HEADROOM = 0.02f
        const val EYES_HIGHEST = 0.25f
        const val EYES_LOWEST = 0.42f
        const val BAND = 0.25f
        const val POLE_SHARE = 0.3f

        // shortcut: clutter thresholds are first guesses on DeepLab's 129-cell grid; tune from recordings.
        const val MIN_SEEN = 8
        const val BEHIND_PAD = 0.3f
        const val CLUTTERED = 0.06f
        const val CLEANER = 0.5f
        const val MIN_IN_FRAME = 0.6f
        const val MIN_PAIRS = 200
    }
}

// Measured on the vivo: crown about 0.8 ear spans above the eyes (the nose-to-shoulder rule put it at the brow in close-ups).
private const val HEAD_TOP = 0.8f
private const val CHIN = 0.6f
private const val NEAR = 0.2f

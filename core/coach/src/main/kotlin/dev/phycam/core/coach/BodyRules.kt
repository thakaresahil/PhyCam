package dev.phycam.core.coach

import dev.phycam.core.model.BodyPart
import dev.phycam.core.model.BodyPart.LEFT_ANKLE
import dev.phycam.core.model.BodyPart.LEFT_EAR
import dev.phycam.core.model.BodyPart.LEFT_ELBOW
import dev.phycam.core.model.BodyPart.LEFT_HIP
import dev.phycam.core.model.BodyPart.LEFT_KNEE
import dev.phycam.core.model.BodyPart.LEFT_SHOULDER
import dev.phycam.core.model.BodyPart.LEFT_WRIST
import dev.phycam.core.model.BodyPart.NOSE
import dev.phycam.core.model.BodyPart.RIGHT_ANKLE
import dev.phycam.core.model.BodyPart.RIGHT_EAR
import dev.phycam.core.model.BodyPart.RIGHT_ELBOW
import dev.phycam.core.model.BodyPart.RIGHT_HIP
import dev.phycam.core.model.BodyPart.RIGHT_KNEE
import dev.phycam.core.model.BodyPart.RIGHT_SHOULDER
import dev.phycam.core.model.BodyPart.RIGHT_WRIST
import dev.phycam.core.model.Finding
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Stage
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * A pose in frame-height units (x scaled by width / height) so angles and lengths are true to the
 * photo. z is the model's raw depth, which the thresholds below are written in.
 */
internal class Body(private val pose: List<Landmark>, private val aspect: Float) {
    val seated = isSeated(pose)

    fun seen(vararg parts: BodyPart) = parts.all { pose.seen(it) }
    fun x(p: BodyPart) = pose[p.ordinal].x * aspect
    fun y(p: BodyPart) = pose[p.ordinal].y
    fun z(p: BodyPart) = pose[p.ordinal].z
    fun dist(a: BodyPart, b: BodyPart) = hypot(x(a) - x(b), y(a) - y(b))
    fun midX(a: BodyPart, b: BodyPart) = (x(a) + x(b)) / 2
    fun midY(a: BodyPart, b: BodyPart) = (y(a) + y(b)) / 2

    /** Shoulder mid to hip mid, or null when either pair is not seen. */
    val torso: Float? = if (!seen(LEFT_SHOULDER, RIGHT_SHOULDER, LEFT_HIP, RIGHT_HIP)) null else
        hypot(midX(LEFT_SHOULDER, RIGHT_SHOULDER) - midX(LEFT_HIP, RIGHT_HIP), midY(LEFT_SHOULDER, RIGHT_SHOULDER) - midY(LEFT_HIP, RIGHT_HIP))
            .takeIf { it > 0f }

    /**
     * Angle at [b] between [a] and [c], 0 to 180 degrees; null when any of them is not seen. Uses the
     * model's depth (same scale as x), so a knee or elbow bent toward the lens still reads as bent.
     */
    fun angle(a: BodyPart, b: BodyPart, c: BodyPart): Float? {
        if (!seen(a, b, c)) return null
        val u = floatArrayOf(x(a) - x(b), y(a) - y(b), (z(a) - z(b)) * aspect)
        val v = floatArrayOf(x(c) - x(b), y(c) - y(b), (z(c) - z(b)) * aspect)
        val lengths = sqrt(u[0] * u[0] + u[1] * u[1] + u[2] * u[2]) * sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        if (lengths == 0f) return 180f
        return Math.toDegrees(acos(((u[0] * v[0] + u[1] * v[1] + u[2] * v[2]) / lengths).coerceIn(-1f, 1f)).toDouble()).toFloat()
    }

    /** Distance from [p] to the segment [a]–[b]. */
    fun toSegment(p: BodyPart, a: BodyPart, b: BodyPart): Float {
        val (dx, dy) = x(b) - x(a) to y(b) - y(a)
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (((x(p) - x(a)) * dx + (y(p) - y(a)) * dy) / len2).coerceIn(0f, 1f)
        return hypot(x(p) - (x(a) + t * dx), y(p) - (y(a) + t * dy))
    }
}

/** One posing check. [fails] is true when the problem is there, null when this frame cannot judge it. */
internal class BodyCheck(val key: String, val cue: String, val severity: Float, val fails: Body.() -> Boolean?)

private val LEFT_ARM = listOf(LEFT_SHOULDER, LEFT_ELBOW, LEFT_WRIST, LEFT_HIP)
private val RIGHT_ARM = listOf(RIGHT_SHOULDER, RIGHT_ELBOW, RIGHT_WRIST, RIGHT_HIP)

/** True when [test] holds for either arm, null when neither arm can be judged. [test] gets shoulder, elbow, wrist, hip. */
private fun Body.eitherArm(test: Body.(BodyPart, BodyPart, BodyPart, BodyPart) -> Boolean): Boolean? {
    val judged = listOf(LEFT_ARM, RIGHT_ARM).filter { seen(*it.toTypedArray()) }
    if (judged.isEmpty()) return null
    return judged.any { (s, e, w, h) -> test(s, e, w, h) }
}

/** The general posing checks, feet up; the first that fails is the one to fix. */
internal val BODY_CHECKS = listOf(
    BodyCheck("body.feet.parallel", "Slide one foot slightly forward", 0.3f) {
        // A natural stagger moves the front ankle only a few percent of the frame down, so judge it against the torso.
        val torso = torso
        if (!seen(LEFT_ANKLE, RIGHT_ANKLE) || torso == null) null
        else abs(y(LEFT_ANKLE) - y(RIGHT_ANKLE)) < FEET_ROW * torso && abs(z(LEFT_ANKLE) - z(RIGHT_ANKLE)) < FEET_Z
    },
    BodyCheck("body.knees.locked", "Soften one knee", 0.5f) {
        val l = angle(LEFT_HIP, LEFT_KNEE, LEFT_ANKLE)
        val r = angle(RIGHT_HIP, RIGHT_KNEE, RIGHT_ANKLE)
        if (l == null || r == null || seated) null else l > LOCKED_KNEE && r > LOCKED_KNEE
    },
    BodyCheck("body.weight.even", "Weight on your back foot", 0.5f) {
        val l = angle(LEFT_HIP, LEFT_KNEE, LEFT_ANKLE)
        val r = angle(RIGHT_HIP, RIGHT_KNEE, RIGHT_ANKLE)
        if (l == null || r == null || seated) null else {
            val tilt = Math.toDegrees(atan2(abs(y(LEFT_HIP) - y(RIGHT_HIP)), abs(x(LEFT_HIP) - x(RIGHT_HIP))).toDouble())
            tilt < LEVEL_HIPS && l > STRAIGHT_KNEE && r > STRAIGHT_KNEE
        }
    },
    BodyCheck("body.seated.back", "Sit on the front edge", 0.5f) {
        val torso = torso
        if (!seated || torso == null || !seen(LEFT_KNEE, RIGHT_KNEE)) return@BodyCheck null
        val hipX = midX(LEFT_HIP, RIGHT_HIP)
        // Knees point the way the subject faces; seen square-on they say nothing.
        val forward = midX(LEFT_KNEE, RIGHT_KNEE) - hipX
        if (abs(forward) < KNEES_FORWARD * torso) return@BodyCheck null
        val lean = midX(LEFT_SHOULDER, RIGHT_SHOULDER) - hipX
        val rise = midY(LEFT_HIP, RIGHT_HIP) - midY(LEFT_SHOULDER, RIGHT_SHOULDER)
        lean * forward < 0 && Math.toDegrees(atan2(abs(lean), rise).toDouble()) > LEAN_BACK
    },
    BodyCheck("body.turn.square", "Turn your body slightly", 0.6f) {
        val torso = torso ?: return@BodyCheck null
        dist(LEFT_SHOULDER, RIGHT_SHOULDER) > SQUARE_WIDTH * torso && abs(z(LEFT_SHOULDER) - z(RIGHT_SHOULDER)) < SQUARE_Z
    },
    BodyCheck("body.posture.slouch", "Stand tall, shoulders down", 0.5f) {
        val torso = torso ?: return@BodyCheck null
        val ears = listOf(LEFT_EAR, RIGHT_EAR).filter { seen(it) }
        if (ears.isEmpty() || !seen(NOSE)) return@BodyCheck null
        val earX = ears.map { x(it) }.average().toFloat()
        val earY = ears.map { y(it) }.average().toFloat()
        val facing = if (x(NOSE) >= earX) 1f else -1f
        val ahead = (earX - midX(LEFT_SHOULDER, RIGHT_SHOULDER)) * facing
        ahead > HEAD_AHEAD * torso || midY(LEFT_SHOULDER, RIGHT_SHOULDER) - earY < NECK * torso
    },
    BodyCheck("body.arm.tight", "Arm slightly away from body", 0.4f) {
        val torso = torso ?: return@BodyCheck null
        eitherArm { s, e, w, h -> toSegment(e, s, h) < ARM_GAP * torso && toSegment(w, s, h) < ARM_GAP * torso }
    },
    BodyCheck("body.arms.straight", "Bend your elbows slightly", 0.4f) {
        val l = angle(LEFT_SHOULDER, LEFT_ELBOW, LEFT_WRIST)
        val r = angle(RIGHT_SHOULDER, RIGHT_ELBOW, RIGHT_WRIST)
        if (l == null || r == null) null else l > STRAIGHT_ELBOW && r > STRAIGHT_ELBOW
    },
    BodyCheck("body.limb.lens", "Hand to the side", 0.5f) {
        eitherArm { s, e, w, _ -> z(w) - z(s) < AT_LENS_Z && dist(e, w) < FORESHORTENED * dist(s, e) }
    },
    BodyCheck("body.mirror", "Change one arm", 0.3f) {
        val angles = listOf(
            angle(LEFT_SHOULDER, LEFT_ELBOW, LEFT_WRIST), angle(RIGHT_SHOULDER, RIGHT_ELBOW, RIGHT_WRIST),
            angle(LEFT_HIP, LEFT_KNEE, LEFT_ANKLE), angle(RIGHT_HIP, RIGHT_KNEE, RIGHT_ANKLE),
        )
        if (angles.any { it == null }) null
        else abs(angles[0]!! - angles[1]!!) < MIRRORED && abs(angles[2]!! - angles[3]!!) < MIRRORED
    },
    BodyCheck("body.hands.hanging", "Give your hands a job", 0.3f) {
        val l = angle(LEFT_SHOULDER, LEFT_ELBOW, LEFT_WRIST)
        val r = angle(RIGHT_SHOULDER, RIGHT_ELBOW, RIGHT_WRIST)
        if (l == null || r == null || !seen(LEFT_HIP, RIGHT_HIP)) null
        else y(LEFT_WRIST) > y(LEFT_HIP) && y(RIGHT_WRIST) > y(RIGHT_HIP) && l > HANGING_ELBOW && r > HANGING_ELBOW
    },
)

/**
 * General posing advice, one fix at a time in [BODY_CHECKS] order. With a target pose it waits until
 * the pose roughly matches, so the template's own corrections come first.
 */
class BodyRules(private val matcher: PoseMatcher = PoseMatcher()) : Rule {
    override val stage = Stage.BODY

    override fun evaluate(input: CoachInput): List<Finding>? {
        val pose = input.pose!!
        if (isCloseUp(pose)) return null
        val template = input.template
        if (template != null && (matcher.match(pose, template, input.aspect)?.score ?: 0f) < TEMPLATE_FIRST) return null
        val body = Body(pose, input.aspect)
        val failed = BODY_CHECKS.firstOrNull { it.fails(body) == true } ?: return emptyList()
        return listOf(Finding(stage, failed.key, failed.severity, failed.cue))
    }
}

/** Share of the judgeable checks that pass, or null when none can be judged. */
fun bodyPassRate(pose: List<Landmark>, aspect: Float): Float? {
    val body = Body(pose, aspect)
    val results = BODY_CHECKS.mapNotNull { it.fails(body) }
    return if (results.isEmpty()) null else results.count { !it }.toFloat() / results.size
}

private const val TEMPLATE_FIRST = 0.8f
private const val FEET_ROW = 0.06f
private const val FEET_Z = 0.05f
private const val LOCKED_KNEE = 172f
private const val STRAIGHT_KNEE = 170f
private const val LEVEL_HIPS = 3f
private const val KNEES_FORWARD = 0.2f
private const val LEAN_BACK = 15f
private const val SQUARE_WIDTH = 0.75f
private const val SQUARE_Z = 0.1f
private const val HEAD_AHEAD = 0.25f
private const val NECK = 0.35f
private const val ARM_GAP = 0.08f
private const val STRAIGHT_ELBOW = 170f
private const val AT_LENS_Z = -0.35f
private const val FORESHORTENED = 0.6f
private const val MIRRORED = 8f
private const val HANGING_ELBOW = 165f

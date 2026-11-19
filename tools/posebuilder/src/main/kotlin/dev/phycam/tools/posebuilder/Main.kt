package dev.phycam.tools.posebuilder

import dev.phycam.core.model.SessionFrame
import dev.phycam.core.poselib.PoseTemplate
import dev.phycam.core.poselib.ShotType
import java.io.File
import kotlin.math.abs
import kotlin.system.exitProcess

private const val USAGE = """Usage:
  posebuilder drafts <out-dir>
      Writes the stick-figure draft library and refreshes index.txt.
  posebuilder session <session.txt> <frame> <id> <name> <shot> <tags> <out-dir> [<anchor>]
      Takes the pose from one frame of a recorded session and writes <out-dir>/<id>.txt.
      <frame>  frame number, or "still" for the moment the subject held most still
      <shot>   FULL_BODY, THREE_QUARTER, HALF_BODY or CLOSE_UP
      <tags>   comma-separated scene classes, e.g. "wall, column"
      <anchor> optional "<body part> <prop> <side>", side left, right or below, e.g. "RIGHT_SHOULDER wall left"
Example: posebuilder session session.txt still wall-lean "Shoulder lean on the wall" FULL_BODY "wall" core/poselib/src/main/resources/poses "RIGHT_SHOULDER wall left""""

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "drafts" if args.size == 2 -> writeDrafts(File(args[1]))
        "session" if args.size in 8..9 -> fromSession(args.drop(1))
        else -> {
            println(USAGE)
            exitProcess(1)
        }
    }
}

private fun writeDrafts(outDir: File) {
    outDir.mkdirs()
    for (t in draftPoses) File(outDir, "${t.id}.txt").writeText(t.format())
    writeIndex(outDir)
    println("Wrote ${draftPoses.size} templates to ${outDir.path}")
}

private fun fromSession(args: List<String>) {
    val (session, frameArg, id, name, shot) = args
    val tags = args[5]
    val outDir = args[6]
    val frames = File(session).readLines().filter { it.isNotBlank() }.map(SessionFrame::decode)
    val frame = if (frameArg == "still") frames[stillestFrame(frames)] else frames[frameArg.toInt()]
    val pose = requireNotNull(frame.pose) { "Frame $frameArg has no body" }

    val template = PoseTemplate(
        id = id,
        name = name,
        shotType = ShotType.valueOf(shot),
        tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
        landmarks = pose.landmarks,
        anchor = args.getOrNull(7)?.let(PoseTemplate::parseAnchor),
    )
    val out = File(outDir, "$id.txt").apply { parentFile.mkdirs() }
    out.writeText(template.format())
    writeIndex(out.parentFile)
    println("Wrote ${out.path}")
}

/** index.txt lists every template in the folder, recorded and drafted alike. */
private fun writeIndex(dir: File) {
    val ids = dir.listFiles { f -> f.extension == "txt" && f.name != "index.txt" }!!.map { it.nameWithoutExtension }.sorted()
    File(dir, "index.txt").writeText(ids.joinToString("\n", postfix = "\n"))
}

/** Middle of the window where the body moved least, so a self-timer walk-in and walk-out are skipped. */
internal fun stillestFrame(frames: List<SessionFrame>, window: Int = 15): Int {
    fun motion(i: Int): Float {
        val a = frames[i].pose ?: return Float.MAX_VALUE
        val b = frames[i + 1].pose ?: return Float.MAX_VALUE
        return a.landmarks.zip(b.landmarks).sumOf { (p, q) -> (abs(p.x - q.x) + abs(p.y - q.y)).toDouble() }.toFloat()
    }
    val steps = (0 until frames.size - 1).map(::motion)
    require(steps.size >= window) { "Session is too short; record at least a second of holding the pose" }
    val start = (0..steps.size - window).minBy { s -> steps.subList(s, s + window).sumOf { it.toDouble() } }
    return start + window / 2
}

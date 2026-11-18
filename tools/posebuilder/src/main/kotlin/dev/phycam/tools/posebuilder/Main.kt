package dev.phycam.tools.posebuilder

import dev.phycam.core.model.SessionFrame
import dev.phycam.core.poselib.PoseTemplate
import dev.phycam.core.poselib.ShotType
import java.io.File
import kotlin.system.exitProcess

private const val USAGE = """Usage: posebuilder <session.txt> <frame> <id> <name> <shot> <tags> <out-dir>
  Takes the pose from one frame of a recorded session and writes <out-dir>/<id>.txt.
  <frame>  frame number, or "last" for the last frame with a body
  <shot>   one of ${"$"}{ShotType.entries}
  <tags>   comma-separated scene classes, e.g. "wall, column"
Example: posebuilder session.txt last wall-lean "Shoulder lean on the wall" FULL_BODY "wall" core/poselib/src/main/resources/poses"""

fun main(args: Array<String>) {
    if (args.size != 7) {
        println(USAGE)
        exitProcess(1)
    }
    val (session, frameArg, id, name, shot, tags, outDir) = args
    val frames = File(session).readLines().filter { it.isNotBlank() }.map(SessionFrame::decode)
    val frame = if (frameArg == "last") frames.last { it.pose != null } else frames[frameArg.toInt()]
    val pose = requireNotNull(frame.pose) { "Frame $frameArg has no body" }

    val template = PoseTemplate(
        id = id,
        name = name,
        shotType = ShotType.valueOf(shot),
        tags = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
        landmarks = pose.landmarks,
    )
    val out = File(outDir, "$id.txt").apply { parentFile.mkdirs() }
    out.writeText(template.format())
    println("Wrote ${out.path}")
}

private operator fun <T> Array<T>.component6() = this[5]
private operator fun <T> Array<T>.component7() = this[6]

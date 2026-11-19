package dev.phycam.core.coach

/** Minimum time between runs of each model; [Long.MAX_VALUE] means paused. */
data class AnalysisPace(val poseNanos: Long, val sceneNanos: Long, val faceNanos: Long = 100 * MS)

/**
 * Slows the models down as the phone heats up and while nobody is in frame, so a long session does
 * not throttle or overheat the phone. [thermalStatus] uses Android's levels: 0 none, 1 light,
 * 2 moderate, 3 severe and above.
 */
fun analysisPace(thermalStatus: Int, nobodyForNanos: Long): AnalysisPace {
    val byHeat = when {
        thermalStatus <= 0 -> AnalysisPace(poseNanos = 0, sceneNanos = 500 * MS)
        thermalStatus == 1 -> AnalysisPace(poseNanos = 0, sceneNanos = 1_000 * MS)
        thermalStatus == 2 -> AnalysisPace(poseNanos = 66 * MS, sceneNanos = 2_000 * MS, faceNanos = 300 * MS)
        else -> AnalysisPace(poseNanos = 200 * MS, sceneNanos = Long.MAX_VALUE, faceNanos = Long.MAX_VALUE)
    }
    if (nobodyForNanos < IDLE_AFTER) return byHeat
    // Nobody to coach: just watch for someone stepping in.
    return byHeat.copy(poseNanos = maxOf(byHeat.poseNanos, 250 * MS), sceneNanos = maxOf(byHeat.sceneNanos, 2_000 * MS))
}

private const val MS = 1_000_000L
private const val IDLE_AFTER = 3_000 * MS

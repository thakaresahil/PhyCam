package dev.phycam.core.perception

import dev.phycam.core.model.PoseFrame
import dev.phycam.core.model.SensorState

/** Everything the coach knows about the current moment. Models only measure; the coach decides. */
data class PerceptionSnapshot(
    val pose: PoseFrame?,
    val sensors: SensorState,
)

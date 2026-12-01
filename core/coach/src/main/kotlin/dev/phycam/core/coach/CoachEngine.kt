package dev.phycam.core.coach

import dev.phycam.core.coach.CoachTiming.REPEAT_AFTER
import dev.phycam.core.model.CoachState
import dev.phycam.core.model.Stage
import dev.phycam.core.model.StageStatus

/**
 * Runs the rules each frame and picks the one cue to show: the earliest stage with a problem that has
 * held, and inside it the most severe problem. Call from one thread.
 */
class CoachEngine(private val rules: List<Rule>) {
    private val byStage = rules.groupBy { it.stage }
    private val gates = Stage.entries.associateWith { StageGate() }
    private val spokenAt = mutableMapOf<String, Long>()

    fun update(input: CoachInput): CoachState {
        val now = input.nowNanos
        var earlierShowing = false
        val shown = Stage.entries.associateWith { stage ->
            val stageRules = byStage[stage]
            if (stageRules == null || stage !in input.enabledStages) return@associateWith emptyList()
            // A later stage is not judged while an earlier one is coaching, so it cannot lock as "done"
            // while, say, the subject is still walking back into place. It keeps a lock it already had.
            val found = if (input.pose == null || earlierShowing) null else stageRules.mapNotNull { it.evaluate(input) }.takeIf { it.isNotEmpty() }?.flatten()
            gates.getValue(stage).update(found, now).also { if (it.isNotEmpty()) earlierShowing = true }
        }
        val active = Stage.entries.firstNotNullOfOrNull { stage -> shown.getValue(stage).maxByOrNull { it.severity } }
        val stages = Stage.entries.associateWith { stage ->
            when {
                byStage[stage] == null || stage !in input.enabledStages -> StageStatus.OFF
                stage == active?.stage -> StageStatus.ACTIVE
                gates.getValue(stage).locked -> StageStatus.DONE
                else -> StageStatus.WAITING
            }
        }
        val score = if (Stage.BODY in input.enabledStages && input.pose != null) {
            rules.filterIsInstance<BodyMatchRule>().firstOrNull()?.lastMatch?.score
        } else {
            null
        }
        val speak = active?.cue?.takeIf { now - (spokenAt[it] ?: Long.MIN_VALUE / 2) >= REPEAT_AFTER }
        if (speak != null) spokenAt[speak] = now
        return CoachState(active, active?.let { shown.getValue(it.stage) }.orEmpty(), stages, score, speak, shown.values.flatten())
    }
}

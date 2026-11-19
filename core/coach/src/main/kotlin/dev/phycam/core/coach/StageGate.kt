package dev.phycam.core.coach

import dev.phycam.core.coach.CoachTiming.LOCK_AFTER
import dev.phycam.core.coach.CoachTiming.REOPEN_AFTER
import dev.phycam.core.coach.CoachTiming.REOPEN_SEVERITY
import dev.phycam.core.coach.CoachTiming.SHOW_AFTER
import dev.phycam.core.model.Finding

/**
 * Timing for one stage: shows a finding only once it has held, locks the stage once it has stayed
 * clean, and reopens a locked stage only for a serious problem that persists.
 */
internal class StageGate {
    private val since = mutableMapOf<String, Long>()
    private var cleanSince: Long? = null
    var locked = false
        private set

    /** [findings] is null when the stage could not be judged this frame. Returns the findings to show. */
    fun update(findings: List<Finding>?, nowNanos: Long): List<Finding> {
        if (findings == null) {
            since.clear()
            cleanSince = null
            return emptyList()
        }
        since.keys.retainAll(findings.map { it.key }.toSet())
        for (f in findings) since.putIfAbsent(f.key, nowNanos)
        fun held(f: Finding, nanos: Long) = nowNanos - since.getValue(f.key) >= nanos

        if (findings.isEmpty()) {
            val clean = cleanSince ?: nowNanos.also { cleanSince = it }
            if (nowNanos - clean >= LOCK_AFTER) locked = true
            return emptyList()
        }
        cleanSince = null
        if (locked) {
            if (findings.none { it.severity >= REOPEN_SEVERITY && held(it, REOPEN_AFTER) }) return emptyList()
            locked = false
        }
        return findings.filter { held(it, SHOW_AFTER) }
    }
}

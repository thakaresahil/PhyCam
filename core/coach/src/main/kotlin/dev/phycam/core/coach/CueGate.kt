package dev.phycam.core.coach

/**
 * Decides when to speak a cue: only after it has held for [holdNanos], and not the same words again
 * within [repeatNanos], so the voice never chatters as the subject moves.
 */
class CueGate(
    private val holdNanos: Long = 500_000_000L,
    private val repeatNanos: Long = 4_000_000_000L,
) {
    private var candidate: String? = null
    private var candidateSince = 0L
    private var lastSpoken: String? = null
    private var lastSpokenAt = Long.MIN_VALUE / 2

    /** Feed the current top cue (or null) every frame; returns the words to say now, if any. */
    fun update(cue: String?, nowNanos: Long): String? {
        if (cue != candidate) {
            candidate = cue
            candidateSince = nowNanos
        }
        if (cue == null || nowNanos - candidateSince < holdNanos) return null
        if (cue == lastSpoken && nowNanos - lastSpokenAt < repeatNanos) return null
        lastSpoken = cue
        lastSpokenAt = nowNanos
        return cue
    }
}

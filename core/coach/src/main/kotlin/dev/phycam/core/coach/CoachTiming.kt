package dev.phycam.core.coach

/** How long things must hold before the coach reacts, so cues never flicker. */
internal object CoachTiming {
    /** A finding must hold this long before it shows. */
    const val SHOW_AFTER = 500_000_000L

    /** A stage locks after this long with no findings. */
    const val LOCK_AFTER = 800_000_000L

    /** A locked stage reopens only for a finding at least this severe... */
    const val REOPEN_SEVERITY = 0.7f

    /** ...that has held this long. */
    const val REOPEN_AFTER = 1_500_000_000L

    /** The same spoken words never repeat within this time. */
    const val REPEAT_AFTER = 4_000_000_000L
}

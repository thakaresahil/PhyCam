package dev.phycam.core.gallery

import android.net.Uri
import dev.phycam.core.look.LookPreset

/** A captured photo: the untouched original plus the edited copy and the look applied to it. */
data class SavedPhoto(
    val original: Uri,
    val edited: Uri,
    val look: LookPreset,
)

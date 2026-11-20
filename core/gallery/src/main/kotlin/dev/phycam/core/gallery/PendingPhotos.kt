package dev.phycam.core.gallery

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * Photos saved as a first version that background work will overwrite (a Fusion merge still running),
 * so the review screen can say so and wait before saving edits.
 */
object PendingPhotos {
    private val pending = MutableStateFlow<Set<Uri>>(emptySet())
    val uris: StateFlow<Set<Uri>> = pending

    /** Work that must outlive the screen that started it. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun add(uri: Uri) = pending.update { it + uri }

    fun remove(uri: Uri) = pending.update { it - uri }
}

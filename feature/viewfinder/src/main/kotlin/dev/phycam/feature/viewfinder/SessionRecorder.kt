package dev.phycam.feature.viewfinder

import dev.phycam.core.model.SessionFrame
import java.io.File
import java.io.Writer

/** Appends frames to `sessions/session_<time>.txt` in the app's external files folder, pullable with adb. */
internal class SessionRecorder(private val dir: File?) {
    private var writer: Writer? = null
    private var flushedAt = 0L

    val isRecording: Boolean @Synchronized get() = writer != null

    @Synchronized
    fun start() {
        val folder = File(dir, "sessions").apply { mkdirs() }
        writer = File(folder, "session_${System.currentTimeMillis()}.txt").bufferedWriter()
    }

    @Synchronized
    fun write(frame: SessionFrame) {
        writer?.apply {
            write(frame.encode())
            write("\n")
            // Flush every few seconds, so a recording survives the phone freezing the app in the background.
            val now = System.currentTimeMillis()
            if (now - flushedAt > 2_000) {
                flush()
                flushedAt = now
            }
        }
    }

    @Synchronized
    fun stop() {
        writer?.close()
        writer = null
    }
}

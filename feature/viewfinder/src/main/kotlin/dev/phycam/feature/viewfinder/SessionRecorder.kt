package dev.phycam.feature.viewfinder

import dev.phycam.core.model.SessionFrame
import java.io.File
import java.io.Writer

/** Appends frames to `sessions/session_<time>.txt` in the app's external files folder, pullable with adb. */
internal class SessionRecorder(private val dir: File?) {
    private var writer: Writer? = null

    val isRecording: Boolean @Synchronized get() = writer != null

    @Synchronized
    fun start() {
        val folder = File(dir, "sessions").apply { mkdirs() }
        writer = File(folder, "session_${System.currentTimeMillis()}.txt").bufferedWriter()
    }

    @Synchronized
    fun write(frame: SessionFrame) {
        writer?.apply { write(frame.encode()); write("\n") }
    }

    @Synchronized
    fun stop() {
        writer?.close()
        writer = null
    }
}

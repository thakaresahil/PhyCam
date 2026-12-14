package dev.phycam.core.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * A plain-text log of what happens in the app (taps, modes, captures, cues, heat, errors, timings) for
 * testing away from the computer. Written to `logs/usage.txt` in the app's external files folder, so
 * `adb pull /sdcard/Android/data/dev.phycam/files/logs` gets it. No pictures, places or names go in.
 * At [MAX_BYTES] the file moves to `usage.1.txt`, replacing the one before, so at most twice that is kept.
 */
object UsageLog {
    const val PREF = "usage_log"
    private const val MAX_BYTES = 1_000_000L
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "usage-log").apply { isDaemon = true } }
    private val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    @Volatile private var file: File? = null

    /** On by default in debug builds, so a test build logs without a setting being found first; off in release. */
    fun load(context: Context) {
        val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        set(context, Prefs.of(context).getBoolean(PREF, debuggable))
    }

    fun set(context: Context, on: Boolean) {
        Prefs.of(context).edit().putBoolean(PREF, on).apply()
        file = if (on) context.getExternalFilesDir("logs")?.let { File(it, "usage.txt") } else null
    }

    val on: Boolean get() = file != null

    /** One line: time, [event], then each field as key=value. */
    fun event(event: String, vararg fields: Pair<String, Any?>) {
        val target = file ?: return
        val now = System.currentTimeMillis()
        val rest = buildString {
            append(' ').append(event)
            for ((k, v) in fields) if (v != null) append(' ').append(k).append('=').append(v.toString().replace('\n', ' '))
            append('\n')
        }
        // Unbuffered appends: the phone may freeze or kill the app at any moment once it is in the background.
        // The one writer thread also formats the time, since SimpleDateFormat is not thread-safe.
        writer.execute {
            runCatching {
                if (target.length() > MAX_BYTES) target.renameTo(File(target.parentFile, "usage.1.txt"))
                target.appendText(time.format(Date(now)) + rest)
            }
        }
    }
}

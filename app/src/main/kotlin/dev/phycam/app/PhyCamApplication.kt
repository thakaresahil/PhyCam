package dev.phycam.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import dev.phycam.core.perception.PerceptionHost
import dev.phycam.core.ui.UsageLog

@HiltAndroidApp
class PhyCamApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PerceptionHost.init(this)
        UsageLog.load(this)
        UsageLog.event("app.start", "version" to packageManager.getPackageInfo(packageName, 0).versionName)
        // Record the crash's type and place (no message: it could hold a file name), then crash as before.
        val crash = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            UsageLog.event("crash", "thread" to thread.name, "type" to e.javaClass.name, "at" to e.stackTrace.firstOrNull())
            Thread.sleep(200) // let the log thread write it
            crash?.uncaughtException(thread, e)
        }
    }
}

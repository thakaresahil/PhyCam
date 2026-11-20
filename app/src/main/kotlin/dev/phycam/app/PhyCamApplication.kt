package dev.phycam.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import dev.phycam.core.perception.PerceptionHost

@HiltAndroidApp
class PhyCamApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        PerceptionHost.init(this)
    }
}

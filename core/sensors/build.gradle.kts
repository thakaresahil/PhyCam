plugins {
    id("phycam.android.library")
}

android {
    namespace = "dev.phycam.core.sensors"
}

dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.core)
}

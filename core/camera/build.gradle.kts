plugins {
    id("phycam.android.library")
}

android {
    namespace = "dev.phycam.core.camera"
}

dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.core)
}

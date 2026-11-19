plugins {
    id("phycam.android.library")
}

android {
    namespace = "dev.phycam.core.camera"
}

dependencies {
    api(project(":core:model"))
    api(libs.androidx.camera.camera2)
    api(libs.androidx.camera.lifecycle)
    api(libs.androidx.camera.view)
}

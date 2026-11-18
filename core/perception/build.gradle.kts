plugins {
    id("phycam.android.library")
}

android {
    namespace = "dev.phycam.core.perception"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:camera"))
    implementation(libs.mediapipe.tasks.vision)
}

plugins {
    id("phycam.android.library")
}

android {
    namespace = "dev.phycam.core.perception"
    androidResources { noCompress += "tflite" }
}

dependencies {
    api(project(":core:model"))
    api(project(":core:look"))
    implementation(project(":core:camera"))
    implementation(libs.mediapipe.tasks.vision)
    implementation(libs.litert)
    implementation(libs.litert.gpu)
}

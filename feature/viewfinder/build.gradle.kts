plugins {
    id("phycam.android.library")
    id("phycam.android.compose")
}

android {
    namespace = "dev.phycam.feature.viewfinder"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:camera"))
    implementation(project(":core:sensors"))
    implementation(project(":core:perception"))
    implementation(project(":core:coach"))
    implementation(project(":core:poselib"))
    implementation(project(":core:look"))
    implementation(project(":core:gallery"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.runtime.livedata)
    implementation(libs.androidx.compose.material.icons.core)
}

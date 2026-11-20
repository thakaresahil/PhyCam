plugins {
    id("phycam.android.library")
    id("phycam.android.compose")
}

android {
    namespace = "dev.phycam.feature.onboarding"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(libs.androidx.activity.compose)
}

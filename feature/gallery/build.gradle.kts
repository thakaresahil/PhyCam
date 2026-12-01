plugins {
    id("phycam.android.library")
    id("phycam.android.compose")
}

android {
    namespace = "dev.phycam.feature.gallery"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(libs.androidx.compose.material.icons.core)
    implementation(project(":core:gallery"))
    implementation(libs.androidx.activity.compose)
}

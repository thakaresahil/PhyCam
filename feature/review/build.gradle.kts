plugins {
    id("phycam.android.library")
    id("phycam.android.compose")
}

android {
    namespace = "dev.phycam.feature.review"
}

dependencies {
    implementation(project(":core:ui"))
    implementation(libs.androidx.compose.material.icons.core)
    implementation(project(":core:look"))
    implementation(project(":core:gallery"))
    implementation(project(":core:perception"))
    implementation(project(":core:coach"))
    implementation(libs.androidx.activity.compose)
}

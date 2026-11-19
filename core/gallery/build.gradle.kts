plugins {
    id("phycam.android.library")
}

android {
    namespace = "dev.phycam.core.gallery"
}

dependencies {
    implementation(project(":core:look"))
    implementation(libs.androidx.core.ktx)
}

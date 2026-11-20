plugins {
    id("phycam.android.library")
}

android {
    namespace = "dev.phycam.core.gallery"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}

plugins {
    id("phycam.android.library")
    id("phycam.android.compose")
}

android {
    namespace = "dev.phycam.core.ui"
}

dependencies {
    api(project(":core:model"))
}

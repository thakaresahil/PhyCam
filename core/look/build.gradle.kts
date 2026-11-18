plugins {
    id("phycam.android.library")
}

android {
    namespace = "dev.phycam.core.look"
}

dependencies {
    api(project(":core:model"))
}

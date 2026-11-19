plugins {
    id("phycam.android.application")
    id("phycam.android.compose")
    id("phycam.hilt")
}

android {
    namespace = "dev.phycam.app"

    defaultConfig {
        applicationId = "dev.phycam"
        versionCode = 1
        versionName = "0.0.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":feature:viewfinder"))
    implementation(project(":feature:review"))
    implementation(project(":core:look"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
}

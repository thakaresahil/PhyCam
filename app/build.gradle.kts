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

    // One APK per CPU type keeps each download to what that phone needs.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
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
    implementation(project(":feature:gallery"))
    implementation(project(":feature:onboarding"))
    implementation(project(":core:look"))
    implementation(project(":core:coach"))
    implementation(project(":core:gallery"))
    implementation(project(":core:perception"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
}

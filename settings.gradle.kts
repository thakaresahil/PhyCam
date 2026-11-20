pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PhyCam"

include(":app")
include(":core:model")
include(":core:camera")
include(":core:sensors")
include(":core:perception")
include(":core:coach")
include(":core:poselib")
include(":core:look")
include(":core:gallery")
include(":core:ui")
include(":feature:viewfinder")
include(":feature:review")
include(":feature:gallery")
include(":feature:onboarding")
include(":testing:fixtures")
include(":tools:posebuilder")

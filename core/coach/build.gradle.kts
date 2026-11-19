plugins {
    id("phycam.jvm.library")
}

dependencies {
    api(project(":core:model"))
    api(project(":core:poselib"))
    testImplementation(project(":testing:fixtures"))
}

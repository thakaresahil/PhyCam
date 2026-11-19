plugins {
    id("phycam.jvm.library")
}

dependencies {
    api(project(":core:model"))
    api(project(":core:poselib"))
    api(project(":core:look"))
    testImplementation(project(":testing:fixtures"))
}

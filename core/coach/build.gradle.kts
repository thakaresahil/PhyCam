plugins {
    id("phycam.jvm.library")
}

dependencies {
    api(project(":core:model"))
    testImplementation(project(":testing:fixtures"))
}

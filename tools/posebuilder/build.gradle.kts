plugins {
    id("phycam.jvm.library")
    application
}

dependencies {
    implementation(project(":core:poselib"))
}

application {
    mainClass.set("dev.phycam.tools.posebuilder.MainKt")
}

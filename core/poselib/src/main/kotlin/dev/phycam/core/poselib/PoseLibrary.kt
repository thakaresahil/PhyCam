package dev.phycam.core.poselib

/** The bundled pose templates, listed in `poses/index.txt`. */
object PoseLibrary {
    val all: List<PoseTemplate> by lazy {
        read("index.txt").lines().map { it.trim() }.filter { it.isNotEmpty() }.map { PoseTemplate.parse(read("$it.txt")) }
    }

    private fun read(name: String): String =
        checkNotNull(PoseLibrary::class.java.getResourceAsStream("/poses/$name")) { "Missing poses/$name" }
            .bufferedReader().use { it.readText() }
}

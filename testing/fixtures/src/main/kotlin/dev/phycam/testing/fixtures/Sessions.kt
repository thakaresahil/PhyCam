package dev.phycam.testing.fixtures

import dev.phycam.core.model.SessionFrame

/** Real sessions recorded on a phone, stored under `resources/sessions`. */
object Sessions {
    fun load(name: String): List<SessionFrame> {
        val stream = checkNotNull(javaClass.getResourceAsStream("/sessions/$name")) { "No session named $name" }
        return stream.bufferedReader().useLines { lines -> lines.filter { it.isNotBlank() }.map(SessionFrame::decode).toList() }
    }
}

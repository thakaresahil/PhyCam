package dev.phycam.core.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.phycam.core.model.Hindi

/** The chosen app language. Snapshot state, so text read through [t] redraws when it changes. */
object Lang {
    var hindi by mutableStateOf(false)

    fun load(context: Context) {
        hindi = Prefs.of(context).getString(Prefs.LANGUAGE, null) == "hi"
    }

    fun set(context: Context, code: String) {
        Prefs.of(context).edit().putString(Prefs.LANGUAGE, code).apply()
        hindi = code == "hi"
    }
}

/** [english] in the chosen language. */
fun t(english: String): String = if (Lang.hindi) Hindi.of(english) else english

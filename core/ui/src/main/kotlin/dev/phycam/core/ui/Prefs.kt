package dev.phycam.core.ui

import android.content.Context
import android.content.SharedPreferences

/** The app's one preferences file, and the keys more than one screen reads or writes. */
object Prefs {
    const val ONBOARDED = "onboarded"
    const val COACH_MODE = "coach_mode"
    const val VOICE = "voice"
    const val LANGUAGE = "language"

    fun of(context: Context): SharedPreferences = context.getSharedPreferences("phycam", Context.MODE_PRIVATE)
}

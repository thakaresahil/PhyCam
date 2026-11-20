package dev.phycam.core.gallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import org.json.JSONObject
import java.io.File

/**
 * How an edited copy was made, so it can be re-edited from the untouched [original]. [look] and [light]
 * are enum names from core:look; ([puckX], [puckY]) is the light position, 0 to 1 over the photo.
 */
data class EditRecipe(
    val original: Uri,
    val look: String,
    val light: String,
    val strength: Float,
    val puckX: Float,
    val puckY: Float,
    val version: Int = VERSION,
) {
    companion object {
        const val VERSION = 1

        private fun dir(context: Context) = File(context.filesDir, "recipes")

        private fun file(context: Context, edited: Uri) = File(dir(context), "${ContentUris.parseId(edited)}.json")

        fun save(context: Context, edited: Uri, recipe: EditRecipe) {
            dir(context).mkdirs()
            val json = JSONObject()
                .put("original", recipe.original.toString())
                .put("look", recipe.look)
                .put("light", recipe.light)
                .put("strength", recipe.strength.toDouble())
                .put("puckX", recipe.puckX.toDouble())
                .put("puckY", recipe.puckY.toDouble())
                .put("version", recipe.version)
            file(context, edited).writeText(json.toString())
        }

        /** The recipe of the edited copy at [edited], or null for a photo that was never edited here. */
        fun load(context: Context, edited: Uri): EditRecipe? = runCatching {
            val json = JSONObject(file(context, edited).readText())
            EditRecipe(
                original = Uri.parse(json.getString("original")),
                look = json.getString("look"),
                light = json.getString("light"),
                strength = json.getDouble("strength").toFloat(),
                puckX = json.getDouble("puckX").toFloat(),
                puckY = json.getDouble("puckY").toFloat(),
                version = json.getInt("version"),
            )
        }.getOrNull()

        /** Media ids of every edited copy with a recipe. */
        fun editedIds(context: Context): Set<Long> =
            dir(context).list().orEmpty().mapNotNull { it.removeSuffix(".json").toLongOrNull() }.toSet()
    }
}

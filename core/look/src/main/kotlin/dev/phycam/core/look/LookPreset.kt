package dev.phycam.core.look

/** A colour look: a function from one RGB colour (0 to 1 per channel) to another. */
enum class LookPreset(val label: String) {
    NATURAL("Natural"),
    WARM_FILM("Warm film"),
    COOL_CINEMATIC("Cinematic"),
    FADED_MATTE("Matte"),
    RICH_CONTRAST("Rich"),
    MONO("Mono"),
    ;

    fun transform(rgb: FloatArray): FloatArray {
        val (r, g, b) = rgb
        return when (this) {
            NATURAL -> listOf(r, g, b)
            WARM_FILM -> floatArrayOf(r * 1.06f + 0.01f, g, b * 0.9f)
                .map { 0.03f + curve(it, 0.15f) * 0.96f }.let { saturate(it, 0.9f) }
            COOL_CINEMATIC -> {
                val l = luma(r, g, b)
                val shadow = (1 - l) * (1 - l)
                val light = l * l
                floatArrayOf(r - 0.06f * shadow + 0.08f * light, g + 0.03f * shadow + 0.02f * light, b + 0.08f * shadow - 0.06f * light)
                    .map { curve(it, 0.2f) }.let { saturate(it, 1.05f) }
            }
            FADED_MATTE -> floatArrayOf(r, g, b).map { 0.08f + it * 0.86f }.let { saturate(it, 0.85f) }
            RICH_CONTRAST -> floatArrayOf(r, g, b).map { curve(it, 0.3f) }.let { saturate(it, 1.2f) }
            MONO -> curve(luma(r, g, b), 0.2f).let { listOf(it, it, it) }
        }.map { it.coerceIn(0f, 1f) }.toFloatArray()
    }

    private companion object {
        fun luma(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b

        /** Blend toward a smoothstep S-curve: deeper shadows and brighter highlights. */
        fun curve(x: Float, amount: Float): Float {
            val c = x.coerceIn(0f, 1f)
            return c + (c * c * (3 - 2 * c) - c) * amount
        }

        fun saturate(c: List<Float>, amount: Float): List<Float> {
            val l = luma(c[0], c[1], c[2])
            return c.map { l + (it - l) * amount }
        }
    }
}

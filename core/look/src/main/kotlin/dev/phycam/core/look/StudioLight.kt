package dev.phycam.core.look

/**
 * Lighting looks applied after capture, driven by a person mask: [STUDIO] lifts the subject and
 * dims the background, [STAGE] fades the background to black, [STAGE_MONO] does that in black and white.
 */
enum class StudioLight(val label: String) {
    OFF("No light"),
    STUDIO("Studio"),
    STAGE("Stage"),
    STAGE_MONO("Stage mono"),
    ;

    /** Relights one pixel; [person] is the mask value there, 0 to 1. Alpha is kept. */
    fun apply(argb: Int, person: Float): Int {
        if (this == OFF) return argb
        val alpha = argb and 0xFF000000.toInt()
        val rgb = floatArrayOf((argb shr 16 and 0xFF) / 255f, (argb shr 8 and 0xFF) / 255f, (argb and 0xFF) / 255f)
        // Subject: brighter, with shadows lifted more than highlights, like a large soft key light.
        val subject = FloatArray(3) { lift(rgb[it]) }
        val background = when (this) {
            STUDIO -> FloatArray(3) { rgb[it] * 0.8f }
            else -> FloatArray(3) { 0f }
        }
        var out = FloatArray(3) { background[it] + (subject[it] - background[it]) * person }
        if (this == STAGE_MONO) {
            val l = 0.2126f * out[0] + 0.7152f * out[1] + 0.0722f * out[2]
            out = floatArrayOf(l, l, l)
        }
        fun byte(v: Float) = (v * 255f + 0.5f).toInt().coerceIn(0, 255)
        return alpha or (byte(out[0]) shl 16) or (byte(out[1]) shl 8) or byte(out[2])
    }

    private companion object {
        fun lift(c: Float) = Math.pow(c.toDouble(), 0.8).toFloat() * 1.04f
    }
}

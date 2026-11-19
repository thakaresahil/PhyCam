package dev.phycam.core.look

/**
 * Lighting looks applied after capture, driven by a person mask: [STUDIO] lifts the subject and
 * dims the background, [STAGE] fades the background to black, [STAGE_MONO] does that in black and white,
 * and [SIDE] lights the subject from a point the user places, darkening the far side.
 */
enum class StudioLight(val label: String) {
    OFF("No light"),
    STUDIO("Studio"),
    STAGE("Stage"),
    STAGE_MONO("Stage mono"),
    SIDE("Side light"),
    ;

    /**
     * Relights one pixel; [person] is the mask value there, 0 to 1. For [SIDE], ([u], [v]) is the pixel's
     * position and ([lightU], [lightV]) the light's, all normalised to the photo. Alpha is kept.
     */
    fun apply(argb: Int, person: Float, u: Float = 0f, v: Float = 0f, lightU: Float = 0.25f, lightV: Float = 0.3f): Int {
        if (this == OFF) return argb
        if (this == SIDE) return sideLight(argb, person, u, v, lightU, lightV)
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

        /**
         * shortcut: flat 2D fall-off from the light point, not shaped by the face; a face-mesh light
         * that follows cheeks and nose is the upgrade if this looks too flat.
         */
        fun sideLight(argb: Int, person: Float, u: Float, v: Float, lightU: Float, lightV: Float): Int {
            val distance = Math.hypot((u - lightU).toDouble(), (v - lightV).toDouble()).toFloat()
            val near = (1f - distance / REACH).coerceIn(0f, 1f)
            val gain = 1f + person * (DARKEST - 1f + (BRIGHTEST - DARKEST) * near * near * (3 - 2 * near))
            fun ch(shift: Int) = ((argb shr shift and 0xFF) * gain + 0.5f).toInt().coerceIn(0, 255)
            return (argb and 0xFF000000.toInt()) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        const val REACH = 0.7f
        const val BRIGHTEST = 1.35f
        const val DARKEST = 0.65f
    }
}

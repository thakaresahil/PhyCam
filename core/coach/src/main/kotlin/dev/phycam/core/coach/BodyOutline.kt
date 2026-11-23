package dev.phycam.core.coach

/**
 * Edge of a [width] × [height] person mask (row-major, 0 to 1) where it crosses [level], by marching
 * squares. Returns line segments as x1, y1, x2, y2 runs in 0 to 1 frame coordinates.
 */
fun maskOutline(values: FloatArray, width: Int, height: Int, level: Float = 0.5f): FloatArray {
    val out = ArrayList<Float>()
    fun v(i: Int, j: Int) = values[j * width + i]
    for (j in 0 until height - 1) for (i in 0 until width - 1) {
        val tl = v(i, j)
        val tr = v(i + 1, j)
        val br = v(i + 1, j + 1)
        val bl = v(i, j + 1)
        val case = (if (tl > level) 8 else 0) or (if (tr > level) 4 else 0) or (if (br > level) 2 else 0) or (if (bl > level) 1 else 0)
        if (case == 0 || case == 15) continue
        // Where the level falls along each cell edge, in pixel centres.
        fun t(a: Float, b: Float) = if (a == b) 0.5f else ((level - a) / (b - a)).coerceIn(0f, 1f)
        val top = floatArrayOf(i + t(tl, tr), j.toFloat())
        val right = floatArrayOf(i + 1f, j + t(tr, br))
        val bottom = floatArrayOf(i + t(bl, br), j + 1f)
        val left = floatArrayOf(i.toFloat(), j + t(tl, bl))
        fun seg(a: FloatArray, b: FloatArray) {
            out += (a[0] + 0.5f) / width; out += (a[1] + 0.5f) / height
            out += (b[0] + 0.5f) / width; out += (b[1] + 0.5f) / height
        }
        when (case) {
            1, 14 -> seg(left, bottom)
            2, 13 -> seg(bottom, right)
            3, 12 -> seg(left, right)
            4, 11 -> seg(top, right)
            6, 9 -> seg(top, bottom)
            7, 8 -> seg(left, top)
            5 -> { seg(left, bottom); seg(top, right) }
            10 -> { seg(left, top); seg(bottom, right) }
        }
    }
    return out.toFloatArray()
}

package dev.phycam.core.look

/**
 * He et al.'s guided filter: smooths [input] while letting edges in [guide] (luma, 0 to 1) through, so a
 * coarse matte snaps to hair and shoulder edges in the photo. Both are [width] × [height], row by row.
 */
fun guidedFilter(input: FloatArray, guide: FloatArray, width: Int, height: Int, radius: Int = 8, eps: Float = 0.001f): FloatArray {
    val n = width * height
    val meanI = boxMean(guide, width, height, radius)
    val meanP = boxMean(input, width, height, radius)
    val corrI = boxMean(FloatArray(n) { guide[it] * guide[it] }, width, height, radius)
    val corrIp = boxMean(FloatArray(n) { guide[it] * input[it] }, width, height, radius)
    val a = FloatArray(n)
    val b = FloatArray(n)
    for (i in 0 until n) {
        val variance = corrI[i] - meanI[i] * meanI[i]
        a[i] = (corrIp[i] - meanI[i] * meanP[i]) / (variance + eps)
        b[i] = meanP[i] - a[i] * meanI[i]
    }
    val meanA = boxMean(a, width, height, radius)
    val meanB = boxMean(b, width, height, radius)
    return FloatArray(n) { meanA[it] * guide[it] + meanB[it] }
}

/** Mean over the (2 × [radius] + 1)² window around each cell, clipped at the borders (summed-area table). */
internal fun boxMean(src: FloatArray, width: Int, height: Int, radius: Int): FloatArray {
    val stride = width + 1
    // Doubles: float sums over a megapixel lose the small differences the filter depends on.
    val sat = DoubleArray(stride * (height + 1))
    for (y in 0 until height) {
        var row = 0.0
        for (x in 0 until width) {
            row += src[y * width + x]
            sat[(y + 1) * stride + x + 1] = sat[y * stride + x + 1] + row
        }
    }
    val out = FloatArray(width * height)
    for (y in 0 until height) {
        val y0 = maxOf(y - radius, 0)
        val y1 = minOf(y + radius + 1, height)
        for (x in 0 until width) {
            val x0 = maxOf(x - radius, 0)
            val x1 = minOf(x + radius + 1, width)
            val sum = sat[y1 * stride + x1] - sat[y0 * stride + x1] - sat[y1 * stride + x0] + sat[y0 * stride + x0]
            out[y * width + x] = (sum / ((x1 - x0) * (y1 - y0))).toFloat()
        }
    }
    return out
}

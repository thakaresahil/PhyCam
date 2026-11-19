package dev.phycam.core.coach

import dev.phycam.core.model.Box

/**
 * A prop's largest patch in normalised frame coordinates. [bottoms] holds, for each of its grid
 * columns across the frame, the lowest row the patch reaches there (where it meets the floor), or
 * -1 where the patch is absent.
 */
class Prop(val box: Box, private val bottoms: FloatArray) {
    /** The floor row below [x]: the patch's lowest row in that column, else its overall bottom. */
    fun floorAt(x: Float): Float = bottoms[(x * bottoms.size).toInt().coerceIn(0, bottoms.size - 1)].takeIf { it >= 0f } ?: box.bottom
}

/**
 * The largest connected patch of any of [classes] in a [width] × [height] label grid. Null when
 * there is none or it is too small to lean on.
 */
fun findProp(labels: ByteArray, width: Int, height: Int, classes: Set<Int>): Prop? {
    val seen = BooleanArray(labels.size)
    val queue = IntArray(labels.size)
    var best: IntArray? = null
    var bestSize = 0
    val bottoms = FloatArray(width)
    for (start in labels.indices) {
        if (seen[start] || (labels[start].toInt() and 0xFF) !in classes) continue
        // Breadth-first fill of one patch, tracking its size and extent.
        var head = 0
        var tail = 0
        queue[tail++] = start
        seen[start] = true
        val extent = intArrayOf(width, height, -1, -1)
        while (head < tail) {
            val cell = queue[head++]
            val x = cell % width
            val y = cell / width
            extent[0] = minOf(extent[0], x); extent[1] = minOf(extent[1], y)
            extent[2] = maxOf(extent[2], x); extent[3] = maxOf(extent[3], y)
            for (next in intArrayOf(if (x > 0) cell - 1 else -1, if (x < width - 1) cell + 1 else -1, cell - width, cell + width)) {
                if (next < 0 || next >= labels.size || seen[next] || (labels[next].toInt() and 0xFF) !in classes) continue
                seen[next] = true
                queue[tail++] = next
            }
        }
        if (tail > bestSize) {
            bestSize = tail
            best = extent
            bottoms.fill(-1f)
            for (i in 0 until tail) {
                val x = queue[i] % width
                bottoms[x] = maxOf(bottoms[x], (queue[i] / width + 1f) / height)
            }
        }
    }
    val e = best ?: return null
    if (bestSize < labels.size * MIN_SHARE) return null
    return Prop(Box(e[0].toFloat() / width, e[1].toFloat() / height, (e[2] + 1f) / width, (e[3] + 1f) / height), bottoms)
}

/** A prop smaller than this share of the frame is too small to lean on. */
private const val MIN_SHARE = 0.01f

package dev.phycam.core.look

import dev.phycam.core.model.FaceFrame
import kotlin.math.sqrt

// Normals here use light space: x right, y up, z toward the camera.

/** MediaPipe's face mesh triangles, three 0-based landmark indices each. */
val FACE_TRIANGLES: IntArray by lazy {
    val text = checkNotNull(FaceNormals::class.java.getResourceAsStream("/face_triangles.txt")) { "face_triangles.txt missing" }
        .bufferedReader().readLines()
    text.filter { it.isNotBlank() && !it.startsWith("#") }.flatMap { line -> line.trim().split(' ').map { it.toInt() } }.toIntArray()
}

/**
 * Per-vertex normals of a triangle mesh ([xyz] three floats per vertex): the mean of the neighbouring
 * triangles' unit normals, each turned to face the camera so winding order does not matter.
 */
fun vertexNormals(xyz: FloatArray, triangles: IntArray): FloatArray {
    val out = FloatArray(xyz.size)
    for (t in triangles.indices step 3) {
        val a = triangles[t] * 3
        val b = triangles[t + 1] * 3
        val c = triangles[t + 2] * 3
        val e1x = xyz[b] - xyz[a]; val e1y = xyz[b + 1] - xyz[a + 1]; val e1z = xyz[b + 2] - xyz[a + 2]
        val e2x = xyz[c] - xyz[a]; val e2y = xyz[c + 1] - xyz[a + 1]; val e2z = xyz[c + 2] - xyz[a + 2]
        var nx = e1y * e2z - e1z * e2y
        var ny = e1z * e2x - e1x * e2z
        var nz = e1x * e2y - e1y * e2x
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len == 0f) continue
        val sign = if (nz < 0) -1f else 1f
        nx *= sign / len; ny *= sign / len; nz *= sign / len
        for (v in intArrayOf(a, b, c)) { out[v] += nx; out[v + 1] += ny; out[v + 2] += nz }
    }
    for (v in out.indices step 3) normalise(out, v)
    return out
}

/**
 * The face's normals rasterised into a [size]² texture over its box ([left], [top], [right], [bottom],
 * normalised image coordinates). [coverage] is 1 inside the mesh and fades to 0 at its edge.
 */
class FaceNormals(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val size: Int, val xyz: FloatArray, val coverage: FloatArray,
) {
    /** Bilinear sample at image coordinates into [out] (x, y, z, coverage); zeros outside the box. */
    fun sample(u: Float, v: Float, out: FloatArray) {
        out.fill(0f)
        val tx = (u - left) / (right - left) * size - 0.5f
        val ty = (v - top) / (bottom - top) * size - 0.5f
        if (tx < -0.5f || ty < -0.5f || tx > size - 0.5f || ty > size - 0.5f) return
        val x0 = tx.toInt().coerceIn(0, size - 1); val y0 = ty.toInt().coerceIn(0, size - 1)
        val x1 = minOf(x0 + 1, size - 1); val y1 = minOf(y0 + 1, size - 1)
        val fx = (tx - x0).coerceIn(0f, 1f); val fy = (ty - y0).coerceIn(0f, 1f)
        for ((i, w) in listOf(y0 * size + x0 to (1 - fx) * (1 - fy), y0 * size + x1 to fx * (1 - fy), y1 * size + x0 to (1 - fx) * fy, y1 * size + x1 to fx * fy)) {
            out[0] += xyz[i * 3] * w; out[1] += xyz[i * 3 + 1] * w; out[2] += xyz[i * 3 + 2] * w; out[3] += coverage[i] * w
        }
    }

    companion object {
        /** From the face mesh in an image [width] × [height] pixels (z is in the same units as x). */
        fun from(face: FaceFrame, width: Int, height: Int, size: Int = 256, triangles: IntArray = FACE_TRIANGLES): FaceNormals {
            val p = face.points
            val xyz = FloatArray(p.size * 3)
            p.forEachIndexed { i, l -> xyz[i * 3] = l.x * width; xyz[i * 3 + 1] = -l.y * height; xyz[i * 3 + 2] = -l.z * width }
            val normals = vertexNormals(xyz, triangles)
            val left = p.minOf { it.x }; val right = p.maxOf { it.x }
            val top = p.minOf { it.y }; val bottom = p.maxOf { it.y }
            val tex = FloatArray(size * size * 3)
            val hit = FloatArray(size * size)
            fun tx(i: Int) = (p[i].x - left) / (right - left) * size
            fun ty(i: Int) = (p[i].y - top) / (bottom - top) * size
            for (t in triangles.indices step 3) {
                val a = triangles[t]; val b = triangles[t + 1]; val c = triangles[t + 2]
                val ax = tx(a); val ay = ty(a); val bx = tx(b); val by = ty(b); val cx = tx(c); val cy = ty(c)
                val area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
                if (area == 0f) continue
                for (y in maxOf(minOf(ay, by, cy).toInt(), 0)..minOf(maxOf(ay, by, cy).toInt(), size - 1)) {
                    for (x in maxOf(minOf(ax, bx, cx).toInt(), 0)..minOf(maxOf(ax, bx, cx).toInt(), size - 1)) {
                        val px = x + 0.5f; val py = y + 0.5f
                        val wa = ((bx - px) * (cy - py) - (cx - px) * (by - py)) / area
                        val wb = ((cx - px) * (ay - py) - (ax - px) * (cy - py)) / area
                        val wc = 1 - wa - wb
                        if (wa < -EDGE || wb < -EDGE || wc < -EDGE) continue
                        val o = (y * size + x) * 3
                        for (k in 0..2) tex[o + k] = normals[a * 3 + k] * wa + normals[b * 3 + k] * wb + normals[c * 3 + k] * wc
                        normalise(tex, o)
                        hit[y * size + x] = 1f
                    }
                }
            }
            // Coverage fades from 1 well inside the mesh to 0 at its edge, so face and body light meet without a seam.
            val coverage = boxMean(boxMean(hit, size, size, FADE), size, size, FADE)
            for (i in coverage.indices) coverage[i] = ((coverage[i] - 0.5f) * 2).coerceIn(0f, 1f)
            return FaceNormals(left, top, right, bottom, size, tex, coverage)
        }

        private const val EDGE = 1e-4f
        private const val FADE = 12
    }
}

/**
 * Rounded "pillow" normals for the body from its matte: n = normalise(−∇blur(alpha), 0.6), the blur
 * [radius] pixels wide (three box passes). The gradient is measured per [radius], so the matte's edge
 * tilts the normal by up to about 50°.
 */
fun pillowNormals(alpha: FloatArray, width: Int, height: Int, radius: Int = 25): FloatArray {
    var blurred = alpha
    repeat(3) { blurred = boxMean(blurred, width, height, radius / 2) }
    val out = FloatArray(width * height * 3)
    for (y in 0 until height) for (x in 0 until width) {
        val gx = (blurred[y * width + minOf(x + 1, width - 1)] - blurred[y * width + maxOf(x - 1, 0)]) / 2 * radius
        val gy = (blurred[minOf(y + 1, height - 1) * width + x] - blurred[maxOf(y - 1, 0) * width + x]) / 2 * radius
        val o = (y * width + x) * 3
        // Image y runs down; light space y runs up.
        out[o] = -gx; out[o + 1] = gy; out[o + 2] = PILLOW_Z
        normalise(out, o)
    }
    return out
}

private const val PILLOW_Z = 0.6f

internal fun normalise(v: FloatArray, o: Int) {
    val len = sqrt(v[o] * v[o] + v[o + 1] * v[o + 1] + v[o + 2] * v[o + 2])
    if (len == 0f) { v[o] = 0f; v[o + 1] = 0f; v[o + 2] = 1f } else { v[o] /= len; v[o + 1] /= len; v[o + 2] /= len }
}

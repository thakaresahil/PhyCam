package dev.phycam.core.look

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

class NormalMapTest {
    @Test
    fun `a flat triangle facing the camera points at it`() {
        val n = vertexNormals(floatArrayOf(0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f), intArrayOf(0, 2, 1))

        assertThat(n.toList()).containsExactly(0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f).inOrder()
    }

    @Test
    fun `a sphere mesh gives normals within 3 degrees of the true ones`() {
        // Front hemisphere of a unit sphere, rings of latitude by meridians; check interior vertices.
        val rings = 24
        val sides = 48
        val xyz = ArrayList<Float>()
        for (i in 0..rings) for (j in 0 until sides) {
            val theta = (PI / 2 * i / rings).toFloat()
            val phi = (2 * PI * j / sides).toFloat()
            xyz += listOf(sin(theta) * cos(phi), sin(theta) * sin(phi), cos(theta))
        }
        val tris = ArrayList<Int>()
        for (i in 0 until rings) for (j in 0 until sides) {
            val a = i * sides + j
            val b = i * sides + (j + 1) % sides
            val c = (i + 1) * sides + j
            val d = (i + 1) * sides + (j + 1) % sides
            tris += listOf(a, c, b, b, c, d)
        }
        val points = xyz.toFloatArray()

        val normals = vertexNormals(points, tris.toIntArray())

        for (v in sides until rings * sides) {
            val o = v * 3
            val dot = points[o] * normals[o] + points[o + 1] * normals[o + 1] + points[o + 2] * normals[o + 2]
            assertThat(Math.toDegrees(acos(dot.coerceAtMost(1f).toDouble()))).isLessThan(3.0)
        }
    }

    @Test
    fun `pillow normals lean outward at the edge of the matte and face the camera inside it`() {
        val w = 200
        val h = 100
        val alpha = FloatArray(w * h) { if (it % w in 50 until 150) 1f else 0f }

        val n = pillowNormals(alpha, w, h)

        val mid = 50 * w
        assertThat(n[(mid + 100) * 3 + 2]).isGreaterThan(0.99f)
        assertThat(n[(mid + 150) * 3]).isGreaterThan(0.3f)
        assertThat(n[(mid + 49) * 3]).isLessThan(-0.3f)
    }
}

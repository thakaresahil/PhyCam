package dev.phycam.core.look

import dev.phycam.core.model.FaceFrame
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.sqrt

/** How the body (person outside the face) is lit. */
enum class BodyLight { FLAT, SHADED, FADE }

/**
 * Light recipes applied after capture. The face gets wrap shading `a + k × shade` from light L, set by a
 * puck or by [up] and [side] (degrees, side toward the real light); the body and background follow the
 * columns of the recipe table. [mono] is the S-curve amount for black and white, or null for colour.
 * The preview shader in feature/review repeats this maths; keep the two in step.
 */
enum class Relight(
    val label: String,
    val up: Float = 30f,
    val side: Float = 0f,
    val faceA: Float = 0.9f,
    val faceK: Float = 0.35f,
    val body: BodyLight = BodyLight.FLAT,
    val bodyGain: Float = 1f,
    val background: Float = 1f,
    val whiteBackground: Boolean = false,
    val stageEdge: Boolean = false,
    val jaw: Boolean = false,
    val mono: Float? = null,
    val puck: Boolean = false,
) {
    OFF("No light", faceA = 1f, faceK = 0f),
    STUDIO("Studio", bodyGain = 1.08f, background = 0.85f, puck = true),
    CONTOUR("Contour", side = 45f, faceA = 0.6f, faceK = 0.7f, body = BodyLight.SHADED, background = 0.8f, jaw = true, puck = true),
    STAGE("Stage", body = BodyLight.FADE, background = 0f, stageEdge = true),
    STAGE_MONO("Stage mono", body = BodyLight.FADE, background = 0f, stageEdge = true, mono = 0.3f),
    HIGH_KEY_MONO("High-key mono", up = 20f, faceA = 1f, faceK = 0.25f, bodyGain = 1.15f, whiteBackground = true, mono = 0.1f),
    ;

    /** Where the puck starts, normalised to the photo: the recipe's light, on the brighter cheek's side. */
    fun defaultPuck(face: FaceSpot?, aspect: Float): Pair<Float, Float> {
        val f = face ?: FaceSpot.DEFAULT
        val s = Math.toRadians(side.toDouble()).toFloat() * f.brightSide
        val u = Math.toRadians(up.toDouble()).toFloat()
        val (x, y, z) = Triple(sin(s) * cos(u), sin(u), cos(s) * cos(u))
        return (f.u + PUCK_Z * x / z * f.width) to (f.v - PUCK_Z * y / z * f.width * aspect)
    }

    companion object {
        /** L = normalise((px − faceX) / faceWidth, −(py − faceY) / faceWidth, 0.6), in pixels; [aspect] = width / height. */
        fun light(puckU: Float, puckV: Float, face: FaceSpot?, aspect: Float): FloatArray {
            val f = face ?: FaceSpot.DEFAULT
            val l = floatArrayOf((puckU - f.u) / f.width, -(puckV - f.v) / (f.width * aspect), PUCK_Z)
            normalise(l, 0)
            return l
        }

        const val WRAP = 0.5f
        const val JAW_SHADOW = 0.85f
        const val KNEE = 0.9f
        const val DEFAULT_STRENGTH = 0.7f
        private const val PUCK_Z = 0.6f
    }
}

/** One iris: centre and radius, normalised (radius as a share of the image width). */
data class Iris(val u: Float, val v: Float, val radius: Float)

/**
 * Where the face is, normalised to the photo: centre ([u], [v]), [width] as a share of the image width,
 * the irises for catchlights, and [brightSide] −1 when the image-left cheek is brighter, else 1.
 */
data class FaceSpot(val u: Float, val v: Float, val width: Float, val irises: List<Iris>, val brightSide: Float) {
    companion object {
        val DEFAULT = FaceSpot(0.5f, 0.3f, 0.2f, emptyList(), -1f)
    }
}

/**
 * Everything the relight reads per pixel, on one [width] × [height] grid over the photo, as opaque 8-bit
 * ARGB so the GPU preview and the CPU save sample identical values. [normals]: red, green = normal x, y
 * (×0.5 + 0.5; z is rebuilt), blue = face weight. [mattes]: red = refined person, green = skin, blue = jaw shadow.
 */
class RelightMaps(val width: Int, val height: Int, val normals: IntArray, val mattes: IntArray, val face: FaceSpot?) {
    companion object {
        /** From the photo scaled to the grid ([argb]), its [mattes] and the face mesh, if any. */
        fun build(argb: IntArray, width: Int, height: Int, mattes: Mattes, face: FaceFrame?): RelightMaps {
            val n = width * height
            val luma = FloatArray(n) { luma(argb[it]) }
            fun grid(m: PersonMask) = FloatArray(n) { m.at((it % width + 0.5f) / width, (it / width + 0.5f) / height) }
            val person = guidedFilter(grid(mattes.person), luma, width, height, radius = 8, eps = 0.001f)
            for (i in person.indices) person[i] = person[i].coerceIn(0f, 1f)
            val faceSkin = grid(mattes.faceSkin)
            val bodySkin = grid(mattes.bodySkin)
            val pillow = pillowNormals(person, width, height)
            val faceNormals = face?.let { FaceNormals.from(it, width, height) }
            val spot = face?.let { spot(it, luma, width, height) }
            val jaw = face?.let { jawBand(it) }

            val normals = IntArray(n)
            val packed = IntArray(n)
            val sample = FloatArray(4)
            for (i in 0 until n) {
                val u = (i % width + 0.5f) / width
                val v = (i / width + 0.5f) / height
                val o = i * 3
                var w = 0f
                if (faceNormals != null) {
                    faceNormals.sample(u, v, sample)
                    w = sample[3]
                    for (k in 0..2) pillow[o + k] = pillow[o + k] * (1 - w) + sample[k] * w
                    normalise(pillow, o)
                }
                normals[i] = pack(pillow[o] * 0.5f + 0.5f, pillow[o + 1] * 0.5f + 0.5f, w)
                val j = if (jaw == null) 0f else jaw(u, v) * person[i] * (1 - w)
                packed[i] = pack(person[i], minOf(faceSkin[i] + bodySkin[i], 1f), j)
            }
            return RelightMaps(width, height, normals, packed, spot)
        }

        private fun spot(face: FaceFrame, luma: FloatArray, width: Int, height: Int): FaceSpot {
            val p = face.points
            val faceWidth = hypot((p[SIDE_A].x - p[SIDE_B].x) * width, (p[SIDE_A].y - p[SIDE_B].y) * height)
            fun disc(i: Int): Float {
                val r = (faceWidth * 0.04f).coerceAtLeast(1f)
                val cx = p[i].x * width
                val cy = p[i].y * height
                var sum = 0f
                var count = 0
                for (y in (cy - r).toInt().coerceAtLeast(0)..(cy + r).toInt().coerceAtMost(height - 1)) {
                    for (x in (cx - r).toInt().coerceAtLeast(0)..(cx + r).toInt().coerceAtMost(width - 1)) {
                        if (hypot(x - cx, y - cy) <= r) { sum += luma[y * width + x]; count++ }
                    }
                }
                return if (count == 0) 0f else sum / count
            }
            val (leftCheek, rightCheek) = listOf(CHEEK_A, CHEEK_B).sortedBy { p[it].x }
            val irises = if (p.size > IRIS_B + 4) {
                listOf(IRIS_A, IRIS_B).map { c ->
                    val r = (1..4).map { hypot((p[c + it].x - p[c].x) * width, (p[c + it].y - p[c].y) * height) }.average().toFloat()
                    Iris(p[c].x, p[c].y, r / width)
                }
            } else emptyList()
            return FaceSpot(
                u = (p.minOf { it.x } + p.maxOf { it.x }) / 2,
                v = (p.minOf { it.y } + p.maxOf { it.y }) / 2,
                width = faceWidth / width,
                irises = irises,
                brightSide = if (disc(rightCheek) > disc(leftCheek)) 1f else -1f,
            )
        }

        /** Weight of the band just under the chin, between the jaw corners, fading out down the neck. */
        private fun jawBand(face: FaceFrame): (Float, Float) -> Float {
            val p = face.points
            val chin = p[CHIN]
            val left = minOf(p[JAW_A].x, p[JAW_B].x)
            val right = maxOf(p[JAW_A].x, p[JAW_B].x)
            val faceHeight = p.maxOf { it.y } - p.minOf { it.y }
            return { u, v ->
                val t = (v - chin.y) / faceHeight
                val across = smoothstep(0f, 0.15f * (right - left), minOf(u - left, right - u))
                across * smoothstep(-0.05f, 0.02f, t) * (1 - smoothstep(0.12f, 0.3f, t))
            }
        }

        private fun pack(r: Float, g: Float, b: Float) =
            (0xFF shl 24) or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)

        private const val SIDE_A = 234
        private const val SIDE_B = 454
        private const val CHEEK_A = 50
        private const val CHEEK_B = 280
        private const val CHIN = 152
        private const val JAW_A = 172
        private const val JAW_B = 397
        private const val IRIS_A = 468
        private const val IRIS_B = 473
    }
}

/**
 * Relights pixels of an image with [aspect] (width / height) using [recipe], light direction [light] and
 * [strength], then applies [lut] (if any) with the skin matte protecting skin.
 */
class Relighter(
    private val recipe: Relight,
    private val maps: RelightMaps,
    private val light: FloatArray,
    private val strength: Float,
    private val lut: Lut?,
    private val aspect: Float,
) {
    private val faceV = (maps.face ?: FaceSpot.DEFAULT).v
    private val catchlights = maps.face?.irises.orEmpty().flatMap { listOf(it.u, it.v, it.radius) }.toFloatArray()

    /** One ARGB pixel at normalised ([u], [v]); alpha is kept. */
    fun apply(argb: Int, u: Float, v: Float): Int {
        val w = maps.width
        val h = maps.height
        val gx = (u * w - 0.5f).coerceIn(0f, w - 1f)
        val gy = (v * h - 0.5f).coerceIn(0f, h - 1f)
        val x0 = minOf(gx.toInt(), w - 2).coerceAtLeast(0)
        val y0 = minOf(gy.toInt(), h - 2).coerceAtLeast(0)
        val x1 = minOf(x0 + 1, w - 1)
        val y1 = minOf(y0 + 1, h - 1)
        val fx = gx - x0
        val fy = gy - y0
        val w00 = (1 - fx) * (1 - fy); val w10 = fx * (1 - fy); val w01 = (1 - fx) * fy; val w11 = fx * fy
        // No local functions or lambdas here: this runs 12 million times per save, and those allocate.
        val m00 = maps.mattes[y0 * w + x0]; val m10 = maps.mattes[y0 * w + x1]; val m01 = maps.mattes[y1 * w + x0]; val m11 = maps.mattes[y1 * w + x1]
        val skin = bilinear(m00, m10, m01, m11, 8, w00, w10, w01, w11)

        val r = (argb shr 16 and 0xFF) / 255f
        val g = (argb shr 8 and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        var or = r; var og = g; var ob = b
        if (recipe != Relight.OFF) {
            val n00 = maps.normals[y0 * w + x0]; val n10 = maps.normals[y0 * w + x1]; val n01 = maps.normals[y1 * w + x0]; val n11 = maps.normals[y1 * w + x1]
            val nx = bilinear(n00, n10, n01, n11, 16, w00, w10, w01, w11) * 2 - 1
            val ny = bilinear(n00, n10, n01, n11, 8, w00, w10, w01, w11) * 2 - 1
            val nz = sqrt(maxOf(0f, 1 - nx * nx - ny * ny))
            val faceWeight = bilinear(n00, n10, n01, n11, 0, w00, w10, w01, w11)
            val person = bilinear(m00, m10, m01, m11, 16, w00, w10, w01, w11)
            val jaw = bilinear(m00, m10, m01, m11, 0, w00, w10, w01, w11)

            val shade = ((nx * light[0] + ny * light[1] + nz * light[2] + Relight.WRAP) / (1 + Relight.WRAP)).coerceIn(0f, 1f)
            val faceM = recipe.faceA + recipe.faceK * shade
            val bodyM = when (recipe.body) {
                BodyLight.FLAT -> recipe.bodyGain
                BodyLight.SHADED -> faceM
                BodyLight.FADE -> 1 - 0.5f * ((v - faceV) / (1 - faceV)).coerceIn(0f, 1f)
            }
            var m = bodyM + (faceM - bodyM) * faceWeight
            if (recipe.jaw) m *= 1 + (Relight.JAW_SHADOW - 1) * jaw

            val y = luma(r, g, b)
            // Luma is scaled, chroma kept; chroma shrinks only when darkening, so blacks stay neutral.
            val py = knee(y * m)
            val pc = minOf(m, 1f)
            val by = if (recipe.whiteBackground) 1f else y * recipe.background
            val bc = if (recipe.whiteBackground) 0f else minOf(recipe.background, 1f)
            val alpha = if (recipe.stageEdge) smoothstep(0.2f, 0.6f, person) else person
            var rr = (by + (r - y) * bc) * (1 - alpha) + (py + (r - y) * pc) * alpha
            var rg = (by + (g - y) * bc) * (1 - alpha) + (py + (g - y) * pc) * alpha
            var rb = (by + (b - y) * bc) * (1 - alpha) + (py + (b - y) * pc) * alpha
            val mono = recipe.mono
            if (mono != null) {
                val l = curve(luma(rr, rg, rb).coerceIn(0f, 1f), mono)
                rr = l; rg = l; rb = l
            }
            or = r + (rr - r) * strength
            og = g + (rg - g) * strength
            ob = b + (rb - b) * strength

            // In shares of the image width, so preview and full size match.
            for (k in catchlights.indices step 3) {
                val radius = catchlights[k + 2]
                val dx = (u - catchlights[k]) - light[0] * CATCH_OFFSET * radius
                val dy = (v - catchlights[k + 1]) / aspect + light[1] * CATCH_OFFSET * radius
                val dot = CATCH_SIZE * radius
                val a = (1 - smoothstep(dot * 0.5f, dot, sqrt(dx * dx + dy * dy))) * CATCH_OPACITY * strength
                or += (1 - or) * a; og += (1 - og) * a; ob += (1 - ob) * a
            }
        }
        val out = (argb and 0xFF000000.toInt()) or (byte(or) shl 16) or (byte(og) shl 8) or byte(ob)
        return lut?.applyProtected(out, person = 1f, skin = skin) ?: out
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun bilinear(a: Int, b: Int, c: Int, d: Int, shift: Int, wa: Float, wb: Float, wc: Float, wd: Float) =
        ((a shr shift and 0xFF) * wa + (b shr shift and 0xFF) * wb + (c shr shift and 0xFF) * wc + (d shr shift and 0xFF) * wd) / 255f

    private companion object {
        const val CATCH_SIZE = 0.18f
        const val CATCH_OFFSET = 0.4f
        const val CATCH_OPACITY = 0.7f
    }
}

/** Soft highlight shoulder: unchanged up to 0.9, then eases toward 1. */
internal fun knee(y: Float): Float =
    if (y <= Relight.KNEE) y else Relight.KNEE + (1 - Relight.KNEE) * (1 - exp(-(y - Relight.KNEE) / (1 - Relight.KNEE)))

/** Blend toward a smoothstep S-curve by [amount]. */
internal fun curve(x: Float, amount: Float) = x + (x * x * (3 - 2 * x) - x) * amount

internal fun luma(r: Float, g: Float, b: Float) = 0.299f * r + 0.587f * g + 0.114f * b
internal fun luma(argb: Int) = luma((argb shr 16 and 0xFF) / 255f, (argb shr 8 and 0xFF) / 255f, (argb and 0xFF) / 255f)
internal fun byte(v: Float) = (v * 255f + 0.5f).toInt().coerceIn(0, 255)

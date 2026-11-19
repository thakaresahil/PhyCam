package dev.phycam.core.coach

import dev.phycam.core.look.PersonMask
import dev.phycam.core.model.Box
import dev.phycam.core.model.FaceFrame
import dev.phycam.core.model.FaceLight
import dev.phycam.core.model.Landmark
import dev.phycam.core.model.Tone
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Pixel statistics the light and framing rules need, from an upright ARGB frame [width] pixels wide. */
class FrameStats(private val argb: IntArray, private val width: Int, private val height: Int) {
    private fun rgb(x: Int, y: Int) = argb[y * width + x]
    private fun luma(p: Int) = (((p shr 16) and 0xFF) * 0.299f + ((p shr 8) and 0xFF) * 0.587f + (p and 0xFF) * 0.114f) / 255f
    private fun luma(x: Int, y: Int) = luma(rgb(x, y))

    /** Mean tone in a disc of [radius] pixels around a normalised point. */
    private fun tone(at: Landmark, radius: Float, dy: Float = 0f): Tone {
        var y = 0f
        var cb = 0f
        var cr = 0f
        var n = 0
        disc(at.x * width, at.y * height + dy, radius) { p ->
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val b = (p and 0xFF) / 255f
            y += 0.299f * r + 0.587f * g + 0.114f * b
            cb += 0.5f - 0.168736f * r - 0.331264f * g + 0.5f * b
            cr += 0.5f + 0.5f * r - 0.418688f * g - 0.081312f * b
            n++
        }
        return if (n == 0) Tone(0f, 0.5f, 0.5f) else Tone(y / n, cb / n, cr / n)
    }

    private inline fun disc(cx: Float, cy: Float, radius: Float, each: (Int) -> Unit) {
        val r = radius.coerceAtLeast(1f)
        for (y in (cy - r).toInt().coerceAtLeast(0)..(cy + r).toInt().coerceAtMost(height - 1)) {
            for (x in (cx - r).toInt().coerceAtLeast(0)..(cx + r).toInt().coerceAtMost(width - 1)) {
                if (hypot(x - cx, y - cy) <= r) each(rgb(x, y))
            }
        }
    }

    /** Light on [face]; the background ring needs [mask], the person mask over the same frame. */
    fun faceLight(face: FaceFrame, mask: PersonMask?): FaceLight {
        val p = face.points
        val faceWidth = hypot((p[SIDE_A].x - p[SIDE_B].x) * width, (p[SIDE_A].y - p[SIDE_B].y) * height)
        val r = PATCH * faceWidth
        // Sample just above the upper lids, where the brow shadows the socket.
        val sockets = (tone(p[SOCKET_A], r, -r).y + tone(p[SOCKET_B], r, -r).y) / 2

        var peak = 0f
        var mean = 0f
        for ((centre, edge) in IRISES) {
            val radius = hypot((p[centre].x - p[edge].x) * width, (p[centre].y - p[edge].y) * height)
            var max = 0f
            disc(p[centre].x * width, p[centre].y * height, radius) { max = maxOf(max, luma(it)) }
            peak += max / 2
            mean += tone(p[centre], radius).y / 2
        }

        val box = faceBox(face)
        val inner = Box(lerp(box.left, box.right, 0.2f), lerp(box.top, box.bottom, 0.2f), lerp(box.left, box.right, 0.8f), lerp(box.top, box.bottom, 0.8f))
        var sum = 0f
        var bright = 0
        var n = 0
        forEach(inner) { x, y ->
            val l = luma(x, y)
            sum += l
            if (l >= CLIP) bright++
            n++
        }

        val ring = mask?.let {
            val w = box.right - box.left
            val h = box.bottom - box.top
            val around = Box(box.left - w / 2, box.top - h / 2, box.right + w / 2, box.bottom + h / 4)
            var total = 0f
            var count = 0
            forEach(around) { x, y ->
                if (it.at(x.toFloat() / width, y.toFloat() / height) < 0.5f) {
                    total += luma(x, y)
                    count++
                }
            }
            if (count < MIN_RING) null else total / count
        }

        return FaceLight(
            leftCheek = tone(listOf(p[CHEEK_A], p[CHEEK_B]).minBy { it.x }, r),
            rightCheek = tone(listOf(p[CHEEK_A], p[CHEEK_B]).maxBy { it.x }, r),
            sockets = sockets,
            underNose = tone(p[UNDER_NOSE], r).y,
            irisPeak = peak,
            irisMean = mean,
            face = if (n == 0) 0f else sum / n,
            ring = ring,
            clipped = if (n == 0) 0f else bright.toFloat() / n,
        )
    }

    private inline fun forEach(box: Box, each: (Int, Int) -> Unit) {
        for (y in (box.top * height).toInt().coerceAtLeast(0) until (box.bottom * height).toInt().coerceAtMost(height)) {
            for (x in (box.left * width).toInt().coerceAtLeast(0) until (box.right * width).toInt().coerceAtMost(width)) each(x, y)
        }
    }

    /**
     * The frame side whose outer 8% is busier than three quarters of the frame, or null. Busyness is
     * the mean luma gradient; the frame is compared block by block on a 12 × 12 grid.
     */
    fun busyEdge(): Edge? {
        val energy = FloatArray(width * height)
        for (y in 1 until height - 1) for (x in 1 until width - 1) {
            energy[y * width + x] = abs(luma(x + 1, y) - luma(x - 1, y)) + abs(luma(x, y + 1) - luma(x, y - 1))
        }
        fun mean(box: Box): Float {
            var s = 0f
            var n = 0
            forEach(box) { x, y -> s += energy[y * width + x]; n++ }
            return if (n == 0) 0f else s / n
        }
        val blocks = (0 until GRID * GRID).map { i ->
            val bx = i % GRID
            val by = i / GRID
            mean(Box(bx.toFloat() / GRID, by.toFloat() / GRID, (bx + 1f) / GRID, (by + 1f) / GRID))
        }.sorted()
        val topQuarter = blocks[(blocks.size * 3) / 4]
        val sides = mapOf(
            Edge.LEFT to mean(Box(0f, 0f, BORDER, 1f)),
            Edge.RIGHT to mean(Box(1 - BORDER, 0f, 1f, 1f)),
            Edge.TOP to mean(Box(0f, 0f, 1f, BORDER)),
            Edge.BOTTOM to mean(Box(0f, 1 - BORDER, 1f, 1f)),
        )
        return sides.filterValues { it > topQuarter && it > MIN_BUSY }.maxByOrNull { it.value }?.key
    }

    /**
     * Image x (normalised) of the strongest vertical line in [box]: a column where most rows have a
     * sharp left-right step in brightness. Null when there is none.
     */
    fun verticalLine(box: Box): Float? {
        val left = (box.left * width).roundToInt().coerceIn(1, width - 2)
        val right = (box.right * width).roundToInt().coerceIn(1, width - 2)
        val top = (box.top * height).roundToInt().coerceIn(0, height - 1)
        val bottom = (box.bottom * height).roundToInt().coerceIn(0, height - 1)
        if (right <= left || bottom - top < MIN_ROWS) return null
        var best = -1
        var bestShare = 0f
        for (x in left..right) {
            var strong = 0
            for (y in top..bottom) if (abs(luma(x + 1, y) - luma(x - 1, y)) > LINE_STEP) strong++
            val share = strong.toFloat() / (bottom - top + 1)
            if (share > bestShare) {
                bestShare = share
                best = x
            }
        }
        return if (bestShare >= LINE_SHARE) best.toFloat() / width else null
    }

    private companion object {
        const val PATCH = 0.04f
        const val CLIP = 250f / 255f
        const val MIN_RING = 50
        const val GRID = 12
        const val BORDER = 0.08f
        const val MIN_BUSY = 0.04f
        const val MIN_ROWS = 6
        const val LINE_STEP = 0.08f
        const val LINE_SHARE = 0.7f
    }
}

/** Bounding box of the face mesh. */
fun faceBox(face: FaceFrame): Box =
    Box(face.points.minOf { it.x }, face.points.minOf { it.y }, face.points.maxOf { it.x }, face.points.maxOf { it.y })

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

// Face mesh landmark indices.
internal const val NOSE_TIP = 1
internal const val SIDE_A = 234
internal const val SIDE_B = 454
private const val CHEEK_A = 50
private const val CHEEK_B = 280
private const val SOCKET_A = 159
private const val SOCKET_B = 386
private const val UNDER_NOSE = 164
private val IRISES = listOf(468 to 469, 473 to 474)

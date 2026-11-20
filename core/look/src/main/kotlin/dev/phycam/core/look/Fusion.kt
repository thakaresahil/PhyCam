package dev.phycam.core.look

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/** One burst frame as 8-bit planes: luma [y] at full size, chroma [u] and [v] at half size each way. */
class YuvFrame(val width: Int, val height: Int, val y: ByteArray, val u: ByteArray, val v: ByteArray) {
    val chromaWidth get() = (width + 1) / 2
    val chromaHeight get() = (height + 1) / 2

    fun argbAt(x: Int, row: Int): Int {
        val l = (y[row * width + x].toInt() and 0xFF) / 255f
        val c = (row / 2) * chromaWidth + x / 2
        val cb = ((u[c].toInt() and 0xFF) - 128) / 255f
        val cr = ((v[c].toInt() and 0xFF) - 128) / 255f
        return (0xFF shl 24) or (byte(l + 1.402f * cr) shl 16) or (byte(l - 0.344136f * cb - 0.714136f * cr) shl 8) or byte(l + 1.772f * cb)
    }

    companion object {
        /** From ARGB pixels read [BAND] rows at a time by [read] (top row, row count, output), so no full copy is held. */
        fun fromArgb(width: Int, height: Int, read: (top: Int, rows: Int, out: IntArray) -> Unit): YuvFrame {
            val cw = (width + 1) / 2
            val ch = (height + 1) / 2
            val y = ByteArray(width * height)
            val u = ByteArray(cw * ch)
            val v = ByteArray(cw * ch)
            val band = IntArray(width * BAND)
            for (top in 0 until height step BAND) {
                val rows = minOf(BAND, height - top)
                read(top, rows, band)
                for (i in 0 until width * rows) {
                    val p = band[i]
                    val r = p shr 16 and 0xFF
                    val g = p shr 8 and 0xFF
                    val b = p and 0xFF
                    val x = i % width
                    val row = top + i / width
                    y[row * width + x] = (0.299f * r + 0.587f * g + 0.114f * b + 0.5f).toInt().toByte()
                    if (x % 2 == 0 && row % 2 == 0) {
                        val c = (row / 2) * cw + x / 2
                        u[c] = (-0.168736f * r - 0.331264f * g + 0.5f * b + 128.5f).toInt().coerceIn(0, 255).toByte()
                        v[c] = (0.5f * r - 0.418688f * g - 0.081312f * b + 128.5f).toInt().coerceIn(0, 255).toByte()
                    }
                }
            }
            return YuvFrame(width, height, y, u, v)
        }

        const val BAND = 64
    }
}

/** The merged photo as float planes: luma 0 to 1 at full size, chroma centred on 0 at half size. */
class Planes(val width: Int, val height: Int, val y: FloatArray, val u: FloatArray, val v: FloatArray) {
    val chromaWidth get() = (width + 1) / 2
    val chromaHeight get() = (height + 1) / 2

    /** ARGB pixels for rows [top] until [top] + [rows] into [out]. */
    fun toArgb(top: Int, rows: Int, out: IntArray) {
        for (i in 0 until width * rows) out[i] = argbAt(i % width, top + i / width)
    }

    fun argbAt(x: Int, row: Int): Int {
        val l = y[row * width + x]
        val c = (row / 2) * chromaWidth + x / 2
        val cb = u[c]
        val cr = v[c]
        return (0xFF shl 24) or (byte(l + 1.402f * cr) shl 16) or (byte(l - 0.344136f * cb - 0.714136f * cr) shl 8) or byte(l + 1.772f * cb)
    }
}

/**
 * Burst merge: align each frame to the sharpest one tile by tile, then average, with each tile weighted
 * by exp(−d² / σ²) from its aligned difference d, so parts that moved keep the base frame.
 */
object Fusion {
    /** A frame's luma at quarter and sixteenth size, for choosing the base and aligning. */
    class Pyramid(frame: YuvFrame) {
        val w4 = maxOf(frame.width / 4, 1)
        val h4 = maxOf(frame.height / 4, 1)
        val quarter = shrink(w4, h4) { x, y -> (frame.y[minOf(y, frame.height - 1) * frame.width + minOf(x, frame.width - 1)].toInt() and 0xFF).toFloat() }
        val w16 = maxOf(w4 / 4, 1)
        val h16 = maxOf(h4 / 4, 1)
        val sixteenth = shrink(w16, h16) { x, y -> quarter[minOf(y, h4 - 1) * w4 + minOf(x, w4 - 1)] }

        /** Variance of the 4-neighbour Laplacian at quarter size: higher is sharper. */
        val sharpness: Float = laplacianVariance(quarter, w4, h4)

        private inline fun shrink(w: Int, h: Int, crossinline at: (Int, Int) -> Float): FloatArray {
            val out = FloatArray(w * h)
            IntStream.range(0, h).parallel().forEach { r ->
                for (c in 0 until w) {
                    var s = 0f
                    for (k in 0 until 16) s += at(c * 4 + k % 4, r * 4 + k / 4)
                    out[r * w + c] = s / 16
                }
            }
            return out
        }
    }

    fun sharpness(frame: YuvFrame): Float = Pyramid(frame).sharpness

    private fun laplacianVariance(q: FloatArray, w: Int, h: Int): Float {
        var sum = 0.0
        var sq = 0.0
        var n = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            val l = (q[i - 1] + q[i + 1] + q[i - w] + q[i + w] - 4 * q[i]).toDouble()
            sum += l; sq += l * l; n++
        }
        return if (n == 0) 0f else (sq / n - (sum / n) * (sum / n)).toFloat()
    }

    /** Per-tile offset and weight of [frame] against [base]. */
    class Alignment(val tilesX: Int, val tilesY: Int, val dx: IntArray, val dy: IntArray, val weight: FloatArray)

    /**
     * Aligns [frame] to [base]: [TILE] px tiles, searched ±16 px at quarter size through a 1/16 level,
     * then refined ±2 px at full size. Tile weight = exp(−d² / σ²), σ from the frame's typical tile difference.
     */
    fun align(base: YuvFrame, frame: YuvFrame): Alignment = align(base, Pyramid(base), frame, Pyramid(frame))

    fun align(base: YuvFrame, bp: Pyramid, frame: YuvFrame, fp: Pyramid): Alignment {
        val bq = bp.quarter; val fq = fp.quarter; val w4 = bp.w4; val h4 = bp.h4
        val bs = bp.sixteenth; val fs = fp.sixteenth; val w16 = bp.w16; val h16 = bp.h16
        val tilesX = (base.width + TILE - 1) / TILE
        val tilesY = (base.height + TILE - 1) / TILE
        val n = tilesX * tilesY
        val dx = IntArray(n)
        val dy = IntArray(n)
        val diff = FloatArray(n)
        IntStream.range(0, n).parallel().forEach { t ->
            val tx = t % tilesX
            val ty = t / tilesX
            val sx = tx * TILE / 16; val sy = ty * TILE / 16
            var best = search(0, 0, 4) { ox, oy -> sad(bs, fs, w16, h16, sx, sy, TILE / 16, ox, oy) }
            val qx = tx * TILE / 4; val qy = ty * TILE / 4
            best = search(unpackX(best) * 4, unpackY(best) * 4, 2) { ox, oy -> sad(bq, fq, w4, h4, qx, qy, TILE / 4, ox, oy) }
            val full = search(unpackX(best) * 4, unpackY(best) * 4, 2) { ox, oy ->
                sad(base.y, frame.y, base.width, base.height, tx * TILE, ty * TILE, TILE, ox, oy, FULL_STEP)
            }
            dx[t] = unpackX(full)
            dy[t] = unpackY(full)
            diff[t] = sad(base.y, frame.y, base.width, base.height, tx * TILE, ty * TILE, TILE, dx[t], dy[t], FULL_STEP) / 255f
        }
        // Most tiles are still, so the median difference is the noise level.
        val sigma = maxOf(diff.sorted()[n / 2] * SIGMA_SCALE, MIN_SIGMA)
        val weight = FloatArray(n) { exp(-(diff[it] * diff[it]) / (sigma * sigma)) }
        return Alignment(tilesX, tilesY, dx, dy, weight)
    }

    /** Merges [frames] onto frames[[base]] using [alignments] (one per frame; the base's is ignored). */
    fun merge(frames: List<YuvFrame>, base: Int, alignments: List<Alignment?>): Planes {
        val b = frames[base]
        val w = b.width
        val h = b.height
        val others = frames.indices.filter { it != base && alignments[it] != null }
        // Plain arrays, not lists: these are read for every pixel of every frame.
        val ys = Array(others.size) { frames[others[it]].y }
        val us = Array(others.size) { frames[others[it]].u }
        val vs = Array(others.size) { frames[others[it]].v }
        val dxs = Array(others.size) { alignments[others[it]]!!.dx }
        val dys = Array(others.size) { alignments[others[it]]!!.dy }
        // Weights on an 8 px grid: smooth enough, and far cheaper than per pixel.
        val gw = (w + 7) / 8
        val gh = (h + 7) / 8
        val grids = Array(others.size) { k -> val a = alignments[others[k]]!!; FloatArray(gw * gh) { i -> tileWeight(a, (i % gw) * 8 + 4, (i / gw) * 8 + 4) } }
        val n = others.size
        val tilesX = (w + TILE - 1) / TILE
        val y = FloatArray(w * h)
        IntStream.range(0, h).parallel().forEach { row ->
            val trow = (row / TILE) * tilesX
            val grow = (row / 8) * gw
            for (x in 0 until w) {
                var sum = (b.y[row * w + x].toInt() and 0xFF).toFloat()
                var total = 1f
                val t = trow + (x shr TILE_SHIFT)
                val g = grow + (x shr 3)
                for (k in 0 until n) {
                    val wt = grids[k][g]
                    if (wt < 1e-3f) continue
                    var sx = x + dxs[k][t]
                    if (sx < 0) sx = 0 else if (sx >= w) sx = w - 1
                    var sy = row + dys[k][t]
                    if (sy < 0) sy = 0 else if (sy >= h) sy = h - 1
                    sum += (ys[k][sy * w + sx].toInt() and 0xFF) * wt
                    total += wt
                }
                y[row * w + x] = sum / total / 255f
            }
        }
        val cw = b.chromaWidth
        val ch = b.chromaHeight
        val u = FloatArray(cw * ch)
        val v = FloatArray(cw * ch)
        IntStream.range(0, ch).parallel().forEach { row ->
            val trow = (minOf(row * 2, h - 1) / TILE) * tilesX
            val grow = (minOf(row * 2, h - 1) / 8) * gw
            for (x in 0 until cw) {
                val c = row * cw + x
                var su = (b.u[c].toInt() and 0xFF).toFloat()
                var sv = (b.v[c].toInt() and 0xFF).toFloat()
                var total = 1f
                val fx = minOf(x * 2, w - 1)
                val t = trow + (fx shr TILE_SHIFT)
                val g = grow + (fx shr 3)
                for (k in 0 until n) {
                    val wt = grids[k][g]
                    if (wt < 1e-3f) continue
                    val sx = (x + dxs[k][t] / 2).coerceIn(0, cw - 1)
                    val sy = (row + dys[k][t] / 2).coerceIn(0, ch - 1)
                    su += (us[k][sy * cw + sx].toInt() and 0xFF) * wt
                    sv += (vs[k][sy * cw + sx].toInt() and 0xFF) * wt
                    total += wt
                }
                u[c] = (su / total - 128f) / 255f
                v[c] = (sv / total - 128f) / 255f
            }
        }
        return Planes(w, h, y, u, v)
    }

    /**
     * Brings back the burst's [ev] of underexposure (normally 0.7) with a curve that rolls off highlights and lifts shadows, then adds
     * local contrast (luma unsharp mask, radius about 20 px, amount 0.3). Chroma follows the luma gain.
     */
    fun toneMap(p: Planes, ev: Float = EV) {
        // JPEG luma is gamma-encoded (about 2.2), so +0.7 EV of light is 2^(0.7 / 2.2) in code values.
        val gain = 2f.pow(ev / GAMMA)
        val w = p.width
        val h = p.height
        // The 20 px blur runs at quarter size (radius 5), plenty for a wide unsharp mask.
        val w4 = maxOf(w / 4, 1)
        val h4 = maxOf(h / 4, 1)
        val small = FloatArray(w4 * h4)
        for (y in 0 until h4) for (x in 0 until w4) {
            var s = 0f
            for (k in 0 until 16) s += p.y[minOf(y * 4 + k / 4, h - 1) * w + minOf(x * 4 + k % 4, w - 1)]
            small[y * w4 + x] = curve(s / 16 * gain)
        }
        val blur = boxMean(boxMean(small, w4, h4, LOCAL_RADIUS / 4), w4, h4, LOCAL_RADIUS / 4)
        val ratio = FloatArray(p.chromaWidth * p.chromaHeight)
        IntStream.range(0, h).parallel().forEach { y ->
            for (x in 0 until w) {
                val i = y * w + x
                val before = p.y[i]
                val toned = curve(before * gain)
                val local = sampleGrid(blur, w4, h4, (x + 0.5f) / w, (y + 0.5f) / h)
                val out = (toned + LOCAL_AMOUNT * (toned - local)).coerceIn(0f, 1f)
                p.y[i] = out
                if (x % 2 == 0 && y % 2 == 0) ratio[(y / 2) * p.chromaWidth + x / 2] = if (before > 1e-3f) (out / before).coerceIn(0.5f, gain) else 1f
            }
        }
        for (i in ratio.indices) {
            p.u[i] *= ratio[i]
            p.v[i] *= ratio[i]
        }
    }

    /** Highlight shoulder from 0.8 and a gentle shadow lift; monotonic, 0 stays 0. */
    internal fun curve(x: Float): Float {
        val c = if (x <= SHOULDER) x else SHOULDER + (1 - SHOULDER) * (1 - exp(-(x - SHOULDER) / (1 - SHOULDER)))
        val d = 1 - c
        return c + SHADOW_LIFT * c * d * d * d
    }

    private fun tileWeight(a: Alignment, x: Int, y: Int): Float {
        // Bilinear between tile centres, so weights fade rather than jump at tile edges.
        val gx = ((x + 0.5f) / TILE - 0.5f).coerceIn(0f, a.tilesX - 1f)
        val gy = ((y + 0.5f) / TILE - 0.5f).coerceIn(0f, a.tilesY - 1f)
        val x0 = gx.toInt(); val y0 = gy.toInt()
        val x1 = minOf(x0 + 1, a.tilesX - 1); val y1 = minOf(y0 + 1, a.tilesY - 1)
        val fx = gx - x0; val fy = gy - y0
        val top = a.weight[y0 * a.tilesX + x0] * (1 - fx) + a.weight[y0 * a.tilesX + x1] * fx
        val bottom = a.weight[y1 * a.tilesX + x0] * (1 - fx) + a.weight[y1 * a.tilesX + x1] * fx
        // Never more than the pixel's own tile allows, so a moved tile cannot leak into its neighbours.
        val own = a.weight[minOf(y / TILE, a.tilesY - 1) * a.tilesX + minOf(x / TILE, a.tilesX - 1)]
        return minOf(top + (bottom - top) * fy, own)
    }

    /** Best offset (packed) around ([cx], [cy]) within ±[radius] by the tile difference [diff]. */
    private inline fun search(cx: Int, cy: Int, radius: Int, diff: (Int, Int) -> Float): Int {
        var best = Float.MAX_VALUE
        var bx = cx
        var by = cy
        for (oy in cy - radius..cy + radius) for (ox in cx - radius..cx + radius) {
            val d = diff(ox, oy)
            // Ties go to the smaller move, so flat areas do not drift.
            if (d < best - 1e-6f || (abs(d - best) <= 1e-6f && abs(ox) + abs(oy) < abs(bx) + abs(by))) {
                best = d; bx = ox; by = oy
            }
        }
        return pack(bx, by)
    }

    /** Mean absolute difference of a [size] tile at ([x0], [y0]) of [base] and of [frame] moved by ([ox], [oy]). */
    private fun sad(base: FloatArray, frame: FloatArray, w: Int, h: Int, x0: Int, y0: Int, size: Int, ox: Int, oy: Int): Float {
        var sum = 0f
        var n = 0
        for (y in y0 until minOf(y0 + size, h)) {
            val sy = (y + oy).coerceIn(0, h - 1)
            for (x in x0 until minOf(x0 + size, w)) {
                sum += abs(base[y * w + x] - frame[sy * w + (x + ox).coerceIn(0, w - 1)])
                n++
            }
        }
        return if (n == 0) 0f else sum / n
    }

    /** As [sad] on 8-bit planes, reading every [step]th pixel each way. */
    private fun sad(base: ByteArray, frame: ByteArray, w: Int, h: Int, x0: Int, y0: Int, size: Int, ox: Int, oy: Int, step: Int): Float {
        var sum = 0
        var n = 0
        var y = y0
        while (y < minOf(y0 + size, h)) {
            val sy = (y + oy).coerceIn(0, h - 1)
            var x = x0
            while (x < minOf(x0 + size, w)) {
                sum += abs((base[y * w + x].toInt() and 0xFF) - (frame[sy * w + (x + ox).coerceIn(0, w - 1)].toInt() and 0xFF))
                n++
                x += step
            }
            y += step
        }
        return if (n == 0) 0f else sum.toFloat() / n
    }

    private fun pack(x: Int, y: Int) = ((x + 1024) shl 16) or (y + 1024)
    private fun unpackX(p: Int) = (p shr 16) - 1024
    private fun unpackY(p: Int) = (p and 0xFFFF) - 1024

    const val TILE = 64
    private const val TILE_SHIFT = 6
    const val EV = 0.7f
    private const val GAMMA = 2.2f
    private const val FULL_STEP = 4
    private const val SIGMA_SCALE = 1.5f
    private const val MIN_SIGMA = 0.004f
    private const val SHOULDER = 0.8f
    private const val SHADOW_LIFT = 0.15f
    private const val LOCAL_RADIUS = 20
    private const val LOCAL_AMOUNT = 0.3f
}

/** Bilinear sample of a [w] × [h] float grid at normalised ([u], [v]). */
internal fun sampleGrid(g: FloatArray, w: Int, h: Int, u: Float, v: Float): Float {
    val gx = (u * w - 0.5f).coerceIn(0f, w - 1f)
    val gy = (v * h - 0.5f).coerceIn(0f, h - 1f)
    val x0 = gx.toInt(); val y0 = gy.toInt()
    val x1 = minOf(x0 + 1, w - 1); val y1 = minOf(y0 + 1, h - 1)
    val fx = gx - x0; val fy = gy - y0
    val top = g[y0 * w + x0] + (g[y0 * w + x1] - g[y0 * w + x0]) * fx
    val bottom = g[y1 * w + x0] + (g[y1 * w + x1] - g[y1 * w + x0]) * fx
    return top + (bottom - top) * fy
}

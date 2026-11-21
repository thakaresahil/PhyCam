package dev.phycam.feature.viewfinder

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLExt
import android.opengl.GLES31.*
import dev.phycam.core.look.Finishing
import dev.phycam.core.look.Fusion
import dev.phycam.core.look.PersonMask
import dev.phycam.core.look.YuvFrame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.stream.IntStream

/**
 * [Fusion.align] (tile search and weights), [Fusion.merge], [Fusion.toneMap] and [Finishing.apply] as OpenGL ES 3.1
 * compute passes, written step for step after the CPU code so the photo matches it; the small quarter-size steps
 * (whole-frame shift, σ, tone blur, masks) reuse the CPU functions. Throws when the GPU cannot run it, so the caller
 * can fall back to the CPU. [skin] is asked for only when finishing starts, so it can be found while the merge runs.
 */
internal object GpuFusion {
    fun finish(frames: List<YuvFrame>, base: Int, pyramids: List<Fusion.Pyramid>, sky: PersonMask?, rotation: Int, skin: () -> PersonMask?): Bitmap {
        val egl = Egl()
        try {
            return Passes(frames, base, pyramids).run(sky, rotation, skin)
        } finally {
            egl.close()
        }
    }

    private class Passes(val frames: List<YuvFrame>, val base: Int, val pyramids: List<Fusion.Pyramid>) {
        val n = frames.size
        val w = frames[base].width
        val h = frames[base].height
        val cw = frames[base].chromaWidth
        val ch = frames[base].chromaHeight
        val w4 = pyramids[base].w4
        val h4 = pyramids[base].h4
        val tilesX = (w + Fusion.TILE - 1) / Fusion.TILE
        val tilesY = (h + Fusion.TILE - 1) / Fusion.TILE

        fun run(sky: PersonMask?, rotation: Int, skin: () -> PersonMask?): Bitmap {
            val max = IntArray(1).also { glGetIntegerv(GL_MAX_TEXTURE_SIZE, it, 0) }[0]
            check(maxOf(w, h) <= max && n <= MAX_FRAMES) { "burst too large for the GPU" }

            // Burst frames in, as layers in frame order (the CPU sums frames in that order too).
            val luma = texture(GL_R8UI, w, h, n)
            val cb = texture(GL_R8UI, cw, ch, n)
            val cr = texture(GL_R8UI, cw, ch, n)
            val quarter = texture(GL_R32F, w4, h4, n)
            glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
            for (k in 0 until n) {
                upload(luma, k, w, h, GL_RED_INTEGER, GL_UNSIGNED_BYTE, ByteBuffer.wrap(frames[k].y))
                upload(cb, k, cw, ch, GL_RED_INTEGER, GL_UNSIGNED_BYTE, ByteBuffer.wrap(frames[k].u))
                upload(cr, k, cw, ch, GL_RED_INTEGER, GL_UNSIGNED_BYTE, ByteBuffer.wrap(frames[k].v))
                upload(quarter, k, w4, h4, GL_RED, GL_FLOAT, FloatBuffer.wrap(pyramids[k].quarter))
            }
            check("upload")

            // Align: whole-frame shift on the CPU (tiny), tiles on the GPU.
            val shifts = texture(GL_R32I, tilesX, tilesY, n)
            val global = IntArray(MAX_FRAMES * 2)
            IntStream.range(0, n).parallel().forEach { k ->
                if (k != base) Fusion.globalShift(pyramids[base], pyramids[k]).let { global[k * 2] = Fusion.shiftX(it); global[k * 2 + 1] = Fusion.shiftY(it) }
            }
            program(TILES).use {
                bind(0, quarter, true); bind(1, luma, true)
                glBindImageTexture(0, shifts, 0, true, 0, GL_WRITE_ONLY, GL_R32I)
                common(it)
                glUniform2iv(loc(it, "global"), MAX_FRAMES, global, 0)
                dispatchGroups(tilesX, tilesY, n, "tiles")
            }

            // Weights: every 16th aligned difference comes back for σ, then exp(−d² / σ²) per quarter pixel.
            val perFrame = (w4 * h4 + 15) / 16
            val samples = buffer(n * perFrame * 4)
            val weights = texture(GL_R32F, w4, h4, n)
            program(DIFF).use {
                bind(0, quarter, true); bind(2, shifts, true)
                glBindImageTexture(0, weights, 0, true, 0, GL_WRITE_ONLY, GL_R32F)
                glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, samples)
                common(it)
                glUniform1i(loc(it, "perFrame"), perFrame)
                glUniform1i(loc(it, "mode"), 0)
                dispatch(w4, h4, n, "diff")
                val all = read(samples, n * perFrame)
                val sigma = FloatArray(MAX_FRAMES) { k -> if (k < n && k != base) Fusion.sigma(all.copyOfRange(k * perFrame, (k + 1) * perFrame), w4 * h4) else 1f }
                glUniform1fv(loc(it, "sigma"), MAX_FRAMES, sigma, 0)
                glUniform1i(loc(it, "mode"), 1)
                dispatch(w4, h4, n, "weights")
            }

            // Merge into float planes A.
            val yA = texture(GL_R32F, w, h)
            val yB = texture(GL_R32F, w, h)
            val uA = texture(GL_R32F, cw, ch)
            val vA = texture(GL_R32F, cw, ch)
            val uB = texture(GL_R32F, cw, ch)
            val vB = texture(GL_R32F, cw, ch)
            program(MERGE_Y).use {
                bind(1, luma, true); bind(2, shifts, true); bind(3, weights, true)
                image(0, yA)
                common(it)
                dispatch(w, h, 1, "merge luma")
            }
            program(MERGE_UV).use {
                bind(2, shifts, true); bind(3, weights, true); bind(4, cb, true); bind(5, cr, true)
                image(0, uA); image(1, vA)
                common(it)
                dispatch(cw, ch, 1, "merge chroma")
            }
            glDeleteTextures(5, intArrayOf(luma, cb, cr, quarter, weights), 0)

            // Tone map: toned quarter-size luma back to the CPU for the wide blur, then applied into B.
            val small = buffer(w4 * h4 * 4)
            program(TONE_SMALL).use {
                bind(6, yA)
                glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, small)
                common(it)
                dispatch(w4, h4, 1, "tone small")
            }
            val blur = texture(GL_R32F, w4, h4)
            upload(blur, w4, h4, FloatBuffer.wrap(Fusion.toneBlur(read(small, w4 * h4), w4, h4)))
            program(TONE_APPLY).use {
                bind(6, yA); bind(7, blur); bind(8, uA); bind(9, vA)
                image(0, yB); image(1, uB); image(2, vB)
                common(it)
                dispatch(w, h, 1, "tone")
            }
            // Finishing's chroma box, B into A.
            program(CHROMA_BOX).use {
                bind(8, uB); bind(9, vB)
                image(1, uA); image(2, vA)
                common(it)
                dispatch(cw, ch, 1, "chroma")
            }

            // Finishing: masks, bilateral rows (B → A) and columns (A → B), sharpen rows (B → A), then the rest into RGBA.
            val gw = (w + 3) / 4
            val gh = (h + 3) / 4
            val skinMask = skin()
            val skinGrid = mask(skinMask?.let { Finishing.maskGrid(it, rotation, w, h) }, gw, gh)
            val skyGrid = mask(sky?.let { Finishing.maskGrid(it, rotation, w, h) }, gw, gh)
            program(BILATERAL).use {
                bind(10, skinGrid); common(it)
                glUniform1i(loc(it, "hasSkin"), if (skinMask != null) 1 else 0)
                bind(6, yB); image(0, yA)
                glUniform1i(loc(it, "column"), 0)
                dispatch(w, h, 1, "bilateral rows")
                bind(6, yA); image(0, yB)
                glUniform1i(loc(it, "column"), 1)
                dispatch(w, h, 1, "bilateral columns")
            }
            program(SHARP_ROW).use {
                bind(6, yB); image(0, yA); common(it)
                dispatch(w, h, 1, "sharpen rows")
            }
            val out = texture(GL_RGBA8, w, h)
            program(FINAL).use {
                bind(6, yB); bind(11, yA); bind(10, skinGrid); bind(12, skyGrid); bind(8, uA); bind(9, vA)
                glBindImageTexture(3, out, 0, false, 0, GL_WRITE_ONLY, GL_RGBA8)
                common(it)
                glUniform1i(loc(it, "hasSkin"), if (skinMask != null) 1 else 0)
                glUniform1i(loc(it, "hasSky"), if (sky != null) 1 else 0)
                dispatch(w, h, 1, "finish")
            }

            // RGBA bytes are ARGB_8888's memory order.
            val fbo = IntArray(1).also { glGenFramebuffers(1, it, 0) }[0]
            glBindFramebuffer(GL_FRAMEBUFFER, fbo)
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, out, 0)
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "output not readable" }
            val pixels = ByteBuffer.allocateDirect(w * h * 4)
            glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, pixels)
            check("read back")
            return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(pixels.rewind()) }
        }

        fun common(program: Int) {
            glUniform1i(loc(program, "base"), base)
            glUniform1i(loc(program, "frames"), n)
            glUniform2i(loc(program, "size"), w, h)
            glUniform2i(loc(program, "size4"), w4, h4)
            glUniform2i(loc(program, "csize"), cw, ch)
            glUniform2i(loc(program, "gsize"), (w + 3) / 4, (h + 3) / 4)
            glUniform2i(loc(program, "tiles"), tilesX, tilesY)
        }

        fun mask(grid: FloatArray?, gw: Int, gh: Int): Int =
            if (grid == null) texture(GL_R32F, 1, 1).also { upload(it, 1, 1, FloatBuffer.wrap(floatArrayOf(0f))) }
            else texture(GL_R32F, gw, gh).also { upload(it, gw, gh, FloatBuffer.wrap(grid)) }
    }

    private inline fun <T> Int.use(block: (Int) -> T): T {
        glUseProgram(this)
        try {
            return block(this)
        } finally {
            glDeleteProgram(this)
        }
    }

    private fun loc(program: Int, name: String) = glGetUniformLocation(program, name)

    private fun texture(format: Int, w: Int, h: Int, layers: Int = 0): Int {
        val target = if (layers > 0) GL_TEXTURE_2D_ARRAY else GL_TEXTURE_2D
        val id = IntArray(1).also { glGenTextures(1, it, 0) }[0]
        glBindTexture(target, id)
        if (layers > 0) glTexStorage3D(target, 1, format, w, h, layers) else glTexStorage2D(target, 1, format, w, h)
        // Float and integer textures cannot filter; without NEAREST they read as incomplete.
        glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_NEAREST)
        glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_NEAREST)
        return id
    }

    private fun upload(id: Int, layer: Int, w: Int, h: Int, format: Int, type: Int, data: java.nio.Buffer) {
        glBindTexture(GL_TEXTURE_2D_ARRAY, id)
        glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, layer, w, h, 1, format, type, data)
    }

    private fun upload(id: Int, w: Int, h: Int, data: FloatBuffer) {
        glBindTexture(GL_TEXTURE_2D, id)
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, w, h, GL_RED, GL_FLOAT, data)
    }

    private fun bind(unit: Int, id: Int, array: Boolean = false) {
        glActiveTexture(GL_TEXTURE0 + unit)
        glBindTexture(if (array) GL_TEXTURE_2D_ARRAY else GL_TEXTURE_2D, id)
    }

    private fun image(unit: Int, id: Int) = glBindImageTexture(unit, id, 0, false, 0, GL_WRITE_ONLY, GL_R32F)

    private fun buffer(bytes: Int): Int {
        val id = IntArray(1).also { glGenBuffers(1, it, 0) }[0]
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, id)
        glBufferData(GL_SHADER_STORAGE_BUFFER, bytes, null, GL_DYNAMIC_READ)
        return id
    }

    private fun read(id: Int, floats: Int): FloatArray {
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, id)
        val mapped = glMapBufferRange(GL_SHADER_STORAGE_BUFFER, 0, floats * 4, GL_MAP_READ_BIT) as ByteBuffer
        val out = FloatArray(floats).also { mapped.order(ByteOrder.nativeOrder()).asFloatBuffer().get(it) }
        glUnmapBuffer(GL_SHADER_STORAGE_BUFFER)
        check("map")
        return out
    }

    private fun dispatch(x: Int, y: Int, z: Int, step: String) = dispatchGroups((x + 15) / 16, (y + 15) / 16, z, step)

    private fun dispatchGroups(x: Int, y: Int, z: Int, step: String) {
        glDispatchCompute(x, y, z)
        glMemoryBarrier(GL_ALL_BARRIER_BITS)
        check(step)
    }

    private fun check(step: String) {
        val e = glGetError()
        check(e == GL_NO_ERROR) { "GL error 0x${e.toString(16)} at $step" }
    }

    private fun program(body: String): Int {
        val shader = glCreateShader(GL_COMPUTE_SHADER)
        glShaderSource(shader, PRELUDE + body)
        glCompileShader(shader)
        val ok = IntArray(1).also { glGetShaderiv(shader, GL_COMPILE_STATUS, it, 0) }[0]
        check(ok != 0) { "shader: " + glGetShaderInfoLog(shader) }
        val program = glCreateProgram()
        glAttachShader(program, shader)
        glLinkProgram(program)
        glDeleteShader(shader)
        val linked = IntArray(1).also { glGetProgramiv(program, GL_LINK_STATUS, it, 0) }[0]
        check(linked != 0) { "program: " + glGetProgramInfoLog(program) }
        return program
    }

    /** An offscreen OpenGL ES 3.1 context, current on this thread until [close]. */
    private class Egl : AutoCloseable {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val context: android.opengl.EGLContext
        val surface: android.opengl.EGLSurface

        init {
            val version = IntArray(2)
            check(EGL14.eglInitialize(display, version, 0, version, 1)) { "no EGL" }
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val count = IntArray(1)
            EGL14.eglChooseConfig(
                display, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0,
                configs, 0, 1, count, 0,
            )
            check(count[0] > 0) { "no ES 3 config" }
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            check(context != EGL14.EGL_NO_CONTEXT) { "no ES 3 context" }
            surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "context not current" }
            val major = IntArray(1).also { glGetIntegerv(GL_MAJOR_VERSION, it, 0) }[0]
            val minor = IntArray(1).also { glGetIntegerv(GL_MINOR_VERSION, it, 0) }[0]
            if (major * 10 + minor < 31) {
                close()
                error("OpenGL ES $major.$minor has no compute")
            }
        }

        // The display stays initialised: other EGL users in the app (the GPU models) share it.
        override fun close() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
        }
    }

    private const val MAX_FRAMES = 8

    private fun floats(a: FloatArray) = "float[${a.size}](${a.joinToString()})"

    private val PRELUDE = """
        #version 310 es
        precision highp float;
        precision highp int;
        const int TILE = ${Fusion.TILE};
        const int MAX_FRAMES = $MAX_FRAMES;
        uniform int base;
        uniform int frames;
        uniform ivec2 size;
        uniform ivec2 size4;
        uniform ivec2 csize;
        uniform ivec2 gsize;
        uniform ivec2 tiles;

        // sampleGrid, operation for operation.
        float grid(highp sampler2D g, ivec2 n, float u, float v) {
            float gx = clamp(u * float(n.x) - 0.5, 0.0, float(n.x - 1));
            float gy = clamp(v * float(n.y) - 0.5, 0.0, float(n.y - 1));
            int x0 = int(gx); int y0 = int(gy);
            int x1 = min(x0 + 1, n.x - 1); int y1 = min(y0 + 1, n.y - 1);
            float fx = gx - float(x0); float fy = gy - float(y0);
            float a = texelFetch(g, ivec2(x0, y0), 0).r; float b = texelFetch(g, ivec2(x1, y0), 0).r;
            float c = texelFetch(g, ivec2(x0, y1), 0).r; float d = texelFetch(g, ivec2(x1, y1), 0).r;
            float top = a + (b - a) * fx;
            float bottom = c + (d - c) * fx;
            return top + (bottom - top) * fy;
        }

        float grid(highp sampler2DArray g, int layer, ivec2 n, float u, float v) {
            float gx = clamp(u * float(n.x) - 0.5, 0.0, float(n.x - 1));
            float gy = clamp(v * float(n.y) - 0.5, 0.0, float(n.y - 1));
            int x0 = int(gx); int y0 = int(gy);
            int x1 = min(x0 + 1, n.x - 1); int y1 = min(y0 + 1, n.y - 1);
            float fx = gx - float(x0); float fy = gy - float(y0);
            float a = texelFetch(g, ivec3(x0, y0, layer), 0).r; float b = texelFetch(g, ivec3(x1, y0, layer), 0).r;
            float c = texelFetch(g, ivec3(x0, y1, layer), 0).r; float d = texelFetch(g, ivec3(x1, y1, layer), 0).r;
            float top = a + (b - a) * fx;
            float bottom = c + (d - c) * fx;
            return top + (bottom - top) * fy;
        }

        ivec2 shiftOf(int p) { return ivec2((p >> 16) - 1024, (p & 0xFFFF) - 1024); }

        // Kotlin's / truncates toward zero; GLSL ES leaves negative integer division undefined.
        int half2(int v) { return v >= 0 ? v / 2 : -((-v) / 2); }

        float curve(float x) {
            const float S = ${Fusion.SHOULDER};
            float c = x <= S ? x : S + (1.0 - S) * (1.0 - exp(-(x - S) / (1.0 - S)));
            float d = 1.0 - c;
            return c + ${Fusion.SHADOW_LIFT} * c * d * d * d;
        }

        float byteOf(float v) { return float(clamp(int(v * 255.0 + 0.5), 0, 255)); }

        float maskAt(highp sampler2D g, ivec2 p) {
            return grid(g, gsize, (float(p.x) + 0.5) / float(gsize.x * 4), (float(p.y) + 0.5) / float(gsize.y * 4));
        }
    """.trimIndent() + "\n"

    // One workgroup per tile and frame: the ±QR quarter-size search, then ±FR at full size around its best, as Fusion.search does.
    private val QS = 2 * Fusion.QUARTER_RADIUS + 1
    private val FS = 2 * Fusion.FULL_RADIUS + 1
    private val TILES = """
        layout(local_size_x = 64) in;
        layout(binding = 0) uniform highp sampler2DArray quarter;
        layout(binding = 1) uniform highp usampler2DArray luma;
        layout(r32i, binding = 0) writeonly uniform highp iimage2DArray shifts;
        uniform ivec2 global[MAX_FRAMES];
        const int QR = ${Fusion.QUARTER_RADIUS}; const int QS = $QS;
        const int FR = ${Fusion.FULL_RADIUS}; const int FS = $FS;
        const float MOVE_COST = ${Fusion.MOVE_COST};
        shared float qCost[QS * QS];
        shared float fCost[FS * FS];
        shared int pick;

        void main() {
            int f = int(gl_WorkGroupID.z);
            if (f == base) return;
            ivec2 tile = ivec2(gl_WorkGroupID.xy);
            int t = int(gl_LocalInvocationIndex);
            ivec2 q0 = tile * (TILE / 4);
            ivec2 c = global[f] * 4;
            if (t < QS * QS) {
                ivec2 o = c + ivec2(t % QS - QR, t / QS - QR);
                float sum = 0.0;
                int count = 0;
                for (int y = q0.y; y < min(q0.y + TILE / 4, size4.y); y++) {
                    int sy = clamp(y + o.y, 0, size4.y - 1);
                    for (int x = q0.x; x < min(q0.x + TILE / 4, size4.x); x++) {
                        sum += abs(texelFetch(quarter, ivec3(x, y, base), 0).r - texelFetch(quarter, ivec3(clamp(x + o.x, 0, size4.x - 1), sy, f), 0).r);
                        count++;
                    }
                }
                float d = count == 0 ? 0.0 : sum / float(count);
                qCost[t] = d * (1.0 + MOVE_COST * float(abs(o.x - c.x) + abs(o.y - c.y)));
            }
            barrier();
            if (t == 0) {
                float best = 3.4028235e38; int at = 0;
                for (int i = 0; i < QS * QS; i++) if (qCost[i] < best) { best = qCost[i]; at = i; }
                pick = at;
            }
            barrier();
            ivec2 cq = (c + ivec2(pick % QS - QR, pick / QS - QR)) * 4;
            if (t < FS * FS) {
                ivec2 o = cq + ivec2(t % FS - FR, t / FS - FR);
                ivec2 p0 = tile * TILE;
                int sum = 0;
                int count = 0;
                for (int y = p0.y; y < min(p0.y + TILE, size.y); y += ${Fusion.FULL_STEP}) {
                    int sy = clamp(y + o.y, 0, size.y - 1);
                    for (int x = p0.x; x < min(p0.x + TILE, size.x); x += ${Fusion.FULL_STEP}) {
                        sum += abs(int(texelFetch(luma, ivec3(x, y, base), 0).r) - int(texelFetch(luma, ivec3(clamp(x + o.x, 0, size.x - 1), sy, f), 0).r));
                        count++;
                    }
                }
                float d = count == 0 ? 0.0 : float(sum) / float(count);
                fCost[t] = d * (1.0 + MOVE_COST * float(abs(o.x - cq.x) + abs(o.y - cq.y)));
            }
            barrier();
            if (t == 0) {
                float best = 3.4028235e38; int at = 0;
                for (int i = 0; i < FS * FS; i++) if (fCost[i] < best) { best = fCost[i]; at = i; }
                ivec2 s = cq + ivec2(at % FS - FR, at / FS - FR);
                imageStore(shifts, ivec3(tile, f), ivec4(((s.x + 1024) << 16) | (s.y + 1024)));
            }
        }
    """.trimIndent()

    // Mode 0 writes every 16th difference for σ; mode 1 the weight exp(−d² / σ²).
    private val DIFF = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 0) uniform highp sampler2DArray quarter;
        layout(binding = 2) uniform highp isampler2DArray shifts;
        layout(r32f, binding = 0) writeonly uniform highp image2DArray weights;
        layout(std430, binding = 0) writeonly buffer Samples { float samples[]; };
        uniform int mode;
        uniform int perFrame;
        uniform float sigma[MAX_FRAMES];

        void main() {
            ivec2 q = ivec2(gl_GlobalInvocationID.xy);
            int f = int(gl_GlobalInvocationID.z);
            if (q.x >= size4.x || q.y >= size4.y || f == base) return;
            ivec2 s = shiftOf(texelFetch(shifts, ivec3(min(q.x * 4 / TILE, tiles.x - 1), min(q.y * 4 / TILE, tiles.y - 1), f), 0).r);
            float moved = grid(quarter, f, size4, (float(q.x) + 0.5 + float(s.x) / 4.0) / float(size4.x), (float(q.y) + 0.5 + float(s.y) / 4.0) / float(size4.y));
            float d = abs(texelFetch(quarter, ivec3(q, base), 0).r - moved) / 255.0;
            int i = q.y * size4.x + q.x;
            if (mode == 0) {
                if (i % 16 == 0) samples[f * perFrame + i / 16] = d;
            } else {
                imageStore(weights, ivec3(q, f), vec4(exp(-(d * d) / (sigma[f] * sigma[f]))));
            }
        }
    """.trimIndent()

    private val MERGE_Y = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 1) uniform highp usampler2DArray luma;
        layout(binding = 2) uniform highp isampler2DArray shifts;
        layout(binding = 3) uniform highp sampler2DArray weights;
        layout(r32f, binding = 0) writeonly uniform highp image2D outY;

        void main() {
            ivec2 p = ivec2(gl_GlobalInvocationID.xy);
            if (p.x >= size.x || p.y >= size.y) return;
            float sum = float(texelFetch(luma, ivec3(p, base), 0).r);
            float total = 1.0;
            ivec2 tile = p / TILE;
            for (int k = 0; k < frames; k++) {
                if (k == base) continue;
                float wt = grid(weights, k, size4, (float(p.x) + 0.5) / float(size4.x * 4), (float(p.y) + 0.5) / float(size4.y * 4));
                if (wt < 1e-3) continue;
                ivec2 src = clamp(p + shiftOf(texelFetch(shifts, ivec3(tile, k), 0).r), ivec2(0), size - 1);
                sum += float(texelFetch(luma, ivec3(src, k), 0).r) * wt;
                total += wt;
            }
            imageStore(outY, p, vec4(sum / total / 255.0));
        }
    """.trimIndent()

    private val MERGE_UV = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 2) uniform highp isampler2DArray shifts;
        layout(binding = 3) uniform highp sampler2DArray weights;
        layout(binding = 4) uniform highp usampler2DArray cb;
        layout(binding = 5) uniform highp usampler2DArray cr;
        layout(r32f, binding = 0) writeonly uniform highp image2D outU;
        layout(r32f, binding = 1) writeonly uniform highp image2D outV;

        void main() {
            ivec2 c = ivec2(gl_GlobalInvocationID.xy);
            if (c.x >= csize.x || c.y >= csize.y) return;
            ivec2 fp = min(c * 2, size - 1);
            ivec2 tile = fp / TILE;
            float su = float(texelFetch(cb, ivec3(c, base), 0).r);
            float sv = float(texelFetch(cr, ivec3(c, base), 0).r);
            float total = 1.0;
            for (int k = 0; k < frames; k++) {
                if (k == base) continue;
                float wt = grid(weights, k, size4, (float(fp.x) + 0.5) / float(size4.x * 4), (float(fp.y) + 0.5) / float(size4.y * 4));
                if (wt < 1e-3) continue;
                ivec2 s = shiftOf(texelFetch(shifts, ivec3(tile, k), 0).r);
                ivec2 src = clamp(c + ivec2(half2(s.x), half2(s.y)), ivec2(0), csize - 1);
                su += float(texelFetch(cb, ivec3(src, k), 0).r) * wt;
                sv += float(texelFetch(cr, ivec3(src, k), 0).r) * wt;
                total += wt;
            }
            imageStore(outU, c, vec4((su / total - 128.0) / 255.0));
            imageStore(outV, c, vec4((sv / total - 128.0) / 255.0));
        }
    """.trimIndent()

    private val TONE_SMALL = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 6) uniform highp sampler2D y;
        layout(std430, binding = 1) writeonly buffer Small { float small[]; };

        void main() {
            ivec2 q = ivec2(gl_GlobalInvocationID.xy);
            if (q.x >= size4.x || q.y >= size4.y) return;
            float s = 0.0;
            for (int k = 0; k < 16; k++) s += texelFetch(y, ivec2(min(q.x * 4 + k % 4, size.x - 1), min(q.y * 4 + k / 4, size.y - 1)), 0).r;
            small[q.y * size4.x + q.x] = curve(s / 16.0);
        }
    """.trimIndent()

    private val TONE_APPLY = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 6) uniform highp sampler2D y;
        layout(binding = 7) uniform highp sampler2D blur;
        layout(binding = 8) uniform highp sampler2D u;
        layout(binding = 9) uniform highp sampler2D v;
        layout(r32f, binding = 0) writeonly uniform highp image2D outY;
        layout(r32f, binding = 1) writeonly uniform highp image2D outU;
        layout(r32f, binding = 2) writeonly uniform highp image2D outV;

        void main() {
            ivec2 p = ivec2(gl_GlobalInvocationID.xy);
            if (p.x >= size.x || p.y >= size.y) return;
            float before = texelFetch(y, p, 0).r;
            float toned = curve(before);
            float local = grid(blur, size4, (float(p.x) + 0.5) / float(size.x), (float(p.y) + 0.5) / float(size.y));
            float o = clamp(toned + ${Fusion.LOCAL_AMOUNT} * (toned - local), 0.0, 1.0);
            imageStore(outY, p, vec4(o));
            if (p.x % 2 == 0 && p.y % 2 == 0) {
                float r = before > 1e-3 ? clamp(o / before, 0.5, 2.0) : 1.0;
                ivec2 c = p / 2;
                imageStore(outU, c, vec4(texelFetch(u, c, 0).r * r));
                imageStore(outV, c, vec4(texelFetch(v, c, 0).r * r));
            }
        }
    """.trimIndent()

    private val CHROMA_BOX = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 8) uniform highp sampler2D u;
        layout(binding = 9) uniform highp sampler2D v;
        layout(r32f, binding = 1) writeonly uniform highp image2D outU;
        layout(r32f, binding = 2) writeonly uniform highp image2D outV;

        void main() {
            ivec2 c = ivec2(gl_GlobalInvocationID.xy);
            if (c.x >= csize.x || c.y >= csize.y) return;
            float su = 0.0;
            float sv = 0.0;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                ivec2 s = clamp(c + ivec2(dx, dy), ivec2(0), csize - 1);
                su += texelFetch(u, s, 0).r;
                sv += texelFetch(v, s, 0).r;
            }
            imageStore(outU, c, vec4(su / 9.0));
            imageStore(outV, c, vec4(sv / 9.0));
        }
    """.trimIndent()

    private val BILATERAL = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 6) uniform highp sampler2D src;
        layout(binding = 10) uniform highp sampler2D skinGrid;
        layout(r32f, binding = 0) writeonly uniform highp image2D dst;
        uniform int column;
        uniform int hasSkin;
        const int R = ${Finishing.RADIUS};
        const float SPATIAL[${2 * Finishing.RADIUS + 1}] = ${floats(Finishing.SPATIAL)};

        // One LUT entry of Finishing, computed in place.
        float range(int d, float r) { float x = float(d) / ${Finishing.LUT_SCALE}; return exp(-(x * x) / (2.0 * r * r)); }

        void main() {
            ivec2 p = ivec2(gl_GlobalInvocationID.xy);
            if (p.x >= size.x || p.y >= size.y) return;
            float skin = hasSkin == 1 ? maskAt(skinGrid, p) : 0.0;
            int at = column == 1 ? p.y : p.x;
            int n = column == 1 ? size.y : size.x;
            float centre = texelFetch(src, p, 0).r;
            float sum = 0.0;
            float total = 0.0;
            for (int k = -R; k <= R; k++) {
                int j = clamp(at + k, 0, n - 1);
                float v = texelFetch(src, column == 1 ? ivec2(p.x, j) : ivec2(j, p.y), 0).r;
                int d = min(int(abs(v - centre) * ${Finishing.LUT_SCALE}), ${Finishing.LUT_SIZE - 1});
                float bg = range(d, ${Finishing.BACKGROUND_RANGE});
                float wt = SPATIAL[k + R] * (bg + (range(d, ${Finishing.SKIN_RANGE}) - bg) * skin);
                sum += v * wt;
                total += wt;
            }
            imageStore(dst, p, vec4(sum / total));
        }
    """.trimIndent()

    private val SHARP_ROW = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 6) uniform highp sampler2D src;
        layout(r32f, binding = 0) writeonly uniform highp image2D dst;
        const float K[5] = ${floats(Finishing.SHARP_KERNEL)};

        void main() {
            ivec2 p = ivec2(gl_GlobalInvocationID.xy);
            if (p.x >= size.x || p.y >= size.y) return;
            float s = 0.0;
            for (int k = -2; k <= 2; k++) s += texelFetch(src, ivec2(clamp(p.x + k, 0, size.x - 1), p.y), 0).r * K[k + 2];
            imageStore(dst, p, vec4(s));
        }
    """.trimIndent()

    private val FINAL = """
        layout(local_size_x = 16, local_size_y = 16) in;
        layout(binding = 6) uniform highp sampler2D y;
        layout(binding = 11) uniform highp sampler2D rows;
        layout(binding = 10) uniform highp sampler2D skinGrid;
        layout(binding = 12) uniform highp sampler2D skyGrid;
        layout(binding = 8) uniform highp sampler2D u;
        layout(binding = 9) uniform highp sampler2D v;
        layout(rgba8, binding = 3) writeonly uniform highp image2D outRgba;
        uniform int hasSkin;
        uniform int hasSky;
        const float K[5] = ${floats(Finishing.SHARP_KERNEL)};

        void main() {
            ivec2 p = ivec2(gl_GlobalInvocationID.xy);
            if (p.x >= size.x || p.y >= size.y) return;
            float skinW = hasSkin == 1 ? maskAt(skinGrid, p) : 0.0;
            float skyW = hasSky == 1 ? maskAt(skyGrid, p) : 0.0;
            float blur = 0.0;
            for (int k = -2; k <= 2; k++) blur += texelFetch(rows, ivec2(p.x, clamp(p.y + k, 0, size.y - 1)), 0).r * K[k + 2];
            float yv = texelFetch(y, p, 0).r;
            float l = yv + ${Finishing.SHARP_AMOUNT} * (1.0 - skinW) * (1.0 - skyW) * (yv - blur);
            l -= ${Finishing.SKY_PULL} * skyW * clamp((l - ${Finishing.SKY_FROM}) / (1.0 - ${Finishing.SKY_FROM}), 0.0, 1.0);
            l = clamp(l, 0.0, 1.0);
            ivec2 c = p / 2;
            float cb = texelFetch(u, c, 0).r;
            float cr = texelFetch(v, c, 0).r;
            imageStore(outRgba, p, vec4(byteOf(l + 1.402 * cr), byteOf(l - 0.344136 * cb - 0.714136 * cr), byteOf(l + 1.772 * cb), 255.0) / 255.0);
        }
    """.trimIndent()
}

package dev.phycam.feature.review

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import dev.phycam.core.look.LUT_AGSL
import dev.phycam.core.look.Lut
import dev.phycam.core.look.Relight
import dev.phycam.core.look.RelightMaps
import dev.phycam.core.look.SKIN_KEEP

/** The same maths as Relighter in core:look, per screen pixel; keep the two in step. */
private const val RELIGHT_SHADER = """
uniform shader photo;
uniform shader normals;
uniform shader mattes;
uniform shader lut;
uniform float size;
uniform float2 imageSize;
uniform float2 gridSize;
uniform float2 origin;
uniform float scale;
uniform float3 L;
uniform float on;
uniform float2 faceAK;
uniform float bodyMode;
uniform float bodyGain;
uniform float bg;
uniform float whiteBg;
uniform float stageEdge;
uniform float jawOn;
uniform float mono;
uniform float strength;
uniform float faceV;
uniform float3 iris0;
uniform float3 iris1;
uniform float skinKeep;

$LUT_AGSL

float luma(float3 c) { return dot(c, float3(0.299, 0.587, 0.114)); }
float knee(float y) { return y <= 0.9 ? y : 0.9 + 0.1 * (1.0 - exp(-(y - 0.9) / 0.1)); }

half4 main(float2 p) {
    float2 ip = (p - origin) / scale;
    if (ip.x < 0.0 || ip.y < 0.0 || ip.x > imageSize.x || ip.y > imageSize.y) return half4(0.0);
    float2 uv = ip / imageSize;
    float3 c = float3(photo.eval(ip).rgb);
    float2 gp = uv * gridSize;
    float3 nm = float3(normals.eval(gp).rgb);
    float3 mt = float3(mattes.eval(gp).rgb);
    float3 o = c;
    if (on > 0.5) {
        float2 nxy = nm.rg * 2.0 - 1.0;
        float3 n = float3(nxy, sqrt(max(0.0, 1.0 - dot(nxy, nxy))));
        float shade = clamp((dot(n, L) + 0.5) / 1.5, 0.0, 1.0);
        float faceM = faceAK.x + faceAK.y * shade;
        float bodyM = bodyMode < 0.5 ? bodyGain : (bodyMode < 1.5 ? faceM : 1.0 - 0.5 * clamp((uv.y - faceV) / (1.0 - faceV), 0.0, 1.0));
        float m = mix(bodyM, faceM, nm.b);
        if (jawOn > 0.5) m *= 1.0 - 0.15 * mt.b;
        float y = luma(c);
        float py = knee(y * m);
        float pc = min(m, 1.0);
        float by = whiteBg > 0.5 ? 1.0 : y * bg;
        float bc = whiteBg > 0.5 ? 0.0 : min(bg, 1.0);
        float a = stageEdge > 0.5 ? smoothstep(0.2, 0.6, mt.r) : mt.r;
        float3 r = (by + (c - y) * bc) * (1.0 - a) + (py + (c - y) * pc) * a;
        if (mono >= 0.0) {
            float l = clamp(luma(r), 0.0, 1.0);
            l = l + (l * l * (3.0 - 2.0 * l) - l) * mono;
            r = float3(l);
        }
        o = c + (r - c) * strength;
        for (int i = 0; i < 2; i++) {
            float3 iris = i == 0 ? iris0 : iris1;
            if (iris.z > 0.0) {
                float2 d = (uv - iris.xy) * imageSize - float2(L.x, -L.y) * 0.4 * iris.z;
                float rad = 0.18 * iris.z;
                float k = (1.0 - smoothstep(rad * 0.5, rad, length(d))) * 0.7 * strength;
                o += (1.0 - o) * k;
            }
        }
    }
    o = clamp(o, 0.0, 1.0);
    half3 g = applyLut(half3(o));
    return half4(mix(g, half3(o), half(mt.g * skinKeep)), 1.0);
}
"""

/** Live relight of [photo] with [lut] for dragging the light, Android 13+. Draw [shader] after [update]. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class RelightPreview(private val photo: Bitmap, private val maps: RelightMaps, lut: Lut) {
    val shader = RuntimeShader(RELIGHT_SHADER).apply {
        fun linear(bitmap: Bitmap) = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }
        fun grid(pixels: IntArray) = Bitmap.createBitmap(pixels, maps.width, maps.height, Bitmap.Config.ARGB_8888)
        setInputShader("photo", linear(photo))
        setInputShader("normals", linear(grid(maps.normals)))
        setInputShader("mattes", linear(grid(maps.mattes)))
        setInputShader("lut", linear(Bitmap.createBitmap(lut.toStrip(), lut.size * lut.size, lut.size, Bitmap.Config.ARGB_8888)))
        setFloatUniform("size", lut.size.toFloat())
        setFloatUniform("imageSize", photo.width.toFloat(), photo.height.toFloat())
        setFloatUniform("gridSize", maps.width.toFloat(), maps.height.toFloat())
        setFloatUniform("skinKeep", SKIN_KEEP)
        val face = maps.face
        setFloatUniform("faceV", face?.v ?: 0.3f)
        for (i in 0..1) {
            val iris = face?.irises?.getOrNull(i)
            setFloatUniform("iris$i", iris?.u ?: 0f, iris?.v ?: 0f, (iris?.radius ?: 0f) * photo.width)
        }
    }

    /** Sets the recipe, light and strength, and where the photo sits on screen (top-left [left], [top], [scale]). */
    fun update(recipe: Relight, light: FloatArray, strength: Float, left: Float, top: Float, scale: Float) = shader.run {
        setFloatUniform("origin", left, top)
        setFloatUniform("scale", scale)
        setFloatUniform("L", light[0], light[1], light[2])
        setFloatUniform("on", if (recipe == Relight.OFF) 0f else 1f)
        setFloatUniform("faceAK", recipe.faceA, recipe.faceK)
        setFloatUniform("bodyMode", recipe.body.ordinal.toFloat())
        setFloatUniform("bodyGain", recipe.bodyGain)
        setFloatUniform("bg", recipe.background)
        setFloatUniform("whiteBg", if (recipe.whiteBackground) 1f else 0f)
        setFloatUniform("stageEdge", if (recipe.stageEdge) 1f else 0f)
        setFloatUniform("jawOn", if (recipe.jaw) 1f else 0f)
        setFloatUniform("mono", recipe.mono ?: -1f)
        setFloatUniform("strength", strength)
    }

}

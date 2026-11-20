package dev.phycam.feature.viewfinder

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import dev.phycam.core.look.LUT_AGSL
import dev.phycam.core.look.Lut
import dev.phycam.core.look.PersonMask
import dev.phycam.core.look.SKIN_KEEP

/** Applies the look LUT, then keeps skin inside the person mask close to its original colour. */
private const val LUT_SHADER = """
uniform shader content;
uniform shader lut;
uniform float size;
uniform shader mask;
uniform float2 maskSize;
uniform float4 frame;
uniform float mirrored;
uniform float skinKeep;

$LUT_AGSL

half4 main(float2 p) {
    half4 c = content.eval(p);
    half3 graded = applyLut(c.rgb);

    float2 uv = (p - frame.xy) / frame.zw;
    if (mirrored > 0.5) uv.x = 1.0 - uv.x;
    float person = (uv.x >= 0.0 && uv.x <= 1.0 && uv.y >= 0.0 && uv.y <= 1.0) ? float(mask.eval(uv * maskSize).a) : 0.0;
    float keep = person * skinColour(float3(c.rgb)) * skinKeep;
    return half4(mix(graded, c.rgb, half(keep)), c.a);
}
"""

/**
 * A live-preview effect that shows [lut] on the camera view. [frame] is where the camera image sits in
 * the view (left, top, width, height); [mirrored] for the selfie preview. Android 13+ only.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun lookEffect(lut: Lut, person: PersonMask?, frame: RectF, mirrored: Boolean): RenderEffect {
    val strip = Bitmap.createBitmap(lut.toStrip(), lut.size * lut.size, lut.size, Bitmap.Config.ARGB_8888)
    val mask = person ?: PersonMask(1, 1, FloatArray(1))
    val maskBitmap = Bitmap.createBitmap(mask.toAlphaPixels(), mask.width, mask.height, Bitmap.Config.ARGB_8888)
    fun linear(bitmap: Bitmap) = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        filterMode = BitmapShader.FILTER_MODE_LINEAR
    }
    val shader = RuntimeShader(LUT_SHADER).apply {
        setInputShader("lut", linear(strip))
        setFloatUniform("size", lut.size.toFloat())
        setInputShader("mask", linear(maskBitmap))
        setFloatUniform("maskSize", mask.width.toFloat(), mask.height.toFloat())
        setFloatUniform("frame", frame.left, frame.top, frame.width(), frame.height())
        setFloatUniform("mirrored", if (mirrored) 1f else 0f)
        setFloatUniform("skinKeep", SKIN_KEEP)
    }
    return RenderEffect.createRuntimeShaderEffect(shader, "content")
}

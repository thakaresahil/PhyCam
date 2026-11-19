package dev.phycam.feature.viewfinder

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import dev.phycam.core.look.Lut

/** Reads the 3D LUT strip (blue squares, red across, green down) and blends the two nearest blue squares. */
private const val LUT_SHADER = """
uniform shader content;
uniform shader lut;
uniform float size;

half4 main(float2 p) {
    half4 c = content.eval(p);
    float3 v = clamp(float3(c.rgb), 0.0, 1.0) * (size - 1.0);
    float b0 = floor(v.b);
    float b1 = min(b0 + 1.0, size - 1.0);
    half3 lo = lut.eval(float2(b0 * size + v.r + 0.5, v.g + 0.5)).rgb;
    half3 hi = lut.eval(float2(b1 * size + v.r + 0.5, v.g + 0.5)).rgb;
    return half4(mix(lo, hi, half(v.b - b0)), c.a);
}
"""

/** A live-preview effect that shows [lut] on the camera view. Android 13+ only. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun lookEffect(lut: Lut): RenderEffect {
    val strip = Bitmap.createBitmap(lut.toStrip(), lut.size * lut.size, lut.size, Bitmap.Config.ARGB_8888)
    val shader = RuntimeShader(LUT_SHADER).apply {
        setInputShader("lut", BitmapShader(strip, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        })
        setFloatUniform("size", lut.size.toFloat())
    }
    return RenderEffect.createRuntimeShaderEffect(shader, "content")
}

package com.glassedit.app.processing.gpu

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * Zero-KB GPU live-preview shaders using AGSL (Android Graphics Shader Language, API 33+).
 * Runs directly on the GPU during slider drags with zero extra binary/library size.
 * Falls back gracefully to null on API 29–32 where CPU/ColorMatrix preview is used instead.
 */
object AgslLiveEffects {

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    private const val ADJUST_AND_VIGNETTE_AGSL = """
        uniform shader contents;
        uniform float2 resolution;
        uniform float exposureGain;
        uniform float contrastFactor;
        uniform float saturationFactor;
        uniform float temperatureShift;
        uniform float tintShift;
        uniform float vignetteStrength;

        half4 main(float2 fragCoord) {
            half4 src = contents.eval(fragCoord);
            float alpha = float(src.a);
            if (alpha <= 0.0001) {
                return half4(0.0);
            }
            // Unpremultiply before color grading so transparent PNG edges stay clean
            float3 col = (float3(src.rgb) / alpha) * exposureGain;

            // Temperature & tint balance
            col.r *= (1.0 + temperatureShift * 0.18 + tintShift * 0.10);
            col.g *= (1.0 - tintShift * 0.15);
            col.b *= (1.0 - temperatureShift * 0.18 + tintShift * 0.10);

            // Contrast around mid-gray
            col = (col - 0.5) * contrastFactor + 0.5;

            // Luma-preserving saturation
            float luma = dot(col, float3(0.299, 0.587, 0.114));
            col = mix(float3(luma), col, saturationFactor);

            // Smooth radial vignette
            if (vignetteStrength > 0.001 && resolution.x > 1.0 && resolution.y > 1.0) {
                float2 norm = (fragCoord / resolution) - 0.5;
                float distSq = dot(norm, norm) * 4.0;
                float vig = clamp(1.0 - distSq * vignetteStrength * 0.55, 0.0, 1.0);
                col *= vig;
            }

            col = clamp(col, 0.0, 1.0) * alpha;
            return half4(half3(col), src.a);
        }
    """

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun buildAdjustmentEffect(
        widthPx: Float,
        heightPx: Float,
        exposureStops: Float = 0f,
        contrast: Float = 0f,
        saturation: Float = 0f,
        temperature: Float = 0f,
        tint: Float = 0f,
        vignette: Float = 0f,
    ): RenderEffect {
        val safeExp = if (exposureStops.isFinite()) exposureStops.coerceIn(-4f, 4f) else 0f
        val safeContrast = if (contrast.isFinite()) contrast.coerceIn(-1f, 1.5f) else 0f
        val safeSat = if (saturation.isFinite()) saturation.coerceIn(-1f, 2f) else 0f
        val safeTemp = if (temperature.isFinite()) temperature.coerceIn(-1f, 1f) else 0f
        val safeTint = if (tint.isFinite()) tint.coerceIn(-1f, 1f) else 0f
        val safeVig = if (vignette.isFinite()) vignette.coerceIn(0f, 1f) else 0f
        val shader = RuntimeShader(ADJUST_AND_VIGNETTE_AGSL)
        shader.setFloatUniform("resolution", widthPx.coerceAtLeast(1f), heightPx.coerceAtLeast(1f))
        shader.setFloatUniform("exposureGain", Math.pow(2.0, safeExp.toDouble()).toFloat())
        shader.setFloatUniform("contrastFactor", (1f + safeContrast * 0.6f).coerceAtLeast(0.1f))
        shader.setFloatUniform("saturationFactor", (1f + safeSat).coerceAtLeast(0f))
        shader.setFloatUniform("temperatureShift", safeTemp)
        shader.setFloatUniform("tintShift", safeTint)
        shader.setFloatUniform("vignetteStrength", safeVig)
        return RenderEffect.createRuntimeShaderEffect(shader, "contents")
    }

    /**
     * Safe cross-API helper: returns a GPU RenderEffect on API 33+ or null on older devices.
     */
    fun createAdjustmentEffectOrNull(
        widthPx: Float,
        heightPx: Float,
        exposureStops: Float = 0f,
        contrast: Float = 0f,
        saturation: Float = 0f,
        temperature: Float = 0f,
        tint: Float = 0f,
        vignette: Float = 0f,
    ): RenderEffect? {
        if (!isSupported) return null
        return runCatching {
            buildAdjustmentEffect(
                widthPx = widthPx,
                heightPx = heightPx,
                exposureStops = exposureStops,
                contrast = contrast,
                saturation = saturation,
                temperature = temperature,
                tint = tint,
                vignette = vignette,
            )
        }.getOrNull()
    }
}

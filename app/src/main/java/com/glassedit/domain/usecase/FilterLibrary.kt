package com.glassedit.domain.usecase

import com.glassedit.domain.model.FilterPreset
import com.glassedit.util.ColorMatrixMath

/**
 * 19 classic offline filter presets built purely from 4x5 color matrices.
 * Chains multiply matrices and apply once via [combineChain].
 */
object FilterLibrary {

    val presets: List<FilterPreset> = listOf(
        FilterPreset("original", "Original", ColorMatrixMath.identity()),
        FilterPreset("cobalt", "Cobalt", ColorMatrixMath.chain(listOf(ColorMatrixMath.contrast(1.16f), ColorMatrixMath.saturation(0.92f), ColorMatrixMath.rgbScale(0.76f, 0.90f, 1.32f, -4f)))),
        FilterPreset("bw_classic", "B&W Classic", ColorMatrixMath.saturation(0f)),
        FilterPreset("bw_noir", "B&W Noir", ColorMatrixMath.chain(listOf(ColorMatrixMath.saturation(0f), ColorMatrixMath.contrast(1.45f)))),
        FilterPreset("bw_soft", "B&W Soft", ColorMatrixMath.chain(listOf(ColorMatrixMath.saturation(0f), ColorMatrixMath.contrast(0.88f), ColorMatrixMath.rgbScale(1.05f, 1.05f, 1.05f, 10f)))),
        FilterPreset("vintage_70s", "Vintage 70s", ColorMatrixMath.chain(listOf(ColorMatrixMath.saturation(0.75f), ColorMatrixMath.rgbScale(1.08f, 1.02f, 0.85f, 12f)))),
        FilterPreset("vintage_sepia", "Sepia", floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )),
        FilterPreset("cool_glacier", "Cool Glacier", ColorMatrixMath.rgbScale(0.92f, 0.99f, 1.12f, 0f)),
        FilterPreset("warm_amber", "Warm Amber", ColorMatrixMath.rgbScale(1.12f, 1.02f, 0.86f, 4f)),
        FilterPreset("faded_film", "Faded Film", ColorMatrixMath.chain(listOf(ColorMatrixMath.contrast(0.82f), ColorMatrixMath.saturation(0.8f), ColorMatrixMath.rgbScale(1.0f, 1.0f, 1.02f, 20f)))),
        FilterPreset("high_contrast", "High Contrast", ColorMatrixMath.contrast(1.38f)),
        FilterPreset("cinematic", "Cinematic", ColorMatrixMath.chain(listOf(ColorMatrixMath.contrast(1.18f), ColorMatrixMath.saturation(0.88f), ColorMatrixMath.rgbScale(1.06f, 1.0f, 0.94f, -6f)))),
        FilterPreset("teal_orange", "Teal & Orange", ColorMatrixMath.chain(listOf(ColorMatrixMath.rgbScale(1.09f, 0.98f, 0.92f, 0f), ColorMatrixMath.contrast(1.14f)))),
        FilterPreset("matte_paper", "Matte Paper", ColorMatrixMath.chain(listOf(ColorMatrixMath.contrast(0.86f), ColorMatrixMath.saturation(0.7f), ColorMatrixMath.rgbScale(1.02f, 1.0f, 0.96f, 18f)))),
        FilterPreset("vivid_pop", "Vivid Pop", ColorMatrixMath.chain(listOf(ColorMatrixMath.saturation(1.35f), ColorMatrixMath.contrast(1.12f)))),
        FilterPreset("golden_hour", "Golden Hour", ColorMatrixMath.chain(listOf(ColorMatrixMath.rgbScale(1.14f, 1.04f, 0.82f, 6f), ColorMatrixMath.saturation(1.1f)))),
        FilterPreset("arctic_blue", "Arctic Blue", ColorMatrixMath.chain(listOf(ColorMatrixMath.saturation(0.78f), ColorMatrixMath.rgbScale(0.88f, 0.98f, 1.16f, 4f)))),
        FilterPreset("emerald_shadow", "Emerald", ColorMatrixMath.rgbScale(0.92f, 1.10f, 0.96f, -4f)),
        FilterPreset("muted_pastel", "Muted Pastel", ColorMatrixMath.chain(listOf(ColorMatrixMath.saturation(0.62f), ColorMatrixMath.contrast(0.90f), ColorMatrixMath.rgbScale(1.03f, 1.03f, 1.03f, 14f)))),
    )

    fun combineChain(chain: List<FilterPreset>): FloatArray =
        ColorMatrixMath.chain(chain.map { it.matrix })
}

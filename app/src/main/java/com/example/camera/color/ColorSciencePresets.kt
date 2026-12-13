package com.example.camera.color

import com.example.camera.model.PhotographicStylePreset

data class ColorShaderUniforms(
    val logEnabled: Boolean,
    val lutEnabled: Boolean,
    val styleTone: Float,
    val styleWarmth: Float,
    val styleVibrance: Float,
    val styleContrast: Float,
    val skinProtect: Float,
    val filterIndex: Int,
    val denoiseStrength: Float = 0.0f
)

object ColorSciencePresets {
    fun buildUniforms(
        isLogEnabled: Boolean,
        hasActiveLut: Boolean,
        style: PhotographicStylePreset,
        styleColorX: Float,
        styleToneY: Float,
        stylePalette: Float,
        filterIndex: Int,
        denoiseStrength: Float = 0.0f
    ): ColorShaderUniforms {
        val paletteScale = (stylePalette.coerceIn(0f, 100f) / 100f) * 1.4f
        val toneNorm = (styleToneY / 100f).coerceIn(-1f, 1f) * paletteScale
        val colorNorm = (styleColorX / 100f).coerceIn(-1f, 1f) * paletteScale

        val isStarkBw = style == PhotographicStylePreset.STARK_BW
        val effectiveFilter = if (isStarkBw && filterIndex == 0) 2 else filterIndex

        return ColorShaderUniforms(
            logEnabled = isLogEnabled,
            lutEnabled = hasActiveLut,
            styleTone = toneNorm * 0.45f,
            styleWarmth = colorNorm * 0.32f,
            styleVibrance = if (isStarkBw) -0.95f else (colorNorm * 0.28f),
            styleContrast = (style.contrast + (-toneNorm * 0.14f)).coerceIn(-0.25f, 0.55f),
            skinProtect = style.skinProtect,
            filterIndex = effectiveFilter,
            denoiseStrength = denoiseStrength.coerceIn(0f, 1f)
        )
    }
}

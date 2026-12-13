package com.example.camera.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.camera.model.GlassIntensity

enum class GlassRenderMode { LIQUID_GLASS, BLUR_ONLY, SOLID_OFF }

fun GlassIntensity.toRenderMode(): GlassRenderMode = when (this) {
    GlassIntensity.FULL -> GlassRenderMode.LIQUID_GLASS
    GlassIntensity.SUBTLE -> GlassRenderMode.BLUR_ONLY
    GlassIntensity.OFF -> GlassRenderMode.SOLID_OFF
}

val LocalBackdropShader = compositionLocalOf<Shader?> { null }
val LocalScreenSizePx = compositionLocalOf { IntSize(1080, 2400) }

private const val LIQUID_GLASS_AGSL = """
    uniform shader uBackdrop;
    uniform float2 uScreenSize;
    uniform float4 uBounds;       // left, top, right, bottom (px)
    uniform float uRadius;        // corner radius (px)
    uniform float uRefraction;    // kekuatan pembengkokan cahaya (px), mis. 28.0
    uniform float uDispersion;    // pemisahan warna RGB (px), mis. 5.5
    uniform float uFrost;         // kehalusan blur internal (px), mis. 6.0
    uniform float4 uTintColor;    // warna tint kaca (RGBA)

    float sdRoundedBox(float2 p, float2 b, float r) {
        float2 q = abs(p) - b + r;
        return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
    }

    half4 sampleFrosted(float2 uv, float2 normal, float frostPx) {
        if (frostPx <= 0.5) {
            return uBackdrop.eval(clamp(uv, float2(0.0), uScreenSize - 1.0));
        }
        float2 t = float2(-normal.y, normal.x);
        half4 c0 = uBackdrop.eval(clamp(uv, float2(0.0), uScreenSize - 1.0));
        half4 c1 = uBackdrop.eval(clamp(uv + normal * frostPx * 0.6, float2(0.0), uScreenSize - 1.0));
        half4 c2 = uBackdrop.eval(clamp(uv - normal * frostPx * 0.6, float2(0.0), uScreenSize - 1.0));
        half4 c3 = uBackdrop.eval(clamp(uv + t * frostPx * 0.6, float2(0.0), uScreenSize - 1.0));
        half4 c4 = uBackdrop.eval(clamp(uv - t * frostPx * 0.6, float2(0.0), uScreenSize - 1.0));
        return (c0 * 2.0 + c1 + c2 + c3 + c4) / 6.0;
    }

    half4 main(float2 fragCoord) {
        float2 size = max(uBounds.zw - uBounds.xy, float2(1.0));
        float2 halfSize = size * 0.5;
        float r = min(uRadius, min(halfSize.x, halfSize.y));
        float2 p = fragCoord - halfSize;

        float d = sdRoundedBox(p, halfSize, r);
        float mask = smoothstep(1.0, -0.5, d);
        if (mask <= 0.001) return half4(0.0);

        // Hitung vektor normal kelengkungan kaca dari gradien SDF
        float eps = 1.5;
        float2 grad = float2(
            sdRoundedBox(p + float2(eps, 0.0), halfSize, r) - sdRoundedBox(p - float2(eps, 0.0), halfSize, r),
            sdRoundedBox(p + float2(0.0, eps), halfSize, r) - sdRoundedBox(p - float2(0.0, eps), halfSize, r)
        );
        float2 n = normalize(grad + float2(1e-5));

        // Kurva bezel optik (pembengkokan terkuat di tepi lensa)
        float distFromEdge = max(-d, 0.0);
        float bevelWidth = clamp(min(halfSize.x, halfSize.y) * 0.45, 14.0, 38.0);
        float edgeFactor = pow(clamp(1.0 - distFromEdge / bevelWidth, 0.0, 1.0), 2.1);

        // 1. PEMBENGKOKAN CAHAYA (Snell Refraction + Lensa Tengah Halus)
        float2 screenPos = uBounds.xy + fragCoord;
        float2 bendOffset = -n * (edgeFactor * uRefraction)
                            - (p / halfSize) * (uRefraction * 0.14);

        // 2. PEMANCARAN WARNA (Chromatic Dispersion R-G-B di tepi lengkungan)
        float2 dispVec = n * (edgeFactor * uDispersion);
        half3 colR = sampleFrosted(screenPos + bendOffset + dispVec, n, uFrost).rgb;
        half3 colG = sampleFrosted(screenPos + bendOffset,           n, uFrost).rgb;
        half3 colB = sampleFrosted(screenPos + bendOffset - dispVec, n, uFrost).rgb;
        half3 glassRgb = half3(colR.r, colG.g, colB.b);

        // Campurkan tint kaca yang dapat diatur pengguna (Clear 0% <-> Tinted 100%)
        glassRgb = mix(glassRgb, half3(uTintColor.rgb), half(uTintColor.a));

        // 3. ADANYA CAHAYA (Fresnel Specular Rim, Caustics & Iridescence)
        float2 lightDir = normalize(float2(-0.62, -0.78));
        float rimDot = dot(n, lightDir);
        float fresnel = pow(clamp(1.0 - distFromEdge / 5.5, 0.0, 1.0), 1.8);

        // Kilau cahaya utama (kiri atas) & pantulan dalam (kanan bawah)
        float specTopLeft = pow(max(rimDot, 0.0), 2.8) * fresnel * 0.90;
        float specBottomRight = pow(max(-rimDot, 0.0), 3.5) * fresnel * 0.35;

        // Pendar kaustik & pelangi optik tipis di garis tepi
        float caustic = pow(max(-rimDot, 0.0), 2.2) * edgeFactor * 0.24;
        half3 iridescence = half3(
            0.55 + 0.45 * sin(rimDot * 5.2),
            0.55 + 0.45 * sin(rimDot * 5.2 + 2.09),
            0.55 + 0.45 * sin(rimDot * 5.2 + 4.18)
        ) * fresnel * 0.22;

        glassRgb += half3(specTopLeft + specBottomRight + caustic) + iridescence;

        return half4(clamp(glassRgb, 0.0, 1.0), half(mask));
    }
"""

/**
 * Scales the downscaled OpenGL ES 3.0 camera frame bitmap 1:1 into root screen coordinates
 * (`screenWidthPx`, `screenHeightPx`) matching `previewBoundsInRoot` so every HUD element samples
 * the exact pixels beneath it.
 */
fun createPreviewBackdropShader(
    bitmap: Bitmap,
    previewBoundsInRoot: Rect,
    screenSizePx: IntSize
): Shader {
    val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    val bw = bitmap.width.coerceAtLeast(1).toFloat()
    val bh = bitmap.height.coerceAtLeast(1).toFloat()
    val matrix = Matrix()
    if (!previewBoundsInRoot.isEmpty && previewBoundsInRoot.width > 1f && previewBoundsInRoot.height > 1f) {
        matrix.setScale(
            previewBoundsInRoot.width / bw,
            -previewBoundsInRoot.height / bh
        )
        matrix.postTranslate(previewBoundsInRoot.left, previewBoundsInRoot.bottom)
    } else {
        val sw = screenSizePx.width.coerceAtLeast(1).toFloat()
        val sh = screenSizePx.height.coerceAtLeast(1).toFloat()
        matrix.setScale(sw / bw, -sh / bh)
        matrix.postTranslate(0f, sh)
    }
    shader.setLocalMatrix(matrix)
    return shader
}

/**
 * Creates a rich full-screen chromatic gradient backdrop shader for the Glass customizer live
 * preview when no live camera frame has arrived yet.
 */
fun createStudioPreviewBackdropShader(widthPx: Float, heightPx: Float): Shader {
    val w = widthPx.coerceAtLeast(1f)
    val h = heightPx.coerceAtLeast(1f)
    return LinearGradient(
        0f, 0f, w, h,
        intArrayOf(
            Color(0xFF1A3A5C).toArgb(),
            Color(0xFF4B2840).toArgb(),
            Color(0xFFD98B38).toArgb(),
            Color(0xFF173129).toArgb()
        ),
        floatArrayOf(0f, 0.35f, 0.68f, 1f),
        Shader.TileMode.CLAMP
    )
}

fun resolveLiquidGlassTintColor(
    tintFraction: Float,
    isSelected: Boolean = false,
    accent: Color = Color(0xFFFACC15),
    isCardSurface: Boolean = false
): Color {
    val f = tintFraction.coerceIn(0f, 1f)
    val alpha = if (isCardSurface) {
        (0.14f + f * 0.64f).coerceIn(0.10f, 0.84f)
    } else {
        (0.06f + f * 0.54f).coerceIn(0.04f, 0.72f)
    }
    return if (isSelected) {
        Color(
            red = accent.red * 0.30f + 0.08f,
            green = accent.green * 0.30f + 0.08f,
            blue = accent.blue * 0.30f + 0.10f,
            alpha = (alpha + 0.16f).coerceIn(0.18f, 0.82f)
        )
    } else {
        Color(0x16 / 255f, 0x16 / 255f, 0x1C / 255f, alpha)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun compileAgslGlassShaderOrNull(): RuntimeShader? =
    runCatching { RuntimeShader(LIQUID_GLASS_AGSL) }.getOrNull()

fun Modifier.liquidGlass(
    backdropShader: Shader?,
    screenWidthPx: Float,
    screenHeightPx: Float,
    cornerRadius: Dp = 24.dp,
    refractionStrength: Float = 28f,
    chromaticDispersion: Float = 5.5f,
    frostRadius: Float = 6f,
    tintColor: Color = Color(0x2618181C),
    mode: GlassRenderMode = GlassRenderMode.LIQUID_GLASS
): Modifier = composed {
    val shape = RoundedCornerShape(cornerRadius)
    val density = LocalDensity.current
    val radiusPx = with(density) { cornerRadius.toPx() }

    val runtimeShader = if (
        mode != GlassRenderMode.SOLID_OFF &&
        backdropShader != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    ) {
        remember { compileAgslGlassShaderOrNull() }
    } else {
        null
    }

    // Aturan Anti-Bleed & fallback API < 33 / preview tanpa backdrop:
    // Saat SOLID_OFF wajib pakai latar gelap solid Color(0xEB141418) agar tidak tembus pandang.
    if (mode == GlassRenderMode.SOLID_OFF || backdropShader == null || runtimeShader == null) {
        val fallbackBg = if (mode == GlassRenderMode.SOLID_OFF) {
            Color(0xEB141418)
        } else {
            val blendedAlpha = (tintColor.alpha.coerceAtLeast(0.28f)).coerceAtMost(0.84f)
            Color(tintColor.red, tintColor.green, tintColor.blue, blendedAlpha)
        }
        return@composed this
            .clip(shape)
            .then(
                if (mode != GlassRenderMode.SOLID_OFF && backdropShader != null) {
                    Modifier.drawBehind {
                        drawRect(brush = ShaderBrush(backdropShader), alpha = 0.24f)
                        drawRect(color = fallbackBg)
                        if (mode == GlassRenderMode.LIQUID_GLASS) {
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color(0x45FF6B6B),
                                        Color(0x385AC8FA),
                                        Color(0x22FFFFFF)
                                    ),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height)
                                ),
                                cornerRadius = CornerRadius(radiusPx, radiusPx),
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                        }
                    }
                } else {
                    Modifier.background(fallbackBg)
                }
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.08f)),
                    start = Offset.Zero,
                    end = Offset(140f, 140f)
                ),
                shape = shape
            )
    }

    val boundsInRoot = remember { floatArrayOf(0f, 0f, 100f, 100f) }

    this
        .clip(shape)
        .onGloballyPositioned { coords ->
            val pos = coords.positionInRoot()
            boundsInRoot[0] = pos.x
            boundsInRoot[1] = pos.y
            boundsInRoot[2] = pos.x + coords.size.width.toFloat()
            boundsInRoot[3] = pos.y + coords.size.height.toFloat()
        }
        .drawBehind {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            runtimeShader.setInputShader("uBackdrop", backdropShader)
            runtimeShader.setFloatUniform(
                "uScreenSize",
                screenWidthPx.coerceAtLeast(1f),
                screenHeightPx.coerceAtLeast(1f)
            )
            runtimeShader.setFloatUniform(
                "uBounds",
                boundsInRoot[0],
                boundsInRoot[1],
                boundsInRoot[0] + w,
                boundsInRoot[1] + h
            )
            runtimeShader.setFloatUniform("uRadius", radiusPx)
            runtimeShader.setFloatUniform(
                "uRefraction",
                if (mode == GlassRenderMode.LIQUID_GLASS) refractionStrength else 0f
            )
            runtimeShader.setFloatUniform(
                "uDispersion",
                if (mode == GlassRenderMode.LIQUID_GLASS) chromaticDispersion else 0f
            )
            runtimeShader.setFloatUniform(
                "uFrost",
                if (mode == GlassRenderMode.BLUR_ONLY) frostRadius * 2.2f else frostRadius
            )
            runtimeShader.setFloatUniform(
                "uTintColor",
                tintColor.red, tintColor.green, tintColor.blue, tintColor.alpha
            )
            drawRect(brush = ShaderBrush(runtimeShader))
        }
}

/**
 * Convenience overload bound to active Liquid Glass CompositionLocals
 * (`LocalBackdropShader`, `LocalScreenSizePx`, `LocalGlassIntensity`, `LocalGlassTintFraction`).
 */
@Composable
fun Modifier.adaptiveLiquidGlass(
    cornerRadius: Dp = 24.dp,
    isSelected: Boolean = false,
    isCardSurface: Boolean = false,
    refractionStrength: Float = if (isCardSurface) 22f else 28f,
    chromaticDispersion: Float = if (isCardSurface) 4.2f else 5.5f
): Modifier {
    val intensity = LocalGlassIntensity.current
    val tintFrac = LocalGlassTintFraction.current.coerceIn(0f, 1f)
    val accent = LocalGlassAccent.current
    val backdrop = LocalBackdropShader.current
    val screenSize = LocalScreenSizePx.current

    val frost = (2.4f + tintFrac * 6.6f).coerceIn(1.5f, 10f)
    val tintColor = resolveLiquidGlassTintColor(
        tintFraction = tintFrac,
        isSelected = isSelected,
        accent = accent,
        isCardSurface = isCardSurface
    )

    return this.liquidGlass(
        backdropShader = backdrop,
        screenWidthPx = screenSize.width.toFloat(),
        screenHeightPx = screenSize.height.toFloat(),
        cornerRadius = cornerRadius,
        refractionStrength = refractionStrength,
        chromaticDispersion = chromaticDispersion,
        frostRadius = frost,
        tintColor = tintColor,
        mode = intensity.toRenderMode()
    )
}

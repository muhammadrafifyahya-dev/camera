package com.camera.pro.ui.theme

import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class GlassRenderMode { LIQUID_GLASS, BLUR_ONLY, SOLID_OFF }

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

    // Aturan Anti-Bleed: saat mode SOLID_OFF, wajib pakai latar gelap solid agar tidak tembus pandang
    if (mode == GlassRenderMode.SOLID_OFF || backdropShader == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        val fallbackBg = if (mode == GlassRenderMode.SOLID_OFF) Color(0xEB141418) else Color(0x8818181E)
        return@composed this
            .clip(shape)
            .background(fallbackBg)
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.08f)),
                    start = Offset.Zero,
                    end = Offset(120f, 120f)
                ),
                shape = shape
            )
    }

    val runtimeShader = remember { RuntimeShader(LIQUID_GLASS_AGSL) }
    var boundsInRoot = remember { floatArrayOf(0f, 0f, 100f, 100f) }

    this
        .clip(shape)
        .onGloballyPositioned { coords ->
            val pos = coords.positionInRoot()
            boundsInRoot[0] = pos.x
            boundsInRoot[1] = pos.y
            boundsInRoot[2] = pos.x + coords.size.width
            boundsInRoot[3] = pos.y + coords.size.height
        }
        .drawBehind {
            runtimeShader.setInputShader("uBackdrop", backdropShader)
            runtimeShader.setFloatUniform("uScreenSize", screenWidthPx.coerceAtLeast(1f), screenHeightPx.coerceAtLeast(1f))
            runtimeShader.setFloatUniform(
                "uBounds",
                boundsInRoot[0], boundsInRoot[1], boundsInRoot[2], boundsInRoot[3]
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
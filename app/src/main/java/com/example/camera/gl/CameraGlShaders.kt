package com.example.camera.gl

import android.opengl.GLES30
import android.util.Log

object CameraGlShaders {

    private const val TAG = "CameraGlShaders"

    const val VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec4 aTexCoord;
uniform mat4 uMvpMatrix;
uniform mat4 uTexMatrix;
out vec2 vTexCoord;
void main() {
    gl_Position = uMvpMatrix * aPosition;
    vTexCoord = (uTexMatrix * aTexCoord).xy;
}
"""

    const val FRAGMENT_SHADER = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;

in vec2 vTexCoord;
out vec4 fragColor;

uniform samplerExternalOES uCameraTex;
uniform mediump sampler3D uLutTex;
uniform sampler2D uDepthTex;

uniform vec2 uTexelSize;
uniform int uLogEnabled;
uniform int uLutEnabled;
uniform float uStyleTone;
uniform float uStyleWarmth;
uniform float uStyleVibrance;
uniform float uStyleContrast;
uniform float uSkinProtect;
uniform int uFilterIndex;
uniform float uDenoiseStrength;

uniform int uDepthEnabled;
uniform float uApertureStrength;
uniform float uEdgeSoftness;
uniform int uBlurStyle;
uniform vec2 uFocusPoint;

uniform int uShowOverlays;
uniform int uPeakingMode; // 0=Off, 1=Green, 2=Red
uniform int uZebraEnabled;
uniform float uZebraThreshold;
uniform float uTimeSec;

float getLuma(vec3 c) {
    return dot(c, vec3(0.2126, 0.7152, 0.0722));
}

// Fast 5-tap edge-preserving bilateral luma & chroma denoise for 60 FPS video/preview
vec3 applyBilateralChromaDenoise(vec2 uv, vec3 center) {
    if (uDenoiseStrength <= 0.01) return center;
    float cLuma = getLuma(center);
    vec2 stepUv = uTexelSize * 1.5;

    vec3 s0 = texture(uCameraTex, clamp(uv + vec2( stepUv.x, 0.0), vec2(0.002), vec2(0.998))).rgb;
    vec3 s1 = texture(uCameraTex, clamp(uv + vec2(-stepUv.x, 0.0), vec2(0.002), vec2(0.998))).rgb;
    vec3 s2 = texture(uCameraTex, clamp(uv + vec2(0.0,  stepUv.y), vec2(0.002), vec2(0.998))).rgb;
    vec3 s3 = texture(uCameraTex, clamp(uv + vec2(0.0, -stepUv.y), vec2(0.002), vec2(0.998))).rgb;

    float sigma = 0.06 + uDenoiseStrength * 0.08;
    float w0 = exp(-abs(getLuma(s0) - cLuma) / sigma);
    float w1 = exp(-abs(getLuma(s1) - cLuma) / sigma);
    float w2 = exp(-abs(getLuma(s2) - cLuma) / sigma);
    float w3 = exp(-abs(getLuma(s3) - cLuma) / sigma);

    float wSum = 1.0 + w0 + w1 + w2 + w3;
    vec3 filtered = (center + s0 * w0 + s1 * w1 + s2 * w2 + s3 * w3) / wSum;
    return mix(center, filtered, clamp(uDenoiseStrength, 0.0, 0.85));
}

// Apple-Log-style flat logarithmic transfer curve
vec3 applyAppleLog(vec3 lin) {
    vec3 x = max(lin, vec3(0.0));
    const float R0 = -0.05641088;
    const float Rt = 0.01;
    const float c = 47.287112;
    const float beta = 0.00964052;
    const float gamma = 0.08550479;
    const float delta = 0.69336945;
    vec3 low = c * (x - R0) * (x - R0);
    vec3 high = gamma * log2(x + beta) + delta;
    vec3 mask = step(vec3(Rt), x);
    return clamp(mix(low, high, mask), 0.0, 1.0);
}

// Skin tone detector (protects warm orange/peach hues during Photographic Style edits)
float skinMask(vec3 c) {
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float sat = (maxC - minC) / max(maxC, 0.001);
    float warmth = clamp((c.r - c.b) * 2.2, 0.0, 1.0);
    float greenBalance = 1.0 - clamp(abs((c.r - c.g) - 0.14) * 3.5, 0.0, 1.0);
    return clamp(warmth * greenBalance * smoothstep(0.08, 0.55, sat), 0.0, 1.0);
}

vec3 applyPhotographicStyle(vec3 c) {
    float sm = skinMask(c) * uSkinProtect;
    float luma = getLuma(c);

    vec3 contrasted = mix(c, smoothstep(0.0, 1.0, c), clamp(uStyleContrast, 0.0, 0.55));
    contrasted = clamp(contrasted + vec3(uStyleTone * 0.14 * (1.0 - luma)), 0.0, 1.0);

    float w = uStyleWarmth * (1.0 - sm * 0.65);
    contrasted.r = clamp(contrasted.r + w * 0.12, 0.0, 1.0);
    contrasted.b = clamp(contrasted.b - w * 0.12, 0.0, 1.0);

    float satBoost = 1.0 + uStyleVibrance * (1.0 - sm * 0.75);
    float newLuma = getLuma(contrasted);
    return clamp(mix(vec3(newLuma), contrasted, satBoost), 0.0, 1.0);
}

vec3 applyCreativeFilter(vec3 c, int idx) {
    if (idx == 0) return c;
    float luma = getLuma(c);
    if (idx == 1) { // Mono
        return vec3(luma);
    } else if (idx == 2) { // Noir
        float n = smoothstep(0.06, 0.94, luma);
        return vec3(pow(n, 1.15));
    } else if (idx == 3) { // Vivid Warm
        vec3 vw = mix(vec3(luma), c, 1.25);
        return clamp(vw * vec3(1.06, 1.01, 0.93), 0.0, 1.0);
    } else if (idx == 4) { // Kodak 2383
        vec3 k = smoothstep(vec3(0.02), vec3(0.98), c);
        return clamp(vec3(k.r * 1.04, k.g * 0.99, k.b * 0.94 + 0.015), 0.0, 1.0);
    } else if (idx == 5) { // Teal & Orange
        float warm = clamp((c.r - c.b) * 1.6, 0.0, 1.0);
        vec3 shadows = vec3(c.r * 0.86, c.g * 1.02, c.b * 1.08);
        vec3 highs = vec3(c.r * 1.08, c.g * 1.00, c.b * 0.88);
        return clamp(mix(shadows, highs, warm), 0.0, 1.0);
    } else if (idx == 6) { // Silver
        float s = mix(luma, pow(luma, 0.92), 0.5);
        return clamp(vec3(s * 0.97, s * 0.99, s * 1.03), 0.0, 1.0);
    } else { // Fade
        return clamp(mix(vec3(0.08, 0.08, 0.10), c, 0.86), 0.0, 1.0);
    }
}

vec3 sampleBokeh(vec2 uv, vec3 centerColor) {
    float depth = texture(uDepthTex, uv).r;
    float focusDepth = texture(uDepthTex, clamp(uFocusPoint, vec2(0.02), vec2(0.98))).r;
    float edgePad = mix(0.04, 0.24, clamp(uEdgeSoftness, 0.0, 1.0));
    float coc = smoothstep(edgePad * 0.35, edgePad + 0.45, abs(depth - focusDepth));
    float radiusPx = coc * uApertureStrength * 14.0;
    if (radiusPx < 0.6) return centerColor;

    vec3 accum = centerColor;
    float weightSum = 1.0;
    const int TAPS = 12;
    for (int i = 0; i < TAPS; i++) {
        float angle = float(i) * (6.2831853 / float(TAPS));
        vec2 dir = vec2(cos(angle), sin(angle));
        if (uBlurStyle == 1) { // Swirly
            vec2 radial = uv - uFocusPoint;
            float swirl = length(radial) * 1.6;
            float sa = angle + swirl;
            dir = vec2(cos(sa), sin(sa));
        } else if (uBlurStyle == 2) { // Anamorphic
            dir *= vec2(0.55, 1.65);
        } else if (uBlurStyle == 3) { // Polygon (6-blade)
            float sector = mod(angle, 1.0471975) - 0.5235987;
            dir *= (0.8660254 / max(cos(sector), 0.5));
        } else if (uBlurStyle == 4) { // Cat's Eye
            vec2 fromCenter = uv - vec2(0.5);
            dir.x *= (1.0 - clamp(length(fromCenter) * 0.75, 0.0, 0.55));
        }
        vec2 offset = dir * radiusPx * uTexelSize;
        vec3 s = texture(uCameraTex, clamp(uv + offset, vec2(0.002), vec2(0.998))).rgb;
        float w = 1.0 + smoothstep(0.75, 1.0, getLuma(s)) * 0.8;
        accum += s * w;
        weightSum += w;
    }
    return accum / weightSum;
}

void main() {
    vec3 color = texture(uCameraTex, vTexCoord).rgb;

    // Lightweight bilateral luma + chroma denoise (e.g. 60 FPS video & low-light)
    color = applyBilateralChromaDenoise(vTexCoord, color);

    if (uDepthEnabled == 1) {
        color = sampleBokeh(vTexCoord, color);
    }

    if (uLogEnabled == 1) {
        color = applyAppleLog(color);
    }

    if (uLutEnabled == 1) {
        vec3 lutCoord = clamp(color, 0.0, 1.0);
        color = texture(uLutTex, lutCoord).rgb;
    }

    color = applyPhotographicStyle(color);
    color = applyCreativeFilter(color, uFilterIndex);

    if (uShowOverlays == 1) {
        if (uPeakingMode > 0) {
            float lC = getLuma(texture(uCameraTex, vTexCoord).rgb);
            float lR = getLuma(texture(uCameraTex, vTexCoord + vec2(uTexelSize.x, 0.0)).rgb);
            float lD = getLuma(texture(uCameraTex, vTexCoord + vec2(0.0, uTexelSize.y)).rgb);
            float edge = abs(lC - lR) + abs(lC - lD);
            if (edge > 0.14) {
                vec3 peakColor = (uPeakingMode == 1) ? vec3(0.20, 0.90, 0.38) : vec3(1.0, 0.23, 0.19);
                color = mix(color, peakColor, 0.85);
            }
        }
        if (uZebraEnabled == 1) {
            float luma = getLuma(color);
            if (luma >= uZebraThreshold) {
                float diag = fract((gl_FragCoord.x + gl_FragCoord.y + uTimeSec * 40.0) * 0.08);
                if (diag < 0.45) {
                    color = mix(color, vec3(0.98, 0.80, 0.08), 0.72);
                }
            }
        }
    }

    fragColor = vec4(color, 1.0);
}
"""

    const val VERTEX_SHADER_ES2 = """
attribute vec4 aPosition;
attribute vec4 aTexCoord;
uniform mat4 uMvpMatrix;
uniform mat4 uTexMatrix;
varying vec2 vTexCoord;
void main() {
    gl_Position = uMvpMatrix * aPosition;
    vTexCoord = (uTexMatrix * aTexCoord).xy;
}
"""

    const val FRAGMENT_SHADER_ES2 = """
#extension GL_OES_EGL_image_external : require
precision mediump float;
varying vec2 vTexCoord;
uniform samplerExternalOES uCameraTex;
uniform int uLogEnabled;
uniform float uStyleWarmth;
uniform float uStyleVibrance;
uniform int uFilterIndex;

void main() {
    vec3 color = texture2D(uCameraTex, vTexCoord).rgb;
    if (uLogEnabled == 1) {
        color = log2(max(color, vec3(0.001)) + 0.01) * 0.14 + 0.72;
        color = clamp(color, 0.0, 1.0);
    }
    color.r = clamp(color.r + uStyleWarmth * 0.08, 0.0, 1.0);
    color.b = clamp(color.b - uStyleWarmth * 0.08, 0.0, 1.0);
    float luma = dot(color, vec3(0.2126, 0.7152, 0.0722));
    color = clamp(mix(vec3(luma), color, 1.0 + uStyleVibrance), 0.0, 1.0);
    if (uFilterIndex == 1 || uFilterIndex == 2) {
        color = vec3(luma);
    }
    gl_FragColor = vec4(color, 1.0);
}
"""

    // OpenGL ES 3.0 Liquid Glass fallback shader for API < 33 (matching AGSL optical math)
    const val LIQUID_GLASS_ES3_VERTEX_SHADER = """#version 300 es
layout(location = 0) in vec4 aPosition;
layout(location = 1) in vec4 aTexCoord;
out vec2 vLocalUv;
void main() {
    gl_Position = aPosition;
    vLocalUv = aTexCoord.xy;
}
"""

    const val LIQUID_GLASS_ES3_FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec2 vLocalUv;
out vec4 fragColor;

uniform sampler2D uBackdropTex;
uniform vec2 uScreenSize;
uniform vec4 uBounds;      // left, top, right, bottom (px)
uniform float uRadius;
uniform float uRefraction;
uniform float uDispersion;
uniform float uFrost;
uniform vec4 uTintColor;

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
}

vec3 sampleFrosted(vec2 screenPx, vec2 normal, float frostPx) {
    vec2 invScreen = 1.0 / max(uScreenSize, vec2(1.0));
    vec2 uv = clamp(screenPx * invScreen, vec2(0.001), vec2(0.999));
    if (frostPx <= 0.5) {
        return texture(uBackdropTex, uv).rgb;
    }
    vec2 t = vec2(-normal.y, normal.x);
    vec2 nStep = normal * frostPx * 0.6 * invScreen;
    vec2 tStep = t * frostPx * 0.6 * invScreen;
    vec3 c0 = texture(uBackdropTex, uv).rgb;
    vec3 c1 = texture(uBackdropTex, clamp(uv + nStep, vec2(0.001), vec2(0.999))).rgb;
    vec3 c2 = texture(uBackdropTex, clamp(uv - nStep, vec2(0.001), vec2(0.999))).rgb;
    vec3 c3 = texture(uBackdropTex, clamp(uv + tStep, vec2(0.001), vec2(0.999))).rgb;
    vec3 c4 = texture(uBackdropTex, clamp(uv - tStep, vec2(0.001), vec2(0.999))).rgb;
    return (c0 * 2.0 + c1 + c2 + c3 + c4) / 6.0;
}

void main() {
    vec2 size = max(uBounds.zw - uBounds.xy, vec2(1.0));
    vec2 fragCoord = vLocalUv * size;
    vec2 halfSize = size * 0.5;
    float r = min(uRadius, min(halfSize.x, halfSize.y));
    vec2 p = fragCoord - halfSize;

    float d = sdRoundedBox(p, halfSize, r);
    float mask = smoothstep(1.0, -0.5, d);
    if (mask <= 0.001) {
        fragColor = vec4(0.0);
        return;
    }

    float eps = 1.5;
    vec2 grad = vec2(
        sdRoundedBox(p + vec2(eps, 0.0), halfSize, r) - sdRoundedBox(p - vec2(eps, 0.0), halfSize, r),
        sdRoundedBox(p + vec2(0.0, eps), halfSize, r) - sdRoundedBox(p - vec2(0.0, eps), halfSize, r)
    );
    vec2 n = normalize(grad + vec2(1e-5));

    float distFromEdge = max(-d, 0.0);
    float bevelWidth = clamp(min(halfSize.x, halfSize.y) * 0.45, 14.0, 38.0);
    float edgeFactor = pow(clamp(1.0 - distFromEdge / bevelWidth, 0.0, 1.0), 2.1);

    vec2 screenPos = uBounds.xy + fragCoord;
    vec2 bendOffset = -n * (edgeFactor * uRefraction) - (p / halfSize) * (uRefraction * 0.14);
    vec2 dispVec = n * (edgeFactor * uDispersion);

    float colR = sampleFrosted(screenPos + bendOffset + dispVec, n, uFrost).r;
    float colG = sampleFrosted(screenPos + bendOffset, n, uFrost).g;
    float colB = sampleFrosted(screenPos + bendOffset - dispVec, n, uFrost).b;
    vec3 glassRgb = mix(vec3(colR, colG, colB), uTintColor.rgb, uTintColor.a);

    vec2 lightDir = normalize(vec2(-0.62, -0.78));
    float rimDot = dot(n, lightDir);
    float fresnel = pow(clamp(1.0 - distFromEdge / 5.5, 0.0, 1.0), 1.8);
    float specTopLeft = pow(max(rimDot, 0.0), 2.8) * fresnel * 0.90;
    float specBottomRight = pow(max(-rimDot, 0.0), 3.5) * fresnel * 0.35;
    float caustic = pow(max(-rimDot, 0.0), 2.2) * edgeFactor * 0.24;
    vec3 iridescence = vec3(
        0.55 + 0.45 * sin(rimDot * 5.2),
        0.55 + 0.45 * sin(rimDot * 5.2 + 2.09),
        0.55 + 0.45 * sin(rimDot * 5.2 + 4.18)
    ) * fresnel * 0.22;

    glassRgb += vec3(specTopLeft + specBottomRight + caustic) + iridescence;
    fragColor = vec4(clamp(glassRgb, 0.0, 1.0), mask);
}
"""

    fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) return 0
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e(TAG, "Shader compile error: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertexSource)
        if (vs == 0) return 0
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        if (fs == 0) {
            GLES30.glDeleteShader(vs)
            return 0
        }
        val program = GLES30.glCreateProgram()
        if (program == 0) return 0
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glBindAttribLocation(program, 0, "aPosition")
        GLES30.glBindAttribLocation(program, 1, "aTexCoord")
        GLES30.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link error: ${GLES30.glGetProgramInfoLog(program)}")
            GLES30.glDeleteProgram(program)
            return 0
        }
        return program
    }
}

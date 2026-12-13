package com.example.camera.engine

import com.example.camera.model.BezierCurveConfig
import kotlin.math.abs

/**
 * Evaluates a CSS-style Cubic-Bezier timing curve P0(0,0), P1(x1,y1), P2(x2,y2), P3(1,1)
 * using Newton-Raphson iteration with bisection fallback for guaranteed monotonicity.
 */
object CubicBezierInterpolator {

    val presets: List<BezierCurveConfig> = listOf(
        BezierCurveConfig(0.00f, 0.00f, 1.00f, 1.00f, 600, "Linear"),
        BezierCurveConfig(0.42f, 0.00f, 1.00f, 1.00f, 600, "Ease In"),
        BezierCurveConfig(0.00f, 0.00f, 0.58f, 1.00f, 600, "Ease Out"),
        BezierCurveConfig(0.42f, 0.00f, 0.58f, 1.00f, 600, "In-Out"),
        BezierCurveConfig(0.42f, 0.00f, 0.20f, 1.00f, 600, "Smooth")
    )

    fun evaluate(fraction: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val x = fraction.coerceIn(0f, 1f)
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f

        val cx1 = x1.coerceIn(0f, 1f)
        val cx2 = x2.coerceIn(0f, 1f)
        val t = solveTForX(x, cx1, cx2)
        return sampleCurveY(t, y1.coerceIn(-0.4f, 1.4f), y2.coerceIn(-0.4f, 1.4f)).coerceIn(0f, 1f)
    }

    fun evaluate(fraction: Float, config: BezierCurveConfig): Float =
        evaluate(fraction, config.x1, config.y1, config.x2, config.y2)

    fun interpolateZoom(
        startZoom: Float,
        endZoom: Float,
        fraction: Float,
        config: BezierCurveConfig
    ): Float {
        val eased = evaluate(fraction, config)
        return startZoom + (endZoom - startZoom) * eased
    }

    private fun sampleCurveX(t: Float, x1: Float, x2: Float): Float {
        val inv = 1f - t
        return 3f * inv * inv * t * x1 + 3f * inv * t * t * x2 + t * t * t
    }

    private fun sampleCurveDerivativeX(t: Float, x1: Float, x2: Float): Float {
        val inv = 1f - t
        return 3f * inv * inv * x1 + 6f * inv * t * (x2 - x1) + 3f * t * t * (1f - x2)
    }

    private fun sampleCurveY(t: Float, y1: Float, y2: Float): Float {
        val inv = 1f - t
        return 3f * inv * inv * t * y1 + 3f * inv * t * t * y2 + t * t * t
    }

    private fun solveTForX(targetX: Float, x1: Float, x2: Float): Float {
        var t = targetX
        for (i in 0 until 8) {
            val err = sampleCurveX(t, x1, x2) - targetX
            if (abs(err) < 1e-5f) return t
            val d = sampleCurveDerivativeX(t, x1, x2)
            if (abs(d) < 1e-5f) break
            t = (t - err / d).coerceIn(0f, 1f)
        }
        // Bisection fallback
        var lo = 0f
        var hi = 1f
        var mid = targetX
        for (i in 0 until 16) {
            mid = (lo + hi) * 0.5f
            val x = sampleCurveX(mid, x1, x2)
            if (abs(x - targetX) < 1e-5f) return mid
            if (x < targetX) lo = mid else hi = mid
        }
        return mid
    }
}

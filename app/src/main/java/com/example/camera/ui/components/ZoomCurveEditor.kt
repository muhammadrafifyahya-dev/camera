package com.example.camera.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.camera.engine.CubicBezierInterpolator
import com.example.camera.model.BezierCurveConfig
import com.example.ui.theme.GlassInk
import com.example.ui.theme.GlassInkDim
import com.example.ui.theme.ProAmber
import com.example.ui.theme.TabularTelemetryStyle
import java.util.Locale
import kotlin.math.hypot

@Composable
fun ZoomCurveEditor(
    config: BezierCurveConfig,
    onConfigChange: (BezierCurveConfig) -> Unit,
    onTestZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    var boxSize by remember { mutableStateOf(IntSize(1, 1)) }
    var activeHandle by remember { mutableIntStateOf(0) } // 0 = none, 1 = P1, 2 = P2

    Column(modifier = modifier.fillMaxWidth()) {
        SectionLabel(text = "ZOOM CURVE")
        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(156.dp)
                .adaptiveLiquidGlass(
                    cornerRadius = 16.dp,
                    isCardSurface = true,
                    refractionStrength = 18f,
                    chromaticDispersion = 3.6f
                )
                .onSizeChanged { boxSize = it }
                .testTag("zoom_curve_canvas")
                .pointerInput(config) {
                    detectDragGestures(
                        onDragStart = { startPos ->
                            val pad = 20.dp.toPx()
                            val w = (boxSize.width - pad * 2f).coerceAtLeast(1f)
                            val h = (boxSize.height - pad * 2f).coerceAtLeast(1f)
                            val p1 = Offset(pad + config.x1 * w, pad + (1f - config.y1) * h)
                            val p2 = Offset(pad + config.x2 * w, pad + (1f - config.y2) * h)
                            val d1 = hypot(startPos.x - p1.x, startPos.y - p1.y)
                            val d2 = hypot(startPos.x - p2.x, startPos.y - p2.y)
                            activeHandle = if (d1 <= d2 && d1 < 44.dp.toPx()) 1 else if (d2 < 44.dp.toPx()) 2 else 0
                        },
                        onDragEnd = { activeHandle = 0 },
                        onDragCancel = { activeHandle = 0 },
                        onDrag = { change, _ ->
                            if (activeHandle == 0) return@detectDragGestures
                            change.consume()
                            val pad = 20.dp.toPx()
                            val w = (boxSize.width - pad * 2f).coerceAtLeast(1f)
                            val h = (boxSize.height - pad * 2f).coerceAtLeast(1f)
                            val nx = ((change.position.x - pad) / w).coerceIn(0f, 1f)
                            val ny = (1f - ((change.position.y - pad) / h)).coerceIn(0f, 1f)
                            val next = if (activeHandle == 1) {
                                config.copy(x1 = nx, y1 = ny, presetName = "Custom")
                            } else {
                                config.copy(x2 = nx, y2 = ny, presetName = "Custom")
                            }
                            onConfigChange(next)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                val w = size.width
                val h = size.height

                // 4x3 subtle grid
                for (i in 0..4) {
                    val x = w * (i / 4f)
                    drawLine(Color.White.copy(alpha = 0.08f), Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
                }
                for (j in 0..3) {
                    val y = h * (j / 3f)
                    drawLine(Color.White.copy(alpha = 0.08f), Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                }

                // Dashed linear reference
                drawLine(
                    color = Color.White.copy(alpha = 0.35f),
                    start = Offset(0f, h),
                    end = Offset(w, 0f),
                    strokeWidth = 1.4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
                )

                val p0 = Offset(0f, h)
                val p1 = Offset(config.x1 * w, (1f - config.y1) * h)
                val p2 = Offset(config.x2 * w, (1f - config.y2) * h)
                val p3 = Offset(w, 0f)

                // Control arms
                drawLine(Color.White.copy(alpha = 0.25f), p0, p1, strokeWidth = 1.2.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.25f), p3, p2, strokeWidth = 1.2.dp.toPx())

                // Cubic Bezier curve
                val path = Path().apply {
                    moveTo(p0.x, p0.y)
                    cubicTo(p1.x, p1.y, p2.x, p2.y, p3.x, p3.y)
                }
                drawPath(path, color = ProAmber, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

                // Control handles
                drawCircle(Color.White, radius = 9.dp.toPx(), center = p1)
                drawCircle(Color.Black.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = p1, style = Stroke(1.dp.toPx()))
                drawCircle(Color.White, radius = 9.dp.toPx(), center = p2)
                drawCircle(Color.Black.copy(alpha = 0.25f), radius = 9.dp.toPx(), center = p2, style = Stroke(1.dp.toPx()))
            }

            // Coordinate readout
            Text(
                text = String.format(
                    Locale.US,
                    "(%.2f, %.2f, %.2f, %.2f)",
                    config.x1, config.y1, config.x2, config.y2
                ),
                style = TabularTelemetryStyle,
                color = GlassInk.copy(alpha = 0.88f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            )
            Text(
                text = "time 'n",
                style = TabularTelemetryStyle,
                color = GlassInkDim,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Preset grid: Linear, Ease In, Ease Out / In-Out, Smooth, ▶ Test
        val presets = CubicBezierInterpolator.presets
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.take(3).forEach { preset ->
                HydroDropPill(
                    text = preset.presetName,
                    selected = config.presetName == preset.presetName,
                    onClick = { onConfigChange(preset.copy(durationMs = config.durationMs)) },
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                    testTag = "bezier_preset_${preset.presetName}"
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.drop(3).forEach { preset ->
                HydroDropPill(
                    text = preset.presetName,
                    selected = config.presetName == preset.presetName,
                    onClick = { onConfigChange(preset.copy(durationMs = config.durationMs)) },
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                    testTag = "bezier_preset_${preset.presetName}"
                )
            }
            HydroDropPill(
                text = "▶ Test",
                selected = false,
                onClick = onTestZoom,
                modifier = Modifier.weight(1f),
                height = 40.dp,
                testTag = "bezier_test_button"
            )
        }
    }
}

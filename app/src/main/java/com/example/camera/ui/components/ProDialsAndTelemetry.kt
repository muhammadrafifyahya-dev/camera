package com.example.camera.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.camera.model.CameraUiState
import com.example.camera.model.GuideOverlay
import com.example.camera.model.PeakingColor
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.GlassInk
import com.example.ui.theme.GlassInkDim
import com.example.ui.theme.TabularTelemetryStyle
import java.util.Locale
import kotlin.math.abs

@Composable
fun LiveHistogramView(
    lumaBins: List<Float>,
    redBins: List<Float>,
    greenBins: List<Float>,
    blueBins: List<Float>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(126.dp)
            .height(52.dp)
            .adaptiveLiquidGlass(
                cornerRadius = 12.dp,
                isCardSurface = true,
                refractionStrength = 18f,
                chromaticDispersion = 3.5f
            )
            .padding(6.dp)
            .testTag("live_histogram_view")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun drawChannel(bins: List<Float>, color: Color, strokeOnly: Boolean = false) {
                if (bins.isEmpty()) return
                val step = w / (bins.size - 1).coerceAtLeast(1)
                val path = Path()
                path.moveTo(0f, h)
                bins.forEachIndexed { idx, v ->
                    val x = idx * step
                    val y = h - (v.coerceIn(0f, 1f) * h)
                    path.lineTo(x, y)
                }
                path.lineTo(w, h)
                path.close()
                if (strokeOnly) {
                    drawPath(path, color = color, style = Stroke(width = 1.2.dp.toPx()))
                } else {
                    drawPath(path, color = color)
                }
            }
            drawChannel(redBins, Color(0x45FF3B30))
            drawChannel(greenBins, Color(0x4534C759))
            drawChannel(blueBins, Color(0x455AC8FA))
            drawChannel(lumaBins, Color.White.copy(alpha = 0.72f), strokeOnly = true)
        }
    }
}

@Composable
fun HudTelemetryPill(
    state: CameraUiState,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    val t = state.hudTelemetry
    Row(
        modifier = modifier
            .adaptiveLiquidGlass(
                cornerRadius = 12.dp,
                refractionStrength = 22f,
                chromaticDispersion = 4.2f
            )
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .testTag("hud_telemetry_pill"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("ISO ${t.iso}", style = TabularTelemetryStyle, color = GlassInk)
        Text(t.shutterSpeedText, style = TabularTelemetryStyle, color = accent)
        Text("${t.kelvin}K", style = TabularTelemetryStyle, color = GlassInkDim)
        Text(t.focusDistanceLabel, style = TabularTelemetryStyle, color = GlassInkDim)
        Text("ID:${t.activeCameraId}", style = TabularTelemetryStyle, color = GlassInkDim)
    }
}

@Composable
fun ViewfinderGuideOverlay(
    guide: GuideOverlay,
    rollDegrees: Float,
    modifier: Modifier = Modifier
) {
    if (guide == GuideOverlay.NONE) return
    val accent = LocalGlassAccent.current
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val lineColor = Color.White.copy(alpha = 0.34f)
        val stroke = 1.dp.toPx()

        if (guide == GuideOverlay.RULE_OF_THIRDS || guide == GuideOverlay.ALL) {
            drawLine(lineColor, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
            drawLine(lineColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), stroke)
            drawLine(lineColor, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
            drawLine(lineColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), stroke)
        }
        if (guide == GuideOverlay.GRID_4X4 || guide == GuideOverlay.ALL) {
            val gridColor = if (guide == GuideOverlay.ALL) accent.copy(alpha = 0.30f) else lineColor
            for (i in 1..3) {
                val x = w * (i / 4f)
                val y = h * (i / 4f)
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), stroke)
                drawLine(gridColor, Offset(0f, y), Offset(w, y), stroke)
            }
        }
        if (guide == GuideOverlay.CROSSHAIR || guide == GuideOverlay.ALL) {
            val cx = w / 2f
            val cy = h / 2f
            val arm = 16.dp.toPx()
            val gap = 5.dp.toPx()
            val crossColor = accent.copy(alpha = 0.85f)
            drawLine(crossColor, Offset(cx - arm, cy), Offset(cx - gap, cy), 1.5.dp.toPx())
            drawLine(crossColor, Offset(cx + gap, cy), Offset(cx + arm, cy), 1.5.dp.toPx())
            drawLine(crossColor, Offset(cx, cy - arm), Offset(cx, cy - gap), 1.5.dp.toPx())
            drawLine(crossColor, Offset(cx, cy + gap), Offset(cx, cy + arm), 1.5.dp.toPx())
        }
        if (guide == GuideOverlay.HORIZON_LEVEL || guide == GuideOverlay.ALL) {
            val isLevel = abs(rollDegrees) < 1.5f
            val levelColor = if (isLevel) accent else Color.White.copy(alpha = 0.78f)
            val cx = w / 2f
            val cy = h / 2f
            val len = 62.dp.toPx()
            val rad = Math.toRadians(rollDegrees.toDouble())
            val dx = (kotlin.math.cos(rad) * len).toFloat()
            val dy = (kotlin.math.sin(rad) * len).toFloat()
            drawLine(levelColor, Offset(cx - dx, cy - dy), Offset(cx + dx, cy + dy), 2.dp.toPx())
            drawCircle(levelColor, radius = 3.dp.toPx(), center = Offset(cx, cy))
        }
    }
}

private enum class ProDialTab(val label: String) {
    ISO("ISO"),
    SS("SS"),
    EV("EV"),
    WB("WB"),
    MF("MF")
}

@Composable
fun ProManualControlsBar(
    state: CameraUiState,
    onToggleIsp: (Boolean) -> Unit,
    onSetIso: (Boolean, Int) -> Unit,
    onSetShutter: (Boolean, Long) -> Unit,
    onSetEv: (Float) -> Unit,
    onSetWb: (Boolean, Int, Float) -> Unit,
    onSetFocus: (Boolean, Float) -> Unit,
    onToggleRaw: (Boolean) -> Unit,
    onSetPeaking: (PeakingColor) -> Unit,
    onToggleZebra: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    var activeTab by remember { mutableStateOf(ProDialTab.ISO) }
    val minIso = state.activeLensProfile?.isoMin ?: 50
    val maxIso = state.activeLensProfile?.isoMax ?: 6400

    val shutterSteps = remember {
        listOf(
            125_000L to "1/8000",
            250_000L to "1/4000",
            500_000L to "1/2000",
            1_000_000L to "1/1000",
            2_000_000L to "1/500",
            4_000_000L to "1/250",
            8_000_000L to "1/125",
            16_666_666L to "1/60",
            33_333_333L to "1/30",
            66_666_666L to "1/15",
            250_000_000L to "1/4",
            1_000_000_000L to "1s",
            4_000_000_000L to "4s",
            15_000_000_000L to "15s",
            30_000_000_000L to "30s"
        )
    }

    PrismLensCard(
        modifier = modifier.fillMaxWidth().testTag("pro_manual_controls_bar"),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Tier 1: ISP & JPG/RAW + PEAK + ZEBRA
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HydroDropPill(
                    text = if (state.isIspEnhanced) "ISP ON" else "ISP",
                    selected = state.isIspEnhanced,
                    onClick = { onToggleIsp(!state.isIspEnhanced) },
                    modifier = Modifier.weight(0.85f),
                    height = 36.dp,
                    testTag = "pro_isp_toggle"
                )
                HydroDropPill(
                    text = if (state.captureRawDng) "RAW+JPG" else "JPG/RAW",
                    selected = state.captureRawDng,
                    onClick = { onToggleRaw(!state.captureRawDng) },
                    modifier = Modifier.weight(1.05f),
                    height = 36.dp,
                    testTag = "pro_raw_toggle"
                )
                HydroDropPill(
                    text = "PEAK:${state.focusPeakingColor.label}",
                    selected = state.focusPeakingColor != PeakingColor.OFF,
                    onClick = {
                        val next = when (state.focusPeakingColor) {
                            PeakingColor.OFF -> PeakingColor.GREEN
                            PeakingColor.GREEN -> PeakingColor.RED
                            PeakingColor.RED -> PeakingColor.OFF
                        }
                        onSetPeaking(next)
                    },
                    modifier = Modifier.weight(1.05f),
                    height = 36.dp,
                    testTag = "pro_peaking_toggle"
                )
                HydroDropPill(
                    text = "ZEBRA",
                    selected = state.zebraStripesEnabled,
                    onClick = { onToggleZebra(!state.zebraStripesEnabled) },
                    modifier = Modifier.weight(0.85f),
                    height = 36.dp,
                    testTag = "pro_zebra_toggle"
                )
            }

            // Tier 2: Parameter tabs (ISO, SS, EV, WB, MF)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ProDialTab.entries.forEach { tab ->
                    val isSelected = activeTab == tab
                    val summary = when (tab) {
                        ProDialTab.ISO -> if (state.isManualIso) "${state.manualIso}" else "AUTO"
                        ProDialTab.SS -> if (state.isManualShutter) state.hudTelemetry.shutterSpeedText else "AUTO"
                        ProDialTab.EV -> String.format(Locale.US, "%+.1f", state.evCompensation)
                        ProDialTab.WB -> if (state.isManualWb) "${state.manualWbKelvin}K" else "AWB"
                        ProDialTab.MF -> if (state.isManualFocus) "${(state.manualFocusNormalized * 100).toInt()}%" else "AF"
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .adaptiveLiquidGlass(
                                cornerRadius = 12.dp,
                                isSelected = isSelected,
                                refractionStrength = 20f,
                                chromaticDispersion = 4.0f
                            )
                            .then(
                                if (isSelected) Modifier.border(
                                    1.dp,
                                    accent.copy(alpha = 0.65f),
                                    RoundedCornerShape(12.dp)
                                ) else Modifier
                            )
                            .clickable { activeTab = tab }
                            .padding(vertical = 6.dp)
                            .testTag("pro_tab_${tab.name}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(tab.label, style = TabularTelemetryStyle, color = GlassInkDim)
                        Text(summary, style = TabularTelemetryStyle, color = if (isSelected) accent else GlassInk)
                    }
                }
            }

            // Active dial slider / quick steps
            when (activeTab) {
                ProDialTab.ISO -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HydroDropPill(
                            text = "Auto",
                            selected = !state.isManualIso,
                            onClick = { onSetIso(false, state.manualIso) },
                            height = 36.dp
                        )
                        LiquidGlassSlider(
                            value = state.manualIso.toFloat(),
                            valueRange = minIso.toFloat()..maxIso.toFloat(),
                            onValueChange = { onSetIso(true, it.toInt()) },
                            modifier = Modifier.weight(1f),
                            testTag = "pro_iso_slider"
                        )
                    }
                }
                ProDialTab.SS -> {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            HydroDropPill(
                                text = "Auto",
                                selected = !state.isManualShutter,
                                onClick = { onSetShutter(false, state.manualExposureNs) },
                                height = 36.dp
                            )
                        }
                        items(shutterSteps) { (ns, label) ->
                            HydroDropPill(
                                text = label,
                                selected = state.isManualShutter && abs(state.manualExposureNs - ns) < ns * 0.25,
                                onClick = { onSetShutter(true, ns) },
                                height = 36.dp
                            )
                        }
                    }
                }
                ProDialTab.EV -> {
                    LiquidGlassSlider(
                        value = state.evCompensation,
                        valueRange = -3.0f..3.0f,
                        onValueChange = onSetEv,
                        testTag = "pro_ev_slider"
                    )
                }
                ProDialTab.WB -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HydroDropPill(
                            text = "AWB",
                            selected = !state.isManualWb,
                            onClick = { onSetWb(false, state.manualWbKelvin, state.manualWbTint) },
                            height = 36.dp
                        )
                        LiquidGlassSlider(
                            value = state.manualWbKelvin.toFloat(),
                            valueRange = 2000f..8000f,
                            onValueChange = { onSetWb(true, it.toInt(), state.manualWbTint) },
                            modifier = Modifier.weight(1f),
                            testTag = "pro_wb_slider"
                        )
                    }
                }
                ProDialTab.MF -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HydroDropPill(
                            text = "AF",
                            selected = !state.isManualFocus,
                            onClick = { onSetFocus(false, state.manualFocusNormalized) },
                            height = 36.dp
                        )
                        LiquidGlassSlider(
                            value = state.manualFocusNormalized,
                            valueRange = 0f..1f,
                            onValueChange = { onSetFocus(true, it) },
                            modifier = Modifier.weight(1f),
                            testTag = "pro_focus_slider"
                        )
                    }
                }
            }
        }
    }
}

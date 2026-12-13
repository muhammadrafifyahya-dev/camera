package com.example.camera.ui.panels

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.camera.model.ActiveOverlayPanel
import com.example.camera.model.AppLanguage
import com.example.camera.model.BezierCurveConfig
import com.example.camera.model.CameraRole
import com.example.camera.model.CameraUiState
import com.example.camera.model.FrontMirrorMode
import com.example.camera.ui.components.GlassPanelHeader
import com.example.camera.ui.components.HydroDropPill
import com.example.camera.ui.components.LiquidGlassSlider
import com.example.camera.ui.components.PrismLensCard
import com.example.camera.ui.components.SectionLabel
import com.example.camera.ui.components.ZoomCurveEditor
import com.example.ui.theme.GlassInk
import com.example.ui.theme.GlassInkDim
import com.example.ui.theme.TabularControlStyle
import kotlin.math.roundToInt

@Composable
fun ToolsPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onUpdateZoomConfig: (BezierCurveConfig) -> Unit,
    onTestZoom: () -> Unit,
    onToggleHistogram: (Boolean) -> Unit,
    onToggleHud: (Boolean) -> Unit,
    onOpenReport: () -> Unit,
    onCycleLanguage: () -> Unit,
    onCycleCameraId: (CameraRole) -> Unit,
    onSetFrontMirror: (FrontMirrorMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = state.smoothZoomConfig
    PrismLensCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tools_panel"),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassPanelHeader(title = "TOOLS", onBack = onBack)

            // Smooth Zoom Speed slider
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Smooth Zoom Speed: ${cfg.durationMs} ms / 2×",
                    style = TabularControlStyle,
                    color = GlassInk
                )
                LiquidGlassSlider(
                    value = cfg.durationMs.toFloat(),
                    valueRange = 100f..2000f,
                    onValueChange = { ms ->
                        val rounded = (ms / 50f).roundToInt() * 50
                        onUpdateZoomConfig(cfg.copy(durationMs = rounded.coerceIn(100, 2000)))
                    },
                    testTag = "tools_zoom_speed_slider"
                )
            }

            // Interactive Cubic-Bezier Zoom Curve
            ZoomCurveEditor(
                config = cfg,
                onConfigChange = onUpdateZoomConfig,
                onTestZoom = onTestZoom
            )

            // Utilities: Histogram, HUD, Report, Lang
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(text = "UTILITIES")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HydroDropPill(
                        text = "Histogram",
                        selected = state.showHistogram,
                        onClick = { onToggleHistogram(!state.showHistogram) },
                        modifier = Modifier.weight(1f),
                        height = 40.dp,
                        testTag = "tools_histogram_btn"
                    )
                    HydroDropPill(
                        text = "HUD",
                        selected = state.showHudTelemetry,
                        onClick = { onToggleHud(!state.showHudTelemetry) },
                        modifier = Modifier.weight(0.85f),
                        height = 40.dp,
                        testTag = "tools_hud_btn"
                    )
                    HydroDropPill(
                        text = "Report",
                        selected = false,
                        onClick = onOpenReport,
                        modifier = Modifier.weight(0.9f),
                        height = 40.dp,
                        testTag = "tools_report_btn"
                    )
                    HydroDropPill(
                        text = if (state.language == AppLanguage.ENGLISH) "Lang" else "ID",
                        selected = state.language == AppLanguage.INDONESIAN,
                        onClick = onCycleLanguage,
                        modifier = Modifier.weight(0.8f),
                        height = 40.dp,
                        testTag = "tools_lang_btn"
                    )
                }
            }

            // Manual Camera ID Override
            val overrides = state.calibrationProfile.overrides
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(text = "CAMERA ID")
                CameraIdRow("Main", overrides.mainCameraId ?: "Auto") {
                    onCycleCameraId(CameraRole.MAIN)
                }
                CameraIdRow("Ultrawide", overrides.ultrawideCameraId ?: "Auto") {
                    onCycleCameraId(CameraRole.ULTRAWIDE)
                }
                CameraIdRow("Telephoto", overrides.telephotoCameraId ?: "Auto") {
                    onCycleCameraId(CameraRole.TELEPHOTO)
                }
                CameraIdRow("Front", overrides.frontCameraId ?: "Auto") {
                    onCycleCameraId(CameraRole.FRONT)
                }
            }

            // Front Camera Normal vs Mirror
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(text = "FRONT CAMERA")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HydroDropPill(
                        text = "Normal",
                        selected = state.frontMirrorMode == FrontMirrorMode.NORMAL,
                        onClick = { onSetFrontMirror(FrontMirrorMode.NORMAL) },
                        modifier = Modifier.weight(1f),
                        testTag = "tools_front_normal"
                    )
                    HydroDropPill(
                        text = "Mirror",
                        selected = state.frontMirrorMode == FrontMirrorMode.MIRROR,
                        onClick = { onSetFrontMirror(FrontMirrorMode.MIRROR) },
                        modifier = Modifier.weight(1f),
                        testTag = "tools_front_mirror"
                    )
                }
                Text(
                    text = "Save front camera photos mirrored as shown in preview",
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassInkDim
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun CameraIdRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium, color = GlassInk)
        HydroDropPill(
            text = if (value == "Auto") "Auto" else "ID $value",
            selected = value != "Auto",
            onClick = onClick,
            modifier = Modifier.width(128.dp),
            height = 40.dp,
            testTag = "camera_id_override_$label"
        )
    }
}

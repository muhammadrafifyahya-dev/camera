package com.example.camera.ui.panels

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurCircular
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.LensBlur
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.camera.model.BokehBlurStyle
import com.example.camera.model.CameraUiState
import com.example.camera.model.DepthEngineType
import com.example.camera.model.DepthMode
import com.example.camera.model.FlashBlinkMode
import com.example.camera.model.FlashMode
import com.example.camera.model.FlashTone
import com.example.camera.model.StabilizationMode
import com.example.camera.model.TimerOption
import com.example.camera.model.VendorEisSessionMode
import com.example.camera.model.VideoBitrateTier
import com.example.camera.model.VideoCodec
import com.example.camera.model.VideoResolution
import com.example.camera.ui.components.GlassPanelHeader
import com.example.camera.ui.components.HydroDropPill
import com.example.camera.ui.components.LiquidGlassSlider
import com.example.camera.ui.components.LocalGlassAccent
import com.example.camera.ui.components.PrismLensCard
import com.example.camera.ui.components.SectionLabel
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.GlassInk
import com.example.ui.theme.GlassInkDim
import com.example.ui.theme.TabularControlStyle
import com.example.ui.theme.TabularTelemetryStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FlashControlPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSetFlashMode: (FlashMode) -> Unit,
    onSetBlinkMode: (FlashBlinkMode) -> Unit,
    onSetTone: (FlashTone) -> Unit,
    onSetDurationMs: (Int) -> Unit,
    onSetTimer: (TimerOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    PrismLensCard(
        modifier = modifier.fillMaxWidth().testTag("flash_panel"),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassPanelHeader(title = "FLASH & TIMER", onBack = onBack)

            Text(
                text = state.flashMode.label,
                style = MaterialTheme.typography.headlineSmall,
                color = GlassInk
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val modes = listOf(
                    FlashMode.AUTO to Icons.Rounded.FlashAuto,
                    FlashMode.ON to Icons.Rounded.FlashOn,
                    FlashMode.OFF to Icons.Rounded.FlashOff,
                    FlashMode.TORCH to Icons.Rounded.Highlight
                )
                modes.forEach { (mode, icon) ->
                    val selected = state.flashMode == mode
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .clickable { onSetFlashMode(mode) }
                            .testTag("flash_mode_${mode.name}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = mode.label,
                            tint = if (selected) accent else GlassInk,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("FLASH BLINK")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlashBlinkMode.entries.forEach { blink ->
                        HydroDropPill(
                            text = blink.label,
                            selected = state.flashBlinkMode == blink,
                            onClick = { onSetBlinkMode(blink) },
                            modifier = Modifier.weight(1f),
                            testTag = "flash_blink_${blink.name}"
                        )
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("FLASH TONE")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlashTone.entries.forEach { tone ->
                        HydroDropPill(
                            text = tone.label,
                            selected = state.flashTone == tone,
                            onClick = { onSetTone(tone) },
                            leadingDot = true,
                            modifier = Modifier.weight(1f),
                            testTag = "flash_tone_${tone.name}"
                        )
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = String.format(
                        Locale.US,
                        "Flash Duration %d ms",
                        state.flashDurationMs
                    ),
                    style = TabularControlStyle,
                    color = GlassInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                LiquidGlassSlider(
                    value = state.flashDurationMs.coerceIn(100, 500).toFloat(),
                    valueRange = 100f..500f,
                    onValueChange = { onSetDurationMs(((it / 25f).roundToInt() * 25).coerceIn(100, 500)) },
                    testTag = "flash_duration_slider"
                )
            }

            HorizontalDivider(color = BorderSubtle)

            SectionLabel("TIMER • ${state.timerOption.label}")

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TimerOption.entries.forEach { timer ->
                    val selected = state.timerOption == timer
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onSetTimer(timer) }
                            .padding(8.dp)
                            .testTag("timer_opt_${timer.name}")
                    ) {
                        Icon(
                            imageVector = if (timer == TimerOption.OFF) Icons.Rounded.TimerOff else Icons.Rounded.Timer,
                            contentDescription = timer.label,
                            tint = if (selected) accent else GlassInk,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = timer.label,
                            style = TabularTelemetryStyle,
                            color = if (selected) accent else GlassInkDim
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LivePhotoPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onSetClipLength: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    PrismLensCard(
        modifier = modifier.fillMaxWidth().testTag("live_panel"),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            GlassPanelHeader(title = "LIVE", onBack = onBack)

            Text(
                text = if (state.isLivePhotoEnabled) "On · OIS + Preview EIS Stabilized" else "Off",
                style = MaterialTheme.typography.titleMedium,
                color = if (state.isLivePhotoEnabled) accent else GlassInk
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable { onSetEnabled(true) }
                        .testTag("live_on_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MotionPhotosOn,
                        contentDescription = "Live Photo On",
                        tint = if (state.isLivePhotoEnabled) accent else GlassInk,
                        modifier = Modifier.size(40.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable { onSetEnabled(false) }
                        .testTag("live_off_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MotionPhotosOff,
                        contentDescription = "Live Photo Off",
                        tint = if (!state.isLivePhotoEnabled) accent else GlassInk,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            val half = state.livePhotoClipLengthSec / 2f
            Text(
                text = String.format(
                    Locale.US,
                    "Clip Length: %.1fs  (Pre: %.2fs · Post: %.2fs)",
                    state.livePhotoClipLengthSec,
                    half,
                    half
                ),
                style = TabularControlStyle,
                color = GlassInk
            )

            LiquidGlassSlider(
                value = state.livePhotoClipLengthSec,
                valueRange = 1.5f..5.0f,
                onValueChange = { onSetClipLength(((it * 2f).roundToInt() / 2f).coerceIn(1.5f, 5.0f)) },
                testTag = "live_length_slider"
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormatControlPanel(
    state: CameraUiState,
    onClose: () -> Unit,
    onSelectResolution: (VideoResolution) -> Unit,
    onSelectFps: (Int) -> Unit,
    onSelectCodec: (VideoCodec) -> Unit,
    onSelectBitrate: (VideoBitrateTier) -> Unit,
    onSelectLut: (String?) -> Unit,
    onAddLut: () -> Unit,
    onToggleLog: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val supportedRes = state.activeLensProfile?.supportedVideoResolutions ?: VideoResolution.entries
    val supportedFps = state.activeLensProfile?.supportedFps ?: listOf(24, 30, 60)

    PrismLensCard(
        modifier = modifier.fillMaxWidth().testTag("format_panel"),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassPanelHeader(title = "FORMAT", onBack = onClose, useCloseIcon = true)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionLabel("RESOLUTION", modifier = Modifier.weight(0.32f))
                FlowRow(
                    modifier = Modifier.weight(0.68f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    supportedRes.forEach { res ->
                        HydroDropPill(
                            text = res.label,
                            selected = state.videoResolution == res,
                            onClick = { onSelectResolution(res) },
                            leadingDot = true,
                            height = 38.dp,
                            testTag = "format_res_${res.name}"
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionLabel("FRAME RATE", modifier = Modifier.weight(0.32f))
                FlowRow(
                    modifier = Modifier.weight(0.68f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    supportedFps.forEach { fps ->
                        HydroDropPill(
                            text = "$fps",
                            selected = state.videoFps == fps,
                            onClick = { onSelectFps(fps) },
                            leadingDot = true,
                            height = 38.dp,
                            testTag = "format_fps_$fps"
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionLabel("CODEC", modifier = Modifier.weight(0.32f))
                FlowRow(
                    modifier = Modifier.weight(0.68f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VideoCodec.entries.forEach { codec ->
                        HydroDropPill(
                            text = codec.label,
                            selected = state.videoCodec == codec,
                            onClick = { onSelectCodec(codec) },
                            leadingDot = true,
                            height = 36.dp
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SectionLabel("BITRATE", modifier = Modifier.weight(0.32f))
                FlowRow(
                    modifier = Modifier.weight(0.68f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VideoBitrateTier.entries.forEach { tier ->
                        HydroDropPill(
                            text = tier.label,
                            selected = state.videoBitrate == tier,
                            onClick = { onSelectBitrate(tier) },
                            leadingDot = true,
                            height = 36.dp
                        )
                    }
                }
            }

            HorizontalDivider(color = BorderSubtle)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("LUT", modifier = Modifier.weight(0.28f))
                FlowRow(
                    modifier = Modifier.weight(0.72f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HydroDropPill(
                        text = "Off",
                        selected = state.activeLutId == null,
                        onClick = { onSelectLut(null) },
                        leadingDot = true,
                        height = 38.dp,
                        testTag = "lut_off_btn"
                    )
                    HydroDropPill(
                        text = "+ Add LUT",
                        selected = false,
                        onClick = onAddLut,
                        height = 38.dp,
                        testTag = "lut_add_btn"
                    )
                    state.availableLuts.forEach { lut ->
                        HydroDropPill(
                            text = lut.name,
                            selected = state.activeLutId == lut.id,
                            onClick = { onSelectLut(lut.id) },
                            leadingDot = true,
                            height = 38.dp,
                            testTag = "lut_item_${lut.id}"
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("LOG", modifier = Modifier.weight(0.28f))
                Row(
                    modifier = Modifier.weight(0.72f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HydroDropPill(
                        text = "Off",
                        selected = !state.isLogEnabled,
                        onClick = { onToggleLog(false) },
                        leadingDot = true,
                        height = 38.dp,
                        testTag = "log_off_btn"
                    )
                    HydroDropPill(
                        text = "APPLE LOG",
                        selected = state.isLogEnabled,
                        onClick = { onToggleLog(true) },
                        leadingDot = true,
                        height = 38.dp,
                        testTag = "log_on_btn"
                    )
                }
            }

            Text(
                text = "Records flat Apple-Log-style footage. Turn on a LUT (e.g. Apple Log 2 Restore) to restore the look.",
                style = MaterialTheme.typography.bodySmall,
                color = GlassInkDim,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun StabilizationPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSelectMode: (StabilizationMode) -> Unit,
    onSelectVendorEis: (VendorEisSessionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    val supportedVendor = state.activeLensProfile?.supportedVendorEisModes ?: VendorEisSessionMode.entries

    PrismLensCard(
        modifier = modifier.fillMaxWidth().testTag("stabilization_panel"),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassPanelHeader(title = "STABILIZATION", onBack = onBack)

            Text(
                text = state.stabilizationMode.label,
                style = MaterialTheme.typography.headlineSmall,
                color = GlassInk
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                val modes = listOf(
                    StabilizationMode.STANDARD to Icons.Rounded.RadioButtonUnchecked,
                    StabilizationMode.SUPER to Icons.Rounded.CenterFocusStrong,
                    StabilizationMode.ULTRA to Icons.Rounded.BlurCircular,
                    StabilizationMode.HORIZON_LOCK to Icons.Rounded.LensBlur,
                    StabilizationMode.OFF to Icons.Rounded.VideocamOff
                )
                modes.forEach { (mode, icon) ->
                    val selected = state.stabilizationMode == mode
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .clickable { onSelectMode(mode) }
                            .testTag("stab_mode_${mode.name}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = mode.label,
                            tint = if (selected) accent else GlassInk,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            Text(
                text = "Custom EIS Session ID • ${state.vendorEisSessionMode.label}",
                style = MaterialTheme.typography.bodySmall,
                color = GlassInkDim
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(supportedVendor) { eisMode ->
                    HydroDropPill(
                        text = eisMode.label,
                        selected = state.vendorEisSessionMode == eisMode,
                        onClick = { onSelectVendorEis(eisMode) },
                        height = 40.dp,
                        testTag = "vendor_eis_${eisMode.name}"
                    )
                }
            }

            state.stabilizationFallbackNotice?.let { notice ->
                Text(
                    text = notice,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CinematicPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSetDepthMode: (DepthMode) -> Unit,
    onSetDepthEngine: (DepthEngineType) -> Unit,
    onSetAperture: (Float) -> Unit,
    onSetEdgeSoftness: (Int) -> Unit,
    onSetBlurStyle: (BokehBlurStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    val profile = state.calibrationProfile
    PrismLensCard(
        modifier = modifier.fillMaxWidth().testTag("cinematic_panel"),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassPanelHeader(title = "CINEMATIC DEPTH", onBack = onBack)

            Text(
                text = String.format(
                    Locale.US,
                    "%s %s • f/%.1f",
                    state.depthMode.label,
                    state.depthEngine.label,
                    state.depthApertureF
                ),
                style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                color = GlassInk
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DepthMode.entries.forEach { mode ->
                    HydroDropPill(
                        text = mode.label,
                        selected = state.depthMode == mode,
                        onClick = { onSetDepthMode(mode) },
                        modifier = Modifier.weight(1f),
                        height = 40.dp,
                        testTag = "cinematic_depth_${mode.name}"
                    )
                }
            }

            SectionLabel("DEPTH ENGINE")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DepthEngineType.entries.forEach { engine ->
                    HydroDropPill(
                        text = engine.label,
                        selected = state.depthEngine == engine,
                        onClick = { onSetDepthEngine(engine) },
                        modifier = Modifier.weight(1f),
                        height = 40.dp,
                        testTag = "cinematic_engine_${engine.name}"
                    )
                }
            }

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = String.format(Locale.US, "DEPTH APERTURE  f/%.1f", state.depthApertureF),
                    style = TabularTelemetryStyle,
                    color = GlassInkDim,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                LiquidGlassSlider(
                    value = state.depthApertureF,
                    valueRange = 1.4f..16f,
                    onValueChange = { onSetAperture(((it * 10f).roundToInt() / 10f).coerceIn(1.4f, 16f)) },
                    testTag = "cinematic_aperture_slider"
                )
            }

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "EDGE SOFTNESS  ${state.depthEdgeSoftness}%",
                    style = TabularTelemetryStyle,
                    color = GlassInkDim,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                LiquidGlassSlider(
                    value = state.depthEdgeSoftness.toFloat(),
                    valueRange = 0f..100f,
                    onValueChange = { onSetEdgeSoftness(it.roundToInt().coerceIn(0, 100)) },
                    testTag = "cinematic_softness_slider"
                )
            }

            SectionLabel("BLUR STYLE")
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BokehBlurStyle.entries.forEach { style ->
                    HydroDropPill(
                        text = style.label,
                        selected = state.bokehBlurStyle == style,
                        onClick = { onSetBlurStyle(style) },
                        height = 40.dp,
                        testTag = "bokeh_style_${style.name}"
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "${state.depthEngine.label} 3D Neural Depth · Tap object/background to Rack Focus",
                    style = MaterialTheme.typography.bodySmall,
                    color = GlassInkDim,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Model aktif: ${state.depthEngine.modelDisplayName} · GPU · ${state.depthInferenceMs} ms",
                    style = TabularTelemetryStyle,
                    color = GlassInkDim
                )
                Text(
                    text = "Device Ready · ${profile.abi} · ${profile.totalRamGb}GB · GLES 3",
                    style = TabularTelemetryStyle,
                    color = GlassInkDim
                )
            }
        }
    }
}

@Composable
fun GenericQuickSubPanel(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    PrismLensCard(
        modifier = modifier.fillMaxWidth().testTag("subpanel_$title"),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            GlassPanelHeader(title = title, onBack = onBack)
            content()
        }
    }
}

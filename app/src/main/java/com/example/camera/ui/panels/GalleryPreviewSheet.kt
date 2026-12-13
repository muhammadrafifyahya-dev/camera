package com.example.camera.ui.panels

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RawOn
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.model.AspectRatioOption
import com.example.camera.model.CameraUiState
import com.example.camera.model.CapturedMediaItem
import com.example.camera.model.CreativeFilter
import com.example.camera.model.GalleryThemeMode
import com.example.camera.model.GlassIntensity
import com.example.camera.model.GlassLayoutPreset
import com.example.camera.model.GuideOverlay
import com.example.camera.model.PhotographicStylePreset
import com.example.camera.model.WatermarkTemplate
import com.example.camera.ui.components.GlassPanelHeader
import com.example.camera.ui.components.HydroDropOrb
import com.example.camera.ui.components.HydroDropPill
import com.example.camera.ui.components.LiquidGlassSlider
import com.example.camera.ui.components.LocalBackdropShader
import com.example.camera.ui.components.LocalGlassAccent
import com.example.camera.ui.components.LocalScreenSizePx
import com.example.camera.ui.components.PrismLensCard
import com.example.camera.ui.components.SectionLabel
import com.example.camera.ui.components.adaptiveLiquidGlass
import com.example.camera.ui.components.createStudioPreviewBackdropShader
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.GlassInk
import com.example.ui.theme.GlassInkDim
import com.example.ui.theme.TabularControlStyle
import com.example.ui.theme.TabularTelemetryStyle
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AspectPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSelectAspect: (AspectRatioOption) -> Unit
) {
    GenericQuickSubPanel(title = "ASPECT", onBack = onBack) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AspectRatioOption.entries.forEach { opt ->
                HydroDropPill(
                    text = opt.label,
                    selected = state.aspectRatio == opt,
                    onClick = { onSelectAspect(opt) },
                    leadingDot = true,
                    testTag = "aspect_opt_${opt.name}"
                )
            }
        }
    }
}

@Composable
fun ExposurePanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSetEv: (Float) -> Unit
) {
    val accent = LocalGlassAccent.current
    GenericQuickSubPanel(title = "EXPOSURE", onBack = onBack) {
        Text(
            text = String.format(Locale.US, "%+.1f EV", state.evCompensation),
            style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
            color = accent
        )
        LiquidGlassSlider(
            value = state.evCompensation,
            valueRange = -3.0f..3.0f,
            onValueChange = { onSetEv(((it * 10f).toInt() / 10f).coerceIn(-3f, 3f)) },
            testTag = "exposure_panel_slider"
        )
        HydroDropPill(
            text = "Reset 0,0 EV",
            selected = state.evCompensation == 0f,
            onClick = { onSetEv(0f) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuidesPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSelectGuide: (GuideOverlay) -> Unit
) {
    GenericQuickSubPanel(title = "GUIDES", onBack = onBack) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GuideOverlay.entries.forEach { guide ->
                HydroDropPill(
                    text = guide.label,
                    selected = state.guideOverlay == guide,
                    onClick = { onSelectGuide(guide) },
                    leadingDot = true,
                    testTag = "guide_opt_${guide.name}"
                )
            }
        }
    }
}

@Composable
fun StylePanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSelectStyle: (PhotographicStylePreset) -> Unit,
    onUpdateMatrix: (Float, Float) -> Unit,
    onSetPalette: (Float) -> Unit
) {
    val accent = LocalGlassAccent.current
    GenericQuickSubPanel(title = "STYLES", onBack = onBack) {
        // Horizontal Preset Carousel
        LazyRow(
            modifier = Modifier.fillMaxWidth().testTag("style_preset_carousel"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(PhotographicStylePreset.entries) { style ->
                HydroDropPill(
                    text = style.label,
                    selected = state.photographicStyle == style,
                    onClick = { onSelectStyle(style) },
                    leadingDot = true,
                    height = 40.dp,
                    testTag = "style_opt_${style.name}"
                )
            }
        }

        // 2D Touch Matrix (COLOR -100..+100 horizontal vs TONE -100..+100 vertical)
        SectionLabel(
            text = String.format(
                Locale.US,
                "2D MATRIX • COLOR %+d  •  TONE %+d",
                state.styleColorX.roundToInt(),
                state.styleToneY.roundToInt()
            )
        )

        var matrixSize by remember { mutableStateOf(IntSize(1, 1)) }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF1D2230), Color(0xFF2B2026), Color(0xFF17181D))
                    )
                )
                .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                .onSizeChanged { matrixSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val nx = ((offset.x / matrixSize.width.coerceAtLeast(1)) * 200f - 100f).coerceIn(-100f, 100f)
                        val ny = (100f - (offset.y / matrixSize.height.coerceAtLeast(1)) * 200f).coerceIn(-100f, 100f)
                        onUpdateMatrix(nx, ny)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val nx = ((change.position.x / matrixSize.width.coerceAtLeast(1)) * 200f - 100f).coerceIn(-100f, 100f)
                        val ny = (100f - (change.position.y / matrixSize.height.coerceAtLeast(1)) * 200f).coerceIn(-100f, 100f)
                        onUpdateMatrix(nx, ny)
                    }
                }
                .testTag("style_2d_matrix")
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val gridColor = Color.White.copy(alpha = 0.14f)
                for (i in 1..3) {
                    drawLine(gridColor, Offset(w * i / 4f, 0f), Offset(w * i / 4f, h), 1.dp.toPx())
                    drawLine(gridColor, Offset(0f, h * i / 4f), Offset(w, h * i / 4f), 1.dp.toPx())
                }
                drawLine(Color.White.copy(alpha = 0.28f), Offset(w / 2f, 0f), Offset(w / 2f, h), 1.2.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.28f), Offset(0f, h / 2f), Offset(w, h / 2f), 1.2.dp.toPx())

                val px = ((state.styleColorX + 100f) / 200f).coerceIn(0f, 1f) * w
                val py = ((100f - state.styleToneY) / 200f).coerceIn(0f, 1f) * h
                drawCircle(color = accent.copy(alpha = 0.28f), radius = 16.dp.toPx(), center = Offset(px, py))
                drawCircle(color = accent, radius = 9.dp.toPx(), center = Offset(px, py))
                drawCircle(color = Color.White, radius = 9.dp.toPx(), center = Offset(px, py), style = Stroke(2.dp.toPx()))
            }
            Text("+TONE", style = TabularTelemetryStyle.copy(fontSize = 9.sp), color = GlassInkDim, modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
            Text("-TONE", style = TabularTelemetryStyle.copy(fontSize = 9.sp), color = GlassInkDim, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
            Text("-COLOR", style = TabularTelemetryStyle.copy(fontSize = 9.sp), color = GlassInkDim, modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp))
            Text("+COLOR", style = TabularTelemetryStyle.copy(fontSize = 9.sp), color = GlassInkDim, modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp))
        }

        // Palette Intensity Slider
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("PALETTE")
                Text("${state.stylePalette.roundToInt()}%", style = TabularTelemetryStyle, color = accent)
            }
            LiquidGlassSlider(
                value = state.stylePalette,
                valueRange = 0f..100f,
                onValueChange = { onSetPalette(it.roundToInt().toFloat()) },
                testTag = "style_palette_slider"
            )
        }
    }
}

@Composable
fun FilterPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSelectFilter: (CreativeFilter) -> Unit
) {
    val accent = LocalGlassAccent.current
    GenericQuickSubPanel(title = "FILM FILTER", onBack = onBack) {
        LazyRow(
            modifier = Modifier.fillMaxWidth().testTag("filter_carousel"),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(CreativeFilter.entries) { filter ->
                val selected = state.creativeFilter == filter
                val swatchColors = when (filter) {
                    CreativeFilter.NONE -> listOf(Color(0xFF3E424C), Color(0xFF1F222A))
                    CreativeFilter.MONO -> listOf(Color(0xFF8C8C8C), Color(0xFF2A2A2A))
                    CreativeFilter.NOIR -> listOf(Color(0xFF444444), Color(0xFF0A0A0C))
                    CreativeFilter.VIVID_WARM -> listOf(Color(0xFFD97736), Color(0xFF5A2A1A))
                    CreativeFilter.KODAK_2383 -> listOf(Color(0xFFE0B25A), Color(0xFF284654))
                    CreativeFilter.TEAL_ORANGE -> listOf(Color(0xFFE38B3A), Color(0xFF1C6B74))
                    CreativeFilter.SILVER -> listOf(Color(0xFFA0A8B4), Color(0xFF2C313A))
                    CreativeFilter.FADE -> listOf(Color(0xFF7B776F), Color(0xFF343330))
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(84.dp)
                        .adaptiveLiquidGlass(
                            cornerRadius = 16.dp,
                            isSelected = selected,
                            refractionStrength = 22f,
                            chromaticDispersion = 4.2f
                        )
                        .then(
                            if (selected) Modifier.border(1.5.dp, accent, RoundedCornerShape(16.dp))
                            else Modifier
                        )
                        .clickable { onSelectFilter(filter) }
                        .padding(8.dp)
                        .testTag("filter_opt_${filter.name}"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.linearGradient(swatchColors))
                    )
                    Text(
                        text = filter.label,
                        style = TabularTelemetryStyle.copy(fontSize = 10.sp),
                        color = if (selected) accent else GlassInk,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun GlassIntensityPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onSelectIntensity: (GlassIntensity) -> Unit,
    onSetTintFraction: (Float) -> Unit,
    onSetLayoutPreset: (GlassLayoutPreset) -> Unit,
    onSetGalleryTheme: (GalleryThemeMode) -> Unit,
    onSetAccentArgb: (Long) -> Unit
) {
    val accent = LocalGlassAccent.current
    GenericQuickSubPanel(title = "LIQUID GLASS", onBack = onBack) {
        // Live Preview Widget at top wired directly to AGSL Liquid Glass optics
        val existingBackdrop = LocalBackdropShader.current
        val existingScreenSize = LocalScreenSizePx.current
        val studioBackdrop = remember(existingScreenSize) {
            createStudioPreviewBackdropShader(
                widthPx = existingScreenSize.width.toFloat(),
                heightPx = existingScreenSize.height.toFloat()
            )
        }
        val effectivePreviewBackdrop = existingBackdrop ?: studioBackdrop

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF1A3A5C), Color(0xFF4B2840), Color(0xFFD98B38), Color(0xFF173129))
                    )
                )
                .padding(12.dp)
                .testTag("glass_live_preview"),
            contentAlignment = Alignment.Center
        ) {
            CompositionLocalProvider(
                LocalBackdropShader provides effectivePreviewBackdrop
            ) {
                PrismLensCard(
                    cornerRadius = if (state.glassLayoutPreset == GlassLayoutPreset.IOS_27) 26.dp else 18.dp,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HydroDropPill(
                            text = state.glassLayoutPreset.label,
                            selected = true,
                            onClick = {},
                            height = 34.dp
                        )
                        Text(
                            text = "${state.glassIntensity.label} · ${(state.glassTintFraction * 100).roundToInt()}%",
                            style = TabularTelemetryStyle,
                            color = GlassInk
                        )
                        HydroDropOrb(onClick = {}, size = 34.dp, isActive = true) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(accent))
                        }
                    }
                }
            }
        }

        // Shader Mode: Liquid Glass / Blur / Off
        SectionLabel("SHADER MODE")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassIntensity.entries.forEach { level ->
                HydroDropPill(
                    text = level.label,
                    selected = state.glassIntensity == level,
                    onClick = { onSelectIntensity(level) },
                    modifier = Modifier.weight(1f),
                    testTag = "glass_opt_${level.name}"
                )
            }
        }

        // Clear (0%) <-> Tinted (100%)
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("CLEAR (0%) ↔ TINTED (100%)")
                Text("${(state.glassTintFraction * 100).roundToInt()}%", style = TabularTelemetryStyle, color = accent)
            }
            LiquidGlassSlider(
                value = state.glassTintFraction,
                valueRange = 0f..1f,
                onValueChange = { onSetTintFraction((it * 20f).roundToInt() / 20f) },
                testTag = "glass_tint_slider"
            )
        }

        // Preset Tata Letak (iOS 26 vs iOS 27) & Tema Galeri (Dark/Light)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("LAYOUT PRESET")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlassLayoutPreset.entries.forEach { preset ->
                        HydroDropPill(
                            text = preset.label,
                            selected = state.glassLayoutPreset == preset,
                            onClick = { onSetLayoutPreset(preset) },
                            modifier = Modifier.weight(1f),
                            height = 38.dp,
                            testTag = "glass_preset_${preset.name}"
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("GALLERY THEME")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GalleryThemeMode.entries.forEach { theme ->
                        HydroDropPill(
                            text = theme.label,
                            selected = state.galleryThemeMode == theme,
                            onClick = { onSetGalleryTheme(theme) },
                            modifier = Modifier.weight(1f),
                            height = 38.dp,
                            testTag = "gallery_theme_${theme.name}"
                        )
                    }
                }
            }
        }

        // Full HSV Color Wheel
        SectionLabel("ACCENT HSV COLOR WHEEL")
        var wheelSize by remember { mutableStateOf(IntSize(1, 1)) }
        val wheelColors = remember {
            listOf(
                Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Box(
                modifier = Modifier
                    .size(116.dp)
                    .clip(CircleShape)
                    .onSizeChanged { wheelSize = it }
                    .pointerInput(Unit) {
                        fun pick(pos: Offset) {
                            val cx = wheelSize.width / 2f
                            val cy = wheelSize.height / 2f
                            val dx = pos.x - cx
                            val dy = pos.y - cy
                            val maxR = (wheelSize.width.coerceAtMost(wheelSize.height) / 2f).coerceAtLeast(1f)
                            val sat = (hypot(dx, dy) / maxR).coerceIn(0.15f, 1f)
                            var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
                            if (deg < 0f) deg += 360f
                            val hsv = floatArrayOf(deg, sat, 1.0f)
                            val argb = android.graphics.Color.HSVToColor(255, hsv).toLong() and 0xFFFFFFFFL
                            onSetAccentArgb(argb)
                        }
                        detectTapGestures { pick(it) }
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            val cx = wheelSize.width / 2f
                            val cy = wheelSize.height / 2f
                            val dx = change.position.x - cx
                            val dy = change.position.y - cy
                            val maxR = (wheelSize.width.coerceAtMost(wheelSize.height) / 2f).coerceAtLeast(1f)
                            val sat = (hypot(dx, dy) / maxR).coerceIn(0.15f, 1f)
                            var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
                            if (deg < 0f) deg += 360f
                            val hsv = floatArrayOf(deg, sat, 1.0f)
                            val argb = android.graphics.Color.HSVToColor(255, hsv).toLong() and 0xFFFFFFFFL
                            onSetAccentArgb(argb)
                        }
                    }
                    .testTag("hsv_color_wheel")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(brush = Brush.sweepGradient(wheelColors))
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White, Color.Transparent),
                            radius = size.minDimension * 0.45f
                        )
                    )
                    drawCircle(color = Color.White.copy(alpha = 0.4f), style = Stroke(width = 1.5.dp.toPx()))
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .border(2.dp, Color.White, CircleShape)
                )
                HydroDropPill(
                    text = "Gold #FACC15",
                    selected = state.glassAccentArgb == 0xFFFACC15L,
                    onClick = { onSetAccentArgb(0xFFFACC15L) },
                    height = 36.dp,
                    testTag = "glass_reset_gold"
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatermarkStudioPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectTemplate: (WatermarkTemplate) -> Unit
) {
    val accent = LocalGlassAccent.current
    GenericQuickSubPanel(title = "WATERMARK STUDIO", onBack = onBack) {
        // Live Frame Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (state.watermarkTemplate == WatermarkTemplate.LIQUID_GLASS) {
                        Modifier.adaptiveLiquidGlass(
                            cornerRadius = 18.dp,
                            isCardSurface = true,
                            refractionStrength = 20f,
                            chromaticDispersion = 4.2f
                        )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                when (state.watermarkTemplate) {
                                    WatermarkTemplate.LEICA -> Color(0xFFF8F8FA)
                                    WatermarkTemplate.FILM_35MM -> Color(0xFF101012)
                                    WatermarkTemplate.DATE_LOCATION -> Color(0xFF181A20)
                                    WatermarkTemplate.LIQUID_GLASS -> Color.Transparent
                                }
                            )
                    }
                )
                .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                .padding(14.dp)
                .testTag("watermark_preview_card")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF283A4E), Color(0xFF191D26)))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (state.isWatermarkEnabled) state.watermarkTemplate.label else "Watermark Off",
                        style = TabularControlStyle,
                        color = Color.White
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when (state.watermarkTemplate) {
                            WatermarkTemplate.LEICA -> "LEICA CAMERA PRO"
                            WatermarkTemplate.FILM_35MM -> "KODAK 35MM • CINEMA"
                            WatermarkTemplate.DATE_LOCATION -> "12 DEC • JAKARTA"
                            WatermarkTemplate.LIQUID_GLASS -> "LIQUID GLASS OPTICS"
                        },
                        style = TabularTelemetryStyle,
                        color = if (state.watermarkTemplate == WatermarkTemplate.LEICA) Color(0xFF111116) else Color.White
                    )
                    Text(
                        text = "${state.activeLensProfile?.zoomBadge ?: "1x"} · ISO ${state.hudTelemetry.iso}",
                        style = TabularTelemetryStyle,
                        color = if (state.watermarkTemplate == WatermarkTemplate.LEICA) Color(0xFF555560) else accent
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HydroDropPill(
                text = if (state.isWatermarkEnabled) "Watermark: ON" else "Watermark: OFF",
                selected = state.isWatermarkEnabled,
                onClick = { onToggleEnabled(!state.isWatermarkEnabled) },
                modifier = Modifier.fillMaxWidth(),
                testTag = "watermark_toggle_btn"
            )
        }

        SectionLabel("FRAME TEMPLATES")
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WatermarkTemplate.entries.forEach { tpl ->
                HydroDropPill(
                    text = tpl.label,
                    selected = state.watermarkTemplate == tpl,
                    onClick = { onSelectTemplate(tpl) },
                    leadingDot = true,
                    testTag = "watermark_tpl_${tpl.name}"
                )
            }
        }
    }
}

@Composable
fun CalibrationReportPanel(
    state: CameraUiState,
    onBack: () -> Unit,
    onRecalibrate: () -> Unit
) {
    val accent = LocalGlassAccent.current
    val profile = state.calibrationProfile
    GenericQuickSubPanel(title = "CALIBRATION REPORT", onBack = onBack) {
        Text(
            text = "${profile.deviceName} · ${profile.abi} · ${profile.totalRamGb}GB RAM · GLES 3",
            style = TabularTelemetryStyle,
            color = accent
        )
        profile.lenses.forEach { lens ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .adaptiveLiquidGlass(
                        cornerRadius = 14.dp,
                        isCardSurface = true,
                        refractionStrength = 18f,
                        chromaticDispersion = 3.5f
                    )
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "ID ${lens.cameraId} · ${lens.role.label} (${lens.zoomBadge}) · ${lens.hardwareLevel.label}",
                    style = TabularControlStyle,
                    color = GlassInk
                )
                Text(
                    text = "Res: ${lens.supportedVideoResolutions.joinToString { it.shortLabel }} | FPS: ${lens.supportedFps.joinToString()}",
                    style = TabularTelemetryStyle,
                    color = GlassInkDim
                )
                Text(
                    text = "RAW:${lens.supportsRaw} Manual:${lens.supportsManualSensor} OIS:${lens.supportsOis} PEIS:${lens.supportsPreviewEis}",
                    style = TabularTelemetryStyle,
                    color = GlassInkDim
                )
            }
        }
        HydroDropPill(
            text = "Re-scan Camera2 HAL",
            selected = true,
            onClick = onRecalibrate,
            testTag = "recalibrate_button"
        )
    }
}

@Composable
fun AboutPanel(
    state: CameraUiState,
    onBack: () -> Unit
) {
    GenericQuickSubPanel(title = "ABOUT", onBack = onBack) {
        Text(
            text = "Camera Pro",
            style = MaterialTheme.typography.headlineSmall,
            color = GlassInk
        )
        Text(
            text = "Camera2 HAL Auto-Calibration · OpenGL ES 3.0 Color Science (Apple Log & 3D LUT + Chroma Denoise) · Cubic-Bezier Smooth Zoom · MediaCodec 10-bit HEVC · Optical Liquid Glass UI",
            style = MaterialTheme.typography.bodySmall,
            color = GlassInkDim
        )
        SectionLabel("DETECTED LENSES: ${state.calibrationProfile.lenses.size}")
    }
}

private enum class GalleryTab(val label: String) {
    LIBRARY("Library"),
    COLLECTIONS("Collections")
}

private enum class GalleryFilter(val label: String) {
    ALL("All"),
    LIVE("Live Photos"),
    VIDEO("Videos"),
    RAW("RAW DNG")
}

@Composable
fun GalleryPreviewSheet(
    items: List<CapturedMediaItem>,
    themeMode: GalleryThemeMode,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    val isLight = themeMode == GalleryThemeMode.LIGHT
    val primaryInk = if (isLight) Color(0xFF0E0E12) else GlassInk
    val secondaryInk = if (isLight) Color(0xFF4A4D58) else GlassInkDim
    val cardBg = if (isLight) Color(0xF0F4F4F8) else Color(0x380C0D12)

    var activeTab by remember { mutableStateOf(GalleryTab.LIBRARY) }
    var activeCollection by remember { mutableStateOf(GalleryFilter.ALL) }
    var selectedItem by remember(items) { mutableStateOf(items.firstOrNull()) }
    var showExifDrawer by remember { mutableStateOf(false) }
    var isPlayingLiveClip by remember { mutableStateOf(false) }
    var livePlaybackProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlayingLiveClip, selectedItem) {
        if (isPlayingLiveClip && selectedItem?.isLivePhoto == true) {
            val durMs = ((selectedItem?.liveClipDurationSec ?: 3.0f) * 1000f).toLong().coerceIn(800L, 5000L)
            val steps = 24
            for (i in 1..steps) {
                livePlaybackProgress = i / steps.toFloat()
                delay(durMs / steps)
            }
            livePlaybackProgress = 0f
            isPlayingLiveClip = false
        }
    }

    val filteredItems = remember(items, activeTab, activeCollection) {
        if (activeTab == GalleryTab.LIBRARY) items
        else when (activeCollection) {
            GalleryFilter.ALL -> items
            GalleryFilter.LIVE -> items.filter { it.isLivePhoto }
            GalleryFilter.VIDEO -> items.filter { it.isVideo }
            GalleryFilter.RAW -> items.filter { it.isRawDng }
        }
    }

    PrismLensCard(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isLight) Modifier.background(Color(0xECF4F4F8), RoundedCornerShape(30.dp)) else Modifier)
            .testTag("gallery_sheet"),
        cornerRadius = 30.dp,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassPanelHeader(title = "GALLERY", onBack = onClose, useCloseIcon = true)

            // Library / Collections Tabs
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GalleryTab.entries.forEach { tab ->
                    HydroDropPill(
                        text = tab.label,
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        modifier = Modifier.weight(1f),
                        height = 38.dp,
                        testTag = "gallery_tab_${tab.name}"
                    )
                }
            }

            if (activeTab == GalleryTab.COLLECTIONS) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(GalleryFilter.entries) { filter ->
                        HydroDropPill(
                            text = filter.label,
                            selected = activeCollection == filter,
                            onClick = { activeCollection = filter },
                            height = 34.dp
                        )
                    }
                }
            }

            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No captures in this collection yet. Tap the shutter to shoot.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryInk,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                // Selected media detail + LIVE playback + EXIF toggle
                selectedItem?.let { current ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(cardBg)
                            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(current.displayName, style = TabularControlStyle, color = primaryInk)
                                Text(
                                    text = "${current.resolutionLabel} • ${current.exifSummary.lensLabel}",
                                    style = TabularTelemetryStyle,
                                    color = secondaryInk
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (current.isLivePhoto) {
                                    HydroDropPill(
                                        text = if (isPlayingLiveClip) "Playing LIVE" else "Play LIVE",
                                        selected = isPlayingLiveClip,
                                        onClick = { isPlayingLiveClip = !isPlayingLiveClip },
                                        height = 34.dp,
                                        testTag = "gallery_play_live_btn"
                                    )
                                }
                                HydroDropPill(
                                    text = "EXIF",
                                    selected = showExifDrawer,
                                    onClick = { showExifDrawer = !showExifDrawer },
                                    height = 34.dp,
                                    testTag = "gallery_exif_toggle"
                                )
                            }
                        }

                        if (isPlayingLiveClip && current.isLivePhoto) {
                            LinearProgressIndicator(
                                progress = { livePlaybackProgress },
                                color = accent,
                                trackColor = Color(0x40888888),
                                modifier = Modifier.fillMaxWidth().clip(CircleShape)
                            )
                            Text(
                                text = "Motion Photo Clip (${current.liveClipFrameCount} stabilized frames · ${String.format(Locale.US, "%.1fs", current.liveClipDurationSec)})",
                                style = TabularTelemetryStyle,
                                color = accent
                            )
                        }

                        if (showExifDrawer) {
                            HorizontalDivider(color = BorderSubtle)
                            val ex = current.exifSummary
                            Column(
                                modifier = Modifier.fillMaxWidth().testTag("gallery_exif_drawer"),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "${ex.cameraModel} · ${ex.dimensions.ifBlank { current.resolutionLabel }}",
                                    style = TabularTelemetryStyle,
                                    color = primaryInk
                                )
                                Text(
                                    text = "${ex.focalLengthMm}mm · ${ex.apertureLabel} · ISO ${ex.iso} · ${ex.shutterText}",
                                    style = TabularTelemetryStyle,
                                    color = accent
                                )
                                Text(
                                    text = "EV ${String.format(Locale.US, "%+.1f", ex.evCompensation)} · WB ${ex.whiteBalanceK}K · ${ex.colorSpace}",
                                    style = TabularTelemetryStyle,
                                    color = secondaryInk
                                )
                            }
                        }
                    }
                }

                // Media list
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(190.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredItems, key = { it.id }) { item ->
                        val isChosen = selectedItem?.id == item.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (isLight) {
                                        Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(cardBg)
                                    } else {
                                        Modifier.adaptiveLiquidGlass(
                                            cornerRadius = 14.dp,
                                            isSelected = isChosen,
                                            isCardSurface = true,
                                            refractionStrength = 18f,
                                            chromaticDispersion = 3.6f
                                        )
                                    }
                                )
                                .border(
                                    1.dp,
                                    if (isChosen) accent else BorderSubtle,
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { selectedItem = item }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val icon = when {
                                    item.isVideo -> Icons.Rounded.Videocam
                                    item.isRawDng -> Icons.Rounded.RawOn
                                    item.isLivePhoto -> Icons.Rounded.MotionPhotosOn
                                    else -> Icons.Rounded.CameraAlt
                                }
                                Icon(
                                    imageVector = icon,
                                    contentDescription = item.displayName,
                                    tint = accent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column {
                                    Text(item.displayName, style = TabularControlStyle, color = primaryInk)
                                    Text(item.resolutionLabel, style = TabularTelemetryStyle, color = secondaryInk)
                                }
                            }
                            if (item.isLivePhoto) {
                                Text("LIVE", style = TabularTelemetryStyle, color = accent)
                            } else {
                                Text("DCIM", style = TabularTelemetryStyle, color = secondaryInk)
                            }
                        }
                    }
                }
            }
        }
    }
}

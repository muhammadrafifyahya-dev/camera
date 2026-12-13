package com.example.camera.ui

import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.camera.model.ActiveOverlayPanel
import com.example.camera.model.AppLanguage
import com.example.camera.model.AspectRatioOption
import com.example.camera.model.CameraMode
import com.example.camera.model.CameraUiState
import com.example.camera.model.DepthMode
import com.example.camera.model.GlassIntensity
import com.example.camera.model.TimeLapseSpeed
import com.example.camera.model.TopHudShortcut
import com.example.camera.ui.components.CameraModeCarousel
import com.example.camera.ui.components.HudTelemetryPill
import com.example.camera.ui.components.HydroDropPill
import com.example.camera.ui.components.LensZoomSelectorCluster
import com.example.camera.ui.components.LiquidGlassSlider
import com.example.camera.ui.components.LiveHistogramView
import com.example.camera.ui.components.LocalBackdropShader
import com.example.camera.ui.components.LocalGlassAccent
import com.example.camera.ui.components.LocalGlassIntensity
import com.example.camera.ui.components.LocalGlassTintFraction
import com.example.camera.ui.components.LocalScreenSizePx
import com.example.camera.ui.components.PrismLensCard
import com.example.camera.ui.components.ProManualControlsBar
import com.example.camera.ui.components.SectionLabel
import com.example.camera.ui.components.ShutterControlRow
import com.example.camera.ui.components.TopStatusPillBar
import com.example.camera.ui.components.ViewfinderGuideOverlay
import com.example.camera.ui.components.adaptiveLiquidGlass
import com.example.camera.ui.components.createPreviewBackdropShader
import com.example.camera.ui.panels.AboutPanel
import com.example.camera.ui.panels.AspectPanel
import com.example.camera.ui.panels.CalibrationReportPanel
import com.example.camera.ui.panels.CinematicPanel
import com.example.camera.ui.panels.ExposurePanel
import com.example.camera.ui.panels.FilterPanel
import com.example.camera.ui.panels.FlashControlPanel
import com.example.camera.ui.panels.FormatControlPanel
import com.example.camera.ui.panels.GalleryPreviewSheet
import com.example.camera.ui.panels.GlassIntensityPanel
import com.example.camera.ui.panels.GuidesPanel
import com.example.camera.ui.panels.LivePhotoPanel
import com.example.camera.ui.panels.QuickMenuGridOverlay
import com.example.camera.ui.panels.StabilizationPanel
import com.example.camera.ui.panels.StylePanel
import com.example.camera.ui.panels.ToolsPanel
import com.example.camera.ui.panels.WatermarkStudioPanel
import com.example.camera.viewmodel.CameraViewModel
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.RecordingRed
import com.example.ui.theme.TabularControlStyle
import com.example.ui.theme.TabularTelemetryStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CameraScreen(
    state: CameraUiState,
    viewModel: CameraViewModel,
    onRequestPermissions: () -> Unit,
    onPickLutFile: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(enabled = state.activePanel != ActiveOverlayPanel.NONE || state.isEditHudMode) {
        if (state.isEditHudMode) viewModel.toggleEditHudMode() else viewModel.closePanel()
    }

    var viewfinderSize by remember { mutableStateOf(IntSize(1, 1)) }
    var screenSizePx by remember { mutableStateOf(IntSize(1080, 2400)) }
    var previewBoundsInRoot by remember { mutableStateOf(Rect.Zero) }
    val activeAccent = Color(state.glassAccentArgb)
    val backdropFrame by viewModel.backdropFrame.collectAsStateWithLifecycle()

    val backdropShader = remember(backdropFrame, previewBoundsInRoot, screenSizePx, state.glassIntensity) {
        if (state.glassIntensity == GlassIntensity.OFF) null
        else backdropFrame?.let { (bmp, _) ->
            createPreviewBackdropShader(bmp, previewBoundsInRoot, screenSizePx)
        }
    }

    val isSubPanelOpen = state.activePanel != ActiveOverlayPanel.NONE &&
        state.activePanel != ActiveOverlayPanel.QUICK_MENU
    val isAnyOverlayOpen = state.activePanel != ActiveOverlayPanel.NONE

    // Anti-bleed isolation per liquid-glass-ui-skill.md: hide underlying layers (alpha = 0f) behind modals
    val topBarAlpha by animateFloatAsState(
        targetValue = if (isSubPanelOpen) 0f else 1f,
        label = "top_hud_alpha"
    )

    CompositionLocalProvider(
        LocalGlassIntensity provides state.glassIntensity,
        LocalGlassAccent provides activeAccent,
        LocalGlassTintFraction provides state.glassTintFraction,
        LocalBackdropShader provides backdropShader,
        LocalScreenSizePx provides screenSizePx
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .onSizeChanged { screenSizePx = it }
                .drawBehind {
                    val b = previewBoundsInRoot
                    if (!state.hasCameraPermission || b.isEmpty) {
                        drawRect(ObsidianBlack)
                    } else {
                        clipRect(
                            left = b.left,
                            top = b.top,
                            right = b.right,
                            bottom = b.bottom,
                            clipOp = ClipOp.Difference
                        ) {
                            drawRect(ObsidianBlack)
                        }
                    }
                }
        ) {
            // 1. Live OpenGL ES Zero-Copy SurfaceView Viewfinder
            val previewModifier = if (state.aspectRatio == AspectRatioOption.FULL) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(state.aspectRatio.ratio)
                    .align(Alignment.Center)
            }

            Box(
                modifier = previewModifier
                    .onGloballyPositioned { previewBoundsInRoot = it.boundsInRoot() }
                    .onSizeChanged { viewfinderSize = it }
                    .pointerInput(state.currentZoom, state.minZoom, state.maxZoom, isAnyOverlayOpen) {
                        if (isAnyOverlayOpen) return@pointerInput
                        detectTransformGestures { _, _, zoomChange, _ ->
                            if (zoomChange != 1f) {
                                viewModel.setZoomImmediate(state.currentZoom * zoomChange)
                            }
                        }
                    }
                    .pointerInput(viewfinderSize, state.activePanel) {
                        detectTapGestures { offset ->
                            if (state.activePanel != ActiveOverlayPanel.NONE) {
                                viewModel.dismissAllPanels()
                            } else {
                                val nx = offset.x / viewfinderSize.width.coerceAtLeast(1)
                                val ny = offset.y / viewfinderSize.height.coerceAtLeast(1)
                                viewModel.onViewfinderTap(nx, ny)
                            }
                        }
                    }
            ) {
                if (state.hasCameraPermission) {
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).apply {
                                holder.addCallback(object : SurfaceHolder.Callback {
                                    override fun surfaceCreated(holder: SurfaceHolder) = Unit

                                    override fun surfaceChanged(
                                        holder: SurfaceHolder,
                                        format: Int,
                                        width: Int,
                                        height: Int
                                    ) {
                                        val surf = holder.surface
                                        if (surf != null && surf.isValid && width > 0 && height > 0) {
                                            viewModel.onPreviewSurfaceAvailable(surf, width, height)
                                        }
                                    }

                                    override fun surfaceDestroyed(holder: SurfaceHolder) {
                                        viewModel.onPreviewSurfaceDestroyed()
                                    }
                                })
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Instant Resume blurred snapshot overlay to eliminate black frames
                    if (state.showResumeSnapshot) {
                        viewModel.resumeSnapshotBitmap?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Resuming camera preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().blur(18.dp)
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize().background(ObsidianBlack),
                        contentAlignment = Alignment.Center
                    ) {
                        PrismLensCard(
                            modifier = Modifier.padding(24.dp),
                            cornerRadius = 28.dp
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CameraAlt,
                                    contentDescription = "Camera Permission",
                                    tint = activeAccent,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = "Camera & Microphone Access",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = "Grant Camera and Audio permissions to start live Camera2 + OpenGL ES 3.0 preview and 4K/8K recording.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.7f)
                                )
                                Button(
                                    onClick = onRequestPermissions,
                                    colors = ButtonDefaults.buttonColors(containerColor = activeAccent, contentColor = Color.Black),
                                    modifier = Modifier.testTag("grant_camera_permission_btn")
                                ) {
                                    Text("Enable Camera", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                // Composition Guides & Live Horizon Level
                ViewfinderGuideOverlay(
                    guide = state.guideOverlay,
                    rollDegrees = state.hudTelemetry.rollDegrees
                )

                // Yellow (#FACC15) Rounded-Square Tap-to-Focus Reticle + Draggable Sun EV Slider
                state.tapFocusPoint?.let { (fx, fy) ->
                    TapToFocusReticleWithEvSlider(
                        fx = fx,
                        fy = fy,
                        containerSize = viewfinderSize,
                        evCompensation = state.evCompensation,
                        accent = activeAccent,
                        onEvChange = viewModel::setEvCompensation
                    )
                }
            }

            // 2. Top Status Bar + Telemetry + Histogram (hidden at alpha = 0f when sub-modal open; stays above Quick Menu scrim)
            if (!isSubPanelOpen || topBarAlpha > 0.01f) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .zIndex(if (state.activePanel == ActiveOverlayPanel.QUICK_MENU) 2f else 0f)
                        .fillMaxWidth()
                        .alpha(if (isSubPanelOpen) topBarAlpha else 1f)
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TopStatusPillBar(
                        state = state,
                        onOpenFormat = { viewModel.openPanel(ActiveOverlayPanel.FORMAT) },
                        onOpenExposure = { viewModel.openPanel(ActiveOverlayPanel.EXPOSURE) },
                        onOpenFlash = { viewModel.openPanel(ActiveOverlayPanel.FLASH) },
                        onOpenStabilization = { viewModel.openPanel(ActiveOverlayPanel.STABILIZATION) },
                        onToggleNightShortcut = viewModel::toggleNightShortcut,
                        onToggleLivePhoto = { viewModel.setLivePhotoEnabled(!state.isLivePhotoEnabled) },
                        onToggleHdr = { viewModel.setHdrEnabled(!state.isHdrEnabled) },
                        onToggleLog = { viewModel.setLogEnabled(!state.isLogEnabled) },
                        onOpenQuickMenu = {
                            val next = if (state.activePanel == ActiveOverlayPanel.QUICK_MENU) {
                                ActiveOverlayPanel.NONE
                            } else ActiveOverlayPanel.QUICK_MENU
                            viewModel.openPanel(next)
                        },
                        onToggleEditHud = viewModel::toggleEditHudMode,
                        onRemovePhotoShortcut = viewModel::removePhotoShortcut
                    )

                    if (state.activePanel == ActiveOverlayPanel.NONE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (state.showHudTelemetry) {
                                    HudTelemetryPill(state = state)
                                }
                                if (state.isRecording) {
                                    RecordingTimecodePill(
                                        elapsedMs = state.recordingElapsedMs,
                                        extraText = if (state.activeMode == CameraMode.TIMELAPSE) {
                                            "${state.timelapseFramesCaptured}F"
                                        } else null
                                    )
                                }
                                if ((state.activeMode == CameraMode.NIGHT || state.isNightShortcutEnabled) &&
                                    (state.isNightLowLightDetected || state.nightStackProgress > 0f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .adaptiveLiquidGlass(
                                                cornerRadius = 16.dp,
                                                isSelected = true,
                                                refractionStrength = 24f,
                                                chromaticDispersion = 5.0f
                                            )
                                            .border(1.dp, activeAccent.copy(alpha = 0.6f), CircleShape)
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Rounded.NightlightRound, contentDescription = "Night", tint = activeAccent, modifier = Modifier.size(14.dp))
                                        Text("NIGHT STACK", style = TabularTelemetryStyle, color = activeAccent)
                                    }
                                }
                            }

                            if (state.showHistogram) {
                                LiveHistogramView(
                                    lumaBins = state.lumaHistogramBins,
                                    redBins = state.redHistogramBins,
                                    greenBins = state.greenHistogramBins,
                                    blueBins = state.blueHistogramBins
                                )
                            }
                        }
                    }
                }
            }

            // Countdown Overlay
            if (state.countdownRemainingSec > 0) {
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${state.countdownRemainingSec}",
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 72.sp),
                        color = activeAccent
                    )
                }
            }

            // Night progress bar
            if (state.nightStackProgress > 0f) {
                LinearProgressIndicator(
                    progress = { state.nightStackProgress },
                    color = activeAccent,
                    trackColor = Color(0x40FFFFFF),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.5f)
                        .clip(CircleShape)
                )
            }

            // 3. Bottom Control Deck (isolated behind modals: alpha = 0f + removed when overlay open)
            if (!isAnyOverlayOpen) {
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.isEditHudMode) {
                        // ADD PHOTO CONTROLS drawer during Edit HUD mode
                        PrismLensCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .testTag("add_photo_controls_tray"),
                            cornerRadius = 24.dp,
                            contentPadding = PaddingValues(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SectionLabel("ADD PHOTO CONTROLS")
                                    HydroDropPill(
                                        text = "Done",
                                        selected = true,
                                        onClick = viewModel::toggleEditHudMode,
                                        height = 34.dp
                                    )
                                }
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    TopHudShortcut.entries.forEach { shortcut ->
                                        val isAdded = shortcut in state.enabledPhotoShortcuts
                                        HydroDropPill(
                                            text = if (isAdded) "${shortcut.label} ✓" else "+ ${shortcut.label}",
                                            selected = isAdded,
                                            onClick = {
                                                if (isAdded) viewModel.removePhotoShortcut(shortcut)
                                                else viewModel.addPhotoShortcut(shortcut)
                                            },
                                            height = 38.dp,
                                            testTag = "edit_add_${shortcut.name}"
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Zoom Bar above contextual mode panel or directly above carousel
                        LensZoomSelectorCluster(
                            state = state,
                            onSelectRole = viewModel::selectLensRole,
                            onAnimateZoom = viewModel::animateZoomTo,
                            onScrubZoom = viewModel::setZoomImmediate
                        )

                        // Mode-specific contextual strip
                        when (state.activeMode) {
                            CameraMode.PRO -> {
                                ProManualControlsBar(
                                    state = state,
                                    onToggleIsp = viewModel::setIspEnhanced,
                                    onSetIso = viewModel::setManualIso,
                                    onSetShutter = viewModel::setManualShutter,
                                    onSetEv = viewModel::setEvCompensation,
                                    onSetWb = viewModel::setManualWb,
                                    onSetFocus = viewModel::setManualFocus,
                                    onToggleRaw = viewModel::setCaptureRawDng,
                                    onSetPeaking = viewModel::setFocusPeakingColor,
                                    onToggleZebra = viewModel::setZebraStripesEnabled,
                                    modifier = Modifier.padding(horizontal = 14.dp)
                                )
                            }
                            CameraMode.CINEMATIC, CameraMode.PORTRAIT -> {
                                PrismLensCard(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                                    cornerRadius = 22.dp,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            HydroDropPill(
                                                text = "Lite",
                                                selected = state.depthMode == DepthMode.LITE,
                                                onClick = { viewModel.setDepthMode(DepthMode.LITE) },
                                                height = 34.dp,
                                                testTag = "depth_lite_toggle"
                                            )
                                            HydroDropPill(
                                                text = "DEPTH",
                                                selected = state.depthMode == DepthMode.AI,
                                                onClick = { viewModel.setDepthMode(DepthMode.AI) },
                                                height = 34.dp,
                                                testTag = "depth_ai_toggle"
                                            )
                                            HydroDropPill(
                                                text = String.format(Locale.US, "f/%.1f • %s", state.depthApertureF, state.depthEngine.label),
                                                selected = true,
                                                onClick = { viewModel.openPanel(ActiveOverlayPanel.CINEMATIC) },
                                                modifier = Modifier.weight(1f),
                                                height = 34.dp,
                                                testTag = "cinematic_chip_button"
                                            )
                                        }
                                        LiquidGlassSlider(
                                            value = state.depthApertureF,
                                            valueRange = 1.4f..16f,
                                            onValueChange = { viewModel.setDepthAperture(((it * 10f).roundToInt() / 10f).coerceIn(1.4f, 16f)) },
                                            testTag = "inline_aperture_slider"
                                        )
                                    }
                                }
                            }
                            CameraMode.SLOW_MO -> {
                                val availableHs = state.activeLensProfile?.supportedFps?.filter { it >= 60 } ?: listOf(120, 240)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    availableHs.forEach { fps ->
                                        HydroDropPill(
                                            text = "$fps FPS",
                                            selected = state.slowMoFps == fps,
                                            onClick = { viewModel.setSlowMoFps(fps) },
                                            height = 38.dp
                                        )
                                    }
                                }
                            }
                            CameraMode.TIMELAPSE -> {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 24.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(TimeLapseSpeed.entries) { speed ->
                                        HydroDropPill(
                                            text = speed.label,
                                            selected = state.timelapseSpeed == speed,
                                            onClick = { viewModel.setTimelapseSpeed(speed) },
                                            height = 38.dp,
                                            testTag = "timelapse_speed_${speed.name}"
                                        )
                                    }
                                }
                            }
                            else -> Unit
                        }
                    }

                    // Shutter Row
                    ShutterControlRow(
                        state = state,
                        onShutterClick = viewModel::onShutterPressed,
                        onProQuickVideoClick = viewModel::toggleQuickVideoInProMode,
                        onSnapshotWhileRecording = viewModel::capturePhotoSnapshotWhileRecording,
                        onFlipCamera = viewModel::toggleFrontBackCamera,
                        onOpenGallery = { viewModel.openPanel(ActiveOverlayPanel.GALLERY) }
                    )

                    // 8-Mode 1:1 HorizontalPager Carousel
                    CameraModeCarousel(
                        activeMode = state.activeMode,
                        onSelectMode = viewModel::selectMode
                    )
                }
            }

            // 4. Floating Liquid Glass Overlay Panels
            AnimatedVisibility(
                visible = state.activePanel == ActiveOverlayPanel.QUICK_MENU,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                QuickMenuGridOverlay(
                    state = state,
                    onOpenPanel = viewModel::openPanel,
                    onToggleHdr = { viewModel.setHdrEnabled(!state.isHdrEnabled) },
                    onDismiss = viewModel::dismissAllPanels
                )
            }

            AnimatedVisibility(
                visible = isSubPanelOpen,
                enter = fadeIn() + slideInVertically { it / 6 },
                exit = fadeOut() + slideOutVertically { it / 6 },
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x66000000))
                        .pointerInput(Unit) {
                            detectTapGestures { viewModel.dismissAllPanels() }
                        }
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures { /* consume tap without merging child semantics */ }
                        }
                    ) {
                        when (state.activePanel) {
                            ActiveOverlayPanel.FLASH -> FlashControlPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSetFlashMode = viewModel::setFlashMode,
                                onSetBlinkMode = viewModel::setFlashBlinkMode,
                                onSetTone = viewModel::setFlashTone,
                                onSetDurationMs = viewModel::setFlashDurationMs,
                                onSetTimer = viewModel::setTimerOption
                            )
                            ActiveOverlayPanel.LIVE -> LivePhotoPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSetEnabled = viewModel::setLivePhotoEnabled,
                                onSetClipLength = viewModel::setLivePhotoClipLength
                            )
                            ActiveOverlayPanel.FORMAT -> FormatControlPanel(
                                state = state,
                                onClose = viewModel::dismissAllPanels,
                                onSelectResolution = viewModel::setVideoResolution,
                                onSelectFps = viewModel::setVideoFps,
                                onSelectCodec = viewModel::setVideoCodec,
                                onSelectBitrate = viewModel::setVideoBitrate,
                                onSelectLut = viewModel::selectLut,
                                onAddLut = onPickLutFile,
                                onToggleLog = viewModel::setLogEnabled
                            )
                            ActiveOverlayPanel.STABILIZATION -> StabilizationPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSelectMode = viewModel::setStabilizationMode,
                                onSelectVendorEis = viewModel::setVendorEisSessionMode
                            )
                            ActiveOverlayPanel.CINEMATIC -> CinematicPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSetDepthMode = viewModel::setDepthMode,
                                onSetDepthEngine = viewModel::setDepthEngine,
                                onSetAperture = viewModel::setDepthAperture,
                                onSetEdgeSoftness = viewModel::setDepthEdgeSoftness,
                                onSetBlurStyle = viewModel::setBokehBlurStyle
                            )
                            ActiveOverlayPanel.TOOLS -> ToolsPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onUpdateZoomConfig = viewModel::updateSmoothZoomConfig,
                                onTestZoom = viewModel::testSmoothZoomCurve,
                                onToggleHistogram = viewModel::setShowHistogram,
                                onToggleHud = viewModel::setShowHudTelemetry,
                                onOpenReport = { viewModel.openPanel(ActiveOverlayPanel.CALIBRATION_REPORT) },
                                onCycleLanguage = {
                                    val next = if (state.language == AppLanguage.ENGLISH) AppLanguage.INDONESIAN
                                    else AppLanguage.ENGLISH
                                    viewModel.setLanguage(next)
                                },
                                onCycleCameraId = viewModel::cycleCameraIdOverride,
                                onSetFrontMirror = viewModel::setFrontMirrorMode
                            )
                            ActiveOverlayPanel.ASPECT -> AspectPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSelectAspect = viewModel::setAspectRatio
                            )
                            ActiveOverlayPanel.EXPOSURE -> ExposurePanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSetEv = viewModel::setEvCompensation
                            )
                            ActiveOverlayPanel.GUIDES -> GuidesPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSelectGuide = viewModel::setGuideOverlay
                            )
                            ActiveOverlayPanel.STYLE -> StylePanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSelectStyle = viewModel::setPhotographicStyle,
                                onUpdateMatrix = viewModel::updateStyleMatrix,
                                onSetPalette = viewModel::setStylePalette
                            )
                            ActiveOverlayPanel.FILTER -> FilterPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSelectFilter = viewModel::setCreativeFilter
                            )
                            ActiveOverlayPanel.GLASS -> GlassIntensityPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onSelectIntensity = viewModel::setGlassIntensity,
                                onSetTintFraction = viewModel::setGlassTintFraction,
                                onSetLayoutPreset = viewModel::setGlassLayoutPreset,
                                onSetGalleryTheme = viewModel::setGalleryThemeMode,
                                onSetAccentArgb = viewModel::setGlassAccentArgb
                            )
                            ActiveOverlayPanel.WATERMARK -> WatermarkStudioPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onToggleEnabled = viewModel::setWatermarkEnabled,
                                onSelectTemplate = viewModel::setWatermarkTemplate
                            )
                            ActiveOverlayPanel.CALIBRATION_REPORT -> CalibrationReportPanel(
                                state = state,
                                onBack = viewModel::closePanel,
                                onRecalibrate = viewModel::runRecalibration
                            )
                            ActiveOverlayPanel.ABOUT -> AboutPanel(
                                state = state,
                                onBack = viewModel::closePanel
                            )
                            ActiveOverlayPanel.GALLERY -> GalleryPreviewSheet(
                                items = state.capturedItems,
                                themeMode = state.galleryThemeMode,
                                onClose = viewModel::dismissAllPanels
                            )
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TapToFocusReticleWithEvSlider(
    fx: Float,
    fy: Float,
    containerSize: IntSize,
    evCompensation: Float,
    accent: Color,
    onEvChange: (Float) -> Unit
) {
    val density = LocalDensity.current
    val boxSizeDp = 72.dp
    val boxSizePx = with(density) { boxSizeDp.toPx() }
    val cxPx = fx * containerSize.width
    val cyPx = fy * containerSize.height
    val evSliderFrac = ((3.0f - evCompensation) / 6.0f).coerceIn(0f, 1f)
    var evDragAnchor by remember { mutableFloatStateOf(evCompensation) }

    Box(modifier = Modifier.fillMaxSize()) {
        // Rounded square #FACC15 reticle
        Canvas(modifier = Modifier.fillMaxSize()) {
            val half = boxSizePx / 2f
            val left = cxPx - half
            val top = cyPx - half
            drawRoundRect(
                color = accent,
                topLeft = Offset(left, top),
                size = Size(boxSizePx, boxSizePx),
                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                style = Stroke(width = 1.8.dp.toPx())
            )
            val tick = 7.dp.toPx()
            drawLine(accent, Offset(cxPx, top), Offset(cxPx, top + tick), 1.6.dp.toPx())
            drawLine(accent, Offset(cxPx, top + boxSizePx - tick), Offset(cxPx, top + boxSizePx), 1.6.dp.toPx())
            drawLine(accent, Offset(left, cyPx), Offset(left + tick, cyPx), 1.6.dp.toPx())
            drawLine(accent, Offset(left + boxSizePx - tick, cyPx), Offset(left + boxSizePx, cyPx), 1.6.dp.toPx())
        }

        // Right-side vertical Sun EV compensation slider
        val sliderOffsetX = (cxPx + boxSizePx / 2f + with(density) { 10.dp.toPx() })
            .roundToInt()
            .coerceAtMost((containerSize.width - with(density) { 36.dp.toPx() }).roundToInt().coerceAtLeast(0))
        val sliderOffsetY = (cyPx - with(density) { 54.dp.toPx() })
            .roundToInt()
            .coerceIn(0, (containerSize.height - with(density) { 112.dp.toPx() }).roundToInt().coerceAtLeast(0))

        Box(
            modifier = Modifier
                .offset { IntOffset(sliderOffsetX, sliderOffsetY) }
                .width(32.dp)
                .height(108.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { evDragAnchor = evCompensation },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val deltaEv = (-dragAmount.y / 140f) * 3.0f
                            evDragAnchor = (evDragAnchor + deltaEv).coerceIn(-3.0f, 3.0f)
                            onEvChange((evDragAnchor * 10f).roundToInt() / 10f)
                        }
                    )
                }
                .testTag("focus_ev_slider"),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(100.dp)
                    .align(Alignment.Center)
                    .background(accent.copy(alpha = 0.55f), CircleShape)
            )
            val sunOffsetPx = (evSliderFrac * with(density) { 80.dp.toPx() }).roundToInt()
            Icon(
                imageVector = Icons.Rounded.WbSunny,
                contentDescription = "Exposure Compensation",
                tint = accent,
                modifier = Modifier
                    .offset { IntOffset(0, sunOffsetPx) }
                    .size(22.dp)
            )
        }
    }
}

@Composable
private fun RecordingTimecodePill(
    elapsedMs: Long,
    extraText: String? = null
) {
    val totalSec = (elapsedMs / 1000L).toInt()
    val hrs = totalSec / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    val text = String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)

    Row(
        modifier = Modifier
            .adaptiveLiquidGlass(
                cornerRadius = 16.dp,
                refractionStrength = 22f,
                chromaticDispersion = 4.5f
            )
            .border(1.dp, RecordingRed.copy(alpha = 0.7f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("recording_timecode_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(RecordingRed)
        )
        Text(
            text = if (extraText != null) "$text · $extraText" else text,
            style = TabularTelemetryStyle,
            color = Color.White
        )
    }
}

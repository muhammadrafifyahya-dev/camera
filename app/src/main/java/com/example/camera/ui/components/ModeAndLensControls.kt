package com.example.camera.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.model.ActiveOverlayPanel
import com.example.camera.model.CameraMode
import com.example.camera.model.CameraRole
import com.example.camera.model.CameraUiState
import com.example.camera.model.FlashMode
import com.example.camera.model.StabilizationMode
import com.example.camera.model.TopHudShortcut
import com.example.ui.theme.GlassInk
import com.example.ui.theme.GlassInkDim
import com.example.ui.theme.RecordingRed
import com.example.ui.theme.TabularControlStyle
import com.example.ui.theme.TabularTelemetryStyle
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

@Composable
fun TopStatusPillBar(
    state: CameraUiState,
    onOpenFormat: () -> Unit,
    onOpenExposure: () -> Unit,
    onOpenFlash: () -> Unit,
    onOpenStabilization: () -> Unit,
    onToggleNightShortcut: () -> Unit,
    onToggleLivePhoto: () -> Unit,
    onToggleHdr: () -> Unit,
    onToggleLog: () -> Unit,
    onOpenQuickMenu: () -> Unit,
    onToggleEditHud: () -> Unit,
    onRemovePhotoShortcut: (TopHudShortcut) -> Unit,
    modifier: Modifier = Modifier
) {
    val intensity = LocalGlassIntensity.current
    val accent = LocalGlassAccent.current

    val isVideoLike = state.activeMode == CameraMode.VIDEO ||
        state.activeMode == CameraMode.CINEMATIC ||
        state.activeMode == CameraMode.SLOW_MO
    val showEditButton = state.activePanel == ActiveOverlayPanel.QUICK_MENU || state.isEditHudMode

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Top-Left adaptive pill: Edit (when Quick Menu / Edit HUD open), 1080P 60 FPS (Video), 2x (Time-Lapse), or EV 0,0 (Photo)
            when {
                showEditButton -> {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .adaptiveLiquidGlass(
                                cornerRadius = 22.dp,
                                isSelected = state.isEditHudMode,
                                refractionStrength = 28f,
                                chromaticDispersion = 5.5f
                            )
                            .then(
                                if (state.isEditHudMode) Modifier.border(1.dp, accent, CircleShape)
                                else Modifier
                            )
                            .clickable(onClick = onToggleEditHud)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("top_edit_hud_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit HUD",
                            tint = if (state.isEditHudMode) accent else GlassInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (state.isEditHudMode) "Done" else "Edit",
                            style = TabularControlStyle,
                            color = if (state.isEditHudMode) accent else GlassInk
                        )
                    }
                }
                isVideoLike -> {
                    val resText = if (state.activeMode == CameraMode.SLOW_MO) "1080P" else state.videoResolution.shortLabel
                    val fpsText = if (state.activeMode == CameraMode.SLOW_MO) state.slowMoFps else state.videoFps
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .adaptiveLiquidGlass(
                                cornerRadius = 22.dp,
                                refractionStrength = 28f,
                                chromaticDispersion = 5.5f
                            )
                            .clickable(onClick = onOpenFormat)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("top_format_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(resText, style = TabularControlStyle, color = GlassInk)
                        Text("$fpsText FPS", style = TabularControlStyle, color = accent)
                    }
                }
                state.activeMode == CameraMode.TIMELAPSE -> {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .adaptiveLiquidGlass(
                                cornerRadius = 22.dp,
                                refractionStrength = 28f,
                                chromaticDispersion = 5.5f
                            )
                            .clickable(onClick = onOpenFormat)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("top_timelapse_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(state.timelapseSpeed.label, style = TabularControlStyle, color = accent)
                        Text("LAPSE", style = TabularTelemetryStyle.copy(fontSize = 10.sp), color = GlassInkDim)
                    }
                }
                else -> {
                    val evFormatted = String.format(Locale.US, "%.1f", state.evCompensation).replace('.', ',')
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .adaptiveLiquidGlass(
                                cornerRadius = 22.dp,
                                isSelected = state.evCompensation != 0f,
                                refractionStrength = 28f,
                                chromaticDispersion = 5.5f
                            )
                            .clickable(onClick = onOpenExposure)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("top_ev_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("EV", style = TabularTelemetryStyle.copy(fontSize = 10.sp), color = GlassInkDim)
                        Text(
                            text = evFormatted,
                            style = TabularControlStyle,
                            color = if (state.evCompensation != 0f) accent else GlassInk
                        )
                    }
                }
            }

            // Right Quick-Toggle Glass Capsule
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 44.dp)
                    .adaptiveLiquidGlass(
                        cornerRadius = 22.dp,
                        refractionStrength = 26f,
                        chromaticDispersion = 5.2f
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("top_quick_toggle_capsule"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isVideoLike || state.activeMode == CameraMode.TIMELAPSE) {
                    // Video Capsule: Flash, Stabilization, LUT, LOG, Quick Menu Grid
                    FlashShortcutButton(
                        flashMode = state.flashMode,
                        accent = accent,
                        onClick = onOpenFlash
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenStabilization)
                            .testTag("top_stabilization_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        val stabActive = state.stabilizationMode != StabilizationMode.OFF
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = "Stabilization",
                            tint = if (stabActive) accent else GlassInkDim,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    BadgeShortcutPill(
                        label = "LUT",
                        active = state.activeLutId != null,
                        accent = accent,
                        onClick = onOpenFormat,
                        testTag = "top_lut_badge"
                    )
                    BadgeShortcutPill(
                        label = "LOG",
                        active = state.isLogEnabled,
                        accent = accent,
                        onClick = onToggleLog,
                        testTag = "top_log_badge"
                    )
                } else {
                    // Photo Capsule: customizable enabledPhotoShortcuts with Edit red '-' removal badges
                    state.enabledPhotoShortcuts.forEach { shortcut ->
                        Box(contentAlignment = Alignment.TopEnd) {
                            when (shortcut) {
                                TopHudShortcut.NIGHT -> {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                if (state.isEditHudMode) onRemovePhotoShortcut(shortcut)
                                                else onToggleNightShortcut()
                                            }
                                            .testTag("top_night_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val nightOn = state.isNightShortcutEnabled || state.activeMode == CameraMode.NIGHT
                                        Icon(
                                            imageVector = Icons.Rounded.NightlightRound,
                                            contentDescription = "Night",
                                            tint = if (nightOn) accent else GlassInk,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                TopHudShortcut.FLASH -> {
                                    FlashShortcutButton(
                                        flashMode = state.flashMode,
                                        accent = accent,
                                        onClick = {
                                            if (state.isEditHudMode) onRemovePhotoShortcut(shortcut)
                                            else onOpenFlash()
                                        }
                                    )
                                }
                                TopHudShortcut.LIVE -> {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                if (state.isEditHudMode) onRemovePhotoShortcut(shortcut)
                                                else onToggleLivePhoto()
                                            }
                                            .testTag("top_live_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (state.isLivePhotoEnabled) Icons.Rounded.MotionPhotosOn else Icons.Rounded.MotionPhotosOff,
                                            contentDescription = "Live Photo",
                                            tint = if (state.isLivePhotoEnabled) accent else GlassInk,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                TopHudShortcut.HDR -> {
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                if (state.isEditHudMode) onRemovePhotoShortcut(shortcut)
                                                else onToggleHdr()
                                            }
                                            .testTag("top_hdr_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.HdrOn,
                                            contentDescription = "HDR",
                                            tint = if (state.isHdrEnabled) accent else GlassInkDim,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                TopHudShortcut.LUT -> {
                                    BadgeShortcutPill(
                                        label = "LUT",
                                        active = state.activeLutId != null,
                                        accent = accent,
                                        onClick = {
                                            if (state.isEditHudMode) onRemovePhotoShortcut(shortcut)
                                            else onOpenFormat()
                                        },
                                        testTag = "top_lut_badge"
                                    )
                                }
                            }
                            if (state.isEditHudMode) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(RecordingRed)
                                        .clickable { onRemovePhotoShortcut(shortcut) }
                                        .testTag("edit_remove_${shortcut.name}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Remove,
                                        contentDescription = "Remove ${shortcut.label}",
                                        tint = Color.White,
                                        modifier = Modifier.size(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Quick Menu Grid button (always present)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenQuickMenu)
                        .testTag("top_quick_menu_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = "Quick Menu",
                        tint = if (state.activePanel == ActiveOverlayPanel.QUICK_MENU) accent else GlassInk,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Center Floating Status Pill (auto-dismissed in ViewModel)
        AnimatedVisibility(
            visible = state.statusBannerMessage != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            state.statusBannerMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .adaptiveLiquidGlass(
                            cornerRadius = 18.dp,
                            isSelected = true,
                            refractionStrength = 26f,
                            chromaticDispersion = 5.5f
                        )
                        .border(1.dp, accent.copy(alpha = 0.65f), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .testTag("top_status_banner"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = msg,
                        style = TabularTelemetryStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        color = accent
                    )
                }
            }
        }
    }
}

@Composable
private fun FlashShortcutButton(
    flashMode: FlashMode,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("top_flash_button"),
        contentAlignment = Alignment.Center
    ) {
        val flashIcon = when (flashMode) {
            FlashMode.AUTO -> Icons.Rounded.FlashAuto
            FlashMode.ON -> Icons.Rounded.FlashOn
            FlashMode.OFF -> Icons.Rounded.FlashOff
            FlashMode.TORCH -> Icons.Rounded.Highlight
        }
        Icon(
            imageVector = flashIcon,
            contentDescription = "Flash",
            tint = if (flashMode != FlashMode.OFF) accent else GlassInk,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun BadgeShortcutPill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .border(
                1.dp,
                if (active) accent else GlassInk.copy(alpha = 0.65f),
                RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 2.dp)
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = TabularTelemetryStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = if (active) accent else GlassInk
        )
    }
}

/**
 * Real-hardware lens Zoom Bar (0,5 / 0,6 | 1x | 2 | 3 | 5) with real-time horizontal scrubbing gesture.
 */
@Composable
fun LensZoomSelectorCluster(
    state: CameraUiState,
    onSelectRole: (CameraRole) -> Unit,
    onAnimateZoom: (Float) -> Unit,
    onScrubZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    val intensity = LocalGlassIntensity.current
    val lenses = state.calibrationProfile.lenses
    val uwLens = lenses.firstOrNull { it.role == CameraRole.ULTRAWIDE }
    val teleLens = lenses.firstOrNull { it.role == CameraRole.TELEPHOTO }

    val buttons = buildList {
        if (!state.isFrontCamera && uwLens != null) {
            add(Triple(uwLens.zoomBadge, CameraRole.ULTRAWIDE, if (uwLens.zoomBadge == "0,5") 0.5f else 0.6f))
        }
        add(Triple("1x", if (state.isFrontCamera) CameraRole.FRONT else CameraRole.MAIN, 1.0f))
        if (!state.isFrontCamera) {
            add(Triple("2", CameraRole.MAIN, 2.0f))
            if (state.maxZoom >= 3.0f || teleLens != null) {
                val teleBadge = teleLens?.zoomBadge
                if (teleBadge == "3") {
                    add(Triple("3", CameraRole.TELEPHOTO, 1.0f))
                } else {
                    add(Triple("3", CameraRole.MAIN, 3.0f))
                }
            }
            if (state.maxZoom >= 4.5f || teleLens?.zoomBadge == "5") {
                val usePhysicalTele = teleLens != null && teleLens.zoomBadge == "5"
                add(Triple("5", if (usePhysicalTele) CameraRole.TELEPHOTO else CameraRole.MAIN, if (usePhysicalTele) 1.0f else 5.0f))
            }
        }
    }

    var dragZoomAnchor by remember { mutableFloatStateOf(state.currentZoom) }

    Row(
        modifier = modifier
            .adaptiveLiquidGlass(
                cornerRadius = 24.dp,
                refractionStrength = 26f,
                chromaticDispersion = 5.2f
            )
            .pointerInput(state.minZoom, state.maxZoom) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragZoomAnchor = state.currentZoom
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val factor = 1f + (dragAmount / 240f)
                        dragZoomAnchor = (dragZoomAnchor * factor).coerceIn(state.minZoom.coerceAtLeast(0.5f), state.maxZoom)
                        onScrubZoom(dragZoomAnchor)
                    }
                )
            }
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag("lens_zoom_selector"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        buttons.forEach { (label, role, targetZoom) ->
            val isSelected = when {
                role == CameraRole.ULTRAWIDE -> state.activeLensRole == CameraRole.ULTRAWIDE
                role == CameraRole.TELEPHOTO -> state.activeLensRole == CameraRole.TELEPHOTO
                label == "2" -> state.activeLensRole == CameraRole.MAIN && state.currentZoom >= 1.7f && state.currentZoom < 2.6f
                label == "3" -> state.activeLensRole == CameraRole.MAIN && state.currentZoom >= 2.6f && state.currentZoom < 4.2f
                label == "5" -> state.activeLensRole == CameraRole.MAIN && state.currentZoom >= 4.2f
                else -> (state.activeLensRole == CameraRole.MAIN || state.activeLensRole == CameraRole.FRONT) && state.currentZoom < 1.7f
            }
            val displayLabel = if (isSelected && state.activeLensRole == CameraRole.MAIN &&
                abs(state.currentZoom - targetZoom) > 0.08f
            ) {
                String.format(Locale.US, "%.1f", state.currentZoom).replace('.', ',') + "×"
            } else {
                label
            }

            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) accent.copy(alpha = 0.22f) else Color.Transparent)
                    .border(
                        width = if (isSelected) 1.dp else 0.dp,
                        color = if (isSelected) accent.copy(alpha = 0.75f) else Color.Transparent,
                        shape = CircleShape
                    )
                    .clickable {
                        if (role != state.activeLensRole) {
                            onSelectRole(role)
                        } else {
                            onAnimateZoom(targetZoom)
                        }
                    }
                    .testTag("lens_button_$label"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = displayLabel,
                    style = TabularTelemetryStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    color = if (isSelected) accent else GlassInk
                )
            }
        }
    }
}

/**
 * 1:1 Synchronized HorizontalPager Mode Switcher (no overlap or clipping).
 */
@Composable
fun CameraModeCarousel(
    activeMode: CameraMode,
    onSelectMode: (CameraMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    val modes = CameraMode.entries
    val initialIdx = modes.indexOf(activeMode).coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialIdx) { modes.size }
    val scope = rememberCoroutineScope()

    LaunchedEffect(activeMode) {
        val targetIdx = modes.indexOf(activeMode).coerceAtLeast(0)
        if (pagerState.currentPage != targetIdx) {
            pagerState.animateScrollToPage(
                page = targetIdx,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 340f)
            )
        }
    }

    LaunchedEffect(pagerState.settledPage) {
        val settledMode = modes[pagerState.settledPage]
        if (settledMode != activeMode) {
            onSelectMode(settledMode)
        }
    }

    val absOffset = abs(pagerState.currentPageOffsetFraction)
    val stretchX = (1f + (absOffset * 0.36f).coerceIn(0f, 0.28f))
    val stretchY = 1f / sqrt(stretchX)

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val itemWidth = 96.dp
        val horizontalPad = ((maxWidth - itemWidth) / 2f).coerceAtLeast(16.dp)

        // Centered Liquid Glass Lens Bubble with velocity stretch
        Box(
            modifier = Modifier
                .width(itemWidth)
                .height(40.dp)
                .graphicsLayer {
                    scaleX = stretchX
                    scaleY = stretchY
                }
                .adaptiveLiquidGlass(
                    cornerRadius = 20.dp,
                    isSelected = true,
                    refractionStrength = 30f,
                    chromaticDispersion = 6.0f
                )
                .border(1.dp, accent.copy(alpha = 0.55f), CircleShape)
        )

        HorizontalPager(
            state = pagerState,
            pageSize = PageSize.Fixed(itemWidth),
            contentPadding = PaddingValues(horizontal = horizontalPad),
            beyondViewportPageCount = modes.size,
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .testTag("camera_mode_carousel"),
            verticalAlignment = Alignment.CenterVertically
        ) { idx ->
            val mode = modes[idx]
            val pageOffset = abs((pagerState.currentPage - idx) + pagerState.currentPageOffsetFraction)
            val isCentered = pageOffset < 0.45f
            val scaleFactor by animateFloatAsState(
                targetValue = if (isCentered) 1.08f else 0.92f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 340f),
                label = "pager_mode_scale"
            )
            val textColor by animateColorAsState(
                targetValue = if (isCentered) accent else GlassInkDim,
                label = "pager_mode_color"
            )

            Box(
                modifier = Modifier
                    .width(itemWidth)
                    .height(40.dp)
                    .scale(scaleFactor)
                    .clip(CircleShape)
                    .clickable {
                        scope.launch {
                            pagerState.animateScrollToPage(idx)
                        }
                        onSelectMode(mode)
                    }
                    .testTag("mode_tab_${mode.name}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isCentered) FontWeight.Bold else FontWeight.Medium,
                        letterSpacing = 0.8.sp
                    ),
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun ShutterControlRow(
    state: CameraUiState,
    onShutterClick: () -> Unit,
    onProQuickVideoClick: () -> Unit,
    onSnapshotWhileRecording: () -> Unit,
    onFlipCamera: () -> Unit,
    onOpenGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    val isVideoLike = state.activeMode == CameraMode.VIDEO ||
        state.activeMode == CameraMode.CINEMATIC ||
        state.activeMode == CameraMode.SLOW_MO ||
        state.activeMode == CameraMode.TIMELAPSE

    val innerSize by animateDpAsState(
        targetValue = if (state.isRecording) 30.dp else 60.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 340f),
        label = "shutter_inner_size"
    )
    val innerCorner by animateDpAsState(
        targetValue = if (state.isRecording) 8.dp else 30.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 340f),
        label = "shutter_inner_corner"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Gallery thumbnail orb + Quick Video Record shortcut in PRO mode
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.isRecording) {
                HydroDropOrb(
                    onClick = onSnapshotWhileRecording,
                    size = 54.dp,
                    testTag = "video_snapshot_button"
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = "Capture photo while recording",
                        tint = GlassInk,
                        modifier = Modifier.size(24.dp)
                    )
                }
            } else {
                HydroDropOrb(
                    onClick = onOpenGallery,
                    size = 54.dp,
                    isActive = state.capturedItems.isNotEmpty(),
                    testTag = "gallery_button"
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = "Gallery",
                        tint = if (state.capturedItems.isNotEmpty()) accent else GlassInk,
                        modifier = Modifier.size(24.dp)
                    )
                }
                if (state.activeMode == CameraMode.PRO) {
                    HydroDropOrb(
                        onClick = onProQuickVideoClick,
                        size = 48.dp,
                        testTag = "pro_quick_video_button"
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FiberManualRecord,
                            contentDescription = "Quick Record Video",
                            tint = RecordingRed,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        // Center: Primary Adaptive Shutter Button
        Box(
            modifier = Modifier
                .size(78.dp)
                .clip(CircleShape)
                .border(
                    width = 3.5.dp,
                    color = if (state.isLivePhotoEnabled && state.activeMode == CameraMode.PHOTO) accent else Color.White,
                    shape = CircleShape
                )
                .clickable(onClick = onShutterClick)
                .testTag("shutter_button"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(innerSize)
                    .clip(RoundedCornerShape(innerCorner))
                    .background(
                        if (isVideoLike || (state.activeMode == CameraMode.PRO && state.isRecording)) RecordingRed
                        else Color.White
                    )
            )
        }

        // Right: Switch Camera Orb
        HydroDropOrb(
            onClick = onFlipCamera,
            size = 54.dp,
            testTag = "flip_camera_button"
        ) {
            Icon(
                imageVector = Icons.Rounded.FlipCameraAndroid,
                contentDescription = "Switch Front/Back Camera",
                tint = GlassInk,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

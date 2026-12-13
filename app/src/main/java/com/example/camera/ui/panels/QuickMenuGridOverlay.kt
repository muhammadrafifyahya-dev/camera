package com.example.camera.ui.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BrandingWatermark
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MotionPhotosOn
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.model.ActiveOverlayPanel
import com.example.camera.model.CameraMode
import com.example.camera.model.CameraUiState
import com.example.camera.model.FlashMode
import com.example.camera.model.GlassIntensity
import com.example.camera.model.GuideOverlay
import com.example.camera.model.StabilizationMode
import com.example.camera.ui.components.HydroDropOrb
import com.example.camera.ui.components.LocalGlassAccent
import com.example.camera.ui.components.PrismLensCard
import com.example.ui.theme.GlassInk

private data class QuickOrbItem(
    val label: String,
    val icon: ImageVector,
    val isActive: Boolean,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
fun QuickMenuGridOverlay(
    state: CameraUiState,
    onOpenPanel: (ActiveOverlayPanel) -> Unit,
    onToggleHdr: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalGlassAccent.current
    val isVideoLike = state.activeMode == CameraMode.VIDEO ||
        state.activeMode == CameraMode.CINEMATIC ||
        state.activeMode == CameraMode.SLOW_MO ||
        state.activeMode == CameraMode.TIMELAPSE

    val flashIcon = when (state.flashMode) {
        FlashMode.AUTO -> Icons.Rounded.FlashAuto
        FlashMode.ON, FlashMode.TORCH -> Icons.Rounded.FlashOn
        FlashMode.OFF -> Icons.Rounded.FlashOff
    }

    val secondItem = if (isVideoLike) {
        QuickOrbItem(
            "STABILIZATION",
            Icons.Rounded.CenterFocusStrong,
            state.stabilizationMode != StabilizationMode.OFF,
            "quick_orb_stabilization"
        ) {
            onOpenPanel(ActiveOverlayPanel.STABILIZATION)
        }
    } else {
        QuickOrbItem(
            "LIVE",
            Icons.Rounded.MotionPhotosOn,
            state.isLivePhotoEnabled,
            "quick_orb_live"
        ) {
            onOpenPanel(ActiveOverlayPanel.LIVE)
        }
    }

    val fourthItem = if (isVideoLike) {
        QuickOrbItem(
            "QUALITY",
            Icons.Rounded.HighQuality,
            true,
            "quick_orb_quality"
        ) {
            onOpenPanel(ActiveOverlayPanel.FORMAT)
        }
    } else {
        QuickOrbItem(
            "HDR",
            Icons.Rounded.HdrOn,
            state.isHdrEnabled,
            "quick_orb_hdr"
        ) {
            onToggleHdr()
        }
    }

    val items = listOf(
        QuickOrbItem("FLASH", flashIcon, state.flashMode != FlashMode.OFF, "quick_orb_flash") {
            onOpenPanel(ActiveOverlayPanel.FLASH)
        },
        secondItem,
        QuickOrbItem("ASPECT", Icons.Rounded.AspectRatio, true, "quick_orb_aspect") {
            onOpenPanel(ActiveOverlayPanel.ASPECT)
        },
        fourthItem,
        QuickOrbItem("EXPOSURE", Icons.Rounded.Exposure, state.evCompensation != 0f, "quick_orb_exposure") {
            onOpenPanel(ActiveOverlayPanel.EXPOSURE)
        },
        QuickOrbItem("GUIDES", Icons.Rounded.GridOn, state.guideOverlay != GuideOverlay.NONE, "quick_orb_guides") {
            onOpenPanel(ActiveOverlayPanel.GUIDES)
        },
        QuickOrbItem("STYLE", Icons.Rounded.Palette, state.photographicStyle.ordinal != 0, "quick_orb_style") {
            onOpenPanel(ActiveOverlayPanel.STYLE)
        },
        QuickOrbItem("FILTER", Icons.Rounded.FilterVintage, state.creativeFilter.ordinal != 0, "quick_orb_filter") {
            onOpenPanel(ActiveOverlayPanel.FILTER)
        },
        QuickOrbItem("GLASS", Icons.Rounded.BlurOn, state.glassIntensity != GlassIntensity.OFF, "quick_orb_glass") {
            onOpenPanel(ActiveOverlayPanel.GLASS)
        },
        QuickOrbItem("TOOLS", Icons.AutoMirrored.Rounded.ShowChart, false, "quick_orb_tools") {
            onOpenPanel(ActiveOverlayPanel.TOOLS)
        },
        QuickOrbItem("WATERMARK", Icons.AutoMirrored.Rounded.BrandingWatermark, state.isWatermarkEnabled, "quick_orb_watermark") {
            onOpenPanel(ActiveOverlayPanel.WATERMARK)
        },
        QuickOrbItem("ABOUT", Icons.Rounded.Info, false, "quick_orb_about") {
            onOpenPanel(ActiveOverlayPanel.ABOUT)
        }
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0x66000000))
            .pointerInput(Unit) {
                detectTapGestures { onDismiss() }
            }
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        PrismLensCard(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures { /* absorb tap inside card */ }
                }
                .testTag("quick_menu_grid"),
            cornerRadius = 32.dp,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 22.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                items.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        rowItems.forEach { item ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                HydroDropOrb(
                                    onClick = item.onClick,
                                    size = 60.dp,
                                    isActive = item.isActive,
                                    testTag = item.testTag
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label,
                                        tint = if (item.isActive) accent else GlassInk,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.8.sp
                                    ),
                                    color = if (item.isActive) accent else GlassInk,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

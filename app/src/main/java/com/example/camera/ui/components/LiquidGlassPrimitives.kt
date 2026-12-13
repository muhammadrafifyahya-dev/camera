package com.example.camera.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.camera.model.GlassIntensity
import com.example.ui.theme.GlassInk
import com.example.ui.theme.GlassInkDim
import com.example.ui.theme.ProAmber

val LocalGlassIntensity = compositionLocalOf { GlassIntensity.FULL }
val LocalGlassAccent = compositionLocalOf { ProAmber }
val LocalGlassTintFraction = compositionLocalOf { 0.35f }

/**
 * Type 0 — Prism Lens Card:
 * Clear readable interior with directional specular hairline rim and translucent obsidian veil.
 * Strictly switches to SolidGlassOffBg when GlassIntensity.OFF to isolate layer contrast.
 */
@Composable
fun PrismLensCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val intensity = LocalGlassIntensity.current
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .shadow(elevation = if (intensity == GlassIntensity.FULL) 20.dp else 8.dp, shape = shape, clip = false)
            .adaptiveLiquidGlass(
                cornerRadius = cornerRadius,
                isCardSurface = true,
                refractionStrength = 22f,
                chromaticDispersion = 4.2f
            )
            .padding(contentPadding),
        content = content
    )
}

/**
 * Type 1 — Hydro Drop Orb:
 * Circular Liquid Glass orb with convex meniscus highlight and damped spring press physics.
 */
@Composable
fun HydroDropOrb(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    isActive: Boolean = false,
    testTag: String = "",
    content: @Composable BoxScope.() -> Unit
) {
    val accent = LocalGlassAccent.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1.0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 340f),
        label = "orb_scale"
    )

    val activeBorderColor by animateColorAsState(
        targetValue = if (isActive) accent.copy(alpha = 0.78f) else Color.Transparent,
        label = "orb_active_rim"
    )

    Box(
        modifier = modifier
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .size(size)
            .scale(scale)
            .adaptiveLiquidGlass(
                cornerRadius = size / 2f,
                isSelected = isActive,
                refractionStrength = 28f,
                chromaticDispersion = 5.8f
            )
            .then(
                if (isActive) {
                    Modifier.border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                activeBorderColor,
                                activeBorderColor.copy(alpha = 0.16f),
                                activeBorderColor.copy(alpha = 0.45f)
                            )
                        ),
                        shape = CircleShape
                    )
                } else Modifier
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/**
 * Type 1/2 — Hydro Drop Pill:
 * Capsule selector pill with directional specular rim light & active accent tint.
 */
@Composable
fun HydroDropPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    testTag: String = "",
    leadingDot: Boolean = false
) {
    val accent = LocalGlassAccent.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1.0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 340f),
        label = "pill_scale"
    )

    Box(
        modifier = modifier
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .defaultMinSize(minHeight = 44.dp)
            .height(height)
            .scale(scale)
            .adaptiveLiquidGlass(
                cornerRadius = height / 2f,
                isSelected = selected,
                refractionStrength = 28f,
                chromaticDispersion = 5.5f
            )
            .then(
                if (selected) {
                    Modifier.border(
                        width = 1.dp,
                        brush = Brush.linearGradient(
                            listOf(accent.copy(alpha = 0.78f), accent.copy(alpha = 0.18f), accent.copy(alpha = 0.50f))
                        ),
                        shape = CircleShape
                    )
                } else Modifier
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingDot && selected) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = if (selected) accent else GlassInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun GlassPanelHeader(
    title: String,
    onBack: () -> Unit,
    useCloseIcon: Boolean = false,
    backTestTag: String = "panel_back_button"
) {
    Box(
        modifier = Modifier.fillMaxWidth()
    ) {
        HydroDropOrb(
            onClick = onBack,
            size = 44.dp,
            testTag = backTestTag,
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            Icon(
                imageVector = if (useCloseIcon) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = if (useCloseIcon) "Close" else "Back",
                tint = GlassInk,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 1.4.sp),
            color = GlassInk,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
        color = GlassInkDim,
        modifier = modifier
    )
}

/**
 * Custom Liquid Glass slider:
 * Active accent track, translucent grey base track, crisp white pill thumb with specular rim.
 */
@Composable
fun LiquidGlassSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = ""
) {
    val accent = LocalGlassAccent.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    var widthPx by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = modifier
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier)
            .fillMaxWidth()
            .height(48.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    val f = (offset.x / widthPx).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + f * span)
                }
            }
            .pointerInput(valueRange) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val f = (change.position.x / widthPx).coerceIn(0f, 1f)
                    onValueChange(valueRange.start + f * span)
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(34.dp)) {
            val trackH = 7.dp.toPx()
            val cy = size.height / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            drawRoundRect(
                color = Color(0x45FFFFFF),
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size(size.width, trackH),
                cornerRadius = corner
            )
            val thumbW = 30.dp.toPx()
            val thumbH = 22.dp.toPx()
            val usableW = (size.width - thumbW).coerceAtLeast(1f)
            val thumbX = fraction * usableW

            drawRoundRect(
                color = accent,
                topLeft = Offset(0f, cy - trackH / 2f),
                size = Size((thumbX + thumbW * 0.5f).coerceIn(trackH, size.width), trackH),
                cornerRadius = corner
            )

            val thumbTop = cy - thumbH / 2f
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(thumbX, thumbTop),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f)
            )
            drawRoundRect(
                color = Color(0x40000000),
                topLeft = Offset(thumbX, thumbTop),
                size = Size(thumbW, thumbH),
                cornerRadius = CornerRadius(thumbH / 2f, thumbH / 2f),
                style = Stroke(width = 1.dp.toPx())
            )
        }
    }
}
